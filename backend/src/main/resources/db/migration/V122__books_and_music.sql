-- 0.28.12: muchos más libros, con su título en español (ADR-233), y el hobby de música (ADR-234)

-- 1. Música
UPDATE hobbies SET sort_order = 7 WHERE slug = 'warhammer' AND sort_order = 6;
INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000e01', 'music', '{"es": "Música", "en": "Music"}',
        '{"es": "Tus discos en vinilo, CD o casete, lo que escuchas y lo que quieres escuchar.", "en": "Your records on vinyl, CD or cassette, what you listen to and what you want to hear."}',
        'album', '#6a1b9a', 'ACTIVE', 6);
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
SELECT '01900000-0000-7000-8000-000000000e01', m.module_code, true,
       CASE WHEN m.module_code = 'TRACKING' THEN '{"states": [{"code": "IN_PROGRESS", "label": {"es": "Escuchando", "en": "Listening"}}, {"code": "PLANNED", "label": {"es": "Por escuchar", "en": "To listen"}}, {"code": "COMPLETED", "label": {"es": "Escuchado", "en": "Listened"}}, {"code": "DROPPED", "label": {"es": "No es para mí", "en": "Not for me"}}]}'::jsonb
            ELSE '{}'::jsonb END
FROM hobby_modules m JOIN hobbies h ON h.id = m.hobby_id
WHERE h.slug = 'books';
INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000e02', '01900000-0000-7000-8000-000000000e01', 'ALBUM', '{"es": "Disco", "en": "Album"}', 'album', true, true, 0);
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000e12', '01900000-0000-7000-8000-000000000e02', 1, 'PUBLISHED', now());
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000e12' WHERE id = '01900000-0000-7000-8000-000000000e02';

INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), '01900000-0000-7000-8000-000000000e12', a.key, a.label::jsonb, a.data_type, a.options::jsonb, a.validation::jsonb,
       a.searchable, true, a.n, 'general'
