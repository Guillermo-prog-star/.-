package com.integrityfamily.agenda.controller;

import com.integrityfamily.agenda.dto.AgendaDtos.FamilyAgendaResponse;
import com.integrityfamily.agenda.service.FamilyAgendaService;
import com.integrityfamily.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/families/{familyId}/agenda")
@RequiredArgsConstructor
@Tag(name = "Agenda familiar", description = "Ahora / Esta semana / En espera: qué me toca y qué está esperando.")
public class FamilyAgendaController {

    private final FamilyAgendaService agendaService;

    @GetMapping
    @Operation(summary = "Qué me toca y qué está esperando",
            description = "Solo lectura. Misiones del sprint activo y tareas con fecha de planes aceptados, "
                    + "clasificadas para el miembro autenticado.")
    public ApiResponse<FamilyAgendaResponse> getAgenda(@PathVariable Long familyId, Principal principal) {
        return ApiResponse.ok(agendaService.getAgenda(familyId, principal));
    }
}
