package com.integrityfamily.privacy.service;

import com.integrityfamily.auth.service.AuditService;
import com.integrityfamily.biography.domain.BiographyAnswer;
import com.integrityfamily.biography.repository.BiographyAnswerRepository;
import com.integrityfamily.consent.domain.Consent;
import com.integrityfamily.consent.repository.ConsentRepository;
import com.integrityfamily.domain.AuditEvent;
import com.integrityfamily.domain.AuditEventType;
import com.integrityfamily.domain.ChatMessage;
import com.integrityfamily.domain.CriticalDay;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.JournalEntry;
import com.integrityfamily.domain.ReflectiveSession;
import com.integrityfamily.domain.User;
import com.integrityfamily.domain.UserJournal;
import com.integrityfamily.domain.repository.AuditEventRepository;
import com.integrityfamily.domain.repository.ChatMessageRepository;
import com.integrityfamily.domain.repository.CriticalDayRepository;
import com.integrityfamily.domain.repository.JournalEntryRepository;
import com.integrityfamily.domain.repository.ReflectiveSessionRepository;
import com.integrityfamily.domain.repository.UserJournalRepository;
import com.integrityfamily.myspace.domain.PrivateJournalEntry;
import com.integrityfamily.myspace.repository.PrivateJournalRepository;
import com.integrityfamily.vitality.domain.DailyVitalityLog;
import com.integrityfamily.vitality.repository.DailyVitalityLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Exportación de los registros personales de quien la pide (IF-P01, I01:
 * "Exportación de registros personales").
 *
 * <p>Solo incluye lo que la persona escribió o lo que el sistema guarda sobre ella:
 * cuenta, perfil de miembro, diario, diario biográfico, bitácoras privadas,
 * vitalidad, días críticos, reflexiones, mensajes de chat, consentimientos y su
 * propio rastro de auditoría. No incluye lo que escribieron otros integrantes ni los
 * datos compartidos de la familia (evaluaciones, planes, sprints). Se construye
 * campo por campo, sin serializar entidades JPA, para no arrastrar relaciones
 * perezosas ni datos de terceros. El hash de la contraseña nunca se exporta.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalDataExportService {

    private final ParticipantResolver participantResolver;
    private final JournalEntryRepository journalEntryRepository;
    private final BiographyAnswerRepository biographyAnswerRepository;
    private final DailyVitalityLogRepository vitalityLogRepository;
    private final ReflectiveSessionRepository reflectiveSessionRepository;
    private final CriticalDayRepository criticalDayRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final PrivateJournalRepository privateJournalRepository;
    private final UserJournalRepository userJournalRepository;
    private final ConsentRepository consentRepository;
    private final AuditEventRepository auditEventRepository;
    private final AuditService auditService;

    // No readOnly: registra el evento de auditoría PERSONAL_DATA_EXPORTED en la misma transacción.
    @Transactional
    public Map<String, Object> export(String email) {
        Participant p = participantResolver.resolve(email);
        User user = p.user();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", LocalDateTime.now());
        out.put("format", "integrity-family-personal-export/v1");
        out.put("scope", "Registros propios de la persona. No incluye lo escrito por otros integrantes ni los datos compartidos de la familia.");
        out.put("account", account(user));

        List<Map<String, Object>> members = new ArrayList<>();
        for (FamilyMember m : p.members()) {
            Map<String, Object> mm = member(m);
            mm.put("journalEntries", journalEntryRepository.findByMemberIdOrderByCreatedAtAsc(m.getId()).stream().map(this::journal).toList());
            mm.put("biographyAnswers", biographyAnswerRepository.findByMemberIdOrderByCreatedAtAsc(m.getId()).stream().map(this::biography).toList());
            mm.put("vitalityLogs", vitalityLogRepository.findByFamilyMemberIdOrderByLogDateAsc(m.getId()).stream().map(this::vitality).toList());
            mm.put("reflectiveSessions", reflectiveSessionRepository.findByMemberIdOrderByCreatedAtAsc(m.getId()).stream().map(this::reflective).toList());
            mm.put("criticalDays", criticalDayRepository.findByMemberIdOrderByCreatedAtAsc(m.getId()).stream().map(this::criticalDay).toList());
            mm.put("chatMessages", chatMessageRepository.findByMemberIdOrderByCreatedAtAsc(m.getId()).stream().map(this::chat).toList());
            members.add(mm);
        }
        out.put("memberships", members);

        out.put("privateJournal", privateJournalRepository.findByUserIdOrderByCreatedAtDesc(user.getId()).stream().map(this::privateJournal).toList());
        out.put("userJournal", userJournalRepository.findByUserIdOrderByCreatedAtDesc(user.getId()).stream().map(this::userJournal).toList());

        Set<Consent> consents = new LinkedHashSet<>(consentRepository.findByGrantedByEmailIgnoreCase(user.getEmail()));
        if (!p.memberIds().isEmpty()) consents.addAll(consentRepository.findByMemberIdIn(p.memberIds()));
        out.put("consents", consents.stream().map(this::consent).toList());

        out.put("auditTrail", auditEventRepository.findByActorEmailInOrderByOccurredAtDesc(List.of(user.getEmail()))
                .stream().map(this::audit).toList());

        auditService.registerSystemEvent(user.getEmail(), AuditEventType.PERSONAL_DATA_EXPORTED,
                "{\"userId\": " + user.getId() + ", \"memberships\": " + members.size() + "}");
        log.info("[PRIVACY] Exportación de datos personales para userId {}", user.getId());
        return out;
    }

    private Map<String, Object> account(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userId", u.getId());
        m.put("email", u.getEmail());
        m.put("fullName", u.getFullName());
        m.put("roles", u.getRoles() == null ? List.of() : u.getRoles().stream().map(r -> r.getName()).toList());
        m.put("familyId", u.getFamily() != null ? u.getFamily().getId() : null);
        m.put("createdAt", u.getCreatedAt());
        m.put("lastLoginAt", u.getLastLoginAt());
        return m;
    }

    private Map<String, Object> member(FamilyMember fm) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("memberId", fm.getId());
        m.put("familyId", fm.getFamily() != null ? fm.getFamily().getId() : null);
        m.put("fullName", fm.getFullName());
        m.put("firstName", fm.getFirstName());
        m.put("email", fm.getEmail());
        m.put("phone", fm.getPhone());
        m.put("role", fm.getRole());
        m.put("age", fm.getAge());
        m.put("birthDate", fm.getBirthDate());
        m.put("documentType", fm.getDocumentType());
        m.put("documentNumber", fm.getDocumentNumber());
        m.put("active", fm.isActive());
        m.put("joinedAt", fm.getJoinedAt());
        return m;
    }

    private Map<String, Object> journal(JournalEntry j) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", j.getId());
        m.put("createdAt", j.getCreatedAt());
        m.put("visibility", j.getVisibility());
        m.put("origin", j.getOrigin());
        m.put("status", j.getStatus());
        m.put("title", j.getTitle());
        m.put("emotion", j.getEmotion());
        m.put("observations", j.getObservations());
        m.put("interpretation", j.getInterpretation());
        m.put("alternativeExplanation", j.getAlternativeExplanation());
        m.put("bodySignal", j.getBodySignal());
        m.put("reflection", j.getReflection());
        m.put("learning", j.getLearning());
        m.put("moodAfter", j.getMoodAfter());
        m.put("explicitResponses", j.getExplicitResponses());
        m.put("perceivedEventKey", j.getPerceivedEventKey());
        return m;
    }

    private Map<String, Object> biography(BiographyAnswer a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("questionKey", a.getQuestion() != null ? a.getQuestion().getQuestionKey() : null);
        m.put("question", a.getQuestion() != null ? a.getQuestion().getPromptText() : null);
        m.put("answerText", a.getAnswerText());
        m.put("epistemicSource", a.getEpistemicSource());
        m.put("occurredPeriod", a.getOccurredPeriod());
        m.put("meaningThen", a.getMeaningThen());
        m.put("currentMeaning", a.getCurrentMeaning());
        m.put("relatedSourceNote", a.getRelatedSourceNote());
        m.put("confidenceLevel", a.getConfidenceLevel());
        m.put("visibility", a.getVisibility());
        m.put("correctionNote", a.getCorrectionNote());
        m.put("createdAt", a.getCreatedAt());
        m.put("updatedAt", a.getUpdatedAt());
        return m;
    }

    private Map<String, Object> vitality(DailyVitalityLog v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("logDate", v.getLogDate());
        m.put("sleepHours", v.getSleepHours());
        m.put("sleepQuality", v.getSleepQuality());
        m.put("exerciseMinutes", v.getExerciseMinutes());
        m.put("nutritionQuality", v.getNutritionQuality());
        m.put("screenTimeBeforeBedMinutes", v.getScreenTimeBeforeBedMinutes());
        m.put("fatigueLevel", v.getFatigueLevel());
        m.put("source", v.getSource());
        return m;
    }

    private Map<String, Object> reflective(ReflectiveSession r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("createdAt", r.getCreatedAt());
        m.put("reflection", r.getReflection());
        m.put("emotionalScore", r.getEmotionalScore());
        m.put("inferenceResult", r.getInferenceResult());
        return m;
    }

    private Map<String, Object> criticalDay(CriticalDay c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("dayDate", c.getDayDate());
        m.put("category", c.getCategory());
        m.put("description", c.getDescription());
        m.put("emotion", c.getEmotion());
        m.put("visibility", c.getVisibility());
        m.put("createdAt", c.getCreatedAt());
        return m;
    }

    private Map<String, Object> chat(ChatMessage c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("createdAt", c.getCreatedAt());
        m.put("fromAi", c.isAi());
        m.put("content", c.getContent());
        return m;
    }

    private Map<String, Object> privateJournal(PrivateJournalEntry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("title", e.getTitle());
        m.put("content", e.getContent());
        m.put("emotionalState", e.getEmotionalState());
        m.put("category", e.getCategory());
        m.put("createdAt", e.getCreatedAt());
        m.put("updatedAt", e.getUpdatedAt());
        return m;
    }

    private Map<String, Object> userJournal(UserJournal e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("title", e.getTitle());
        m.put("content", e.getContent());
        m.put("emotionalState", e.getEmotionalState());
        m.put("category", e.getCategory());
        m.put("createdAt", e.getCreatedAt());
        m.put("updatedAt", e.getUpdatedAt());
        return m;
    }

    private Map<String, Object> consent(Consent c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("familyId", c.getFamilyId());
        m.put("purpose", c.getPurpose());
        m.put("scope", c.getScope());
        m.put("granteeReference", c.getGranteeReference());
        m.put("status", c.getStatus());
        m.put("grantedAt", c.getGrantedAt());
        m.put("expiresAt", c.getExpiresAt());
        m.put("revokedAt", c.getRevokedAt());
        return m;
    }

    private Map<String, Object> audit(AuditEvent a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("eventType", a.getEventType());
        m.put("occurredAt", a.getOccurredAt());
        m.put("ipAddress", a.getIpAddress());
        m.put("userAgent", a.getUserAgent());
        return m;
    }
}
