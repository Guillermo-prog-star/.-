package com.integrityfamily.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Participación de un miembro en una misión de sprint, con su aceptación
 * individual (ADR-019, punto 3; tabla V116).
 */
@Entity
@Table(name = "sprint_mission_participants",
       uniqueConstraints = @UniqueConstraint(name = "uk_mission_participant", columnNames = {"mission_id", "member_id"}))
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class SprintMissionParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mission_id", nullable = false)
    private SprintMission mission;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private FamilyMember member;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private MissionAcceptance acceptance = MissionAcceptance.PROPOSED;

    /** OBSERVED si respondió la propia persona; TOLD_BY_OTHER si otro registró lo que dijo. Null mientras está PROPOSED. */
    @Enumerated(EnumType.STRING)
    @Column(name = "recorded_source", length = 20)
    private EpistemicSource recordedSource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recorded_by_member_id")
    private FamilyMember recordedBy;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
