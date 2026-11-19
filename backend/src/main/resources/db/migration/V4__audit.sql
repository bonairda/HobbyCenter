-- Fase 2 · Auditoría de acciones sensibles (Documentacion/04-modelo-datos.md, tabla audit_logs)

CREATE TABLE audit_logs
(
    id          uuid PRIMARY KEY,
    occurred_at timestamptz  NOT NULL DEFAULT now(),
    actor_id    uuid,
    action      varchar(100) NOT NULL,
    target_type varchar(50),
    target_id   uuid,
    ip          inet,
    user_agent  varchar(255),
    trace_id    varchar(64),
    details     jsonb        NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX audit_logs_occurred_idx ON audit_logs (occurred_at DESC);
CREATE INDEX audit_logs_target_idx ON audit_logs (target_type, target_id);
CREATE INDEX audit_logs_actor_idx ON audit_logs (actor_id);
