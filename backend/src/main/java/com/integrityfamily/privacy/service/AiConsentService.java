package com.integrityfamily.privacy.service;

import com.integrityfamily.auth.service.AuditService;
import com.integrityfamily.common.exception.BusinessException;
import com.integrityfamily.consent.domain.Consent;
import com.integrityfamily.consent.domain.ConsentPurpose;
import com.integrityfamily.consent.domain.ConsentStatus;
import com.integrityfamily.consent.repository.ConsentRepository;
import com.integrityfamily.domain.AuditEventType;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.privacy.dto.PrivacyDtos.AiConsentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Optional;

/**
 * Consentimiento individual para que la IA procese lo que la persona le envía
 * expresamente (IF-P01, I03: "Autorizo el uso de inteligencia artificial sobre los
 * registros que seleccione expresamente").
 *
 * <p>Es por persona y por familia, y solo lo otorga o revoca la propia persona:
 * se identifica por el email autenticado ({@code granted_by_email}), no por un id
 * del cliente. Sin consentimiento, el chat con IA se rechaza y las reflexiones se
 * procesan con el análisis determinista, sin enviarse al proveedor de IA.
 * ROLE_ADMIN queda exento: opera la plataforma, no es participante del piloto.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiConsentService {

    static final String SCOPE = "Registros que la persona envía expresamente a la IA: mensajes de chat y reflexiones.";
    static final String GRANTEE = "Proveedor de IA de Integrity Family";

    private final ConsentRepository consentRepository;
    private final MemberRepository memberRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public boolean hasActiveConsent(Long familyId, String email) {
        return activeConsent(familyId, email).isPresent();
    }

    /** true si la persona puede usar la IA sobre sus registros en esta familia. */
    @Transactional(readOnly = true)
    public boolean isAiAllowed(Long familyId, Principal principal) {
        if (principal == null) return false;
        if (isAdmin(principal)) return true;
        return hasActiveConsent(familyId, principal.getName());
    }

    /** Lanza 403 AI_CONSENT_REQUIRED si la persona no ha autorizado la IA. */
    @Transactional(readOnly = true)
    public void requireAiConsent(Long familyId, Principal principal) {
        if (!isAiAllowed(familyId, principal)) {
            throw new BusinessException(
                    "Para usar el acompañamiento con IA primero debes autorizarlo en tu espacio de privacidad.",
                    "AI_CONSENT_REQUIRED", HttpStatus.FORBIDDEN);
        }
    }

    @Transactional(readOnly = true)
    public AiConsentStatus status(Long familyId, String email) {
        return activeConsent(familyId, email)
                .map(c -> new AiConsentStatus(familyId, true, c.getId(), c.getGrantedAt()))
                .orElse(new AiConsentStatus(familyId, false, null, null));
    }

    @Transactional
    public AiConsentStatus grant(Long familyId, String email) {
        Optional<Consent> existing = activeConsent(familyId, email);
        if (existing.isPresent()) {
            Consent c = existing.get();
            return new AiConsentStatus(familyId, true, c.getId(), c.getGrantedAt());
        }
        Long memberId = memberRepository.findByEmailIgnoreCase(email)
                .filter(m -> m.getFamily() != null && familyId.equals(m.getFamily().getId()))
                .map(FamilyMember::getId)
                .orElse(null);
        Consent saved = consentRepository.save(Consent.builder()
                .familyId(familyId)
                .memberId(memberId)
                .purpose(ConsentPurpose.AI_PROCESSING)
                .scope(SCOPE)
                .granteeReference(GRANTEE)
                .status(ConsentStatus.GRANTED)
                .grantedByEmail(email)
                .grantedAt(LocalDateTime.now())
                .build());
        auditService.registerSystemEvent(email, AuditEventType.CONSENT_GRANTED,
                "{\"consentId\": " + saved.getId() + ", \"familyId\": " + familyId + ", \"purpose\": \"AI_PROCESSING\"}");
        log.info("[AI-CONSENT] Consentimiento de IA otorgado en familia {} (consent {})", familyId, saved.getId());
        return new AiConsentStatus(familyId, true, saved.getId(), saved.getGrantedAt());
    }

    @Transactional
    public AiConsentStatus revoke(Long familyId, String email) {
        consentRepository.findByFamilyIdAndPurposeAndGrantedByEmailIgnoreCase(familyId, ConsentPurpose.AI_PROCESSING, email)
                .stream()
                .filter(c -> c.getStatus() == ConsentStatus.GRANTED)
                .forEach(c -> {
                    c.setStatus(ConsentStatus.REVOKED);
                    c.setRevokedByEmail(email);
                    c.setRevokedAt(LocalDateTime.now());
                    c.setRevocationReason("Revocado por la persona");
                    consentRepository.save(c);
                    auditService.registerSystemEvent(email, AuditEventType.CONSENT_REVOKED,
                            "{\"consentId\": " + c.getId() + ", \"familyId\": " + familyId + ", \"purpose\": \"AI_PROCESSING\"}");
                });
        return new AiConsentStatus(familyId, false, null, null);
    }

    private Optional<Consent> activeConsent(Long familyId, String email) {
        if (familyId == null || email == null) return Optional.empty();
        return consentRepository.findByFamilyIdAndPurposeAndGrantedByEmailIgnoreCase(familyId, ConsentPurpose.AI_PROCESSING, email)
                .stream()
                .filter(Consent::isActive)
                .max(Comparator.comparing(Consent::getGrantedAt));
    }

    private static boolean isAdmin(Principal principal) {
        return principal instanceof Authentication auth && auth.getAuthorities() != null
                && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
