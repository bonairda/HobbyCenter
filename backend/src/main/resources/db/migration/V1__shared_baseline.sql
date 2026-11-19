-- Fase 1 · Baseline de la base de datos (ver Documentacion/04-modelo-datos.md)

-- Extensiones usadas por el modelo: emails/usernames case-insensitive y búsqueda trigram.
CREATE EXTENSION IF NOT EXISTS citext;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Registro de publicación de eventos de Spring Modulith (entrega fiable entre módulos).
-- Copiado del esquema v2 de spring-modulith-events-jdbc 2.1.1 (schemas/v2/schema-postgresql.sql).
CREATE TABLE IF NOT EXISTS event_publication
(
  id                     UUID NOT NULL,
  listener_id            TEXT NOT NULL,
  event_type             TEXT NOT NULL,
  serialized_event       TEXT NOT NULL,
  publication_date       TIMESTAMP WITH TIME ZONE NOT NULL,
  completion_date        TIMESTAMP WITH TIME ZONE,
  status                 TEXT,
  completion_attempts    INT,
  last_resubmission_date TIMESTAMP WITH TIME ZONE,
  PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS event_publication_serialized_event_hash_idx ON event_publication USING hash(serialized_event);
CREATE INDEX IF NOT EXISTS event_publication_by_completion_date_idx ON event_publication (completion_date);
