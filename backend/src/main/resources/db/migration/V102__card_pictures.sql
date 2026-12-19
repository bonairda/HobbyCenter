-- Reconocer una carta por su dibujo (ADR-159): huella de la portada de cada carta.
-- La calcula el servidor en segundo plano (CardPictureIndex) a partir de la miniatura;
-- si la portada cambia (file_id distinto), se vuelve a calcular.
CREATE TABLE item_pictures (
    item_id     UUID PRIMARY KEY REFERENCES items (id) ON DELETE CASCADE,
    file_id     UUID        NOT NULL,
    fine        BYTEA,
    coarse      BYTEA,
    computed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

COMMENT ON TABLE item_pictures IS 'Huella del dibujo de la portada de las cartas (ADR-159); fine/coarse null si la imagen no se pudo leer';

-- Novedades de la 0.27.18
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.18', DATE '2026-12-19', '{"es": "El escáner reconoce la carta por su dibujo", "en": "The scanner recognises cards by their artwork"}', '[
  {"type": "NEW", "text": {"es": "Al escanear una carta, se compara su dibujo con el de las cartas del catálogo: muchas se reconocen al momento, aunque el texto no se lea bien. La foto no sale del móvil: solo se manda una huella con los colores del dibujo.", "en": "When you scan a card, its artwork is compared with the catalogue: many cards are recognised straight away, even if the text cannot be read. The photo never leaves your phone: only a fingerprint of the artwork colours is sent."}},
  {"type": "IMPROVED", "text": {"es": "La lectura del texto descarta lo que reconoce con poca seguridad, así que ya no salen palabras raras.", "en": "Text recognition drops what it reads with low confidence, so no more garbled words."}}
]'::jsonb, true);
