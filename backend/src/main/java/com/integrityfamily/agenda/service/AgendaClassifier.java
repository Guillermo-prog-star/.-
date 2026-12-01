package com.integrityfamily.agenda.service;

import com.integrityfamily.agenda.dto.AgendaDtos.AgendaItem;
import com.integrityfamily.agenda.dto.AgendaDtos.AgendaPerson;
import com.integrityfamily.agenda.dto.AgendaDtos.AgendaReason;
import com.integrityfamily.agenda.dto.AgendaDtos.AgendaSource;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.MissionAcceptance;
import com.integrityfamily.domain.PlanTask;
import com.integrityfamily.domain.SprintMission;
import com.integrityfamily.domain.SprintMissionParticipant;
import com.integrityfamily.domain.SprintMissionStatus;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Reglas de la vista "Ahora / Esta semana / En espera". Funciones puras, sin I/O.
 *
 * <ul>
 *   <li><b>Ahora:</b> lo propio que venció o vence hoy, y las respuestas que me tocan dar
 *       (mi participación, o la de alguien sin cuenta que puedo registrar).</li>
 *   <li><b>Esta semana:</b> lo propio, ya aceptado, que vence en los próximos 7 días.</li>
 *   <li><b>En espera:</b> lo que depende de otro o de nadie: propuestas sin responder,
 *       alguien que no aceptó, asuntos sin dueño.</li>
 * </ul>
 *
 * Lo que es de otra persona y ya está aceptado no aparece: es suyo. Cambiadas por acuerdo,
 * pospuestas y completadas tampoco: no son pendientes. El orden de prioridad lo decide la
 * familia; aquí solo se ordena por fecha.
 */
public final class AgendaClassifier {

    static final int WEEK_DAYS = 7;

    private AgendaClassifier() {}

    /** Acumulador de las tres columnas y el conteo de lo propio más lejano. */
    public static final class Buckets {
        public final List<AgendaItem> now = new ArrayList<>();
        public final List<AgendaItem> thisWeek = new ArrayList<>();
        public final List<AgendaItem> waiting = new ArrayList<>();
        public int later;

        void sort() {
            Comparator<AgendaItem> byDue = Comparator.comparing(AgendaItem::due,
                    Comparator.nullsLast(Comparator.naturalOrder()));
            now.sort(byDue);
            thisWeek.sort(byDue);
            waiting.sort(byDue);
        }
    }

    /**
     * Misiones pendientes del sprint activo. La fecha de cada misión es el fin del sprint.
     *
     * @param viewerMemberId miembro de quien mira; null si no tiene perfil (solo ve "En espera")
     */
    public static void classifyMissions(Buckets b, Long viewerMemberId, LocalDate today, Long sprintId,
                                        LocalDate sprintEnd, List<SprintMission> missions,
                                        List<SprintMissionParticipant> participants) {
        Map<Long, List<SprintMissionParticipant>> byMission = participants.stream()
                .collect(Collectors.groupingBy(p -> p.getMission().getId()));

        for (SprintMission m : missions) {
            if (!SprintMissionStatus.PENDING.is(m.getStatus())) continue;

            List<SprintMissionParticipant> ps = byMission.getOrDefault(m.getId(), List.of());
            List<AgendaPerson> people = ps.stream()
                    .map(p -> new AgendaPerson(p.getMember().getId(), displayName(p.getMember()), p.getAcceptance()))
                    .toList();
            AgendaItem.Builder item = new AgendaItem.Builder(AgendaSource.SPRINT_MISSION, m.getId(), sprintId,
                    m.getDescription(), sprintEnd, people);

            if (ps.isEmpty()) {
                b.waiting.add(item.reason(AgendaReason.NO_OWNER));
                continue;
            }
            MissionAcceptance.Overall overall = MissionAcceptance.overall(
                    ps.stream().map(SprintMissionParticipant::getAcceptance).toList());
            Optional<SprintMissionParticipant> mine = viewerMemberId == null ? Optional.empty()
                    : ps.stream().filter(p -> viewerMemberId.equals(p.getMember().getId())).findFirst();

            switch (overall) {
                case DECLINED -> b.waiting.add(item.reason(AgendaReason.DECLINED));
                case PROPOSED -> {
                    if (mine.isPresent() && mine.get().getAcceptance() == MissionAcceptance.PROPOSED) {
                        b.now.add(item.reason(AgendaReason.YOUR_RESPONSE));
                    } else if (viewerMemberId != null && ps.stream().anyMatch(p ->
                            p.getAcceptance() == MissionAcceptance.PROPOSED && !hasAccount(p.getMember()))) {
                        b.now.add(item.reason(AgendaReason.PROXY_RESPONSE));
                    } else {
                        b.waiting.add(item.reason(AgendaReason.WAITING_FOR_OTHERS));
                    }
                }
                default -> {   // ACCEPTED: solo si me toca
                    if (mine.isPresent()) byDate(b, item, sprintEnd, today);
                }
            }
        }
    }

    /**
     * Tareas no completadas de planes aceptados (ADR-010). El responsable del plan se asigna
     * automáticamente: se muestra como responsable propuesto (ADR-019), no como compromiso
     * aceptado. Solo entran tareas con fecha; sin fecha no hay "cuándo" que ordenar.
     */
    public static void classifyPlanTasks(Buckets b, Long viewerMemberId, LocalDate today, List<PlanTask> tasks) {
        for (PlanTask t : tasks) {
            if (t.isCompleted() || t.getDueDate() == null) continue;
            LocalDate due = t.getDueDate().toLocalDate();
            FamilyMember responsible = t.getResponsible();
            List<AgendaPerson> people = responsible == null ? List.of()
                    : List.of(new AgendaPerson(responsible.getId(), displayName(responsible), null));
            AgendaItem.Builder item = new AgendaItem.Builder(AgendaSource.PLAN_TASK, t.getId(), null,
                    t.getTitle(), due, people);

            if (responsible == null) {
                // Sin dueño solo si es de esta semana o ya venció: un plan de 36 meses no inunda la columna
                if (!due.isAfter(today.plusDays(WEEK_DAYS))) b.waiting.add(item.reason(AgendaReason.NO_OWNER));
            } else if (responsible.getId().equals(viewerMemberId)) {
                byDate(b, item, due, today);
            }
        }
    }

    private static void byDate(Buckets b, AgendaItem.Builder item, LocalDate due, LocalDate today) {
        if (due == null) {
            b.thisWeek.add(item.reason(AgendaReason.DUE_THIS_WEEK));
        } else if (due.isBefore(today)) {
            b.now.add(item.reason(AgendaReason.OVERDUE));
        } else if (due.isEqual(today)) {
            b.now.add(item.reason(AgendaReason.DUE_TODAY));
        } else if (!due.isAfter(today.plusDays(WEEK_DAYS))) {
            b.thisWeek.add(item.reason(AgendaReason.DUE_THIS_WEEK));
        } else {
            b.later++;
        }
    }

    static boolean hasAccount(FamilyMember m) {
        return m.getEmail() != null && !m.getEmail().isBlank();
    }

    static String displayName(FamilyMember m) {
        return m.getFirstName() != null && !m.getFirstName().isBlank() ? m.getFirstName() : m.getFullName();
    }

    public static void finish(Buckets b) {
        b.sort();
    }
}
