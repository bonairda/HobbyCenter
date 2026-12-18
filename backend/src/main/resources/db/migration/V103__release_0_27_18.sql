-- 0.27.18 (ADR-159, ADR-160): mejoras de la primera prueba con una persona que no conocía la app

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

-- Textos sin dar por hecho el género de quien lee (ADR-160)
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
('0.27.18', DATE '2026-12-18', '{"es": "Listas que se encuentran, MyAnimeList entero y marcar de un toque", "en": "Lists you can find, all of MyAnimeList and one-tap tracking"}', '[
  {"type": "NEW", "text": {"es": "Guarda en Mis listas la lista que te pasan con un enlace, y mira las listas públicas de la gente que sigues.", "en": "Save to My lists a list someone sends you by link, and browse the public lists of the people you follow."}},
  {"type": "NEW", "text": {"es": "Marca de un toque desde la portada si algo lo estás viendo, lo has terminado o lo tienes pendiente.", "en": "Mark from the cover with one tap whether you are watching something, have finished it or have it planned."}},
  {"type": "NEW", "text": {"es": "En anime y manga, la ficha enseña precuelas, secuelas, la obra original, adaptaciones y OVA.", "en": "In anime and manga, each page shows prequels, sequels, the original work, adaptations and OVAs."}},
  {"type": "FIXED", "text": {"es": "El fichero de MyAnimeList ya trae todo tu anime y manga, también lo que aún no estaba en HobbyCenter.", "en": "The MyAnimeList file now brings all your anime and manga, including what was not in HobbyCenter yet."}},
  {"type": "FIXED", "text": {"es": "El enlace de una lista pública se abre aunque el perfil de quien la hizo sea privado.", "en": "A public list link now opens even if its creator has a private profile."}},
  {"type": "IMPROVED", "text": {"es": "Textos que no dan por hecho si eres chico o chica, y los botones de «Lo tengo» y «Lo quiero» del principio, con iconos.", "en": "Texts no longer assume your gender, and the \"I have it\" and \"I want it\" buttons at the start now use icons."}}
]'::jsonb, true);
