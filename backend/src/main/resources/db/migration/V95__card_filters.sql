-- ADR-139: filtros de las cartas según el juego (año, edición, Pokémon, categoría…).
-- Un atributo de opciones sin opciones es una lista abierta: los valores salen de las cartas.

-- Edición e ilustrador pasan a ser listas abiertas que se pueden filtrar
UPDATE attribute_definitions d
SET data_type = 'ENUM', options = '[]', filterable = true
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'tcg' AND t.code = 'CARD' AND d.schema_id = t.current_schema_id AND d.key IN ('set', 'artist');

INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), t.current_schema_id, a.key, a.label::jsonb, a.data_type, a.options::jsonb, a.validation::jsonb, a.searchable, true, 0, 'general'
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
CROSS JOIN (VALUES
  ('year', '{"es": "Año", "en": "Year"}', 'ENUM', '[]', '{"maxLength": 4}', false),
  ('category', '{"es": "Categoría", "en": "Category"}', 'MULTI_ENUM', '[
    {"value": "POKEMON", "label": {"es": "Pokémon", "en": "Pokémon"}},
    {"value": "TRAINER", "label": {"es": "Entrenador", "en": "Trainer"}},
    {"value": "ENERGY", "label": {"es": "Energía", "en": "Energy"}},
    {"value": "CREATURE", "label": {"es": "Criatura", "en": "Creature"}},
    {"value": "INSTANT", "label": {"es": "Instantáneo", "en": "Instant"}},
    {"value": "SORCERY", "label": {"es": "Conjuro", "en": "Sorcery"}},
    {"value": "ENCHANTMENT", "label": {"es": "Encantamiento", "en": "Enchantment"}},
    {"value": "ARTIFACT", "label": {"es": "Artefacto", "en": "Artifact"}},
    {"value": "LAND", "label": {"es": "Tierra", "en": "Land"}},
    {"value": "PLANESWALKER", "label": {"es": "Planeswalker", "en": "Planeswalker"}},
    {"value": "BATTLE", "label": {"es": "Batalla", "en": "Battle"}},
    {"value": "MONSTER", "label": {"es": "Monstruo", "en": "Monster"}},
    {"value": "SPELL", "label": {"es": "Mágica", "en": "Spell"}},
    {"value": "TRAP", "label": {"es": "Trampa", "en": "Trap"}}]', '{}', false),
  ('pokemon', '{"es": "Pokémon", "en": "Pokémon"}', 'MULTI_ENUM', '[]', '{"maxLength": 40, "maxItems": 4}', true),
  ('pokemonTypes', '{"es": "Tipo de energía", "en": "Energy type"}', 'MULTI_ENUM', '[
    {"value": "GRASS", "label": {"es": "Planta", "en": "Grass"}},
    {"value": "FIRE", "label": {"es": "Fuego", "en": "Fire"}},
    {"value": "WATER", "label": {"es": "Agua", "en": "Water"}},
    {"value": "LIGHTNING", "label": {"es": "Rayo", "en": "Lightning"}},
    {"value": "PSYCHIC", "label": {"es": "Psíquico", "en": "Psychic"}},
    {"value": "FIGHTING", "label": {"es": "Lucha", "en": "Fighting"}},
    {"value": "DARKNESS", "label": {"es": "Oscuridad", "en": "Darkness"}},
    {"value": "METAL", "label": {"es": "Metálico", "en": "Metal"}},
    {"value": "FAIRY", "label": {"es": "Hada", "en": "Fairy"}},
    {"value": "DRAGON", "label": {"es": "Dragón", "en": "Dragon"}},
    {"value": "COLORLESS", "label": {"es": "Incoloro", "en": "Colorless"}}]', '{}', false),
  ('ygoAttribute', '{"es": "Atributo", "en": "Attribute"}', 'ENUM', '[
    {"value": "DARK", "label": {"es": "Oscuridad", "en": "Dark"}},
    {"value": "LIGHT", "label": {"es": "Luz", "en": "Light"}},
    {"value": "EARTH", "label": {"es": "Tierra", "en": "Earth"}},
    {"value": "WATER", "label": {"es": "Agua", "en": "Water"}},
    {"value": "FIRE", "label": {"es": "Fuego", "en": "Fire"}},
    {"value": "WIND", "label": {"es": "Viento", "en": "Wind"}},
    {"value": "DIVINE", "label": {"es": "Divinidad", "en": "Divine"}}]', '{}', false)
) AS a(key, label, data_type, options, validation, searchable)
WHERE h.slug = 'tcg' AND t.code = 'CARD' AND t.current_schema_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = a.key);

-- Orden de los filtros y de la ficha: juego, año, edición… y lo propio de cada juego
UPDATE attribute_definitions d
SET sort_order = CASE d.key
    WHEN 'game' THEN 0 WHEN 'year' THEN 1 WHEN 'set' THEN 2 WHEN 'setCode' THEN 3 WHEN 'collectorNumber' THEN 4
    WHEN 'category' THEN 5 WHEN 'pokemon' THEN 6 WHEN 'pokemonTypes' THEN 7 WHEN 'ygoAttribute' THEN 8
    WHEN 'colors' THEN 9 WHEN 'rarity' THEN 10 WHEN 'manaCost' THEN 11 WHEN 'cardType' THEN 12 WHEN 'artist' THEN 13
    ELSE d.sort_order + 20 END
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'tcg' AND t.code = 'CARD' AND d.schema_id = t.current_schema_id;

-- El año ya se sabe por la fecha de salida
UPDATE items i
SET attributes = i.attributes || jsonb_build_object('year', extract(YEAR FROM i.release_date)::int::text)
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE i.content_type_id = t.id AND h.slug = 'tcg' AND t.code = 'CARD' AND i.release_date IS NOT NULL;

-- Lo demás se vuelve a pedir una vez a la fuente (ADR-138): sin huella cuenta como cambiado
UPDATE external_references r
SET checksum = NULL
FROM integrations n
WHERE n.id = r.integration_id AND n.code IN ('TCGDEX', 'SCRYFALL', 'YGOPRODECK');
UPDATE integrations SET last_sync_at = NULL WHERE code IN ('TCGDEX', 'SCRYFALL', 'YGOPRODECK');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.11', DATE '2026-12-17', '{"es": "Filtros para las cartas", "en": "Card filters"}', '[
  {"type": "NEW", "text": {"es": "Filtra las cartas por año, edición, ilustrador y categoría. En Pokémon, también por Pokémon y tipo de energía; en Yu-Gi-Oh!, por atributo.", "en": "Filter cards by year, set, illustrator and category. In Pokémon, also by Pokémon and energy type; in Yu-Gi-Oh!, by attribute."}}
]'::jsonb, true);
