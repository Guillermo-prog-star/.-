-- V116: aceptación por participante en las misiones de sprint (ADR-019, punto 3).
--
-- Un compromiso familiar no se activa por quien lo escribe: cada persona
-- involucrada acepta o rechaza SU PROPIA participación. La aceptación es un eje
-- separado del estado de la misión (sprint_missions.status).
--
-- acceptance:       PROPOSED / ACCEPTED / DECLINED (enum MissionAcceptance).
-- recorded_source:  EpistemicSource. OBSERVED si respondió la propia persona;
--                   TOLD_BY_OTHER si otro miembro registró lo que la persona dijo
--                   (solo para miembros sin cuenta, p. ej. niños). NULL mientras
--                   está PROPOSED.
-- recorded_by_member_id: quién registró la respuesta, resuelto del principal.
--
-- Una misión sin filas aquí se comporta como antes (sin backfill).

CREATE TABLE sprint_mission_participants (
    id                     BIGINT      NOT NULL AUTO_INCREMENT,
    mission_id             BIGINT      NOT NULL,
    member_id              BIGINT      NOT NULL,
    acceptance             VARCHAR(20) NOT NULL DEFAULT 'PROPOSED',
    recorded_source        VARCHAR(20) NULL,
    recorded_by_member_id  BIGINT      NULL,
    responded_at           DATETIME    NULL,
    created_at             DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mission_participant (mission_id, member_id),
    KEY idx_mission_participant_member (member_id),
    CONSTRAINT fk_mission_participant_mission
        FOREIGN KEY (mission_id) REFERENCES sprint_missions (id) ON DELETE CASCADE,
    CONSTRAINT fk_mission_participant_member
        FOREIGN KEY (member_id) REFERENCES family_members (id) ON DELETE CASCADE,
    CONSTRAINT fk_mission_participant_recorded_by
        FOREIGN KEY (recorded_by_member_id) REFERENCES family_members (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