FROM (VALUES
  (0, 'artists', '{"es": "Artistas", "en": "Artists"}', 'MULTI_ENUM', '[]', '{"maxLength": 150, "maxItems": 20}', true),
  (1, 'genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '[
    {"value": "ROCK", "label": {"es": "Rock", "en": "Rock"}},
    {"value": "POP", "label": {"es": "Pop", "en": "Pop"}},
    {"value": "ALTERNATIVE", "label": {"es": "Alternativo e indie", "en": "Alternative & indie"}},
    {"value": "METAL", "label": {"es": "Metal", "en": "Metal"}},
    {"value": "PUNK", "label": {"es": "Punk y hardcore", "en": "Punk & hardcore"}},
    {"value": "HIP_HOP", "label": {"es": "Hip hop y rap", "en": "Hip hop & rap"}},
    {"value": "RNB_SOUL", "label": {"es": "R&B y soul", "en": "R&B & soul"}},
    {"value": "FUNK_DISCO", "label": {"es": "Funk y disco", "en": "Funk & disco"}},
    {"value": "ELECTRONIC", "label": {"es": "Electrónica", "en": "Electronic"}},
    {"value": "AMBIENT", "label": {"es": "Ambient", "en": "Ambient"}},
    {"value": "LATIN", "label": {"es": "Latina", "en": "Latin"}},
    {"value": "FLAMENCO", "label": {"es": "Flamenco y rumba", "en": "Flamenco & rumba"}},
    {"value": "JAZZ", "label": {"es": "Jazz", "en": "Jazz"}},
    {"value": "BLUES", "label": {"es": "Blues", "en": "Blues"}},
    {"value": "CLASSICAL", "label": {"es": "Clásica", "en": "Classical"}},
    {"value": "FOLK", "label": {"es": "Folk y cantautor", "en": "Folk & singer-songwriter"}},
    {"value": "COUNTRY", "label": {"es": "Country", "en": "Country"}},
    {"value": "REGGAE", "label": {"es": "Reggae y ska", "en": "Reggae & ska"}},
    {"value": "ASIAN_POP", "label": {"es": "K-pop y J-pop", "en": "K-pop & J-pop"}},
    {"value": "SOUNDTRACK", "label": {"es": "Banda sonora", "en": "Soundtrack"}},
    {"value": "WORLD", "label": {"es": "Músicas del mundo", "en": "World music"}},
    {"value": "GOSPEL", "label": {"es": "Góspel y cristiana", "en": "Gospel & Christian"}},
    {"value": "EXPERIMENTAL", "label": {"es": "Experimental", "en": "Experimental"}},
    {"value": "SPOKEN", "label": {"es": "Humor y palabra", "en": "Comedy & spoken word"}},
    {"value": "KIDS", "label": {"es": "Infantil", "en": "Children"}}]', '{}', false),
  (2, 'styles', '{"es": "Estilo", "en": "Style"}', 'MULTI_ENUM', '[]', '{"maxLength": 60, "maxItems": 8}', false),
  (3, 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '[]', '{"maxLength": 5}', false),
  (4, 'formats', '{"es": "Editado en", "en": "Released on"}', 'MULTI_ENUM', '[
    {"value": "VINYL", "label": {"es": "Vinilo", "en": "Vinyl"}},
    {"value": "CD", "label": {"es": "CD", "en": "CD"}},
    {"value": "CASSETTE", "label": {"es": "Casete", "en": "Cassette"}},
    {"value": "DIGITAL", "label": {"es": "Digital", "en": "Digital"}},
    {"value": "SACD", "label": {"es": "SACD", "en": "SACD"}},
    {"value": "MINIDISC", "label": {"es": "MiniDisc", "en": "MiniDisc"}},
    {"value": "VIDEO", "label": {"es": "DVD o Blu-ray", "en": "DVD or Blu-ray"}}]', '{}', false),
  (5, 'kind', '{"es": "Tipo de disco", "en": "Release type"}', 'ENUM', '[
    {"value": "STUDIO", "label": {"es": "De estudio", "en": "Studio album"}},
    {"value": "EP", "label": {"es": "EP", "en": "EP"}},
    {"value": "LIVE", "label": {"es": "En directo", "en": "Live"}},
    {"value": "COMPILATION", "label": {"es": "Recopilatorio", "en": "Compilation"}},
    {"value": "SOUNDTRACK", "label": {"es": "Banda sonora", "en": "Soundtrack"}},
    {"value": "REMIX", "label": {"es": "Remezclas", "en": "Remixes"}},
    {"value": "MIXTAPE", "label": {"es": "Mixtape", "en": "Mixtape"}},
    {"value": "DEMO", "label": {"es": "Maqueta", "en": "Demo"}}]', '{}', false),
  (8, 'labels', '{"es": "Sello", "en": "Label"}', 'MULTI_ENUM', '[]', '{"maxLength": 150, "maxItems": 5}', true),
  (9, 'tracks', '{"es": "Canciones", "en": "Tracks"}', 'INTEGER', '[]', '{"min": 1, "max": 2000}', false)
) AS a(n, key, label, data_type, options, validation, searchable);

-- País e idioma, con las mismas opciones que en películas y libros
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), '01900000-0000-7000-8000-000000000e12', 'countries', '{"es": "País del artista", "en": "Artist''s country"}', 'MULTI_ENUM',
       d.options || '[{"value": "PR", "label": {"es": "Puerto Rico", "en": "Puerto Rico"}}, {"value": "CU", "label": {"es": "Cuba", "en": "Cuba"}}, {"value": "DO", "label": {"es": "República Dominicana", "en": "Dominican Republic"}}, {"value": "VE", "label": {"es": "Venezuela", "en": "Venezuela"}}, {"value": "UY", "label": {"es": "Uruguay", "en": "Uruguay"}}, {"value": "EC", "label": {"es": "Ecuador", "en": "Ecuador"}}, {"value": "JM", "label": {"es": "Jamaica", "en": "Jamaica"}}, {"value": "IS", "label": {"es": "Islandia", "en": "Iceland"}}, {"value": "NG", "label": {"es": "Nigeria", "en": "Nigeria"}}]'::jsonb,
       '{}', false, true, 6, 'general'
