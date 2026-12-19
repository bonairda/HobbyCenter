-- 0.27.19 (ADR-160 a ADR-169): mejoras de la primera prueba con una persona que no conocía la app

-- Secciones principales de cada hobby, que elige la administración (ADR-164); null = sin decidir
ALTER TABLE hobby_menu_overrides ADD COLUMN is_primary boolean;

-- Historias paralelas, OVA y especiales: una relación más entre items
ALTER TABLE item_relations DROP CONSTRAINT IF EXISTS item_relations_relation_type_check;
ALTER TABLE item_relations ADD CONSTRAINT item_relations_relation_type_check
    CHECK (relation_type IN ('PART_OF', 'EXPANSION_OF', 'SEQUEL_OF', 'VARIANT_OF', 'CONTAINS', 'ADAPTATION_OF',
                             'SIDE_STORY_OF'));

-- AniList trae ahora precuelas, secuelas, obra original y adaptaciones: se vuelve a pedir todo (ADR-138)
UPDATE external_references
SET checksum = NULL
WHERE integration_id IN (SELECT id FROM integrations WHERE code = 'ANILIST');
UPDATE integrations SET last_sync_at = NULL WHERE code = 'ANILIST';

-- Cartas: precio en Cardmarket, la tendencia y el más bajo (ADR-162). Se vuelve a pedir todo a las
-- fuentes de cartas para rellenarlo (ADR-138)
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), t.current_schema_id, a.key, a.label::jsonb, 'MONEY', '[]'::jsonb, '{}'::jsonb, false, false, a.sort_order, 'general'
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
CROSS JOIN (VALUES
  ('marketPrice', '{"es": "Precio en Cardmarket", "en": "Cardmarket price"}', 14),
  ('marketPriceLow', '{"es": "Desde (Cardmarket)", "en": "From (Cardmarket)"}', 15)
) AS a(key, label, sort_order)
WHERE h.slug = 'tcg' AND t.code = 'CARD' AND t.current_schema_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = a.key);
UPDATE external_references
SET checksum = NULL
WHERE integration_id IN (SELECT id FROM integrations WHERE code IN ('TCGDEX', 'SCRYFALL', 'YGOPRODECK'));
UPDATE integrations SET last_sync_at = NULL WHERE code IN ('TCGDEX', 'SCRYFALL', 'YGOPRODECK');

-- Estados de seguimiento según el tipo (ADR-163): en anime y manga, «Viendo»/«Visto» y «Leyendo»/«Leído»
UPDATE hobby_modules m
SET config = jsonb_set(m.config, '{states}', (
    SELECT jsonb_agg(CASE e.s ->> 'code'
                         WHEN 'IN_PROGRESS' THEN e.s || '{"labels": {"ANIME": {"es": "Viendo", "en": "Watching"}, "MANGA": {"es": "Leyendo", "en": "Reading"}}}'::jsonb
                         WHEN 'COMPLETED' THEN e.s || '{"labels": {"ANIME": {"es": "Visto", "en": "Watched"}, "MANGA": {"es": "Leído", "en": "Read"}}}'::jsonb
                         ELSE e.s END ORDER BY e.ord)
    FROM jsonb_array_elements(m.config -> 'states') WITH ORDINALITY AS e(s, ord)))
FROM hobbies h
WHERE h.id = m.hobby_id AND h.slug = 'anime-manga' AND m.module_code = 'TRACKING'
  AND jsonb_typeof(m.config -> 'states') = 'array';

-- Los juegos traen sus DLC y expansiones y se enlazan en cualquier orden (ADR-166): se vuelve a pedir IGDB
UPDATE external_references
SET checksum = NULL
WHERE integration_id IN (SELECT id FROM integrations WHERE code = 'IGDB');
UPDATE integrations SET last_sync_at = NULL WHERE code = 'IGDB';

-- Donar a la lista de otra persona algo de la propia colección (ADR-168): pendiente hasta que se
-- recibe; si se cancela, quien la daba dice si aún la tiene (still_has)
CREATE TABLE list_donations
(
    id           uuid PRIMARY KEY     DEFAULT gen_random_uuid(),
    list_id      uuid        NOT NULL REFERENCES user_lists (id) ON DELETE CASCADE,
    item_id      uuid        NOT NULL,
    donor_id     uuid        NOT NULL,
    recipient_id uuid        NOT NULL,
    status       varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'RECEIVED', 'CANCELLED')),
    cancelled_by uuid,
    still_has    boolean,
    created_at   timestamptz NOT NULL DEFAULT now(),
    resolved_at  timestamptz,
    CHECK (donor_id <> recipient_id)
);
CREATE INDEX list_donations_list_idx ON list_donations (list_id, created_at DESC);
CREATE INDEX list_donations_people_idx ON list_donations (donor_id, recipient_id);
-- Una sola pendiente por persona, lista e item
CREATE UNIQUE INDEX list_donations_open_idx ON list_donations (list_id, item_id, donor_id) WHERE status = 'PENDING';

INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('DONATION_OFFERED', '{"es": "{actor} te da «{title}» para tu lista «{list}»", "en": "{actor} is giving you \"{title}\" for your list \"{list}\""}',
        '{"es": "Cuando te llegue, confírmalo en la lista y entrará en tu colección.", "en": "Once it arrives, confirm it in the list and it will go into your collection."}'),
       ('DONATION_RECEIVED', '{"es": "{actor} ya tiene «{title}»: ¡gracias!", "en": "{actor} has received \"{title}\": thank you!"}',
        '{"es": "Ha confirmado que le ha llegado.", "en": "They confirmed it arrived."}'),
       ('DONATION_CANCELLED', '{"es": "Se ha cancelado tu donación de «{title}»", "en": "Your donation of \"{title}\" was cancelled"}',
        '{"es": "¿Aún la tienes? Dilo en la lista y vuelve a tu colección.", "en": "Do you still have it? Say so in the list and it goes back into your collection."}');

-- Películas: «En pausa» solo tiene sentido en las series (ADR-169)
UPDATE hobby_modules m
SET config = jsonb_set(m.config, '{states}', (
    SELECT jsonb_agg(CASE WHEN e.s ->> 'code' = 'ON_HOLD' AND NOT e.s ? 'types'
                          THEN e.s || '{"types": ["SERIES"]}'::jsonb ELSE e.s END ORDER BY e.ord)
    FROM jsonb_array_elements(m.config -> 'states') WITH ORDINALITY AS e(s, ord)))
FROM hobbies h
WHERE h.id = m.hobby_id AND h.slug = 'screen' AND m.module_code = 'TRACKING'
  AND jsonb_typeof(m.config -> 'states') = 'array'
  AND EXISTS (SELECT 1 FROM content_types t WHERE t.hobby_id = h.id AND t.code = 'SERIES');

-- Interfaz más sencilla (ADR-169): lo de cada día a mano y lo técnico en «Más opciones»
-- Mensajes y avisos ya están en la barra de arriba
UPDATE menu_items SET visible = false, updated_at = now()
WHERE scope = 'USER' AND route IN ('/messages', '/notifications');
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES ('6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f53', 'USER', 'AUTHENTICATED',
        '{"es": "Más opciones", "en": "More options"}', 'more_horiz', '#more', 80);
UPDATE menu_items SET parent_id = '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f53', updated_at = now()
WHERE scope = 'USER' AND route IN ('/proposals', '/dashboards', '/admin');
-- Las novedades de cada versión, también ahí y no en el menú principal
UPDATE menu_items SET scope = 'USER', parent_id = '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f53', sort_order = 90,
                      updated_at = now()
WHERE scope = 'MAIN' AND route = '/changelog';
-- Crear una tienda, con lo de comprar y vender
INSERT INTO menu_items (id, parent_id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f52', 'USER', 'AUTHENTICATED',
        '{"es": "Crear una tienda", "en": "Create a shop"}', 'add_business', '/shop/new', 90);
-- Mis listas, en el menú principal: quien probó la app no las encontraba
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'AUTHENTICATED', '{"es": "Mis listas", "en": "My lists"}', 'list', '/lists', 12);

-- Textos sin dar por hecho el género de quien lee (ADR-161)
UPDATE notification_templates
SET title_i18n = '{"es": "¡Te damos la bienvenida a Premium!", "en": "Welcome to Premium!"}'
WHERE code = 'PREMIUM_STARTED' AND title_i18n ->> 'es' = '¡Bienvenido a Premium!';

-- En videojuegos, «Mis sets» mezclaba el juego con mods y extras: se oculta (lo relacionado sale en
-- la ficha de cada juego). Se puede volver a enseñar en la administración del menú.
INSERT INTO hobby_menu_overrides (hobby_id, menu_item_id, visible, updated_at)
SELECT h.id, m.id, false, now()
FROM hobbies h
         JOIN menu_items m ON m.scope = 'HOBBY' AND m.route = '/h/:hobby/sets'
