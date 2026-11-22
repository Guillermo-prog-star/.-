package com.integrityfamily.agenda.service;

import com.integrityfamily.agenda.dto.AgendaDtos.AgendaItem;
import com.integrityfamily.agenda.dto.AgendaDtos.AgendaReason;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.MissionAcceptance;
import com.integrityfamily.domain.PlanTask;
import com.integrityfamily.domain.SprintMission;
import com.integrityfamily.domain.SprintMissionParticipant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("AgendaClassifier — Ahora / Esta semana / En espera")
class AgendaClassifierTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);
    private static final Long SPRINT_ID = 9L;

    private final FamilyMember ana = member(1L, "Ana", "ana@familia.com");
    private final FamilyMember luis = member(2L, "Luis", "luis@familia.com");
    private final FamilyMember sofia = member(3L, "Sofía", null);   // sin cuenta

    private static FamilyMember member(Long id, String name, String email) {
        return FamilyMember.builder().id(id).firstName(name).fullName(name + " Pérez").email(email).build();
    }

    private static SprintMission mission(Long id, String status) {
        return SprintMission.builder().id(id).description("Misión " + id).status(status).build();
    }

    private static SprintMissionParticipant p(SprintMission m, FamilyMember who, MissionAcceptance a) {
        return SprintMissionParticipant.builder().mission(m).member(who).acceptance(a).build();
    }

    private AgendaClassifier.Buckets missions(Long viewer, LocalDate end, List<SprintMission> ms,
                                              List<SprintMissionParticipant> ps) {
        AgendaClassifier.Buckets b = new AgendaClassifier.Buckets();
        AgendaClassifier.classifyMissions(b, viewer, TODAY, SPRINT_ID, end, ms, ps);
        AgendaClassifier.finish(b);
        return b;
    }

    private static List<AgendaReason> reasons(List<AgendaItem> items) {
        return items.stream().map(AgendaItem::reason).toList();
    }

    @Nested
    @DisplayName("misiones del sprint")
    class Missions {

        @Test
        @DisplayName("sin participantes: nadie la ha asumido, va a En espera")
        void noParticipants_isNoOwner() {
            SprintMission m = mission(10L, "PENDING");
            var b = missions(ana.getId(), TODAY.plusDays(3), List.of(m), List.of());
            assertThat(reasons(b.waiting)).containsExactly(AgendaReason.NO_OWNER);
            assertThat(b.now).isEmpty();
            assertThat(b.thisWeek).isEmpty();
        }

        @Test
        @DisplayName("propuesta a mí sin responder: Ahora, me toca responder")
        void proposedToMe_isYourResponse() {
            SprintMission m = mission(10L, "PENDING");
            var b = missions(ana.getId(), TODAY.plusDays(3), List.of(m),
                    List.of(p(m, ana, MissionAcceptance.PROPOSED), p(m, luis, MissionAcceptance.ACCEPTED)));
            assertThat(reasons(b.now)).containsExactly(AgendaReason.YOUR_RESPONSE);
        }

        @Test
        @DisplayName("ya respondí y falta otro con cuenta: En espera")
        void iAcceptedOthersPending_isWaiting() {
            SprintMission m = mission(10L, "PENDING");
            var b = missions(ana.getId(), TODAY.plusDays(3), List.of(m),
                    List.of(p(m, ana, MissionAcceptance.ACCEPTED), p(m, luis, MissionAcceptance.PROPOSED)));
            assertThat(reasons(b.waiting)).containsExactly(AgendaReason.WAITING_FOR_OTHERS);
            assertThat(b.now).isEmpty();
        }

        @Test
        @DisplayName("falta alguien sin cuenta: Ahora, puedo registrar lo que dijo")
        void pendingNoAccount_isProxyResponse() {
            SprintMission m = mission(10L, "PENDING");
            var b = missions(luis.getId(), TODAY.plusDays(3), List.of(m),
                    List.of(p(m, ana, MissionAcceptance.ACCEPTED), p(m, sofia, MissionAcceptance.PROPOSED)));
            assertThat(reasons(b.now)).containsExactly(AgendaReason.PROXY_RESPONSE);
        }

        @Test
        @DisplayName("alguien no aceptó: En espera, sin importar quién mira")
        void declined_isWaitingDeclined() {
            SprintMission m = mission(10L, "PENDING");
            var b = missions(ana.getId(), TODAY.plusDays(3), List.of(m),
                    List.of(p(m, ana, MissionAcceptance.PROPOSED), p(m, luis, MissionAcceptance.DECLINED)));
            assertThat(reasons(b.waiting)).containsExactly(AgendaReason.DECLINED);
            assertThat(b.now).isEmpty();
        }

        @Test
        @DisplayName("aceptada y mía: por fecha (hoy → Ahora, en 3 días → Esta semana, en 10 → más adelante)")
        void acceptedMine_byDate() {
            SprintMission m = mission(10L, "PENDING");
            var ps = List.of(p(m, ana, MissionAcceptance.ACCEPTED));
            assertThat(reasons(missions(ana.getId(), TODAY, List.of(m), ps).now)).containsExactly(AgendaReason.DUE_TODAY);
            assertThat(reasons(missions(ana.getId(), TODAY.minusDays(1), List.of(m), ps).now)).containsExactly(AgendaReason.OVERDUE);
            assertThat(reasons(missions(ana.getId(), TODAY.plusDays(3), List.of(m), ps).thisWeek)).containsExactly(AgendaReason.DUE_THIS_WEEK);
            var later = missions(ana.getId(), TODAY.plusDays(10), List.of(m), ps);
            assertThat(later.later).isEqualTo(1);
            assertThat(later.now).isEmpty();
            assertThat(later.thisWeek).isEmpty();
        }

        @Test
        @DisplayName("aceptada y de otra persona: no aparece, es suya")
        void acceptedNotMine_isHidden() {
            SprintMission m = mission(10L, "PENDING");
            var b = missions(ana.getId(), TODAY, List.of(m), List.of(p(m, luis, MissionAcceptance.ACCEPTED)));
            assertThat(b.now).isEmpty();
            assertThat(b.thisWeek).isEmpty();
            assertThat(b.waiting).isEmpty();
        }

        @Test
        @DisplayName("completadas, cambiadas por acuerdo y pospuestas no son pendientes")
        void nonPendingStatuses_areIgnored() {
            var ms = List.of(mission(1L, "COMPLETED"), mission(2L, "CHANGED_BY_AGREEMENT"), mission(3L, "POSTPONED"));
            var b = missions(ana.getId(), TODAY, ms, List.of());
            assertThat(b.now).isEmpty();
            assertThat(b.thisWeek).isEmpty();
            assertThat(b.waiting).isEmpty();
        }

        @Test
        @DisplayName("quien mira sin perfil de miembro solo ve En espera")
        void noViewer_onlyWaiting() {
            SprintMission accepted = mission(1L, "PENDING");
            SprintMission proposed = mission(2L, "PENDING");
            var b = missions(null, TODAY, List.of(accepted, proposed), List.of(
                    p(accepted, ana, MissionAcceptance.ACCEPTED),
                    p(proposed, sofia, MissionAcceptance.PROPOSED)));
            assertThat(b.now).isEmpty();
            assertThat(reasons(b.waiting)).containsExactly(AgendaReason.WAITING_FOR_OTHERS);
        }

        @Test
        @DisplayName("lleva los participantes con su respuesta y el sprint")
        void carriesPeopleAndSprint() {
            SprintMission m = mission(10L, "PENDING");
            var b = missions(ana.getId(), TODAY, List.of(m), List.of(p(m, ana, MissionAcceptance.ACCEPTED)));
            AgendaItem item = b.now.get(0);
            assertThat(item.sprintId()).isEqualTo(SPRINT_ID);
            assertThat(item.people()).singleElement().satisfies(pp -> {
                assertThat(pp.name()).isEqualTo("Ana");
                assertThat(pp.acceptance()).isEqualTo(MissionAcceptance.ACCEPTED);
            });
        }
    }

    @Nested
    @DisplayName("tareas del plan")
    class PlanTasks {

        private PlanTask task(Long id, FamilyMember responsible, LocalDate due, boolean completed) {
            return PlanTask.builder().id(id).title("Tarea " + id).responsible(responsible)
                    .dueDate(due == null ? null : due.atTime(18, 0)).completed(completed).build();
        }

        private AgendaClassifier.Buckets tasks(Long viewer, List<PlanTask> ts) {
            AgendaClassifier.Buckets b = new AgendaClassifier.Buckets();
            AgendaClassifier.classifyPlanTasks(b, viewer, TODAY, ts);
            AgendaClassifier.finish(b);
            return b;
        }

        @Test
        @DisplayName("mía con fecha: se clasifica por fecha; ordenadas por fecha")
        void mine_byDate_sorted() {
            var b = tasks(ana.getId(), List.of(
                    task(1L, ana, TODAY.plusDays(5), false),
                    task(2L, ana, TODAY.plusDays(2), false),
                    task(3L, ana, TODAY.minusDays(2), false)));
            assertThat(b.thisWeek).extracting(AgendaItem::id).containsExactly(2L, 1L);
            assertThat(reasons(b.now)).containsExactly(AgendaReason.OVERDUE);
        }

        @Test
        @DisplayName("sin responsable y de esta semana: sin dueño; lejana sin responsable no inunda")
        void noResponsible_onlyNear() {
            var b = tasks(ana.getId(), List.of(
                    task(1L, null, TODAY.plusDays(2), false),
                    task(2L, null, TODAY.plusMonths(6), false)));
            assertThat(b.waiting).extracting(AgendaItem::id).containsExactly(1L);
            assertThat(b.later).isZero();
        }

        @Test
        @DisplayName("completadas, sin fecha o de otra persona no aparecen")
        void ignored() {
            var b = tasks(ana.getId(), List.of(
                    task(1L, ana, TODAY, true),
                    task(2L, ana, null, false),
                    task(3L, luis, TODAY, false)));
            assertThat(b.now).isEmpty();
            assertThat(b.thisWeek).isEmpty();
            assertThat(b.waiting).isEmpty();
        }
    }
}