FROM attribute_definitions d JOIN content_types t ON t.current_schema_id = d.schema_id JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'screen' AND t.code = 'MOVIE' AND d.key = 'countries';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), '01900000-0000-7000-8000-000000000e12', 'languages', '{"es": "Idioma", "en": "Language"}', 'MULTI_ENUM',
       d.options, '{}', false, true, 7, 'general'
FROM attribute_definitions d JOIN content_types t ON t.current_schema_id = d.schema_id JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'books' AND t.code = 'BOOK' AND d.key = 'languages';

INSERT INTO achievements (id, code, hobby_id, name_i18n, description_i18n, icon, rule, points, sort_order)
VALUES (gen_random_uuid(), 'MUSIC_LOVER_25', '01900000-0000-7000-8000-000000000e01', '{"es": "Melómano", "en": "Music lover"}',
        '{"es": "Escucha 25 discos.", "en": "Listen to 25 albums."}', 'headphones',
        '{"metric": "COMPLETED", "threshold": 25}', 15, 160),
       (gen_random_uuid(), 'RECORD_SHELF_50', '01900000-0000-7000-8000-000000000e01', '{"es": "Estantería de discos", "en": "Record shelf"}',
        '{"es": "Ten 50 discos en tu colección.", "en": "Have 50 records in your collection."}', 'album',
        '{"metric": "COLLECTION_SIZE", "threshold": 50}', 15, 161);

