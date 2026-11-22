package com.integrityfamily.bitacora.service;

import com.integrityfamily.common.exception.BusinessException;
import com.integrityfamily.common.security.SecurityValidator;
import com.integrityfamily.domain.*;
import com.integrityfamily.domain.repository.FamilySprintRepository;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.domain.repository.SprintMissionParticipantRepository;
import com.integrityfamily.domain.repository.SprintMissionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("MissionParticipationService — Unit Tests (ADR-019)")
class MissionParticipationServiceTest {

    @Mock FamilySprintRepository sprintRepository;
    @Mock SprintMissionRepository missionRepository;
    @Mock SprintMissionParticipantRepository participantRepository;
    @Mock MemberRepository memberRepository;
    @Mock SecurityValidator securityValidator;
    @InjectMocks MissionParticipationService service;

    private final Principal anaPrincipal = () -> "ana@familia.com";

    private Family family;
    private FamilySprint sprint;
    private SprintMission mission;
    private FamilyMember ana;     // tiene cuenta
    private FamilyMember luis;    // tiene cuenta
    private FamilyMember sofia;   // niña sin email: no puede iniciar sesión

    @BeforeEach
    void setUp() {
        family = new Family();
        family.setId(1L);
        sprint = FamilySprint.builder().id(10L).family(family).status("ACTIVE").build();
        mission = SprintMission.builder().id(5L).sprint(sprint).description("Cena sin pantallas").status("PENDING").build();
        ana = member(7L, "ana@familia.com");
        luis = member(8L, "luis@familia.com");
        sofia = member(9L, null);
    }

    private FamilyMember member(long id, String email) {
        FamilyMember m = FamilyMember.builder().id(id).fullName("M" + id).email(email).family(family).build();
        m.setActive(true);
        return m;
    }

    private void mockMission() {
        when(sprintRepository.findById(10L)).thenReturn(Optional.of(sprint));
        when(missionRepository.findById(5L)).thenReturn(Optional.of(mission));
    }

    private SprintMissionParticipant participant(FamilyMember member, MissionAcceptance acceptance) {
        return SprintMissionParticipant.builder().id(100L + member.getId())
                .mission(mission).member(member).acceptance(acceptance).build();
    }

    @Nested
    @DisplayName("setParticipants()")
    class SetParticipants {

        @Test
        @DisplayName("los nuevos entran PROPOSED, los que siguen conservan su respuesta y los retirados se borran")
        void replacesSet_keepingExistingResponses() {
            mockMission();
            SprintMissionParticipant anaAccepted = participant(ana, MissionAcceptance.ACCEPTED);
            SprintMissionParticipant luisDeclined = participant(luis, MissionAcceptance.DECLINED);
            when(participantRepository.findByMissionId(5L)).thenReturn(List.of(anaAccepted, luisDeclined));
            when(memberRepository.findById(9L)).thenReturn(Optional.of(sofia));

            service.setParticipants(10L, 5L, List.of(7L, 9L), anaPrincipal);

            verify(securityValidator).validateFamilyOwnership(1L, anaPrincipal);
            verify(participantRepository).delete(luisDeclined);           // retirar a quien no aceptó
            verify(participantRepository, never()).delete(anaAccepted);
            assertThat(anaAccepted.getAcceptance()).isEqualTo(MissionAcceptance.ACCEPTED);
            ArgumentCaptor<SprintMissionParticipant> saved = ArgumentCaptor.forClass(SprintMissionParticipant.class);
            verify(participantRepository).save(saved.capture());
            assertThat(saved.getValue().getMember()).isSameAs(sofia);
            assertThat(saved.getValue().getAcceptance()).isEqualTo(MissionAcceptance.PROPOSED);
            assertThat(saved.getValue().getRecordedSource()).isNull();
        }

        @Test
        @DisplayName("un miembro de otra familia → 400 MEMBER_NOT_IN_FAMILY")
        void rejectsMemberOfAnotherFamily() {
            mockMission();
            when(participantRepository.findByMissionId(5L)).thenReturn(List.of());
            Family other = new Family();
            other.setId(2L);
            FamilyMember outsider = member(20L, "x@otra.com");
            outsider.setFamily(other);
            when(memberRepository.findById(20L)).thenReturn(Optional.of(outsider));

            assertThatThrownBy(() -> service.setParticipants(10L, 5L, List.of(20L), anaPrincipal))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo("MEMBER_NOT_IN_FAMILY");
            verify(participantRepository, never()).save(any());
        }

        @Test
        @DisplayName("sin acceso a la familia → la excepción de seguridad se propaga y no se escribe nada")
        void securityFailurePropagates() {
            when(sprintRepository.findById(10L)).thenReturn(Optional.of(sprint));
            doThrow(new AccessDeniedException("Acceso denegado"))
                    .when(securityValidator).validateFamilyOwnership(1L, anaPrincipal);

            assertThatThrownBy(() -> service.setParticipants(10L, 5L, List.of(7L), anaPrincipal))
                    .isInstanceOf(AccessDeniedException.class);
            verifyNoInteractions(participantRepository);
        }

        @Test
        @DisplayName("sprint no activo → 409 SPRINT_NOT_ACTIVE")
        void rejectsInactiveSprint() {
            sprint.setStatus("COMPLETED");
            when(sprintRepository.findById(10L)).thenReturn(Optional.of(sprint));

            assertThatThrownBy(() -> service.setParticipants(10L, 5L, List.of(7L), anaPrincipal))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo("SPRINT_NOT_ACTIVE");
        }

