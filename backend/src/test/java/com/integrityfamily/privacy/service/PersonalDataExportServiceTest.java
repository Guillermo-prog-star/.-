package com.integrityfamily.privacy.service;

import com.integrityfamily.auth.service.AuditService;
import com.integrityfamily.biography.repository.BiographyAnswerRepository;
import com.integrityfamily.consent.domain.Consent;
import com.integrityfamily.consent.domain.ConsentPurpose;
import com.integrityfamily.consent.domain.ConsentStatus;
import com.integrityfamily.consent.repository.ConsentRepository;
import com.integrityfamily.domain.AuditEventType;
import com.integrityfamily.domain.Family;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.JournalEntry;
import com.integrityfamily.domain.User;
import com.integrityfamily.domain.repository.*;
import com.integrityfamily.myspace.domain.PrivateJournalEntry;
import com.integrityfamily.myspace.repository.PrivateJournalRepository;
import com.integrityfamily.vitality.repository.DailyVitalityLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PersonalDataExportService — Unit Tests")
class PersonalDataExportServiceTest {

    @Mock ParticipantResolver participantResolver;
    @Mock JournalEntryRepository journalEntryRepository;
    @Mock BiographyAnswerRepository biographyAnswerRepository;
    @Mock DailyVitalityLogRepository vitalityLogRepository;
    @Mock ReflectiveSessionRepository reflectiveSessionRepository;
    @Mock CriticalDayRepository criticalDayRepository;
    @Mock ChatMessageRepository chatMessageRepository;
    @Mock PrivateJournalRepository privateJournalRepository;
    @Mock UserJournalRepository userJournalRepository;
    @Mock ConsentRepository consentRepository;
    @Mock AuditEventRepository auditEventRepository;
    @Mock AuditService auditService;
    @InjectMocks PersonalDataExportService service;

    private static final String EMAIL = "ana@test.com";

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("incluye cuenta, membresía con su diario, bitácora privada y consentimientos; nunca el hash")
    void export_includesOwnRecordsWithoutPasswordHash() {
        User user = User.builder().id(5L).email(EMAIL).fullName("Ana Pérez").passwordHash("SECRET-HASH")
                .roles(new ArrayList<>()).build();
        FamilyMember member = FamilyMember.builder().id(30L).fullName("Ana Pérez").email(EMAIL)
                .family(Family.builder().id(7L).build()).active(true).build();
        when(participantResolver.resolve(EMAIL)).thenReturn(new Participant(user, List.of(member)));

        JournalEntry entry = new JournalEntry();
        entry.setId(100L);
        entry.setObservations("Salimos tarde");
        entry.setInterpretation("Siento que debo organizarlo todo");
        when(journalEntryRepository.findByMemberIdOrderByCreatedAtAsc(30L)).thenReturn(List.of(entry));

        PrivateJournalEntry priv = new PrivateJournalEntry();
        priv.setId(200L);
        priv.setContent("Nota privada");
        when(privateJournalRepository.findByUserIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(priv));

        Consent consent = Consent.builder().id(1L).familyId(7L).purpose(ConsentPurpose.AI_PROCESSING)
                .status(ConsentStatus.GRANTED).build();
        when(consentRepository.findByGrantedByEmailIgnoreCase(EMAIL)).thenReturn(List.of(consent));
        when(consentRepository.findByMemberIdIn(List.of(30L))).thenReturn(List.of(consent));

        Map<String, Object> out = service.export(EMAIL);

        Map<String, Object> account = (Map<String, Object>) out.get("account");
        assertThat(account).containsEntry("email", EMAIL).doesNotContainKey("passwordHash");
        assertThat(out.toString()).doesNotContain("SECRET-HASH");

        List<Map<String, Object>> memberships = (List<Map<String, Object>>) out.get("memberships");
        assertThat(memberships).hasSize(1);
        List<Map<String, Object>> journal = (List<Map<String, Object>>) memberships.get(0).get("journalEntries");
        assertThat(journal).singleElement().satisfies(j -> {
            assertThat(j).containsEntry("observations", "Salimos tarde");
            assertThat(j).containsEntry("interpretation", "Siento que debo organizarlo todo");
        });

        assertThat((List<?>) out.get("privateJournal")).hasSize(1);
        assertThat((List<?>) out.get("consents")).as("sin duplicar el mismo consentimiento").hasSize(1);
        verify(auditService).registerSystemEvent(eq(EMAIL), eq(AuditEventType.PERSONAL_DATA_EXPORTED), anyString());
    }
}
