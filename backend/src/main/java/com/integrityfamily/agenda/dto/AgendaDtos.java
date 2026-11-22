package com.integrityfamily.agenda.dto;

import com.integrityfamily.domain.MissionAcceptance;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Vista "Ahora / Esta semana / En espera" (docs/metodo-cotidiano-familiar.md, paso 4).
 * Solo lectura: reúne lo que ya existe, no crea compromisos.
 */
public final class AgendaDtos {

    private AgendaDtos() {}

    /** De dónde sale el asunto. */
    public enum AgendaSource { SPRINT_MISSION, PLAN_TASK }

    /** Por qué el asunto está en su columna. */
    public enum AgendaReason {
        // Ahora
        OVERDUE,             // me toca y la fecha ya pasó
        DUE_TODAY,           // me toca y vence hoy
        YOUR_RESPONSE,       // me propusieron como participante y no he respondido
        PROXY_RESPONSE,      // falta la respuesta de alguien sin cuenta; puedo registrar lo que dijo
        // Esta semana
        DUE_THIS_WEEK,       // me toca y vence en los próximos 7 días
        // En espera
        WAITING_FOR_OTHERS,  // propuesta: falta que otros respondan
        DECLINED,            // alguien no aceptó: ajustarla o retirar a esa persona
        NO_OWNER             // nadie la ha asumido
    }

    public record AgendaPerson(Long memberId, String name, MissionAcceptance acceptance) {}

    public record AgendaItem(
            AgendaSource source,
            Long id,
            /** Solo para misiones: el sprint al que pertenecen. */
            Long sprintId,
            String title,
            LocalDate due,
            AgendaReason reason,
            /** Misiones: participantes con su respuesta. Tareas de plan: el responsable propuesto (acceptance null). */
            List<AgendaPerson> people
    ) {
        /** Todo menos la razón, que se decide al clasificar. */
        public record Builder(AgendaSource source, Long id, Long sprintId, String title,
                              LocalDate due, List<AgendaPerson> people) {
            public AgendaItem reason(AgendaReason reason) {
                return new AgendaItem(source, id, sprintId, title, due, reason, people);
            }
        }
    }

    public record FamilyAgendaResponse(
            LocalDateTime generatedAt,
            /** Miembro de quien mira; null si no tiene perfil de miembro activo (solo ve "En espera"). */
            Long viewerMemberId,
            List<AgendaItem> now,
            List<AgendaItem> thisWeek,
            List<AgendaItem> waiting,
            /** Asuntos propios con fecha más allá de 7 días: se cuentan, no se listan. */
            int laterCount
    ) {}
}
