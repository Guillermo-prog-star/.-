package com.integrityfamily.privacy.service;

import com.integrityfamily.auth.service.AuditService;
import com.integrityfamily.common.exception.BusinessException;
import com.integrityfamily.consent.domain.Consent;
import com.integrityfamily.consent.domain.ConsentPurpose;
import com.integrityfamily.consent.domain.ConsentStatus;
import com.integrityfamily.consent.repository.ConsentRepository;
import com.integrityfamily.domain.AuditEventType;
import com.integrityfamily.domain.Family;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.privacy.dto.PrivacyDtos.AiConsentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AiConsentService — Unit Tests")
class AiConsentServiceTest {

    @Mock ConsentRepository consentRepository;
    @Mock MemberRepository memberRepository;
    @Mock AuditService auditService;
    @InjectMocks AiConsentService service;

    private static final Long FAMILY_ID = 7L;
    private static final String EMAIL = "ana@test.com";
    private final Principal principal = () -> EMAIL;

    private Consent consent(ConsentStatus status) {
        return Consent.builder().id(1L).familyId(FAMILY_ID).purpose(ConsentPurpose.AI_PROCESSING)
                .status(status).grantedByEmail(EMAIL).grantedAt(LocalDateTime.now().minusDays(1)).build();
    }

    private void stubConsents(Consent... consents) {
        when(consentRepository.findByFamilyIdAndPurposeAndGrantedByEmailIgnoreCase(FAMILY_ID, ConsentPurpose.AI_PROCESSING, EMAIL))
                .thenReturn(List.of(consents));
    }

    @Nested @DisplayName("requireAiConsent()")
    class RequireAiConsent {

        @Test @DisplayName("sin consentimiento → 403 AI_CONSENT_REQUIRED")
        void noConsent_throws() {
            stubConsents();
            assertThatThrownBy(() -> service.requireAiConsent(FAMILY_ID, principal))
                    .isInstanceOf(BusinessException.class)
                    .hasFieldOrPropertyWithValue("code", "AI_CONSENT_REQUIRED");
        }

        @Test @DisplayName("consentimiento revocado no cuenta")
        void revokedConsent_throws() {
            stubConsents(consent(ConsentStatus.REVOKED));
            assertThatThrownBy(() -> service.requireAiConsent(FAMILY_ID, principal))
                    .isInstanceOf(BusinessException.class);
        }

        @Test @DisplayName("consentimiento activo → permitido")
        void activeConsent_passes() {
            stubConsents(consent(ConsentStatus.GRANTED));
            service.requireAiConsent(FAMILY_ID, principal);
            assertThat(service.isAiAllowed(FAMILY_ID, principal)).isTrue();
        }

        @Test @DisplayName("ROLE_ADMIN queda exento sin consultar consentimientos")
        void admin_bypass() {
            Principal admin = new UsernamePasswordAuthenticationToken("admin@test.com", null,
                    List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
            service.requireAiConsent(FAMILY_ID, admin);
            verifyNoInteractions(consentRepository);
        }

        @Test @DisplayName("sin principal → no permitido")
        void nullPrincipal_notAllowed() {
            assertThat(service.isAiAllowed(FAMILY_ID, null)).isFalse();
        }
    }

    @Nested @DisplayName("grant() / revoke()")
    class GrantRevoke {

        @Test @DisplayName("grant crea consentimiento AI_PROCESSING propio, con miembro de la familia, y audita")
        void grant_createsConsent() {
            stubConsents();
            FamilyMember member = FamilyMember.builder().id(30L)
                    .family(Family.builder().id(FAMILY_ID).build()).build();
            when(memberRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(member));
            when(consentRepository.save(any())).thenAnswer(inv -> {
                Consent c = inv.getArgument(0);
                c.setId(99L);
                return c;
            });

            AiConsentStatus status = service.grant(FAMILY_ID, EMAIL);

            ArgumentCaptor<Consent> captor = ArgumentCaptor.forClass(Consent.class);
            verify(consentRepository).save(captor.capture());
            Consent saved = captor.getValue();
            assertThat(saved.getPurpose()).isEqualTo(ConsentPurpose.AI_PROCESSING);
            assertThat(saved.getGrantedByEmail()).isEqualTo(EMAIL);
            assertThat(saved.getMemberId()).isEqualTo(30L);
            assertThat(saved.getStatus()).isEqualTo(ConsentStatus.GRANTED);
            assertThat(status.granted()).isTrue();
            assertThat(status.consentId()).isEqualTo(99L);
            verify(auditService).registerSystemEvent(eq(EMAIL), eq(AuditEventType.CONSENT_GRANTED), anyString());
        }

        @Test @DisplayName("grant es idempotente si ya hay uno activo")
        void grant_idempotent() {
            stubConsents(consent(ConsentStatus.GRANTED));
            AiConsentStatus status = service.grant(FAMILY_ID, EMAIL);
            assertThat(status.granted()).isTrue();
            verify(consentRepository, never()).save(any());
        }

        @Test @DisplayName("revoke marca REVOKED y audita")
        void revoke_marksRevoked() {
            Consent active = consent(ConsentStatus.GRANTED);
            stubConsents(active);

            AiConsentStatus status = service.revoke(FAMILY_ID, EMAIL);

            assertThat(active.getStatus()).isEqualTo(ConsentStatus.REVOKED);
            assertThat(active.getRevokedByEmail()).isEqualTo(EMAIL);
            assertThat(status.granted()).isFalse();
            verify(auditService).registerSystemEvent(eq(EMAIL), eq(AuditEventType.CONSENT_REVOKED), anyString());
        }
    }
}
