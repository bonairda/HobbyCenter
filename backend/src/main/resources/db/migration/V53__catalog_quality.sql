-- Fase 21 · Catálogo y comunicación (ADR-082): calidad del catálogo e importación guiada

-- Parejas descartadas como duplicado («no son el mismo»); item_id < other_id según PostgreSQL
CREATE TABLE item_duplicate_dismissals
(
    item_id      uuid        NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    other_id     uuid        NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    dismissed_by uuid,
    dismissed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (item_id, other_id),
    CHECK (item_id < other_id)
);
CREATE INDEX item_duplicate_dismissals_other_idx ON item_duplicate_dismissals (other_id);

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Calidad del catálogo", "en": "Catalog quality"}', 'fact_check', '/admin/catalog-quality', NULL, 'content.item.moderate', 27),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Importar al catálogo", "en": "Import to catalog"}', 'download_for_offline', '/admin/import', NULL, 'integration.manage', 28);

-- Novedades de 0.21.0 (se publican al cerrar la fase)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.21.0', CURRENT_DATE, '{"es": "Catálogo y comunicación", "en": "Catalog and communication"}', '[
  {"type": "IMPROVED", "text": {"es": "Al buscar en un proveedor externo se avisa si ya hay un item con un título parecido, para no duplicarlo.", "en": "When searching an external provider we warn you if an item with a similar title already exists, so it is not duplicated."}}
]'::jsonb, false);
