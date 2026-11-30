-- Fase 26 · Valor de la colección (ADR-100): una foto al día del valor estimado de cada persona,
-- para ver cómo cambia. Se guarda la primera vez que se consulta cada día.
CREATE TABLE collection_value_snapshots
(
    user_id     uuid    NOT NULL,
    day         date    NOT NULL,
    currency    char(3) NOT NULL,
    value_cents bigint  NOT NULL,
    items       int     NOT NULL,
    PRIMARY KEY (user_id, day, currency)
);
