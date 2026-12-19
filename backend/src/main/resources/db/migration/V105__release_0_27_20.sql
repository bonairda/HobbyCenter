-- 0.27.20 (ADR-172 a ADR-178): widgets por estado, recordatorios de salida, precios y portadas de las cartas, y listas en vez de sets

-- «Jugando ahora» mezclaba juegos, anime y manga: cada widget enseña un solo estado y se llama como él
-- (ADR-172). Los que había en un panel de todos los hobbies se quedan en lo que decían: «Jugando»
UPDATE widget_definitions
SET name_i18n = '{"es": "Por estado: jugando, viendo…", "en": "By status: playing, watching…"}'
WHERE code = 'NOW_PLAYING' AND name_i18n ->> 'es' = 'Jugando ahora';
UPDATE dashboard_widgets w
SET config = w.config || '{"status": "PLAYING"}'::jsonb
FROM dashboards d
WHERE d.id = w.dashboard_id AND d.hobby_id IS NULL AND w.widget_code = 'NOW_PLAYING'
  AND coalesce(w.config ->> 'status', 'IN_PROGRESS') = 'IN_PROGRESS';

-- «Avísame cuando salga» (ADR-178): se borra al avisar
CREATE TABLE release_reminders
(
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    item_id    uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, item_id)
);
CREATE INDEX idx_release_reminders_item ON release_reminders (item_id);
-- El mismo aviso vale para lo que se desea y para lo que se pidió recordar
UPDATE notification_templates
SET body_i18n = '{"es": "Lo tienes en tu lista de deseos o pediste que te avisáramos. Ábrelo para verlo.", "en": "It is on your wishlist or you asked us to tell you. Open it to see."}'
WHERE code = 'WISHLIST_AVAILABLE' AND body_i18n ->> 'es' = 'Algo de tu lista de deseos está a la venta. Ábrelo para verlo.';

-- Cartas: la rareza tal cual la da la fuente («Special illustration rare»), para saber cuáles son SAR (ADR-173).
-- Es una lista abierta: se puede filtrar por ella (ADR-139)
UPDATE attribute_definitions d
SET sort_order = d.sort_order + 1
FROM content_types t
WHERE t.id = '01900000-0000-7000-8000-000000000902' AND d.schema_id = t.current_schema_id AND d.sort_order > 10
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = 'rarityDetail');
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), t.current_schema_id, 'rarityDetail', '{"es": "Rareza exacta", "en": "Exact rarity"}', 'ENUM',
       '[]', '{"maxLength": 60}', false, true, 11, 'general'
FROM content_types t
WHERE t.id = '01900000-0000-7000-8000-000000000902' AND t.current_schema_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = 'rarityDetail');

-- La portada de una expansión: una SAR si la tiene y, si hay varias o ninguna, la carta más cara (ADR-173)
UPDATE content_types
SET set_grouping = set_grouping
    || '{"cover": "rarityDetail", "coverValue": "Special illustration rare", "price": "marketPrice"}'::jsonb
WHERE id = '01900000-0000-7000-8000-000000000902' AND set_grouping IS NOT NULL;

-- Se vuelve a pedir Pokémon para rellenar la rareza exacta (ADR-138); ahora empieza solo (ADR-174)
UPDATE external_references
SET checksum = NULL
WHERE integration_id IN (SELECT id FROM integrations WHERE code = 'TCGDEX');
UPDATE integrations SET last_sync_at = NULL WHERE code = 'TCGDEX';

-- «Mis sets» pasa a «Listas», con las listas de cada persona dentro (ADR-177). La ruta vieja redirige
UPDATE menu_items
SET route = '/h/:hobby/lists', icon = 'list', label_i18n = '{"es": "Listas", "en": "Lists"}', updated_at = now()
WHERE scope = 'HOBBY' AND route = '/h/:hobby/sets';
UPDATE hobby_menu_overrides o
SET label_i18n = '{"es": "Listas y series", "en": "Lists and series"}', updated_at = now()
FROM menu_items m
WHERE m.id = o.menu_item_id AND m.scope = 'HOBBY' AND m.route = '/h/:hobby/lists'
  AND o.label_i18n ->> 'es' = 'Mis series';