WHERE h.slug = 'gaming'
ON CONFLICT (hobby_id, menu_item_id) DO UPDATE SET visible = false, updated_at = now();

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.19', DATE '2026-12-19', '{"es": "Listas que se encuentran, MyAnimeList entero y marcar de un toque", "en": "Lists you can find, all of MyAnimeList and one-tap tracking"}', '[
  {"type": "NEW", "text": {"es": "Guarda en Mis listas la lista que te pasan con un enlace, y mira las listas públicas de la gente que sigues.", "en": "Save to My lists a list someone sends you by link, and browse the public lists of the people you follow."}},
  {"type": "NEW", "text": {"es": "Marca de un toque desde la portada si algo lo estás viendo, lo has terminado o lo tienes pendiente.", "en": "Mark from the cover with one tap whether you are watching something, have finished it or have it planned."}},
  {"type": "NEW", "text": {"es": "En anime y manga, la ficha enseña precuelas, secuelas, la obra original, adaptaciones y OVA.", "en": "In anime and manga, each page shows prequels, sequels, the original work, adaptations and OVAs."}},
  {"type": "NEW", "text": {"es": "Cada carta enseña su precio en Cardmarket: por cuánto suele venderse y desde cuánto la encuentras.", "en": "Each card shows its Cardmarket price: what it usually sells for and the lowest price you can find it at."}},
  {"type": "IMPROVED", "text": {"es": "En «Lanzamientos», las cartas de un mismo set salen juntas en vez de una a una.", "en": "In \"Releases\", cards from the same set are shown together instead of one by one."}},
  {"type": "NEW", "text": {"es": "Dona cartas a la lista de otra persona: quedan pendientes hasta que confirma que le han llegado, y si se cancela decides si vuelven a tu colección.", "en": "Give cards to someone else''s list: they stay pending until they confirm they arrived, and if it is cancelled you decide whether they go back into your collection."}},
  {"type": "NEW", "text": {"es": "Cada hobby tiene su buscador siempre a mano, y al entrar te ofrece traer tus datos de las webs que ya usas.", "en": "Each hobby has its own search box always at hand, and offers to bring your data from the sites you already use."}},
  {"type": "IMPROVED", "text": {"es": "Los juegos traen sus DLC y expansiones, enlazados con ellos.", "en": "Games bring their DLC and expansions, linked to them."}},
  {"type": "IMPROVED", "text": {"es": "Cada tipo tiene sus estados: un anime se está «viendo» y un manga se está «leyendo».", "en": "Each type has its own states: an anime is being \"watched\" and a manga \"read\"."}},
  {"type": "IMPROVED", "text": {"es": "Menús más cortos: lo de cada día a mano y lo demás en «Más opciones». Tus listas, en el menú principal.", "en": "Shorter menus: everyday things at hand and the rest under \"More options\". Your lists, in the main menu."}},
  {"type": "IMPROVED", "text": {"es": "Un solo buscador: dentro de un hobby busca en él, y con un toque buscas en todo.", "en": "One search box: inside a hobby it searches there, and one tap searches everywhere."}},
  {"type": "IMPROVED", "text": {"es": "Los botones responden al pulsarlos y una barra arriba avisa mientras se guarda.", "en": "Buttons respond when pressed and a bar at the top shows while something is saving."}},
  {"type": "FIXED", "text": {"es": "El fichero de MyAnimeList ya trae todo tu anime y manga, también lo que aún no estaba en HobbyCenter.", "en": "The MyAnimeList file now brings all your anime and manga, including what was not in HobbyCenter yet."}},
  {"type": "FIXED", "text": {"es": "El enlace de una lista pública se abre aunque el perfil de quien la hizo sea privado.", "en": "A public list link now opens even if its creator has a private profile."}},
  {"type": "IMPROVED", "text": {"es": "Textos que no dan por hecho si eres chico o chica, y los botones de «Lo tengo» y «Lo quiero» del principio, con iconos.", "en": "Texts no longer assume your gender, and the \"I have it\" and \"I want it\" buttons at the start now use icons."}},
  {"type": "IMPROVED", "text": {"es": "Un aspecto propio: barras de cristal, botones con color, cada hobby con el suyo y pantallas y tarjetas que llegan con una animación corta (se apaga con «Movimiento reducido»).", "en": "A look of its own: glass bars, coloured buttons, each hobby in its own colour, and screens and cards that arrive with a short animation (turn it off with \"Reduced motion\")."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil, filtros, cabeceras y cifras ordenados sin apretarse, las pestañas del hobby siempre a mano y sus secciones como accesos de cuatro en fila.", "en": "On mobile, filters, headers and figures are laid out without crowding, the hobby tabs stay at hand and its sections show as a four-across launcher."}}
]'::jsonb, true);
