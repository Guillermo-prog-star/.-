-- ============================================================================
-- SCRIPT PRE-DEPLOY PRODUCCION: Alinear deriva de ddl-auto=update (V67 -> V117)
-- ============================================================================
-- Contexto:
--   La imagen congelada v1.1.9 corrio en Railway con ddl-auto=update y Flyway
--   detenido en V67. Hibernate creo varias tablas post-V67 con definiciones
--   distintas a las de las migraciones Flyway V72/V75/V77/V109:
--     1) risk_trajectories.active: BIT(1) NOT NULL sin DEFAULT 1 -> rompe V75
--     2) project_documents.category: ENUM(...) y timestamps sin DEFAULT -> rompe V75
--     3) support_professional_notes: sin FK fk_spn_assignment -> rompe V109
--
-- Este script es 100% idempotente y NO modifica datos existentes.
-- Ejecutar UNA VEZ contra la BD de produccion ANTES de desplegar V68..V117
-- (siempre despues de tomar el mysqldump de la Fase B).
-- ============================================================================

DROP PROCEDURE IF EXISTS PreDeployAlignV67ToV117;

DELIMITER //
CREATE PROCEDURE PreDeployAlignV67ToV117()
BEGIN
    -- 1) risk_trajectories.active (V75 espera DEFAULT TRUE/1)
    IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'risk_trajectories' AND COLUMN_NAME = 'active') THEN
        ALTER TABLE risk_trajectories
            MODIFY COLUMN active TINYINT(1) NOT NULL DEFAULT 1;
    END IF;

    -- 2) project_documents (V72 define VARCHAR(50) y defaults en created_at/updated_at;
    --    V75 inserta DOC-TRAY-001/002 antes de que V100 corrija category a PROJECT)
    IF EXISTS (SELECT 1 FROM information_schema.TABLES
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'project_documents') THEN
        ALTER TABLE project_documents
            MODIFY COLUMN category   VARCHAR(50) NOT NULL,
            MODIFY COLUMN created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
            MODIFY COLUMN updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP;
    END IF;

    -- 3) support_professional_notes (V109 hace DROP FOREIGN KEY fk_spn_assignment;
    --    solo se agrega temporalmente si V109 aun no se aplico y la FK no existe)
    IF EXISTS (SELECT 1 FROM information_schema.TABLES
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'support_professional_notes')
       AND EXISTS (SELECT 1 FROM information_schema.TABLES
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_support_assignments')
       AND NOT EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
                       WHERE TABLE_SCHEMA = DATABASE()
                         AND TABLE_NAME = 'support_professional_notes'
                         AND CONSTRAINT_NAME = 'fk_spn_assignment'
                         AND CONSTRAINT_TYPE = 'FOREIGN KEY')
       AND NOT EXISTS (SELECT 1 FROM flyway_schema_history
                       WHERE version = '109' AND success = 1) THEN
        ALTER TABLE support_professional_notes
            ADD CONSTRAINT fk_spn_assignment
            FOREIGN KEY (assignment_id) REFERENCES family_support_assignments(id);
    END IF;
END //
DELIMITER ;

CALL PreDeployAlignV67ToV117();
DROP PROCEDURE IF EXISTS PreDeployAlignV67ToV117;
