-- Fase 13 · Hobbies adicionales: Anime y manga (AniList), TCG (Scryfall), LEGO (Rebrickable),
-- Libros (Open Library), Series y películas (TMDB) y Warhammer (catálogo manual).
-- Solo datos: ningún cambio de esquema (criterio de aceptación de la fase, ADR-050).
-- Ids fijos como en V10 para que todos los entornos tengan la misma configuración; después
-- se administran desde /admin. Las integraciones nacen inactivas.
-- Generado con un script (opciones y mapping en JSON); editar con cuidado.

-- Anime y manga ---------------------------------------------------------
INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000801', 'anime-manga', '{"es": "Anime y manga", "en": "Anime & manga"}',
        '{"es": "Series, películas y mangas: lo que ves, lo que lees y lo que tienes en la estantería.", "en": "Series, films and manga: what you watch, what you read and what is on your shelf."}',
        'animation', '#e91e63', 'ACTIVE', 1);
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000801', 'COLLECTION', true, '{}'),
       ('01900000-0000-7000-8000-000000000801', 'WISHLIST', true, '{}'),
       ('01900000-0000-7000-8000-000000000801', 'LISTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000801', 'TRACKING', true, '{"states": [{"code": "IN_PROGRESS", "label": {"es": "En curso", "en": "In progress"}}, {"code": "PLANNED", "label": {"es": "Pendiente", "en": "Planned"}}, {"code": "ON_HOLD", "label": {"es": "En pausa", "en": "On hold"}}, {"code": "COMPLETED", "label": {"es": "Completado", "en": "Completed"}}, {"code": "DROPPED", "label": {"es": "Abandonado", "en": "Dropped"}}]}'),
       ('01900000-0000-7000-8000-000000000801', 'REVIEWS', true, '{}'),
       ('01900000-0000-7000-8000-000000000801', 'STATISTICS', true, '{}'),
       ('01900000-0000-7000-8000-000000000801', 'ACHIEVEMENTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000801', 'COMMUNITY', true, '{}'),
       ('01900000-0000-7000-8000-000000000801', 'NEWS', true, '{}');
INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000802', '01900000-0000-7000-8000-000000000801', 'ANIME', '{"es": "Anime", "en": "Anime"}', 'live_tv', true, true, 0),
       ('01900000-0000-7000-8000-000000000803', '01900000-0000-7000-8000-000000000801', 'MANGA', '{"es": "Manga", "en": "Manga"}', 'auto_stories', true, true, 1);
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000812', '01900000-0000-7000-8000-000000000802', 1, 'PUBLISHED', now()),
       ('01900000-0000-7000-8000-000000000813', '01900000-0000-7000-8000-000000000803', 1, 'PUBLISHED', now());
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000812' WHERE id = '01900000-0000-7000-8000-000000000802';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000812', 'format', '{"es": "Formato", "en": "Format"}', 'ENUM', '[{"value": "TV", "label": {"es": "Serie de TV", "en": "TV series"}}, {"value": "TV_SHORT", "label": {"es": "Serie corta", "en": "TV short"}}, {"value": "MOVIE", "label": {"es": "Película", "en": "Movie"}}, {"value": "SPECIAL", "label": {"es": "Especial", "en": "Special"}}, {"value": "OVA", "label": {"es": "OVA", "en": "OVA"}}, {"value": "ONA", "label": {"es": "ONA", "en": "ONA"}}, {"value": "MUSIC", "label": {"es": "Vídeo musical", "en": "Music video"}}]', '{}', false, true, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000812', 'episodes', '{"es": "Episodios", "en": "Episodes"}', 'INTEGER', '[]', '{"min": 0, "max": 10000}', false, false, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000812', 'status', '{"es": "Estado", "en": "Status"}', 'ENUM', '[{"value": "FINISHED", "label": {"es": "Finalizado", "en": "Finished"}}, {"value": "RELEASING", "label": {"es": "En emisión / publicación", "en": "Releasing"}}, {"value": "NOT_YET_RELEASED", "label": {"es": "Anunciado", "en": "Not yet released"}}, {"value": "CANCELLED", "label": {"es": "Cancelado", "en": "Cancelled"}}, {"value": "HIATUS", "label": {"es": "En pausa", "en": "Hiatus"}}]', '{}', false, true, 2, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000812', 'genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '[{"value": "ACTION", "label": {"es": "Acción", "en": "Action"}}, {"value": "ADVENTURE", "label": {"es": "Aventura", "en": "Adventure"}}, {"value": "COMEDY", "label": {"es": "Comedia", "en": "Comedy"}}, {"value": "DRAMA", "label": {"es": "Drama", "en": "Drama"}}, {"value": "ECCHI", "label": {"es": "Ecchi", "en": "Ecchi"}}, {"value": "FANTASY", "label": {"es": "Fantasía", "en": "Fantasy"}}, {"value": "HORROR", "label": {"es": "Terror", "en": "Horror"}}, {"value": "MAHOU_SHOUJO", "label": {"es": "Mahō shōjo", "en": "Mahou shoujo"}}, {"value": "MECHA", "label": {"es": "Mecha", "en": "Mecha"}}, {"value": "MUSIC", "label": {"es": "Música", "en": "Music"}}, {"value": "MYSTERY", "label": {"es": "Misterio", "en": "Mystery"}}, {"value": "PSYCHOLOGICAL", "label": {"es": "Psicológico", "en": "Psychological"}}, {"value": "ROMANCE", "label": {"es": "Romance", "en": "Romance"}}, {"value": "SCI_FI", "label": {"es": "Ciencia ficción", "en": "Sci-fi"}}, {"value": "SLICE_OF_LIFE", "label": {"es": "Recuentos de la vida", "en": "Slice of life"}}, {"value": "SPORTS", "label": {"es": "Deportes", "en": "Sports"}}, {"value": "SUPERNATURAL", "label": {"es": "Sobrenatural", "en": "Supernatural"}}, {"value": "THRILLER", "label": {"es": "Thriller", "en": "Thriller"}}]', '{}', true, true, 3, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000812', 'studio', '{"es": "Estudio", "en": "Studio"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 4, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000812', 'originalTitle', '{"es": "Título original", "en": "Original title"}', 'STRING', '[]', '{"maxLength": 300}', true, false, 5, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000812', 'score', '{"es": "Puntuación (AniList)", "en": "Score (AniList)"}', 'INTEGER', '[]', '{"min": 0, "max": 100}', false, false, 6, 'general');
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000813' WHERE id = '01900000-0000-7000-8000-000000000803';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'format', '{"es": "Formato", "en": "Format"}', 'ENUM', '[{"value": "MANGA", "label": {"es": "Manga", "en": "Manga"}}, {"value": "NOVEL", "label": {"es": "Novela ligera", "en": "Light novel"}}, {"value": "ONE_SHOT", "label": {"es": "One shot", "en": "One shot"}}]', '{}', false, true, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'chapters', '{"es": "Capítulos", "en": "Chapters"}', 'INTEGER', '[]', '{"min": 0, "max": 100000}', false, false, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'volumes', '{"es": "Tomos", "en": "Volumes"}', 'INTEGER', '[]', '{"min": 0, "max": 1000}', false, false, 2, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'status', '{"es": "Estado", "en": "Status"}', 'ENUM', '[{"value": "FINISHED", "label": {"es": "Finalizado", "en": "Finished"}}, {"value": "RELEASING", "label": {"es": "En emisión / publicación", "en": "Releasing"}}, {"value": "NOT_YET_RELEASED", "label": {"es": "Anunciado", "en": "Not yet released"}}, {"value": "CANCELLED", "label": {"es": "Cancelado", "en": "Cancelled"}}, {"value": "HIATUS", "label": {"es": "En pausa", "en": "Hiatus"}}]', '{}', false, true, 3, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '[{"value": "ACTION", "label": {"es": "Acción", "en": "Action"}}, {"value": "ADVENTURE", "label": {"es": "Aventura", "en": "Adventure"}}, {"value": "COMEDY", "label": {"es": "Comedia", "en": "Comedy"}}, {"value": "DRAMA", "label": {"es": "Drama", "en": "Drama"}}, {"value": "ECCHI", "label": {"es": "Ecchi", "en": "Ecchi"}}, {"value": "FANTASY", "label": {"es": "Fantasía", "en": "Fantasy"}}, {"value": "HORROR", "label": {"es": "Terror", "en": "Horror"}}, {"value": "MAHOU_SHOUJO", "label": {"es": "Mahō shōjo", "en": "Mahou shoujo"}}, {"value": "MECHA", "label": {"es": "Mecha", "en": "Mecha"}}, {"value": "MUSIC", "label": {"es": "Música", "en": "Music"}}, {"value": "MYSTERY", "label": {"es": "Misterio", "en": "Mystery"}}, {"value": "PSYCHOLOGICAL", "label": {"es": "Psicológico", "en": "Psychological"}}, {"value": "ROMANCE", "label": {"es": "Romance", "en": "Romance"}}, {"value": "SCI_FI", "label": {"es": "Ciencia ficción", "en": "Sci-fi"}}, {"value": "SLICE_OF_LIFE", "label": {"es": "Recuentos de la vida", "en": "Slice of life"}}, {"value": "SPORTS", "label": {"es": "Deportes", "en": "Sports"}}, {"value": "SUPERNATURAL", "label": {"es": "Sobrenatural", "en": "Supernatural"}}, {"value": "THRILLER", "label": {"es": "Thriller", "en": "Thriller"}}]', '{}', true, true, 4, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'author', '{"es": "Autor", "en": "Author"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 5, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'originalTitle', '{"es": "Título original", "en": "Original title"}', 'STRING', '[]', '{"maxLength": 300}', true, false, 6, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000813', 'score', '{"es": "Puntuación (AniList)", "en": "Score (AniList)"}', 'INTEGER', '[]', '{"min": 0, "max": 100}', false, false, 7, 'general');
INSERT INTO integrations (id, code, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
VALUES ('01900000-0000-7000-8000-000000000821', 'ANILIST', 'AniList', '01900000-0000-7000-8000-000000000801', '01900000-0000-7000-8000-000000000802',
        '{"mangaType": "MANGA", "genres": {"Action": "ACTION", "Adventure": "ADVENTURE", "Comedy": "COMEDY", "Drama": "DRAMA", "Ecchi": "ECCHI", "Fantasy": "FANTASY", "Horror": "HORROR", "Mahou Shoujo": "MAHOU_SHOUJO", "Mecha": "MECHA", "Music": "MUSIC", "Mystery": "MYSTERY", "Psychological": "PSYCHOLOGICAL", "Romance": "ROMANCE", "Sci-Fi": "SCI_FI", "Slice of Life": "SLICE_OF_LIFE", "Sports": "SPORTS", "Supernatural": "SUPERNATURAL", "Thriller": "THRILLER"}}', false, '0 30 4 * * *');

-- Juegos de cartas coleccionables ---------------------------------------
INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000901', 'tcg', '{"es": "Juegos de cartas coleccionables", "en": "Trading card games"}',
        '{"es": "Magic, Pokémon y otros TCG: tus cartas, tus mazos pendientes y lo que buscas.", "en": "Magic, Pokémon and other TCGs: your cards and the ones you are looking for."}',
        'style', '#6d4c41', 'ACTIVE', 2);
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000901', 'COLLECTION', true, '{}'),
       ('01900000-0000-7000-8000-000000000901', 'WISHLIST', true, '{}'),
       ('01900000-0000-7000-8000-000000000901', 'LISTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000901', 'REVIEWS', true, '{}'),
       ('01900000-0000-7000-8000-000000000901', 'STATISTICS', true, '{}'),
       ('01900000-0000-7000-8000-000000000901', 'ACHIEVEMENTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000901', 'COMMUNITY', true, '{}'),
       ('01900000-0000-7000-8000-000000000901', 'NEWS', true, '{}');
INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000902', '01900000-0000-7000-8000-000000000901', 'CARD', '{"es": "Carta", "en": "Card"}', 'style', true, false, 0);
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000912', '01900000-0000-7000-8000-000000000902', 1, 'PUBLISHED', now());
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000912' WHERE id = '01900000-0000-7000-8000-000000000902';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'game', '{"es": "Juego", "en": "Game"}', 'ENUM', '[{"value": "MAGIC", "label": {"es": "Magic: The Gathering", "en": "Magic: The Gathering"}}, {"value": "POKEMON", "label": {"es": "Pokémon", "en": "Pokémon"}}, {"value": "YUGIOH", "label": {"es": "Yu-Gi-Oh!", "en": "Yu-Gi-Oh!"}}, {"value": "LORCANA", "label": {"es": "Disney Lorcana", "en": "Disney Lorcana"}}, {"value": "ONE_PIECE", "label": {"es": "One Piece", "en": "One Piece"}}, {"value": "OTHER", "label": {"es": "Otro", "en": "Other"}}]', '{}', false, true, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'set', '{"es": "Edición", "en": "Set"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'setCode', '{"es": "Código de edición", "en": "Set code"}', 'STRING', '[]', '{"maxLength": 10}', true, false, 2, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'collectorNumber', '{"es": "Número", "en": "Collector number"}', 'STRING', '[]', '{"maxLength": 20}', false, false, 3, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'rarity', '{"es": "Rareza", "en": "Rarity"}', 'ENUM', '[{"value": "COMMON", "label": {"es": "Común", "en": "Common"}}, {"value": "UNCOMMON", "label": {"es": "Infrecuente", "en": "Uncommon"}}, {"value": "RARE", "label": {"es": "Rara", "en": "Rare"}}, {"value": "MYTHIC", "label": {"es": "Mítica", "en": "Mythic"}}, {"value": "SPECIAL", "label": {"es": "Especial", "en": "Special"}}, {"value": "BONUS", "label": {"es": "Bonus", "en": "Bonus"}}]', '{}', false, true, 4, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'colors', '{"es": "Colores", "en": "Colors"}', 'MULTI_ENUM', '[{"value": "W", "label": {"es": "Blanco", "en": "White"}}, {"value": "U", "label": {"es": "Azul", "en": "Blue"}}, {"value": "B", "label": {"es": "Negro", "en": "Black"}}, {"value": "R", "label": {"es": "Rojo", "en": "Red"}}, {"value": "G", "label": {"es": "Verde", "en": "Green"}}]', '{}', false, true, 5, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'manaCost', '{"es": "Coste", "en": "Cost"}', 'STRING', '[]', '{"maxLength": 100}', false, false, 6, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'cardType', '{"es": "Tipo", "en": "Type"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 7, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000912', 'artist', '{"es": "Ilustrador", "en": "Artist"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 8, 'credits');
INSERT INTO integrations (id, code, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
VALUES ('01900000-0000-7000-8000-000000000921', 'SCRYFALL', 'Scryfall (Magic)', '01900000-0000-7000-8000-000000000901', '01900000-0000-7000-8000-000000000902',
        '{}', false, NULL);

-- LEGO ------------------------------------------------------------------
INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000a01', 'lego', '{"es": "LEGO", "en": "LEGO"}',
        '{"es": "Tus sets de LEGO: los que tienes, los que quieres y los que estás montando.", "en": "Your LEGO sets: the ones you own, want and are building."}',
        'toys', '#f9a825', 'ACTIVE', 3);
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000a01', 'COLLECTION', true, '{}'),
       ('01900000-0000-7000-8000-000000000a01', 'WISHLIST', true, '{}'),
       ('01900000-0000-7000-8000-000000000a01', 'LISTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000a01', 'TRACKING', true, '{"states": [{"code": "SEALED", "label": {"es": "Sin abrir", "en": "Sealed"}}, {"code": "BUILDING", "label": {"es": "Montando", "en": "Building"}}, {"code": "COMPLETED", "label": {"es": "Montado", "en": "Built"}}, {"code": "DISASSEMBLED", "label": {"es": "Desmontado", "en": "Disassembled"}}]}'),
       ('01900000-0000-7000-8000-000000000a01', 'REVIEWS', true, '{}'),
       ('01900000-0000-7000-8000-000000000a01', 'STATISTICS', true, '{}'),
       ('01900000-0000-7000-8000-000000000a01', 'ACHIEVEMENTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000a01', 'COMMUNITY', true, '{}'),
       ('01900000-0000-7000-8000-000000000a01', 'NEWS', true, '{}');
INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000a02', '01900000-0000-7000-8000-000000000a01', 'SET', '{"es": "Set", "en": "Set"}', 'toys', true, true, 0);
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000a12', '01900000-0000-7000-8000-000000000a02', 1, 'PUBLISHED', now());
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000a12' WHERE id = '01900000-0000-7000-8000-000000000a02';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000a12', 'setNumber', '{"es": "Número de set", "en": "Set number"}', 'STRING', '[]', '{"maxLength": 40}', true, false, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000a12', 'theme', '{"es": "Tema", "en": "Theme"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000a12', 'year', '{"es": "Año", "en": "Year"}', 'INTEGER', '[]', '{"min": 1949, "max": 2100}', false, true, 2, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000a12', 'pieces', '{"es": "Piezas", "en": "Pieces"}', 'INTEGER', '[]', '{"min": 0, "max": 20000}', false, true, 3, 'general');
INSERT INTO integrations (id, code, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
VALUES ('01900000-0000-7000-8000-000000000a21', 'REBRICKABLE', 'Rebrickable', '01900000-0000-7000-8000-000000000a01', '01900000-0000-7000-8000-000000000a02',
        '{}', false, '0 0 5 * * MON');

-- Libros ----------------------------------------------------------------
INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000b01', 'books', '{"es": "Libros", "en": "Books"}',
        '{"es": "Tu biblioteca: lo que has leído, lo que estás leyendo y lo que quieres leer.", "en": "Your library: what you have read, are reading and want to read."}',
        'menu_book', '#2e7d32', 'ACTIVE', 4);
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000b01', 'COLLECTION', true, '{}'),
       ('01900000-0000-7000-8000-000000000b01', 'WISHLIST', true, '{}'),
       ('01900000-0000-7000-8000-000000000b01', 'LISTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000b01', 'TRACKING', true, '{"states": [{"code": "READING", "label": {"es": "Leyendo", "en": "Reading"}}, {"code": "PLANNED", "label": {"es": "Pendiente", "en": "Planned"}}, {"code": "ON_HOLD", "label": {"es": "En pausa", "en": "On hold"}}, {"code": "COMPLETED", "label": {"es": "Leído", "en": "Read"}}, {"code": "DROPPED", "label": {"es": "Abandonado", "en": "Dropped"}}]}'),
       ('01900000-0000-7000-8000-000000000b01', 'REVIEWS', true, '{}'),
       ('01900000-0000-7000-8000-000000000b01', 'STATISTICS', true, '{}'),
       ('01900000-0000-7000-8000-000000000b01', 'ACHIEVEMENTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000b01', 'COMMUNITY', true, '{}'),
       ('01900000-0000-7000-8000-000000000b01', 'NEWS', true, '{}');
INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000b02', '01900000-0000-7000-8000-000000000b01', 'BOOK', '{"es": "Libro", "en": "Book"}', 'menu_book', true, true, 0);
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000b12', '01900000-0000-7000-8000-000000000b02', 1, 'PUBLISHED', now());
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000b12' WHERE id = '01900000-0000-7000-8000-000000000b02';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000b12', 'authors', '{"es": "Autores", "en": "Authors"}', 'STRING', '[]', '{"maxLength": 300}', true, false, 0, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000b12', 'year', '{"es": "Primera publicación", "en": "First published"}', 'INTEGER', '[]', '{"min": -3000, "max": 2100}', false, true, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000b12', 'pages', '{"es": "Páginas", "en": "Pages"}', 'INTEGER', '[]', '{"min": 1, "max": 20000}', false, false, 2, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000b12', 'isbn', '{"es": "ISBN", "en": "ISBN"}', 'STRING', '[]', '{"maxLength": 20}', true, false, 3, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000b12', 'publisher', '{"es": "Editorial", "en": "Publisher"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 4, 'credits');
INSERT INTO integrations (id, code, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
VALUES ('01900000-0000-7000-8000-000000000b21', 'OPENLIBRARY', 'Open Library', '01900000-0000-7000-8000-000000000b01', '01900000-0000-7000-8000-000000000b02',
        '{}', false, NULL);

-- Series y películas ----------------------------------------------------
INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000c01', 'screen', '{"es": "Series y películas", "en": "Series & films"}',
        '{"es": "Lo que estás viendo, lo que ya viste y lo que tienes pendiente.", "en": "What you are watching, have watched and want to watch."}',
        'movie', '#c62828', 'ACTIVE', 5);
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000c01', 'COLLECTION', true, '{}'),
       ('01900000-0000-7000-8000-000000000c01', 'WISHLIST', true, '{}'),
       ('01900000-0000-7000-8000-000000000c01', 'LISTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000c01', 'TRACKING', true, '{"states": [{"code": "WATCHING", "label": {"es": "Viendo", "en": "Watching"}}, {"code": "PLANNED", "label": {"es": "Pendiente", "en": "Planned"}}, {"code": "ON_HOLD", "label": {"es": "En pausa", "en": "On hold"}}, {"code": "COMPLETED", "label": {"es": "Visto", "en": "Watched"}}, {"code": "DROPPED", "label": {"es": "Abandonado", "en": "Dropped"}}]}'),
       ('01900000-0000-7000-8000-000000000c01', 'REVIEWS', true, '{}'),
       ('01900000-0000-7000-8000-000000000c01', 'STATISTICS', true, '{}'),
       ('01900000-0000-7000-8000-000000000c01', 'ACHIEVEMENTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000c01', 'COMMUNITY', true, '{}'),
       ('01900000-0000-7000-8000-000000000c01', 'NEWS', true, '{}');
INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000c02', '01900000-0000-7000-8000-000000000c01', 'MOVIE', '{"es": "Película", "en": "Movie"}', 'movie', true, true, 0),
       ('01900000-0000-7000-8000-000000000c03', '01900000-0000-7000-8000-000000000c01', 'SERIES', '{"es": "Serie", "en": "Series"}', 'live_tv', true, true, 1);
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000c12', '01900000-0000-7000-8000-000000000c02', 1, 'PUBLISHED', now()),
       ('01900000-0000-7000-8000-000000000c13', '01900000-0000-7000-8000-000000000c03', 1, 'PUBLISHED', now());
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000c12' WHERE id = '01900000-0000-7000-8000-000000000c02';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000c12', 'genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '[{"value": "ACTION", "label": {"es": "Acción", "en": "Action"}}, {"value": "ADVENTURE", "label": {"es": "Aventura", "en": "Adventure"}}, {"value": "ANIMATION", "label": {"es": "Animación", "en": "Animation"}}, {"value": "COMEDY", "label": {"es": "Comedia", "en": "Comedy"}}, {"value": "CRIME", "label": {"es": "Crimen", "en": "Crime"}}, {"value": "DOCUMENTARY", "label": {"es": "Documental", "en": "Documentary"}}, {"value": "DRAMA", "label": {"es": "Drama", "en": "Drama"}}, {"value": "FAMILY", "label": {"es": "Familia", "en": "Family"}}, {"value": "FANTASY", "label": {"es": "Fantasía", "en": "Fantasy"}}, {"value": "HISTORY", "label": {"es": "Historia", "en": "History"}}, {"value": "HORROR", "label": {"es": "Terror", "en": "Horror"}}, {"value": "MUSIC", "label": {"es": "Música", "en": "Music"}}, {"value": "MYSTERY", "label": {"es": "Misterio", "en": "Mystery"}}, {"value": "ROMANCE", "label": {"es": "Romance", "en": "Romance"}}, {"value": "SCI_FI", "label": {"es": "Ciencia ficción", "en": "Sci-fi"}}, {"value": "THRILLER", "label": {"es": "Suspense", "en": "Thriller"}}, {"value": "WAR", "label": {"es": "Bélica", "en": "War"}}, {"value": "WESTERN", "label": {"es": "Western", "en": "Western"}}, {"value": "KIDS", "label": {"es": "Infantil", "en": "Kids"}}, {"value": "REALITY", "label": {"es": "Reality", "en": "Reality"}}, {"value": "TV_MOVIE", "label": {"es": "Película de TV", "en": "TV movie"}}]', '{}', true, true, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c12', 'runtime', '{"es": "Duración (min)", "en": "Runtime (min)"}', 'INTEGER', '[]', '{"min": 1, "max": 1000}', false, false, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c12', 'director', '{"es": "Dirección", "en": "Director"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 2, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c12', 'originalTitle', '{"es": "Título original", "en": "Original title"}', 'STRING', '[]', '{"maxLength": 300}', true, false, 3, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c12', 'rating', '{"es": "Valoración (TMDB)", "en": "Rating (TMDB)"}', 'INTEGER', '[]', '{"min": 0, "max": 100}', false, false, 4, 'general');
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000c13' WHERE id = '01900000-0000-7000-8000-000000000c03';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '[{"value": "ACTION", "label": {"es": "Acción", "en": "Action"}}, {"value": "ADVENTURE", "label": {"es": "Aventura", "en": "Adventure"}}, {"value": "ANIMATION", "label": {"es": "Animación", "en": "Animation"}}, {"value": "COMEDY", "label": {"es": "Comedia", "en": "Comedy"}}, {"value": "CRIME", "label": {"es": "Crimen", "en": "Crime"}}, {"value": "DOCUMENTARY", "label": {"es": "Documental", "en": "Documentary"}}, {"value": "DRAMA", "label": {"es": "Drama", "en": "Drama"}}, {"value": "FAMILY", "label": {"es": "Familia", "en": "Family"}}, {"value": "FANTASY", "label": {"es": "Fantasía", "en": "Fantasy"}}, {"value": "HISTORY", "label": {"es": "Historia", "en": "History"}}, {"value": "HORROR", "label": {"es": "Terror", "en": "Horror"}}, {"value": "MUSIC", "label": {"es": "Música", "en": "Music"}}, {"value": "MYSTERY", "label": {"es": "Misterio", "en": "Mystery"}}, {"value": "ROMANCE", "label": {"es": "Romance", "en": "Romance"}}, {"value": "SCI_FI", "label": {"es": "Ciencia ficción", "en": "Sci-fi"}}, {"value": "THRILLER", "label": {"es": "Suspense", "en": "Thriller"}}, {"value": "WAR", "label": {"es": "Bélica", "en": "War"}}, {"value": "WESTERN", "label": {"es": "Western", "en": "Western"}}, {"value": "KIDS", "label": {"es": "Infantil", "en": "Kids"}}, {"value": "REALITY", "label": {"es": "Reality", "en": "Reality"}}, {"value": "TV_MOVIE", "label": {"es": "Película de TV", "en": "TV movie"}}]', '{}', true, true, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'seasons', '{"es": "Temporadas", "en": "Seasons"}', 'INTEGER', '[]', '{"min": 0, "max": 500}', false, false, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'episodes', '{"es": "Episodios", "en": "Episodes"}', 'INTEGER', '[]', '{"min": 0, "max": 20000}', false, false, 2, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'status', '{"es": "Estado", "en": "Status"}', 'ENUM', '[{"value": "RETURNING", "label": {"es": "En emisión", "en": "Returning"}}, {"value": "ENDED", "label": {"es": "Finalizada", "en": "Ended"}}, {"value": "CANCELED", "label": {"es": "Cancelada", "en": "Canceled"}}, {"value": "IN_PRODUCTION", "label": {"es": "En producción", "en": "In production"}}, {"value": "PLANNED", "label": {"es": "Anunciada", "en": "Planned"}}, {"value": "PILOT", "label": {"es": "Piloto", "en": "Pilot"}}]', '{}', false, true, 3, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'creator', '{"es": "Creación", "en": "Created by"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 4, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'network', '{"es": "Cadena", "en": "Network"}', 'STRING', '[]', '{"maxLength": 200}', true, false, 5, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'originalTitle', '{"es": "Título original", "en": "Original title"}', 'STRING', '[]', '{"maxLength": 300}', true, false, 6, 'credits'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000c13', 'rating', '{"es": "Valoración (TMDB)", "en": "Rating (TMDB)"}', 'INTEGER', '[]', '{"min": 0, "max": 100}', false, false, 7, 'general');
INSERT INTO integrations (id, code, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
VALUES ('01900000-0000-7000-8000-000000000c21', 'TMDB', 'TMDB', '01900000-0000-7000-8000-000000000c01', '01900000-0000-7000-8000-000000000c02',
        '{"seriesType": "SERIES", "language": "es-ES", "genres": {"28": "ACTION", "12": "ADVENTURE", "16": "ANIMATION", "35": "COMEDY", "80": "CRIME", "99": "DOCUMENTARY", "18": "DRAMA", "10751": "FAMILY", "14": "FANTASY", "36": "HISTORY", "27": "HORROR", "10402": "MUSIC", "9648": "MYSTERY", "10749": "ROMANCE", "878": "SCI_FI", "10770": "TV_MOVIE", "53": "THRILLER", "10752": "WAR", "37": "WESTERN", "10759": "ACTION", "10762": "KIDS", "10764": "REALITY", "10765": "SCI_FI", "10768": "WAR"}, "seriesStatus": {"Returning Series": "RETURNING", "Ended": "ENDED", "Canceled": "CANCELED", "In Production": "IN_PRODUCTION", "Planned": "PLANNED", "Pilot": "PILOT"}}', false, '0 0 3 * * SUN');

-- Warhammer -------------------------------------------------------------
INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000d01', 'warhammer', '{"es": "Warhammer", "en": "Warhammer"}',
        '{"es": "Tu ejército: cajas por montar, miniaturas en la mesa de pintura y unidades terminadas.", "en": "Your army: kits to build, miniatures on the painting table and finished units."}',
        'shield', '#455a64', 'ACTIVE', 6);
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000d01', 'COLLECTION', true, '{}'),
       ('01900000-0000-7000-8000-000000000d01', 'WISHLIST', true, '{}'),
       ('01900000-0000-7000-8000-000000000d01', 'LISTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000d01', 'TRACKING', true, '{"states": [{"code": "UNBUILT", "label": {"es": "Sin montar", "en": "Unbuilt"}}, {"code": "BUILT", "label": {"es": "Montado", "en": "Built"}}, {"code": "PRIMED", "label": {"es": "Imprimado", "en": "Primed"}}, {"code": "PAINTING", "label": {"es": "Pintando", "en": "Painting"}}, {"code": "COMPLETED", "label": {"es": "Pintado", "en": "Painted"}}]}'),
       ('01900000-0000-7000-8000-000000000d01', 'REVIEWS', true, '{}'),
       ('01900000-0000-7000-8000-000000000d01', 'STATISTICS', true, '{}'),
       ('01900000-0000-7000-8000-000000000d01', 'ACHIEVEMENTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000d01', 'COMMUNITY', true, '{}'),
       ('01900000-0000-7000-8000-000000000d01', 'NEWS', true, '{}');
INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000d02', '01900000-0000-7000-8000-000000000d01', 'KIT', '{"es": "Caja / miniatura", "en": "Kit / miniature"}', 'shield', true, true, 0);
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000d12', '01900000-0000-7000-8000-000000000d02', 1, 'PUBLISHED', now());
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000d12' WHERE id = '01900000-0000-7000-8000-000000000d02';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000d12', 'system', '{"es": "Sistema", "en": "Game system"}', 'ENUM', '[{"value": "WH40K", "label": {"es": "Warhammer 40,000", "en": "Warhammer 40,000"}}, {"value": "AOS", "label": {"es": "Age of Sigmar", "en": "Age of Sigmar"}}, {"value": "HORUS_HERESY", "label": {"es": "The Horus Heresy", "en": "The Horus Heresy"}}, {"value": "KILL_TEAM", "label": {"es": "Kill Team", "en": "Kill Team"}}, {"value": "OLD_WORLD", "label": {"es": "The Old World", "en": "The Old World"}}, {"value": "NECROMUNDA", "label": {"es": "Necromunda", "en": "Necromunda"}}, {"value": "BLOOD_BOWL", "label": {"es": "Blood Bowl", "en": "Blood Bowl"}}, {"value": "MESBG", "label": {"es": "El Señor de los Anillos (MESBG)", "en": "Middle-earth (MESBG)"}}, {"value": "OTHER", "label": {"es": "Otro", "en": "Other"}}]', '{}', false, true, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000d12', 'faction', '{"es": "Facción", "en": "Faction"}', 'STRING', '[]', '{"maxLength": 100}', true, false, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000d12', 'models', '{"es": "Miniaturas", "en": "Models"}', 'INTEGER', '[]', '{"min": 1, "max": 500}', false, false, 2, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000d12', 'sku', '{"es": "Referencia", "en": "Product code"}', 'STRING', '[]', '{"maxLength": 30}', true, false, 3, 'general');

-- Logros por hobby (los globales de V19 ya cuentan en todos)
INSERT INTO achievements (id, code, hobby_id, name_i18n, description_i18n, icon, rule, points, sort_order)
VALUES (gen_random_uuid(), 'OTAKU_10', '01900000-0000-7000-8000-000000000801', '{"es": "Otaku", "en": "Otaku"}',
        '{"es": "Completa 10 animes o mangas.", "en": "Complete 10 anime or manga."}', 'animation',
        '{"metric": "COMPLETED", "threshold": 10}', 15, 100),
       (gen_random_uuid(), 'DECK_BUILDER_100', '01900000-0000-7000-8000-000000000901', '{"es": "Mazo completo", "en": "Deck builder"}',
        '{"es": "Ten 100 cartas en tu colección.", "en": "Have 100 cards in your collection."}', 'style',
        '{"metric": "COLLECTION_SIZE", "threshold": 100}', 15, 110),
       (gen_random_uuid(), 'MASTER_BUILDER_5', '01900000-0000-7000-8000-000000000a01', '{"es": "Maestro constructor", "en": "Master builder"}',
        '{"es": "Monta 5 sets.", "en": "Build 5 sets."}', 'toys',
        '{"metric": "COMPLETED", "threshold": 5}', 15, 120),
       (gen_random_uuid(), 'BOOKWORM_12', '01900000-0000-7000-8000-000000000b01', '{"es": "Ratón de biblioteca", "en": "Bookworm"}',
        '{"es": "Lee 12 libros.", "en": "Read 12 books."}', 'menu_book',
        '{"metric": "COMPLETED", "threshold": 12}', 15, 130),
       (gen_random_uuid(), 'BINGE_WATCHER_20', '01900000-0000-7000-8000-000000000c01', '{"es": "Maratón", "en": "Binge watcher"}',
        '{"es": "Termina 20 series o películas.", "en": "Finish 20 series or films."}', 'movie',
        '{"metric": "COMPLETED", "threshold": 20}', 15, 140),
       (gen_random_uuid(), 'PAINTER_10', '01900000-0000-7000-8000-000000000d01', '{"es": "Pincel firme", "en": "Steady brush"}',
        '{"es": "Pinta 10 cajas o miniaturas.", "en": "Paint 10 kits or miniatures."}', 'brush',
        '{"metric": "COMPLETED", "threshold": 10}', 15, 150);
