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
import com.integrityfamily.domain.Role;
import com.integrityfamily.domain.User;
import com.integrityfamily.domain.repository.*;
import com.integrityfamily.myspace.repository.PrivateJournalRepository;
import com.integrityfamily.privacy.dto.PrivacyDtos.WithdrawalResult;
import com.integrityfamily.vitality.repository.DailyVitalityLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("WithdrawalService — Unit Tests")
class WithdrawalServiceTest {

    @Mock ParticipantResolver participantResolver;
    @Mock UserRepository userRepository;
    @Mock MemberRepository memberRepository;
    @Mock JournalEntryRepository journalEntryRepository;
    @Mock BiographyAnswerRepository biographyAnswerRepository;
    @Mock DailyVitalityLogRepository vitalityLogRepository;
    @Mock ReflectiveSessionRepository reflectiveSessionRepository;
    @Mock CriticalDayRepository criticalDayRepository;
    @Mock ChatMessageRepository chatMessageRepository;
    @Mock MemberIdentityProfileRepository memberIdentityProfileRepository;
    @Mock PrivateJournalRepository privateJournalRepository;
    @Mock UserJournalRepository userJournalRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock PasswordResetTokenRepository passwordResetTokenRepository;
    @Mock AlexaOAuthTokenRepository alexaOAuthTokenRepository;
    @Mock AlexaOAuthCodeRepository alexaOAuthCodeRepository;
    @Mock ConsentRepository consentRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AuditService auditService;
    @InjectMocks WithdrawalService service;

    private static final String EMAIL = "ana@test.com";

    private User user(String roleName) {
        Role role = new Role();
        role.setName(roleName);
        User u = User.builder().id(5L).email(EMAIL).fullName("Ana Pérez").passwordHash("old")
                .enabled(true).roles(new ArrayList<>(List.of(role))).build();
        return u;
    }

    @Test
    @DisplayName("sin la palabra de confirmación → 400 y no toca nada")
    void missingConfirmation_rejected() {
        assertThatThrownBy(() -> service.withdraw(EMAIL, "si"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "WITHDRAWAL_CONFIRMATION_REQUIRED");
        verifyNoInteractions(participantResolver, journalEntryRepository, userRepository);
    }

    @Test
    @DisplayName("cuenta administradora → 403, no se retira")
    void admin_forbidden() {
        when(participantResolver.resolve(EMAIL)).thenReturn(new Participant(user("ROLE_ADMIN"), List.of()));
        assertThatThrownBy(() -> service.withdraw(EMAIL, WithdrawalService.CONFIRMATION_TEXT))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "WITHDRAWAL_ADMIN_FORBIDDEN");
        verifyNoInteractions(journalEntryRepository, userRepository);
    }

    @Test
    @DisplayName("retiro: borra registros propios, revoca consentimientos, anonimiza miembro y cuenta, audita")
    void withdraw_deletesRevokesAndAnonymizes() {
        User user = user("ROLE_USER");
        FamilyMember member = FamilyMember.builder().id(30L).fullName("Ana Pérez").firstName("Ana")
                .email(EMAIL).phone("300").age(40).birthDate(LocalDate.of(1986, 1, 1))
                .documentType("CC").documentNumber("123").active(true).user(user).build();
        when(participantResolver.resolve(EMAIL)).thenReturn(new Participant(user, List.of(member)));
        when(journalEntryRepository.deleteByMemberId(30L)).thenReturn(4L);
        when(biographyAnswerRepository.deleteByMemberId(30L)).thenReturn(2L);
        when(privateJournalRepository.deleteByUserId(5L)).thenReturn(1L);
        Consent granted = Consent.builder().id(1L).familyId(7L).status(ConsentStatus.GRANTED).build();
        Consent alreadyRevoked = Consent.builder().id(2L).familyId(7L).status(ConsentStatus.REVOKED).build();
        when(consentRepository.findByGrantedByEmailIgnoreCase(EMAIL)).thenReturn(List.of(granted, alreadyRevoked));
        when(consentRepository.findByMemberIdIn(List.of(30L))).thenReturn(List.of(granted));
        when(passwordEncoder.encode(anyString())).thenReturn("random-hash");

        WithdrawalResult result = service.withdraw(EMAIL, WithdrawalService.CONFIRMATION_TEXT);

        // borrado
        verify(vitalityLogRepository).deleteByFamilyMemberId(30L);
        verify(reflectiveSessionRepository).deleteByMemberId(30L);
        verify(criticalDayRepository).deleteByMemberId(30L);
        verify(chatMessageRepository).deleteByMemberId(30L);
        verify(memberIdentityProfileRepository).deleteByMemberId(30L);
        verify(userJournalRepository).deleteByUserId(5L);
        verify(refreshTokenRepository).deleteByUser(user);
        verify(passwordResetTokenRepository).deleteByUser(user);
        verify(alexaOAuthTokenRepository).deleteByUserId(5L);
        assertThat(result.recordsDeleted()).containsEntry("journalEntries", 4L)
                .containsEntry("biographyAnswers", 2L).containsEntry("privateJournal", 1L);

        // consentimientos: el activo se revoca una sola vez, el ya revocado no se toca
        assertThat(granted.getStatus()).isEqualTo(ConsentStatus.REVOKED);
        assertThat(result.consentsRevoked()).isEqualTo(1);
        verify(consentRepository, times(1)).save(any());

        // miembro anonimizado
        assertThat(member.getFullName()).isEqualTo(WithdrawalService.WITHDRAWN_NAME);
        assertThat(member.getEmail()).isNull();
        assertThat(member.getPhone()).isNull();
        assertThat(member.getDocumentNumber()).isNull();
        assertThat(member.getBirthDate()).isNull();
        assertThat(member.isActive()).isFalse();
        assertThat(member.getUser()).isNull();
        verify(memberRepository).save(member);

        // cuenta anonimizada y sin acceso
        assertThat(user.getEmail()).isEqualTo("retirado-5@retirado.invalid");
        assertThat(user.getFullName()).isEqualTo(WithdrawalService.WITHDRAWN_NAME);
        assertThat(user.getPasswordHash()).isEqualTo("random-hash");
        assertThat(user.isEnabled()).isFalse();
        assertThat(user.getRoles()).isEmpty();
        verify(userRepository).save(user);

        // auditoría con el email original
        verify(auditService).registerSystemEvent(eq(EMAIL), eq(AuditEventType.PARTICIPANT_WITHDRAWN), anyString());
        assertThat(result.membersAnonymized()).isEqualTo(1);
    }
}
