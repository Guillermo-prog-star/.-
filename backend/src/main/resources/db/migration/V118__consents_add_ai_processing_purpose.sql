-- V118: propósito AI_PROCESSING en consents (IF-P01, instrumento I03).
-- Consentimiento individual y revocable para que la IA procese los registros
-- que la persona le envía expresamente (chat, reflexiones). Solo amplía el ENUM:
-- no toca filas existentes.
ALTER TABLE consents
    MODIFY COLUMN purpose ENUM('ECOSYSTEM_SHARING','SUPPORT_NETWORK_SHARING','HEALTH_INTEROPERABILITY','RESEARCH','AI_PROCESSING') NOT NULL;
