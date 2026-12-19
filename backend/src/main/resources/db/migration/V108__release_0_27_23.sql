-- 0.27.23 (ADR-185 a ADR-191)

-- Expansiones (ADR-185): el código no basta para distinguirlas. «30th Celebration» y «30th Classic
-- Collection» comparten 30C, y Magic y Pokémon, LTR y SUM. El set pasa a ser «juego~código~nombre».
CREATE FUNCTION hc_card_set(attributes jsonb, key text, name text, grp text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE AS
$$
SELECT CASE WHEN coalesce(attributes ->> key, '') = '' AND coalesce(attributes ->> name, '') = '' THEN NULL
            ELSE coalesce(attributes ->> grp, '') || '~' || coalesce(attributes ->> key, '') || '~' || coalesce(attributes ->> name, '') END
$$;
DROP INDEX items_card_set_idx;
CREATE INDEX items_card_set_idx ON items (content_type_id, hc_card_set(attributes, 'setCode', 'set', 'game'))
    WHERE status = 'PUBLISHED' AND deleted_at IS NULL;

-- Lo que ya estaba guardado con el código, al set más grande de los que lo comparten
CREATE TEMP TABLE card_sets AS
SELECT DISTINCT ON (content_type_id, former) content_type_id, former, current
FROM (SELECT i.content_type_id,
             coalesce(nullif(i.attributes ->> (t.set_grouping ->> 'key'), ''), i.attributes ->> (t.set_grouping ->> 'name')) AS former,
             hc_card_set(i.attributes, t.set_grouping ->> 'key', t.set_grouping ->> 'name', coalesce(t.set_grouping ->> 'group', '')) AS current,
             count(*) AS size
      FROM items i JOIN content_types t ON t.id = i.content_type_id
      WHERE t.set_grouping IS NOT NULL AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
      GROUP BY 1, 2, 3) s
WHERE former IS NOT NULL AND former <> ''
ORDER BY content_type_id, former, size DESC, current;

ALTER TABLE set_follows ALTER COLUMN set_key TYPE varchar(700);
UPDATE set_follows f
SET set_key = 'card:' || s.content_type_id || ':' || translate(encode(convert_to(s.current, 'UTF8'), 'base64'), E'+/=\n', '-_')
FROM card_sets s
WHERE f.set_key = 'card:' || s.content_type_id || ':' || translate(encode(convert_to(s.former, 'UTF8'), 'base64'), E'+/=\n', '-_');
-- La portada elegida, al set de su propia carta
UPDATE set_covers c
SET set_value = hc_card_set(i.attributes, t.set_grouping ->> 'key', t.set_grouping ->> 'name', coalesce(t.set_grouping ->> 'group', ''))
FROM items i JOIN content_types t ON t.id = i.content_type_id
WHERE i.id = c.item_id AND t.set_grouping IS NOT NULL
  AND hc_card_set(i.attributes, t.set_grouping ->> 'key', t.set_grouping ->> 'name', coalesce(t.set_grouping ->> 'group', '')) IS NOT NULL;
DROP TABLE card_sets;

-- Otros nombres de juegos, anime y manga («GTA V», «Ataque a los titanes»), para buscar por ellos (ADR-186)
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), t.current_schema_id, 'aliases', '{"es": "También conocido como", "en": "Also known as"}', 'STRING',
       '[]', '{"maxLength": 1000}', true, false,
       (SELECT coalesce(max(o.sort_order), 0) + 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id), 'general'
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE (h.slug, t.code) IN (('gaming', 'GAME'), ('gaming', 'DLC'), ('anime-manga', 'ANIME'), ('anime-manga', 'MANGA'))
  AND t.current_schema_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = 'aliases');

-- La ficha de cada carta en Cardmarket (ADR-187)
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), t.current_schema_id, 'cardmarketId', '{"es": "Producto en Cardmarket", "en": "Cardmarket product"}', 'STRING',
       '[]', '{"maxLength": 12}', false, false,
       (SELECT coalesce(max(o.sort_order), 0) + 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id), 'general'
