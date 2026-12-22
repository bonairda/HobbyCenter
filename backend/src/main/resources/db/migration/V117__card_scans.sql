-- 0.28.7: cartas apuntadas con el escáner que quedan por revisar (ADR-214). Una fila por copia.
CREATE TABLE card_scans
(
    -- Lo pone el móvil: si repite el envío por la conexión, no se añade dos veces
    id           uuid PRIMARY KEY,
    user_id      uuid        NOT NULL,
    hobby_id     uuid        NOT NULL,
    -- null: leída con dudas, falta elegir cuál es entre las alternativas (y aún no está en la colección)
    item_id      uuid,
    alternatives jsonb       NOT NULL DEFAULT '[]'::jsonb,
    language     char(2),
    condition    varchar(20),
    -- false: se añadió la más probable de varias iguales (reediciones)
    sure         boolean     NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_card_scans_user ON card_scans (user_id, created_at DESC);
CREATE INDEX idx_card_scans_item ON card_scans (item_id) WHERE item_id IS NOT NULL;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.7', DATE '2026-12-22', '{"es": "Escanear muchas cartas seguidas", "en": "Scan many cards in a row"}', '[
  {"type": "NEW", "text": {"es": "El escáner de cartas hace fotos una detrás de otra: con el botón o solo, en cuanto la carta está en el marco. No hay que esperar entre carta y carta.", "en": "The card scanner takes photos one after another: with the button or by itself, as soon as the card is in the frame. No waiting between cards."}},
  {"type": "NEW", "text": {"es": "Cada carta reconocida se añade sola a tu colección, con su idioma si se puede leer, y queda marcada para revisar.", "en": "Each recognised card is added to your collection by itself, with its language when it can be read, and stays marked for review."}},
  {"type": "NEW", "text": {"es": "Revisar lo escaneado: cambia el idioma o el estado de varias a la vez, corrige la carta o quítala.", "en": "Review your scans: change the language or condition of several at once, correct the card or remove it."}},
  {"type": "IMPROVED", "text": {"es": "El escáner reconoce la carta aunque esté girada o inclinada.", "en": "The scanner recognises the card even when it is rotated or tilted."}}
]'::jsonb, true);
