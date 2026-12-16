-- ADR-138: manga, manhwa y manhua se distinguen por el origen de la obra

UPDATE attribute_definitions d
SET sort_order = d.sort_order + 1
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'anime-manga' AND t.code = 'MANGA' AND d.schema_id = t.current_schema_id
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = 'origin');

INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), t.current_schema_id, 'origin', '{"es": "Origen", "en": "Origin"}', 'ENUM',
       '[{"value": "MANGA", "label": {"es": "Manga (Japón)", "en": "Manga (Japan)"}}, {"value": "MANHWA", "label": {"es": "Manhwa (Corea)", "en": "Manhwa (Korea)"}}, {"value": "MANHUA", "label": {"es": "Manhua (China)", "en": "Manhua (China)"}}]',
       '{}', false, true, 0, 'general'
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'anime-manga' AND t.code = 'MANGA' AND t.current_schema_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = 'origin');

-- Lo ya importado se vuelve a pedir una vez, para traer el origen: en la próxima sincronización
-- o al importar todo. Sin huella cuenta como cambiado
UPDATE external_references r
SET checksum = NULL
FROM integrations n, items i JOIN content_types t ON t.id = i.content_type_id
WHERE n.id = r.integration_id AND n.code = 'ANILIST' AND i.id = r.item_id AND t.code = 'MANGA';
UPDATE integrations SET last_sync_at = NULL WHERE code = 'ANILIST';

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.10', DATE '2026-12-17', '{"es": "Manga, manhwa y manhua", "en": "Manga, manhwa and manhua"}', '[
  {"type": "NEW", "text": {"es": "Elige Manga en el catálogo de anime y manga y filtra por origen: manga de Japón, manhwa de Corea o manhua de China.", "en": "Choose Manga in the anime and manga catalog and filter by origin: manga from Japan, manhwa from Korea or manhua from China."}},
  {"type": "NEW", "text": {"es": "Llegan al catálogo miles de manhwa y manhua más.", "en": "Thousands more manhwa and manhua are coming to the catalog."}}
]'::jsonb, true);
