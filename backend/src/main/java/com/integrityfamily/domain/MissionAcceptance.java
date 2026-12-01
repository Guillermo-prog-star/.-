package com.integrityfamily.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Respuesta de una persona a su participación en una misión de sprint
 * (ADR-019, punto 3). Es un eje separado de {@link SprintMissionStatus}.
 *
 * <p>{@code DECLINED} no es incumplimiento ni se reprocha: la familia ajusta la
 * misión ({@code CHANGED_BY_AGREEMENT}) o retira a esa persona.
 */
public enum MissionAcceptance {
    PROPOSED,
    ACCEPTED,
    DECLINED;

    /** Estado agregado de la aceptación de una misión. */
    public enum Overall {
        /** Sin participantes declarados: la misión se comporta como antes de V116. */
        NONE,
        /** Hay participantes y alguno no ha respondido (ninguno rechazó). */
        PROPOSED,
        /** Todos los participantes aceptaron: la misión está activa. */
        ACCEPTED,
        /** Algún participante rechazó: hay que ajustar la misión o retirar a esa persona. */
        DECLINED
    }

    public static Overall overall(Collection<MissionAcceptance> responses) {
        if (responses == null || responses.isEmpty()) return Overall.NONE;
        if (responses.contains(DECLINED)) return Overall.DECLINED;
        if (responses.contains(PROPOSED)) return Overall.PROPOSED;
        return Overall.ACCEPTED;
    }

    /** Una misión es activa (puede cumplirse y cuenta en el cumplimiento) si no tiene participantes o todos aceptaron. */
    public static boolean isActive(Overall overall) {
        return overall == Overall.NONE || overall == Overall.ACCEPTED;
    }

    /**
     * Estado agregado por misión a partir de las participaciones de un sprint. Una misión
     * ausente del mapa no tiene participantes ({@link Overall#NONE}).
     */
    public static Map<Long, Overall> overallByMission(Collection<SprintMissionParticipant> participants) {
        Map<Long, List<MissionAcceptance>> grouped = new HashMap<>();
        for (SprintMissionParticipant p : participants) {
            grouped.computeIfAbsent(p.getMission().getId(), k -> new ArrayList<>()).add(p.getAcceptance());
        }
        Map<Long, Overall> result = new HashMap<>();
        grouped.forEach((missionId, responses) -> result.put(missionId, overall(responses)));
        return result;
    }

    /** Si la misión cuenta para el cumplimiento: sigue comprometida por estado y está activa por aceptación. */
    public static boolean countsAsCommitted(SprintMission mission, Map<Long, Overall> overallByMission) {
        return SprintMissionStatus.countsAsCommitted(mission.getStatus())
                && isActive(overallByMission.getOrDefault(mission.getId(), Overall.NONE));
    }

    public static boolean countsAsCompleted(SprintMission mission, Map<Long, Overall> overallByMission) {
        return SprintMissionStatus.COMPLETED.is(mission.getStatus())
                && isActive(overallByMission.getOrDefault(mission.getId(), Overall.NONE));
    }
}
