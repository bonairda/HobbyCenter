-- Las listas del catálogo se pueden cambiar a mano (ADR-379) y las gráficas de compras y ventas (ADR-380)

-- Lo que el equipo añade a una expansión o a una serie, o quita de ella. Solo lo que se aparta de la
-- fuente. scope_id: el tipo de contenido (expansiones) o la serie; set_value: la clave de la expansión
-- (hc_card_set), vacía en una serie.
CREATE TABLE set_edits (
    scope_id  uuid        NOT NULL,
    set_value text        NOT NULL DEFAULT '',
    item_id   uuid        NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    included  boolean     NOT NULL,
    edited_by uuid,
    edited_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (scope_id, set_value, item_id)
);
CREATE INDEX ix_set_edits_item ON set_edits (item_id);

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.39.0', DATE '2026-12-30', '{"es": "Compras y ventas, a la vista", "en": "See how your deals are doing"}', '[
  {"type": "NEW", "text": {"es": "En Compras y ventas ves mes a mes lo que entra y lo que sale, y cuánto llevas ganado.", "en": "Purchases & sales now shows what comes in and goes out each month, and how much you have made so far."}},
  {"type": "NEW", "text": {"es": "Lo que pagaste frente a lo que vale hoy: día a día y carta por carta.", "en": "What you paid against what it is worth today: day by day and card by card."}},
  {"type": "IMPROVED", "text": {"es": "Cada intercambio compara lo que valía ese día con lo que vale ahora.", "en": "Each trade compares what it was worth that day with what it is worth now."}},
  {"type": "IMPROVED", "text": {"es": "Una expansión puede llevar también sus cartas promocionales.", "en": "An expansion can now include its promo cards too."}}
]', true);
