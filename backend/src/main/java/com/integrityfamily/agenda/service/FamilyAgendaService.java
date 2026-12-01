package com.integrityfamily.agenda.service;

import com.integrityfamily.agenda.dto.AgendaDtos.FamilyAgendaResponse;
import com.integrityfamily.common.security.SecurityValidator;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.FamilySprint;
import com.integrityfamily.domain.PlanAcceptanceStatus;
import com.integrityfamily.domain.PlanTask;
import com.integrityfamily.domain.repository.FamilySprintRepository;
import com.integrityfamily.domain.repository.ImprovementPlanRepository;
import com.integrityfamily.domain.repository.MemberRepository;
import com.integrityfamily.domain.repository.SprintMissionParticipantRepository;
import com.integrityfamily.domain.repository.SprintMissionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.Principal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * "¿Qué me toca y qué está esperando?" (docs/metodo-cotidiano-familiar.md, paso 4).
 *
 * Solo lectura sobre lo que ya existe: misiones del sprint activo (con su aceptación por
 * participante, V116) y tareas con fecha de planes aceptados. "Me toca" se resuelve del
 * principal, nunca de un parámetro del cliente.
 */
@Service
public class FamilyAgendaService {

    private final SecurityValidator securityValidator;
    private final MemberRepository memberRepository;
    private final FamilySprintRepository sprintRepository;
    private final SprintMissionRepository missionRepository;
    private final SprintMissionParticipantRepository participantRepository;
    private final ImprovementPlanRepository planRepository;
    private final Clock clock;

    @Autowired
    public FamilyAgendaService(SecurityValidator securityValidator,
                               MemberRepository memberRepository,
                               FamilySprintRepository sprintRepository,
                               SprintMissionRepository missionRepository,
                               SprintMissionParticipantRepository participantRepository,
                               ImprovementPlanRepository planRepository,
                               @Autowired(required = false) Clock clock) {
        this.securityValidator = securityValidator;
        this.memberRepository = memberRepository;
        this.sprintRepository = sprintRepository;
        this.missionRepository = missionRepository;
        this.participantRepository = participantRepository;
        this.planRepository = planRepository;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    @Transactional(readOnly = true)
    public FamilyAgendaResponse getAgenda(Long familyId, Principal principal) {
        securityValidator.validateFamilyOwnership(familyId, principal);
        LocalDate today = LocalDate.now(clock);
        Long viewerId = viewerMember(familyId, principal).map(FamilyMember::getId).orElse(null);

        AgendaClassifier.Buckets b = new AgendaClassifier.Buckets();

        Optional<FamilySprint> sprint = sprintRepository.findActiveSprintForFamily(familyId);
        sprint.ifPresent(s -> AgendaClassifier.classifyMissions(b, viewerId, today, s.getId(), s.getEndDate(),
                missionRepository.findBySprintId(s.getId()), participantRepository.findBySprintId(s.getId())));

        List<PlanTask> tasks = planRepository.findByFamilyId(familyId).stream()
                .filter(p -> p.getAcceptanceStatus() == PlanAcceptanceStatus.ACCEPTED)
                .flatMap(p -> p.getTasks().stream())
                .toList();
        AgendaClassifier.classifyPlanTasks(b, viewerId, today, tasks);

        AgendaClassifier.finish(b);
        return new FamilyAgendaResponse(LocalDateTime.now(clock), viewerId, b.now, b.thisWeek, b.waiting, b.later);
    }

    private Optional<FamilyMember> viewerMember(Long familyId, Principal principal) {
        return memberRepository.findByEmailIgnoreCase(principal.getName())
                .filter(m -> m.isActive() && m.getFamily() != null && familyId.equals(m.getFamily().getId()));
    }
}
