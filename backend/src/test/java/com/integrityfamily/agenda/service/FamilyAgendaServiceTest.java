package com.integrityfamily.agenda.service;

import com.integrityfamily.agenda.dto.AgendaDtos.AgendaItem;
import com.integrityfamily.agenda.dto.AgendaDtos.FamilyAgendaResponse;
import com.integrityfamily.common.security.SecurityValidator;
import com.integrityfamily.domain.Family;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.ImprovementPlan;
import com.integrityfamily.domain.PlanAcceptanceStatus;
import com.integrityfamily.domain.PlanTask;
import com.integrityfamily.domain.repository.FamilySprintRepository;
import com.integrityfamily.domain.repository.ImprovementPlanRepository;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.domain.repository.SprintMissionParticipantRepository;
import com.integrityfamily.domain.repository.SprintMissionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.security.Principal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("FamilyAgendaService — Unit Tests")
class FamilyAgendaServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);
    private static final Long FAMILY_ID = 5L;

    @Mock SecurityValidator securityValidator;
    @Mock MemberRepository memberRepository;
    @Mock FamilySprintRepository sprintRepository;
    @Mock SprintMissionRepository missionRepository;
    @Mock SprintMissionParticipantRepository participantRepository;
    @Mock ImprovementPlanRepository planRepository;

    private FamilyAgendaService service;
    private final Principal anaPrincipal = () -> "ana@familia.com";
    private FamilyMember ana;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.of("America/Bogota")).toInstant(), ZoneId.of("America/Bogota"));
        service = new FamilyAgendaService(securityValidator, memberRepository, sprintRepository,
                missionRepository, participantRepository, planRepository, clock);
        Family family = Family.builder().id(FAMILY_ID).build();
        ana = FamilyMember.builder().id(1L).firstName("Ana").email("ana@familia.com").family(family).build();
    }

    private ImprovementPlan plan(PlanAcceptanceStatus status, PlanTask... tasks) {
        return ImprovementPlan.builder().acceptanceStatus(status).tasks(List.of(tasks)).build();
    }

    private PlanTask task(Long id, LocalDate due) {
        return PlanTask.builder().id(id).title("Tarea " + id).responsible(ana).dueDate(due.atTime(9, 0)).build();
    }

    @Test
    @DisplayName("valida el acceso a la familia antes de leer nada")
    void validatesOwnershipFirst() {
        doThrow(new AccessDeniedException("No")).when(securityValidator).validateFamilyOwnership(FAMILY_ID, anaPrincipal);

        assertThatThrownBy(() -> service.getAgenda(FAMILY_ID, anaPrincipal)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(memberRepository, sprintRepository, planRepository);
    }

    @Test
    @DisplayName("'me toca' se resuelve del principal; solo cuentan planes aceptados")
    void viewerFromPrincipal_onlyAcceptedPlans() {
        when(memberRepository.findByEmailIgnoreCase("ana@familia.com")).thenReturn(Optional.of(ana));
        when(sprintRepository.findActiveSprintForFamily(FAMILY_ID)).thenReturn(Optional.empty());
        when(planRepository.findByFamilyId(FAMILY_ID)).thenReturn(List.of(
                plan(PlanAcceptanceStatus.ACCEPTED, task(1L, TODAY)),
                plan(PlanAcceptanceStatus.PROPOSED, task(2L, TODAY))));

        FamilyAgendaResponse r = service.getAgenda(FAMILY_ID, anaPrincipal);

        assertThat(r.viewerMemberId()).isEqualTo(1L);
        assertThat(r.now()).extracting(AgendaItem::id).containsExactly(1L);
        assertThat(r.generatedAt().toLocalDate()).isEqualTo(TODAY);
    }

    @Test
    @DisplayName("un miembro de otra familia con el mismo email no cuenta como quien mira")
    void viewerOfAnotherFamily_isNull() {
        FamilyMember other = FamilyMember.builder().id(99L).email("ana@familia.com")
                .family(Family.builder().id(77L).build()).build();
        when(memberRepository.findByEmailIgnoreCase("ana@familia.com")).thenReturn(Optional.of(other));
        when(sprintRepository.findActiveSprintForFamily(FAMILY_ID)).thenReturn(Optional.empty());
        when(planRepository.findByFamilyId(FAMILY_ID)).thenReturn(List.of());

        FamilyAgendaResponse r = service.getAgenda(FAMILY_ID, anaPrincipal);

        assertThat(r.viewerMemberId()).isNull();
        assertThat(r.now()).isEmpty();
    }
}