        @Test
        @DisplayName("misión ya completada → 409 MISSION_ALREADY_COMPLETED")
        void rejectsCompletedMission() {
            mission.setStatus("COMPLETED");
            mockMission();

            assertThatThrownBy(() -> service.setParticipants(10L, 5L, List.of(7L), anaPrincipal))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo("MISSION_ALREADY_COMPLETED");
        }
    }

    @Nested
    @DisplayName("respond()")
    class Respond {

        @Test
        @DisplayName("la propia persona acepta → OBSERVED, registrada por ella misma")
        void ownResponse_isObserved() {
            mockMission();
            SprintMissionParticipant p = participant(ana, MissionAcceptance.PROPOSED);
            when(participantRepository.findByMissionIdAndMemberId(5L, 7L)).thenReturn(Optional.of(p));
            when(memberRepository.findByEmailIgnoreCase("ana@familia.com")).thenReturn(Optional.of(ana));

            service.respond(10L, 5L, 7L, MissionAcceptance.ACCEPTED, anaPrincipal);

            assertThat(p.getAcceptance()).isEqualTo(MissionAcceptance.ACCEPTED);
            assertThat(p.getRecordedSource()).isEqualTo(EpistemicSource.OBSERVED);
            assertThat(p.getRecordedBy()).isSameAs(ana);
            assertThat(p.getRespondedAt()).isNotNull();
            verify(participantRepository).save(p);
        }

        @Test
        @DisplayName("responder por otra persona que tiene cuenta → AccessDenied, sin cambios")
        void cannotRespondForSomeoneWithAccount() {
            mockMission();
            SprintMissionParticipant p = participant(luis, MissionAcceptance.PROPOSED);
            when(participantRepository.findByMissionIdAndMemberId(5L, 8L)).thenReturn(Optional.of(p));
            when(memberRepository.findByEmailIgnoreCase("ana@familia.com")).thenReturn(Optional.of(ana));

            assertThatThrownBy(() -> service.respond(10L, 5L, 8L, MissionAcceptance.ACCEPTED, anaPrincipal))
                    .isInstanceOf(AccessDeniedException.class);
            assertThat(p.getAcceptance()).isEqualTo(MissionAcceptance.PROPOSED);
            verify(participantRepository, never()).save(any());
        }

        @Test
        @DisplayName("registrar lo que dijo una niña sin cuenta → TOLD_BY_OTHER con el autor real")
        void responseForMemberWithoutAccount_isToldByOther() {
            mockMission();
            SprintMissionParticipant p = participant(sofia, MissionAcceptance.PROPOSED);
            when(participantRepository.findByMissionIdAndMemberId(5L, 9L)).thenReturn(Optional.of(p));
            when(memberRepository.findByEmailIgnoreCase("ana@familia.com")).thenReturn(Optional.of(ana));

            service.respond(10L, 5L, 9L, MissionAcceptance.DECLINED, anaPrincipal);

            assertThat(p.getAcceptance()).isEqualTo(MissionAcceptance.DECLINED);
            assertThat(p.getRecordedSource()).isEqualTo(EpistemicSource.TOLD_BY_OTHER);
            assertThat(p.getRecordedBy()).isSameAs(ana);
        }

        @Test
        @DisplayName("PROPOSED no es una respuesta válida → 400, sin tocar nada")
        void proposedIsNotAResponse() {
            assertThatThrownBy(() -> service.respond(10L, 5L, 7L, MissionAcceptance.PROPOSED, anaPrincipal))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo("INVALID_PARTICIPATION_RESPONSE");
            verifyNoInteractions(sprintRepository, participantRepository);
        }

        @Test
        @DisplayName("persona no propuesta en la misión → 404 PARTICIPANT_NOT_FOUND")
        void participantNotFound() {
            mockMission();
            when(participantRepository.findByMissionIdAndMemberId(5L, 7L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.respond(10L, 5L, 7L, MissionAcceptance.ACCEPTED, anaPrincipal))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo("PARTICIPANT_NOT_FOUND");
        }

        @Test
        @DisplayName("quien llama sin perfil de miembro (p. ej. admin) no puede responder")
        void actorWithoutMemberProfile_isDenied() {
            mockMission();
            when(participantRepository.findByMissionIdAndMemberId(5L, 9L))
                    .thenReturn(Optional.of(participant(sofia, MissionAcceptance.PROPOSED)));
            when(memberRepository.findByEmailIgnoreCase("ana@familia.com")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.respond(10L, 5L, 9L, MissionAcceptance.ACCEPTED, anaPrincipal))
                    .isInstanceOf(AccessDeniedException.class);
            verify(participantRepository, never()).save(any());
        }
    }

    @Test
    @DisplayName("MissionAcceptance.overall: sin respuestas NONE; un rechazo pesa más que una propuesta")
    void overallRules() {
        assertThat(MissionAcceptance.overall(List.of())).isEqualTo(MissionAcceptance.Overall.NONE);
        assertThat(MissionAcceptance.overall(List.of(MissionAcceptance.ACCEPTED, MissionAcceptance.PROPOSED)))
                .isEqualTo(MissionAcceptance.Overall.PROPOSED);
        assertThat(MissionAcceptance.overall(new ArrayList<>(List.of(MissionAcceptance.PROPOSED, MissionAcceptance.DECLINED))))
                .isEqualTo(MissionAcceptance.Overall.DECLINED);
        assertThat(MissionAcceptance.overall(List.of(MissionAcceptance.ACCEPTED, MissionAcceptance.ACCEPTED)))
                .isEqualTo(MissionAcceptance.Overall.ACCEPTED);
        assertThat(MissionAcceptance.isActive(MissionAcceptance.Overall.NONE)).isTrue();
        assertThat(MissionAcceptance.isActive(MissionAcceptance.Overall.PROPOSED)).isFalse();
    }
}
