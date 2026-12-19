-- 0.27.21 (ADR-173): la portada de una expansión es su carta más cara, sin preferir las SAR.
-- Si alguien eligió otra rareza en la administración, se respeta.
UPDATE content_types
SET set_grouping = set_grouping - 'cover' - 'coverValue'
WHERE id = '01900000-0000-7000-8000-000000000902'
  AND set_grouping ->> 'coverValue' = 'Special illustration rare';

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.21', DATE '2026-12-19', '{"es": "La carta más cara, en portada", "en": "The most expensive card on the cover"}', '[
  {"type": "IMPROVED", "text": {"es": "La portada de cada expansión es siempre su carta más cara, sea cual sea su rareza.", "en": "The cover of each expansion is always its most expensive card, whatever its rarity."}}
]'::jsonb, true);