UPDATE notification_templates
SET title_i18n = '{"es": "¡Lo tienes todo! {name}", "en": "You have it all! {name}"}',
    body_i18n  = '{"es": "Ya no te falta nada. ¿Vas a por otra?", "en": "Nothing left to find. Going for another one?"}'
WHERE code = 'SET_COMPLETED' AND title_i18n ->> 'es' = '¡Set completo! {name}';
UPDATE achievements
SET name_i18n = '{"es": "Primera expansión completa", "en": "First full expansion"}',
    description_i18n = '{"es": "Completa una expansión o una serie.", "en": "Complete an expansion or a series."}'
WHERE code = 'SET_COMPLETED_1' AND name_i18n ->> 'es' = 'Primer set completo';
UPDATE achievements
SET description_i18n = '{"es": "Completa cinco expansiones o series.", "en": "Complete five expansions or series."}'
WHERE code = 'SET_COMPLETED_5' AND description_i18n ->> 'es' = 'Completa cinco sets.';
UPDATE attribute_definitions d
SET label_i18n = jsonb_set(d.label_i18n, '{en}', CASE d.key WHEN 'set' THEN '"Expansion"' ELSE '"Expansion code"' END::jsonb)
FROM content_types t
WHERE t.id = '01900000-0000-7000-8000-000000000902' AND d.schema_id = t.current_schema_id AND d.key IN ('set', 'setCode');

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.20', DATE '2026-12-19', '{"es": "Tus listas en cada hobby y cartas con su precio", "en": "Your lists in every hobby and cards with their price"}', '[
  {"type": "IMPROVED", "text": {"es": "«Mis sets» ahora es «Listas»: ahí están tus listas, también las vacías, junto a las expansiones y series que coleccionas.", "en": "\"My sets\" is now \"Lists\": your lists are there, empty ones too, next to the expansions and series you collect."}},
  {"type": "FIXED", "text": {"es": "El precio de Cardmarket ya sale en las cartas: en grande en su ficha y también en el catálogo. Se pone al día al abrir cada carta.", "en": "The Cardmarket price now shows on cards: large on each card''s page and in the catalog too. It is brought up to date when you open a card."}},
  {"type": "NEW", "text": {"es": "La portada de cada expansión de Pokémon es una de sus SAR y, si no tiene, su carta más cara.", "en": "The cover of each Pokémon expansion is one of its SARs or, if it has none, its most expensive card."}},
  {"type": "NEW", "text": {"es": "Filtra las cartas de Pokémon por su rareza exacta: SAR, ilustración rara, hiper rara…", "en": "Filter Pokémon cards by their exact rarity: SAR, illustration rare, hyper rare…"}},
  {"type": "IMPROVED", "text": {"es": "La ficha aprovecha el hueco junto a la portada: precio, botones grandes con su texto y todos los datos.", "en": "Item pages use the space next to the cover: price, large labelled buttons and all the details."}},
  {"type": "IMPROVED", "text": {"es": "Comunidades con portada, temas y última actividad, de qué se está hablando y los hobbies que aún no tienen la suya.", "en": "Communities show a cover, topics and latest activity, what people are talking about and the hobbies that do not have one yet."}},
  {"type": "FIXED", "text": {"es": "Los widgets de estado del panel solo enseñan el suyo: en «Jugando» ya no salen animes. Puedes añadir otro para «Viendo» o «Leyendo».", "en": "Status widgets on the dashboard only show their own: no more anime under \"Playing\". You can add another one for \"Watching\" or \"Reading\"."}},
  {"type": "NEW", "text": {"es": "Lo que todavía no ha salido se puede dejar pendiente o pedir que te avisemos el día que salga, pero ya no marcarse como empezado o terminado.", "en": "Things that are not out yet can be planned, or you can ask to be told the day they come out, but no longer marked as started or finished."}},
  {"type": "IMPROVED", "text": {"es": "El calendario de lanzamientos se ve siempre, también los meses sin nada.", "en": "The release calendar is always there, even in months with nothing."}},
  {"type": "FIXED", "text": {"es": "El inicio de cada hobby ya no repite el menú de secciones.", "en": "Each hobby home no longer shows the section menu twice."}},
  {"type": "FIXED", "text": {"es": "En el móvil, las pestañas de un hobby ya no tapan el título de la página.", "en": "On phones, a hobby''s tabs no longer cover the page title."}}
]'::jsonb, true);
