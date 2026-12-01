package com.integrityfamily.bitacora.service;

import com.integrityfamily.common.exception.BusinessException;
import com.integrityfamily.common.security.SecurityValidator;
import com.integrityfamily.domain.*;
import com.integrityfamily.domain.repository.FamilySprintRepository;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.domain.repository.SprintMissionParticipantRepository;
import com.integrityfamily.domain.repository.SprintMissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Aceptación por participante en las misiones de sprint (ADR-019, punto 3).
 *
 * <ul>
 *   <li>Cualquier miembro con acceso a la familia puede <b>proponer</b> participantes. Proponer
 *       no compromete a nadie: la participación entra como {@code PROPOSED}.</li>
 *   <li>Cada persona responde por <b>su propia</b> participación ({@code OBSERVED}).</li>
 *   <li>Solo se registra por otra persona si esta no tiene email (no puede iniciar sesión,
 *       p. ej. un niño): queda {@code TOLD_BY_OTHER} con el autor real resuelto del principal.
 *       Nunca se responde por alguien que puede responder por sí mismo.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MissionParticipationService {

    private final FamilySprintRepository sprintRepository;
    private final SprintMissionRepository missionRepository;
    private final SprintMissionParticipantRepository participantRepository;
    private final MemberRepository memberRepository;
    private final SecurityValidator securityValidator;

    @Transactional
    public void setParticipants(Long sprintId, Long missionId, List<Long> memberIds, Principal principal) {
        SprintMission mission = editableMission(sprintId, missionId, principal);
        Long familyId = mission.getSprint().getFamily().getId();

        Set<Long> wanted = new LinkedHashSet<>(memberIds != null ? memberIds : List.of());
        Map<Long, SprintMissionParticipant> current = participantRepository.findByMissionId(missionId).stream()
                .collect(Collectors.toMap(p -> p.getMember().getId(), Function.identity()));

        // Retirados: incluye retirar a quien no aceptó (ADR-019: "se retira a esa persona").
        current.values().stream()
                .filter(p -> !wanted.contains(p.getMember().getId()))
                .forEach(participantRepository::delete);

        for (Long memberId : wanted) {
            if (current.containsKey(memberId)) continue;   // conserva su respuesta
            FamilyMember member = familyMember(memberId, familyId);
            participantRepository.save(SprintMissionParticipant.builder()
                    .mission(mission)
                    .member(member)
                    .acceptance(MissionAcceptance.PROPOSED)
                    .build());
        }
        log.info("[SPRINT][PARTICIPANTS] Misión {} → participantes propuestos {}", missionId, wanted);
    }

    @Transactional
    public void respond(Long sprintId, Long missionId, Long memberId, MissionAcceptance acceptance, Principal principal) {
        if (acceptance != MissionAcceptance.ACCEPTED && acceptance != MissionAcceptance.DECLINED) {
            throw new BusinessException("La respuesta debe ser ACCEPTED o DECLINED.",
                    "INVALID_PARTICIPATION_RESPONSE", HttpStatus.BAD_REQUEST);
        }
        SprintMission mission = editableMission(sprintId, missionId, principal);
        Long familyId = mission.getSprint().getFamily().getId();

        SprintMissionParticipant participant = participantRepository.findByMissionIdAndMemberId(missionId, memberId)
                .orElseThrow(() -> new BusinessException("Esa persona no está propuesta como participante de la misión.",
                        "PARTICIPANT_NOT_FOUND", HttpStatus.NOT_FOUND));

        FamilyMember actor = actorMember(principal, familyId);
        EpistemicSource source;
        if (actor.getId().equals(memberId)) {
            source = EpistemicSource.OBSERVED;
        } else if (canRespondForThemselves(participant.getMember())) {
            throw new AccessDeniedException("Solo esa persona puede aceptar o rechazar su participación.");
        } else {
            source = EpistemicSource.TOLD_BY_OTHER;
        }

        participant.setAcceptance(acceptance);
        participant.setRecordedSource(source);
        participant.setRecordedBy(actor);
        participant.setRespondedAt(LocalDateTime.now());
        participantRepository.save(participant);
        log.info("[SPRINT][PARTICIPANTS] Misión {} · miembro {} → {} ({}, registrado por {})",
                missionId, memberId, acceptance, source, actor.getId());
    }

    /** Sin email no hay principal que lo represente: nunca podría responder por sí mismo. */
    static boolean canRespondForThemselves(FamilyMember member) {
        return member.getEmail() != null && !member.getEmail().isBlank();
    }

    /** Misión de un sprint activo, aún no completada, de una familia a la que el principal tiene acceso. */
    private SprintMission editableMission(Long sprintId, Long missionId, Principal principal) {
        FamilySprint sprint = sprintRepository.findById(sprintId)
                .orElseThrow(() -> new BusinessException("Sprint no encontrado con ID: " + sprintId,
                        "SPRINT_NOT_FOUND", HttpStatus.NOT_FOUND));
        securityValidator.validateFamilyOwnership(sprint.getFamily().getId(), principal);
        if (!"ACTIVE".equals(sprint.getStatus())) {
            throw new BusinessException("El sprint ya no está activo.", "SPRINT_NOT_ACTIVE", HttpStatus.CONFLICT);
        }
        SprintMission mission = missionRepository.findById(missionId)
                .orElseThrow(() -> new BusinessException("Misión no encontrada con ID: " + missionId,
                        "MISSION_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!mission.getSprint().getId().equals(sprintId)) {
            throw new BusinessException("La misión no pertenece a este sprint.", "MISSION_NOT_IN_SPRINT", HttpStatus.BAD_REQUEST);
        }
        if (SprintMissionStatus.COMPLETED.is(mission.getStatus())) {
            throw new BusinessException("La misión ya está completada; sus participantes no se modifican.",
                    "MISSION_ALREADY_COMPLETED", HttpStatus.CONFLICT);
        }
        return mission;
    }

    private FamilyMember familyMember(Long memberId, Long familyId) {
        FamilyMember member = memberRepository.findById(memberId)
                .orElseThrow(() -> new BusinessException("Miembro no encontrado con ID: " + memberId,
                        "MEMBER_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (member.getFamily() == null || !member.getFamily().getId().equals(familyId) || !member.isActive()) {
            throw new BusinessException("El miembro " + memberId + " no es un miembro activo de esta familia.",
                    "MEMBER_NOT_IN_FAMILY", HttpStatus.BAD_REQUEST);
        }
        return member;
    }

    /** Autor real, resuelto del principal, nunca del cliente (mismo patrón que ADR-012/ADR-017). */
    private FamilyMember actorMember(Principal principal, Long familyId) {
        FamilyMember actor = memberRepository.findByEmailIgnoreCase(principal.getName())
                .orElseThrow(() -> new AccessDeniedException("Necesitas un perfil de miembro en esta familia para responder."));
        if (actor.getFamily() == null || !actor.getFamily().getId().equals(familyId) || !actor.isActive()) {
            throw new AccessDeniedException("Necesitas un perfil de miembro activo en esta familia para responder.");
        }
        return actor;
    }
}