FROM content_types t
WHERE t.id = '01900000-0000-7000-8000-000000000902' AND t.current_schema_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = 'cardmarketId');
INSERT INTO system_settings (key, value, description)
VALUES ('catalog.market-price-min-cents', '100', 'Céntimos desde los que se enseña el precio de mercado de una carta; por debajo, solo el enlace')
ON CONFLICT (key) DO NOTHING;

-- Las cartas también se buscan por su número: «charizard ex 199»
UPDATE attribute_definitions d
SET searchable = true
FROM content_types t
WHERE t.id = '01900000-0000-7000-8000-000000000902' AND d.schema_id = t.current_schema_id AND d.key = 'collectorNumber';
UPDATE items
SET search_vector = search_vector || setweight(to_tsvector('simple', hc_unaccent(lower(attributes ->> 'collectorNumber'))), 'B')
WHERE content_type_id = '01900000-0000-7000-8000-000000000902' AND coalesce(attributes ->> 'collectorNumber', '') <> ''
  AND search_vector IS NOT NULL;

-- Se vuelven a pedir para rellenar los otros nombres, la ficha de Cardmarket y las imágenes que faltan (ADR-138)
UPDATE external_references
SET checksum = NULL
WHERE integration_id IN (SELECT id FROM integrations WHERE code IN ('TCGDEX', 'SCRYFALL', 'ANILIST', 'IGDB'));
UPDATE integrations SET last_sync_at = NULL WHERE code IN ('TCGDEX', 'SCRYFALL', 'ANILIST', 'IGDB');

-- En qué idioma está cada copia de una carta: {"ES": 2, "EN": 1} (ADR-189)
ALTER TABLE user_items ADD COLUMN languages jsonb NOT NULL DEFAULT '{}';

-- Avisos internos ya entregados (ADR-190): desde ahora se borran solos. Se vacía la tabla conservando
-- los pendientes; TRUNCATE devuelve el espacio al momento
CREATE TEMP TABLE pending_events AS SELECT * FROM event_publication WHERE completion_date IS NULL;
TRUNCATE event_publication;
INSERT INTO event_publication SELECT * FROM pending_events;
DROP TABLE pending_events;

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.23', DATE '2026-12-20', '{"es": "Tus cartas por idioma y un buscador que encuentra más", "en": "Your cards by language and a search that finds more"}', '[
  {"type": "NEW", "text": {"es": "Apunta en qué idioma tienes cada carta, una a una o muchas a la vez, y filtra tu colección por idioma.", "en": "Note which language each card is in, one by one or many at once, and filter your collection by language."}},
  {"type": "NEW", "text": {"es": "Ordena las cartas por precio, en el catálogo y en tu colección. Sin ordenar, salen primero las más valiosas de las últimas expansiones.", "en": "Sort cards by price, in the catalogue and in your collection. By default, the most valuable ones from the latest expansions come first."}},
  {"type": "NEW", "text": {"es": "Cada carta enlaza con su ficha en Cardmarket; las que valen céntimos llevan el enlace en vez del precio.", "en": "Every card links to its Cardmarket page; the ones worth cents show the link instead of a price."}},
  {"type": "IMPROVED", "text": {"es": "El buscador entiende otros nombres («GTA V», «Ataque a los titanes»), la expansión y el número de una carta, y te propone algo aunque lo escribas mal.", "en": "Search understands other names (“GTA V”, “Shingeki no Kyojin”), a card’s expansion and number, and suggests something even if you misspell it."}},
  {"type": "IMPROVED", "text": {"es": "Cada carta dice de qué expansión es y qué número tiene, y cientos de cartas antiguas ya tienen imagen.", "en": "Each card shows its expansion and number, and hundreds of older cards now have a picture."}},
  {"type": "FIXED", "text": {"es": "«30th Celebration» y «30th Classic Collection» ya son dos expansiones, y las de Magic y Pokémon no se mezclan.", "en": "“30th Celebration” and “30th Classic Collection” are now two expansions, and Magic and Pokémon ones no longer mix."}},
  {"type": "FIXED", "text": {"es": "Al marcar algo como terminado se guarda la fecha de hoy.", "en": "Marking something as finished now saves today’s date."}}
]'::jsonb, true);
