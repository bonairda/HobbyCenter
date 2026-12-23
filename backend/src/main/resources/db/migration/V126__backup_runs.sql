-- De cuándo son las últimas copias de seguridad (ADR-252). La escribe home-backup.sh, no la aplicación:
-- sin filas, la instalación no hace copias por su cuenta y no se vigila nada.
CREATE TABLE backup_runs
(
    kind        varchar(20) PRIMARY KEY CHECK (kind IN ('DATABASE', 'FILES')),
    finished_at timestamptz NOT NULL,
    -- Comprobaciones seguidas en las que ya iba con retraso: se avisa en la segunda
    late_checks int         NOT NULL DEFAULT 0
);
