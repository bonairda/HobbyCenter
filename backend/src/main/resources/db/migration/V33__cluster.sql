-- Deuda técnica · Varias instancias del backend (ADR-054): candados de tareas programadas y
-- límites de peticiones compartidos. Los avisos entre instancias usan LISTEN/NOTIFY (sin tabla).
CREATE TABLE cluster_locks
(
    name         varchar(100) PRIMARY KEY,
    locked_until timestamptz  NOT NULL,
    owner        varchar(200) NOT NULL
);

CREATE UNLOGGED TABLE rate_limits
(
    key          varchar(200) NOT NULL,
    window_start timestamptz  NOT NULL,
    count        int          NOT NULL,
    expires_at   timestamptz  NOT NULL,
    PRIMARY KEY (key, window_start)
);
CREATE INDEX rate_limits_expires_idx ON rate_limits (expires_at);
