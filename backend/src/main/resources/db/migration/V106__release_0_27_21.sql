-- 0.27.21 (ADR-173): la portada de una expansión es su carta más cara, sin preferir las SAR.
-- Si alguien eligió otra rareza en la administración, se respeta.
UPDATE content_types
SET set_grouping = set_grouping - 'cover' - 'coverValue'
WHERE id = '01900000-0000-7000-8000-000000000902'
  AND set_grouping ->> 'coverValue' = 'Special illustration rare';

-- La portada que elige la administración; sin ella, la más cara. set_value es el valor del atributo de
-- set (set_grouping.key). Si la carta deja de estar publicada o cambia de expansión, no cuenta.
CREATE TABLE set_covers (
    content_type_id uuid NOT NULL REFERENCES content_types (id) ON DELETE CASCADE,
    set_value       text NOT NULL,
    item_id         uuid NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    chosen_at       timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (content_type_id, set_value)
);
CREATE INDEX ix_set_covers_item ON set_covers (item_id);

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.21', DATE '2026-12-19', '{"es": "La carta más cara, en portada", "en": "The most expensive card on the cover"}', '[
  {"type": "IMPROVED", "text": {"es": "La portada de cada expansión es su carta más cara, sea cual sea su rareza, salvo que el equipo elija otra.", "en": "The cover of each expansion is its most expensive card, whatever its rarity, unless the team picks another one."}}
]'::jsonb, true);
