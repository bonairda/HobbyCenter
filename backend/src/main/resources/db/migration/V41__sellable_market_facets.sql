-- Qué tipos se pueden vender y filtros orgánicos del mercado (versión 0.18.1; ADR-069)

-- Interruptor por tipo de contenido: se puede anunciar en el mercado
ALTER TABLE content_types ADD COLUMN is_sellable boolean NOT NULL DEFAULT true;
-- Lo que no se colecciona tampoco se vende (el anime se sigue, no se vende)
UPDATE content_types SET is_sellable = false WHERE NOT is_collectible;

-- Tipo de contenido de cada anuncio (copia del item, para filtrar y contar por tipo)
ALTER TABLE marketplace_listings ADD COLUMN content_type_id uuid;
UPDATE marketplace_listings l SET content_type_id = i.content_type_id FROM items i WHERE i.id = l.item_id;
CREATE INDEX marketplace_listings_type_idx ON marketplace_listings (content_type_id) WHERE status = 'ACTIVE';

-- Novedades de la versión
UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Cada tipo de contenido indica si se puede vender en el mercado.", "en": "Each content type says whether it can be sold on the marketplace."}},
  {"type": "IMPROVED", "text": {"es": "El mercado tiene filtros orgánicos: hobby, tipo, estado, modalidad y entrega con su número de anuncios.", "en": "The marketplace has organic filters: hobby, type, condition, kind and delivery with their number of listings."}}
]'::jsonb
WHERE version = '0.18.1';
