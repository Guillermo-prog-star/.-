package com.integrityfamily.bitacora.dto;

import com.integrityfamily.domain.AttemptStatus;
import com.integrityfamily.domain.EpistemicSource;
import com.integrityfamily.domain.MissionAcceptance;
import com.integrityfamily.domain.SprintMissionStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class SprintDtos {

    public record CreateSprintRequest(
            String objective,
            String riskDimension,
            Integer durationDays,
            List<String> missions,
            /** ID del PlanTask que originó este sprint (auto-creación desde misión activa). Opcional. */
            Long missionTaskId
    ) {}

    public record CreateDailyCheckinRequest(
            String yesterdayText,
            String todayText,
            String blockagesText,
            String resolutionText,
            String emotionalIndicator,
            String memberName,
            AttemptStatus attemptStatus
    ) {}

    public record CloseSprintRequest(
            String whatWentWell,
            String whatWasDifficult,
            String whatLearned,
            String whatToAdjust,
            Integer tensionLevel,
            Integer mindfulCompliance,
            Integer sharedTime,
            Integer positiveInteractions,
            Integer emotionalPersistence
    ) {}

    public record UpdateMissionStatusRequest(SprintMissionStatus status) {}

    /**
     * {@code acceptance}: estado agregado de la aceptación (ADR-019): NONE (sin participantes,
     * como antes de V116), PROPOSED, ACCEPTED o DECLINED. Es un eje separado de {@code status}.
     */
    public record SprintMissionResponse(
            Long id,
            String description,
            String status,
            LocalDateTime completedAt,
            MissionAcceptance.Overall acceptance,
            List<MissionParticipantResponse> participants
    ) {}

    public record MissionParticipantResponse(
            Long memberId,
            String memberName,
            MissionAcceptance acceptance,
            /** OBSERVED si respondió la propia persona; TOLD_BY_OTHER si otro registró lo que dijo. */
            EpistemicSource recordedSource,
            Long recordedByMemberId,
            LocalDateTime respondedAt,
            /** false si la persona no puede iniciar sesión (sin email): otro miembro puede registrar lo que dijo. */
            boolean hasAccount
    ) {}

    /** Participantes propuestos de una misión. Reemplaza el conjunto: los nuevos entran PROPOSED, los que siguen conservan su respuesta. */
    public record SetMissionParticipantsRequest(List<Long> memberIds) {}

    /** Respuesta a una participación: solo ACCEPTED o DECLINED. */
    public record RespondParticipationRequest(MissionAcceptance acceptance) {}

    public record SprintDailyResponse(
            Long id,
            String memberName,
            LocalDate checkinDate,
            String yesterdayText,
            String todayText,
            String blockagesText,
            String resolutionText,
            String emotionalIndicator,
            AttemptStatus attemptStatus,
            LocalDateTime createdAt
    ) {}

    public record SprintRetrospectiveResponse(
            Long id,
            String whatWentWell,
            String whatWasDifficult,
            String whatLearned,
            String whatToAdjust,
            Integer tensionLevel,
            Integer mindfulCompliance,
            Integer sharedTime,
            Integer positiveInteractions,
            Integer emotionalPersistence,
            Integer consistencyScore,
            String aiFeedback,
            LocalDateTime createdAt
    ) {}

    public record SprintResponse(
            Long id,
            Long familyId,
            String objective,
            String riskDimension,
            Integer durationDays,
            LocalDate startDate,
            LocalDate endDate,
            String status,
            List<SprintMissionResponse> missions,
            List<SprintDailyResponse> dailies,
            SprintRetrospectiveResponse retrospective,
            LocalDateTime createdAt,
            /** ID del PlanTask origen. Null si fue creado manualmente. */
            Long missionTaskId
    ) {}
}
