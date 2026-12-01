package com.integrityfamily.domain.repository;

import com.integrityfamily.domain.SprintMissionParticipant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SprintMissionParticipantRepository extends JpaRepository<SprintMissionParticipant, Long> {

    @Query("SELECT p FROM SprintMissionParticipant p JOIN FETCH p.member WHERE p.mission.id = :missionId ORDER BY p.id")
    List<SprintMissionParticipant> findByMissionId(@Param("missionId") Long missionId);

    @Query("SELECT p FROM SprintMissionParticipant p JOIN FETCH p.member WHERE p.mission.sprint.id = :sprintId ORDER BY p.id")
    List<SprintMissionParticipant> findBySprintId(@Param("sprintId") Long sprintId);

    Optional<SprintMissionParticipant> findByMissionIdAndMemberId(Long missionId, Long memberId);
}
