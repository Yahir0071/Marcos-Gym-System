-- Migración V16: Estado de intervención y fecha de cierre en mantenimientos
ALTER TABLE mantenimientos
    ADD COLUMN IF NOT EXISTS estado VARCHAR(20) DEFAULT 'PROGRAMADO';

ALTER TABLE mantenimientos
    ADD COLUMN IF NOT EXISTS fecha_cierre DATE;

UPDATE mantenimientos
SET estado = 'PROGRAMADO'
WHERE estado IS NULL;