-- La fuente. Donde ya se usa Open Library (tampoco pide clave) entra activa
INSERT INTO integrations (id, code, connector, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
SELECT '01900000-0000-7000-8000-000000000e21', 'MUSICBRAINZ', 'MUSICBRAINZ', 'MusicBrainz', '01900000-0000-7000-8000-000000000e01',
       '01900000-0000-7000-8000-000000000e02',
       jsonb_build_object(
           'countries', (SELECT jsonb_object_agg(o ->> 'value', o ->> 'value') FROM attribute_definitions d, jsonb_array_elements(d.options) o
                         WHERE d.schema_id = '01900000-0000-7000-8000-000000000e12' AND d.key = 'countries'),
           'languages', b.mapping -> 'languages' || '{"fra": "FR", "deu": "DE", "eus": "EU", "zho": "ZH", "nld": "NL", "ell": "EL", "ces": "CS", "ron": "RO"}'::jsonb),
       b.active, '0 0 4 * * TUE'
FROM integrations b WHERE b.code = 'OPENLIBRARY';

-- 2. Libros: cada semana, lo que se lee ahora. Lo ya importado se vuelve a pedir una vez, con su título en español
UPDATE integrations SET schedule_cron = '0 0 4 * * THU' WHERE code = 'OPENLIBRARY' AND schedule_cron IS NULL;
UPDATE external_references r SET checksum = NULL
FROM integrations n WHERE n.id = r.integration_id AND n.code = 'OPENLIBRARY';
UPDATE integrations SET last_sync_at = NULL WHERE code = 'OPENLIBRARY';

-- 3. Los catálogos enteros se traen solos: la importación queda como cortada y el programador la reanuda (ADR-136)
INSERT INTO integration_jobs (id, integration_id, type, params, status, stats, error, created_at, finished_at)
SELECT gen_random_uuid(), i.id, 'FULL', '{"all": true}', 'FAILED', '{}', 'Pending first import', now(), now()
FROM integrations i WHERE i.code IN ('MUSICBRAINZ', 'OPENLIBRARY') AND i.active;

-- 4. Posibles duplicados con todo lo que se sabe de cada item (ADR-235): en qué coinciden y en qué no
ALTER TABLE item_duplicates ADD COLUMN same text[] NOT NULL DEFAULT '{}';
ALTER TABLE item_duplicates ADD COLUMN different text[] NOT NULL DEFAULT '{}';
CREATE INDEX items_title_es_trgm_idx ON items USING gin (hc_unaccent(lower(title_i18n ->> 'es')) gin_trgm_ops)
    WHERE title_i18n ->> 'es' IS NOT NULL;
-- Se vuelve a comparar todo con lo nuevo
DELETE FROM item_duplicates;
DELETE FROM item_duplicate_checks;

-- 5. Hobbies que no se ofrecen (ADR-237): AUTO se oculta solo mientras no tenga nada publicado
ALTER TABLE hobbies ADD COLUMN visibility varchar(10) NOT NULL DEFAULT 'AUTO'
    CONSTRAINT hobbies_visibility_check CHECK (visibility IN ('AUTO', 'VISIBLE', 'HIDDEN'));
-- 6. Aviso: revisar qué permite cada fuente de datos antes de abrir al público (ADR-238)
INSERT INTO system_settings (key, value) VALUES ('integration.sources-reviewed', 'false');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.12', DATE '2026-12-22', '{"es": "Música y muchos más libros", "en": "Music and many more books"}', '[
  {"type": "NEW", "text": {"es": "Nuevo hobby: Música. Miles de discos con su portada, artista, género, sello y año. Apunta lo que escuchas, lo que tienes y lo que buscas.", "en": "New hobby: Music. Thousands of albums with cover, artist, genre, label and year. Keep track of what you listen to, own and want."}},
  {"type": "NEW", "text": {"es": "Vinilos, CD y casetes: al añadir un disco eliges qué edición tienes, y también puedes escanear su código de barras.", "en": "Vinyl, CDs and cassettes: pick which edition you own when adding an album, or scan its barcode."}},
  {"type": "IMPROVED", "text": {"es": "El catálogo de libros pasa de mil a más de veinte mil, muchos con su título en español. Llegan poco a poco durante las primeras horas.", "en": "The book catalogue grows from one thousand to over twenty thousand, many with their Spanish title. They arrive gradually over the first hours."}},
  {"type": "IMPROVED", "text": {"es": "Al escanear un libro se encuentran muchas más ediciones, sobre todo las publicadas en español.", "en": "Scanning a book now finds many more editions, especially those published in Spanish."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil, el botón central de la barra abre lo rápido del hobby en el que estás: escanear, añadir, tus cosas y sus secciones.", "en": "On phones, the middle button of the bar opens quick actions for the hobby you are in: scan, add, your things and its sections."}},
  {"type": "IMPROVED", "text": {"es": "Los hobbies que aún no tienen nada en el catálogo ya no salen en el menú.", "en": "Hobbies with nothing in their catalogue yet no longer show in the menu."}},
  {"type": "IMPROVED", "text": {"es": "Filtra el catálogo por fecha: siempre, este año, este mes, un año o un mes concretos.", "en": "Filter the catalogue by date: any time, this year, this month, or a given year or month."}},
  {"type": "IMPROVED", "text": {"es": "Los juegos que traes de Steam solo cambian de estado: ya no entran en tu colección, que es para lo físico.", "en": "Games brought from Steam only change their status: they no longer enter your collection, which is for physical things."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil se quita el menú de arriba: todo está en el botón central. Las listas se desplazan solo hacia abajo.", "en": "On phones the top menu is gone: everything is in the middle button. Lists only scroll down."}},
  {"type": "FIXED", "text": {"es": "El tema claro vuelve a ponerse, y los campos de números ya no llevan flechas.", "en": "The light theme works again, and number fields no longer have arrows."}}
]'::jsonb, true);
