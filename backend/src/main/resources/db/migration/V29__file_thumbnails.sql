-- Deuda técnica · Files: miniatura de 480 px para listados y tarjetas (la genera la subida y,
-- para los ficheros anteriores, la tarea nocturna de mantenimiento).
ALTER TABLE files ADD COLUMN thumb_key varchar(300);
CREATE INDEX files_live_created_idx ON files (created_at) WHERE deleted_at IS NULL;
