package com.integrityfamily.privacy.service;

import com.integrityfamily.alexa.repository.AlexaOAuthCodeRepository;
import com.integrityfamily.alexa.repository.AlexaOAuthTokenRepository;
import com.integrityfamily.auth.service.AuditService;
import com.integrityfamily.biography.repository.BiographyAnswerRepository;
import com.integrityfamily.common.exception.BusinessException;
import com.integrityfamily.consent.domain.Consent;
import com.integrityfamily.consent.domain.ConsentStatus;
import com.integrityfamily.consent.repository.ConsentRepository;
import com.integrityfamily.domain.AuditEventType;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.User;
import com.integrityfamily.domain.repository.ChatMessageRepository;
import com.integrityfamily.domain.repository.CriticalDayRepository;
import com.integrityfamily.domain.repository.JournalEntryRepository;
import com.integrityfamily.domain.repository.MemberIdentityProfileRepository;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.domain.repository.PasswordResetTokenRepository;
import com.integrityfamily.domain.repository.RefreshTokenRepository;
import com.integrityfamily.domain.repository.ReflectiveSessionRepository;
import com.integrityfamily.domain.repository.UserJournalRepository;
import com.integrityfamily.domain.repository.UserRepository;
import com.integrityfamily.myspace.repository.PrivateJournalRepository;
import com.integrityfamily.privacy.dto.PrivacyDtos.WithdrawalResult;
import com.integrityfamily.vitality.repository.DailyVitalityLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Retiro voluntario del piloto con borrado de la información personal (IF-P01, I01:
 * "Posibilidad efectiva de retiro" y "Eliminación de información personal"; I03:
 * "retirarte en cualquier momento, sin penalización").
 *
 * <p>Qué hace, en una sola transacción:</p>
 * <ol>
 *   <li><b>Borra</b> lo que la persona escribió o lo que se registró sobre ella:
 *       diario, diario biográfico, bitácoras privadas, vitalidad, días críticos,
 *       reflexiones, perfil de identidad inferido y sus mensajes de chat.</li>
 *   <li><b>Revoca</b> todos sus consentimientos activos.</li>
 *   <li><b>Anonimiza</b> sus filas de miembro y su cuenta en vez de borrarlas: las
 *       comparten acuerdos, misiones y planes de la familia (FK), y borrarlas rompería
 *       la historia de los demás integrantes. Quedan sin nombre, email, teléfono,
 *       documento ni fecha de nacimiento, inactivas y sin acceso.</li>
 *   <li><b>Cierra sesiones</b>: borra refresh tokens, tokens de recuperación y de Alexa.</li>
 * </ol>
 *
 * <p>Qué conserva, deliberadamente: los datos compartidos de la familia
 * (evaluaciones, planes, sprints), ya sin identificar a la persona, y el rastro de
 * auditoría con su email original, como prueba de los consentimientos otorgados,
 * revocados y del propio retiro. Ese criterio de conservación queda sujeto a la
 * revisión jurídica D01.</p>
 *
 * <p>La cuenta ROLE_ADMIN no puede retirarse por esta vía.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    public static final String CONFIRMATION_TEXT = "RETIRARME";
    static final String WITHDRAWN_NAME = "Participante retirado";

    private final ParticipantResolver participantResolver;
    private final UserRepository userRepository;
    private final MemberRepository memberRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final BiographyAnswerRepository biographyAnswerRepository;
    private final DailyVitalityLogRepository vitalityLogRepository;
    private final ReflectiveSessionRepository reflectiveSessionRepository;
    private final CriticalDayRepository criticalDayRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final MemberIdentityProfileRepository memberIdentityProfileRepository;
    private final PrivateJournalRepository privateJournalRepository;
    private final UserJournalRepository userJournalRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final AlexaOAuthTokenRepository alexaOAuthTokenRepository;
    private final AlexaOAuthCodeRepository alexaOAuthCodeRepository;
    private final ConsentRepository consentRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Transactional
    public WithdrawalResult withdraw(String email, String confirmation) {
        if (!CONFIRMATION_TEXT.equals(confirmation)) {
            throw new BusinessException(
                    "Para confirmar el retiro escribe exactamente " + CONFIRMATION_TEXT + ".",
                    "WITHDRAWAL_CONFIRMATION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        Participant p = participantResolver.resolve(email);
        if (p.isAdmin()) {
            throw new BusinessException(
                    "La cuenta administradora no puede retirarse desde aquí.",
                    "WITHDRAWAL_ADMIN_FORBIDDEN", HttpStatus.FORBIDDEN);
        }
        User user = p.user();
        String originalEmail = user.getEmail();
        LocalDateTime now = LocalDateTime.now();

        Map<String, Long> deleted = new LinkedHashMap<>();
        for (FamilyMember m : p.members()) {
            Long id = m.getId();
            deleted.merge("journalEntries", journalEntryRepository.deleteByMemberId(id), Long::sum);
            deleted.merge("biographyAnswers", biographyAnswerRepository.deleteByMemberId(id), Long::sum);
            deleted.merge("vitalityLogs", vitalityLogRepository.deleteByFamilyMemberId(id), Long::sum);
            deleted.merge("reflectiveSessions", reflectiveSessionRepository.deleteByMemberId(id), Long::sum);
            deleted.merge("criticalDays", criticalDayRepository.deleteByMemberId(id), Long::sum);
            deleted.merge("chatMessages", chatMessageRepository.deleteByMemberId(id), Long::sum);
            deleted.merge("identityProfiles", memberIdentityProfileRepository.deleteByMemberId(id), Long::sum);
        }
        deleted.put("privateJournal", privateJournalRepository.deleteByUserId(user.getId()));
        deleted.put("userJournal", userJournalRepository.deleteByUserId(user.getId()));
        deleted.put("alexaTokens", alexaOAuthTokenRepository.deleteByUserId(user.getId())
                + alexaOAuthCodeRepository.deleteByUserId(user.getId()));
        refreshTokenRepository.deleteByUser(user);
        passwordResetTokenRepository.deleteByUser(user);

        int revoked = revokeConsents(p, originalEmail, now);

        for (FamilyMember m : p.members()) {
            m.setFullName(WITHDRAWN_NAME);
            m.setFirstName(null);
            m.setEmail(null);
            m.setPassword(null);
            m.setPhone(null);
            m.setAge(null);
            m.setBirthDate(null);
            m.setDocumentType(null);
            m.setDocumentNumber(null);
            m.setActive(false);
            m.setUser(null);
            memberRepository.save(m);
        }

        user.setEmail("retirado-" + user.getId() + "@retirado.invalid");
        user.setFullName(WITHDRAWN_NAME);
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setEnabled(false);
        if (user.getRoles() != null) user.getRoles().clear();
        userRepository.save(user);

        auditService.registerSystemEvent(originalEmail, AuditEventType.PARTICIPANT_WITHDRAWN,
                "{\"userId\": " + user.getId() + ", \"membersAnonymized\": " + p.members().size()
                        + ", \"consentsRevoked\": " + revoked + "}");
        log.info("[PRIVACY] Retiro del participante userId {}: {} miembros anonimizados, {} consentimientos revocados, borrado {}",
                user.getId(), p.members().size(), revoked, deleted);

        return new WithdrawalResult(user.getId(), p.members().size(), revoked, deleted, now);
    }

    private int revokeConsents(Participant p, String email, LocalDateTime now) {
        Set<Consent> consents = new LinkedHashSet<>(consentRepository.findByGrantedByEmailIgnoreCase(email));
        if (!p.memberIds().isEmpty()) consents.addAll(consentRepository.findByMemberIdIn(p.memberIds()));
        int revoked = 0;
        for (Consent c : consents) {
            if (c.getStatus() != ConsentStatus.GRANTED) continue;
            c.setStatus(ConsentStatus.REVOKED);
            c.setRevokedByEmail(email);
            c.setRevokedAt(now);
            c.setRevocationReason("Retiro voluntario del participante");
            consentRepository.save(c);
            auditService.registerSystemEvent(email, AuditEventType.CONSENT_REVOKED,
                    "{\"consentId\": " + c.getId() + ", \"familyId\": " + c.getFamilyId() + ", \"reason\": \"WITHDRAWAL\"}");
            revoked++;
        }
        return revoked;
    }
}
