package com.integrityfamily.bitacora.controller;

import com.integrityfamily.bitacora.dto.SprintDtos.*;
import com.integrityfamily.bitacora.service.MissionParticipationService;
import com.integrityfamily.bitacora.service.SprintService;
import com.integrityfamily.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/sprints")
@RequiredArgsConstructor
@Tag(name = "Sprints de Evolución Familiar", description = "Endpoints para el agilismo familiar (sprints, check-ins diarios y retrospectivas).")
public class SprintController {

    private final SprintService sprintService;
    private final MissionParticipationService participationService;

    @GetMapping("/active")
    @Operation(summary = "Obtener el sprint activo de la familia")
    public ApiResponse<SprintResponse> getActiveSprint(@RequestParam Long familyId) {
        return ApiResponse.ok(sprintService.getActiveSprint(familyId));
    }

    @GetMapping("/history")
    @Operation(summary = "Obtener el historial de sprints de la familia")
    public ApiResponse<List<SprintResponse>> getSprintHistory(@RequestParam Long familyId) {
        return ApiResponse.ok(sprintService.getSprintHistory(familyId));
    }

    @PostMapping
    @Operation(summary = "Crear un nuevo sprint familiar")
    public ApiResponse<SprintResponse> createSprint(
            @RequestParam Long familyId,
            @RequestBody CreateSprintRequest request
    ) {
        return ApiResponse.ok(sprintService.createSprint(familyId, request));
    }

    @PutMapping("/{sprintId}/missions/{missionId}/toggle")
    @Operation(summary = "Alternar estado de una misión en el sprint")
    public ApiResponse<SprintResponse> toggleMission(
            @PathVariable Long sprintId,
            @PathVariable Long missionId
    ) {
        return ApiResponse.ok(sprintService.toggleMission(sprintId, missionId));
    }

    @PutMapping("/{sprintId}/missions/{missionId}/status")
    @Operation(summary = "Fijar el estado de una misión (PENDING, COMPLETED, CHANGED_BY_AGREEMENT, POSTPONED)")
    public ApiResponse<SprintResponse> setMissionStatus(
            @PathVariable Long sprintId,
            @PathVariable Long missionId,
            @RequestBody UpdateMissionStatusRequest request
    ) {
        return ApiResponse.ok(sprintService.setMissionStatus(sprintId, missionId, request.status()));
    }

    @PutMapping("/{sprintId}/missions/{missionId}/participants")
    @Operation(summary = "Proponer los participantes de una misión (ADR-019)",
            description = "Reemplaza el conjunto. Los nuevos entran como PROPOSED; proponer no compromete a nadie.")
    public ApiResponse<SprintResponse> setMissionParticipants(
            @PathVariable Long sprintId,
            @PathVariable Long missionId,
            @RequestBody SetMissionParticipantsRequest request,
            Principal principal
    ) {
        participationService.setParticipants(sprintId, missionId, request.memberIds(), principal);
        return ApiResponse.ok(sprintService.getSprint(sprintId));
    }

    @PutMapping("/{sprintId}/missions/{missionId}/participants/{memberId}/response")
    @Operation(summary = "Aceptar o rechazar una participación (ADR-019)",
            description = "Cada persona responde por la suya. Solo se registra por otra persona si no tiene cuenta (TOLD_BY_OTHER).")
    public ApiResponse<SprintResponse> respondParticipation(
            @PathVariable Long sprintId,
            @PathVariable Long missionId,
            @PathVariable Long memberId,
            @RequestBody RespondParticipationRequest request,
            Principal principal
    ) {
        participationService.respond(sprintId, missionId, memberId, request.acceptance(), principal);
        return ApiResponse.ok(sprintService.getSprint(sprintId));
    }

    @PostMapping("/{sprintId}/dailies")
    @Operation(summary = "Registrar un Check-In Diario (Daily de Conciencia)")
    public ApiResponse<SprintDailyResponse> submitDaily(
            @PathVariable Long sprintId,
            @RequestBody CreateDailyCheckinRequest request
    ) {
        return ApiResponse.ok(sprintService.submitDailyCheckin(sprintId, request));
    }

    @PostMapping("/{sprintId}/retrospective")
    @Operation(summary = "Cerrar el sprint y registrar retrospectiva familiar")
    public ApiResponse<SprintResponse> closeSprint(
            @PathVariable Long sprintId,
            @RequestBody CloseSprintRequest request
    ) {
        return ApiResponse.ok(sprintService.closeSprintAndCreateRetrospective(sprintId, request));
    }
}
