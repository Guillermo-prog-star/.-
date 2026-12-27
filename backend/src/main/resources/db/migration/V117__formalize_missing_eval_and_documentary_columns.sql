-- V117: Formaliza columnas que solo existian via Hibernate ddl-auto=update
-- Detectadas en el ensayo local de migracion de produccion (V67 -> V116)
-- bajo ddl-auto=none:
--   - evaluations.inc (DOUBLE NULL)
--   - family_documentaries.pillar_id (BIGINT NULL)
-- Idempotente (MySQL 8.x/9.x usando information_schema).

DROP PROCEDURE IF EXISTS AddMissingColumnsV117;

DELIMITER //
CREATE PROCEDURE AddMissingColumnsV117()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'evaluations' AND COLUMN_NAME = 'inc') THEN
        ALTER TABLE evaluations ADD COLUMN inc DOUBLE NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_documentaries' AND COLUMN_NAME = 'pillar_id') THEN
        ALTER TABLE family_documentaries ADD COLUMN pillar_id BIGINT NULL;
    END IF;
END //
DELIMITER ;

CALL AddMissingColumnsV117();
DROP PROCEDURE IF EXISTS AddMissingColumnsV117;
