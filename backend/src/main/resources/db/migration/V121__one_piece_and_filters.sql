-- 0.28.11: One Piece (ADR-230) y filtros completos en todos los hobbies (ADR-231)
-- Los atributos se añaden por hobby y tipo: si administración ha cambiado el schema, a la versión publicada.
CREATE TEMPORARY TABLE filter_types ON COMMIT DROP AS
SELECT h.slug AS hobby, t.code AS type, t.id AS type_id, t.current_schema_id AS schema_id
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE t.current_schema_id IS NOT NULL AND t.deleted_at IS NULL;

-- 1. De texto suelto a lista abierta: los valores que hay sirven tal cual
UPDATE attribute_definitions d
SET data_type = 'ENUM', options = '[]', filterable = true,
    validation = CASE WHEN d.key = 'year' THEN '{"maxLength": 5}'::jsonb ELSE d.validation END
FROM filter_types f
WHERE d.schema_id = f.schema_id AND (f.hobby, f.type, d.key) IN (
    ('anime-manga', 'ANIME', 'studio'),
    ('anime-manga', 'MANGA', 'author'),
    ('gaming', 'GAME', 'developer'),
    ('gaming', 'GAME', 'publisher'),
    ('gaming', 'DLC', 'developer'),
    ('gaming', 'DLC', 'publisher'),
    ('gaming', 'PLATFORM', 'manufacturer'),
    ('books', 'BOOK', 'publisher'),
    ('books', 'BOOK', 'year'),
    ('lego', 'SET', 'year'),
    ('lego', 'SET', 'theme'),
    ('screen', 'MOVIE', 'director'),
    ('screen', 'SERIES', 'creator'),
    ('screen', 'SERIES', 'network'),
    ('warhammer', 'KIT', 'faction'));

-- El año de libros y sets de LEGO era un número
UPDATE items i SET attributes = i.attributes || jsonb_build_object('year', i.attributes ->> 'year')
FROM filter_types f
WHERE i.content_type_id = f.type_id AND f.hobby IN ('books', 'lego') AND jsonb_typeof(i.attributes -> 'year') = 'number';

-- Los autores iban juntos en un texto: uno a uno, para poder filtrar por cada uno
UPDATE attribute_definitions d
SET data_type = 'MULTI_ENUM', options = '[]', filterable = true, validation = '{"maxLength": 150, "maxItems": 20}'
FROM filter_types f
WHERE d.schema_id = f.schema_id AND f.hobby = 'books' AND f.type = 'BOOK' AND d.key = 'authors';
UPDATE items i
SET attributes = i.attributes || jsonb_build_object('authors',
    (SELECT jsonb_agg(a.name ORDER BY a.n)
     FROM (SELECT trim(p.name) AS name, min(p.n) AS n
           FROM regexp_split_to_table(i.attributes ->> 'authors', ',\s+') WITH ORDINALITY AS p(name, n)
           WHERE trim(p.name) <> '' GROUP BY 1 ORDER BY 2 LIMIT 20) a))
FROM filter_types f
WHERE i.content_type_id = f.type_id AND f.hobby = 'books' AND jsonb_typeof(i.attributes -> 'authors') = 'string'
  AND trim(i.attributes ->> 'authors', ', ') <> '';

-- 2. Cifras por las que ya se puede filtrar, entre dos valores
UPDATE attribute_definitions d
SET filterable = true
FROM filter_types f
WHERE d.schema_id = f.schema_id AND (f.hobby, f.type, d.key) IN (
    ('anime-manga', 'ANIME', 'score'),
    ('anime-manga', 'ANIME', 'episodes'),
    ('anime-manga', 'MANGA', 'score'),
    ('anime-manga', 'MANGA', 'volumes'),
    ('anime-manga', 'MANGA', 'chapters'),
    ('gaming', 'GAME', 'rating'),
    ('gaming', 'DLC', 'rating'),
    ('books', 'BOOK', 'pages'),
    ('screen', 'MOVIE', 'runtime'),
    ('screen', 'MOVIE', 'rating'),
    ('screen', 'SERIES', 'seasons'),
    ('screen', 'SERIES', 'episodes'),
    ('screen', 'SERIES', 'rating'),
    ('warhammer', 'KIT', 'models'),
    ('tcg', 'CARD', 'marketPrice'));

-- El precio ya no es solo el de Cardmarket: el de One Piece es de TCGplayer
UPDATE attribute_definitions d SET label_i18n = '{"es": "Precio de mercado", "en": "Market price"}'
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'tcg' AND f.type = 'CARD' AND d.key = 'marketPrice';


-- 3. Datos nuevos
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), f.schema_id, a.key, a.label::jsonb, a.data_type, '[]', a.validation::jsonb, a.searchable, true, 0, 'general'
FROM filter_types f JOIN (VALUES
  ('anime-manga', 'ANIME', 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '{"maxLength": 5}', false),
  ('anime-manga', 'ANIME', 'season', '{"es": "Temporada", "en": "Season"}', 'ENUM', '{}', false),
  ('anime-manga', 'ANIME', 'demographic', '{"es": "Demografía", "en": "Demographic"}', 'MULTI_ENUM', '{}', false),
  ('anime-manga', 'ANIME', 'source', '{"es": "Basado en", "en": "Based on"}', 'ENUM', '{}', false),
  ('anime-manga', 'ANIME', 'tags', '{"es": "Temas", "en": "Themes"}', 'MULTI_ENUM', '{}', false),
  ('anime-manga', 'MANGA', 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '{"maxLength": 5}', false),
  ('anime-manga', 'MANGA', 'demographic', '{"es": "Demografía", "en": "Demographic"}', 'MULTI_ENUM', '{}', false),
  ('anime-manga', 'MANGA', 'source', '{"es": "Basado en", "en": "Based on"}', 'ENUM', '{}', false),
  ('anime-manga', 'MANGA', 'tags', '{"es": "Temas", "en": "Themes"}', 'MULTI_ENUM', '{}', false),
  ('gaming', 'GAME', 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '{"maxLength": 5}', false),
  ('gaming', 'GAME', 'themes', '{"es": "Temática", "en": "Themes"}', 'MULTI_ENUM', '{}', false),
  ('gaming', 'GAME', 'perspectives', '{"es": "Perspectiva", "en": "Perspective"}', 'MULTI_ENUM', '{}', false),
  ('gaming', 'GAME', 'saga', '{"es": "Saga", "en": "Series"}', 'MULTI_ENUM', '{"maxLength": 120, "maxItems": 10}', true),
  ('gaming', 'GAME', 'engine', '{"es": "Motor", "en": "Engine"}', 'MULTI_ENUM', '{"maxLength": 120, "maxItems": 5}', false),
  ('gaming', 'DLC', 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '{"maxLength": 5}', false),
  ('gaming', 'DLC', 'themes', '{"es": "Temática", "en": "Themes"}', 'MULTI_ENUM', '{}', false),
  ('gaming', 'DLC', 'perspectives', '{"es": "Perspectiva", "en": "Perspective"}', 'MULTI_ENUM', '{}', false),
  ('gaming', 'DLC', 'saga', '{"es": "Saga", "en": "Series"}', 'MULTI_ENUM', '{"maxLength": 120, "maxItems": 10}', true),
  ('books', 'BOOK', 'genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '{}', false),
  ('books', 'BOOK', 'saga', '{"es": "Saga", "en": "Series"}', 'MULTI_ENUM', '{"maxLength": 150, "maxItems": 5}', true),
  ('books', 'BOOK', 'languages', '{"es": "Idiomas en que está publicado", "en": "Published in"}', 'MULTI_ENUM', '{}', false),
  ('books', 'BOOK', 'rating', '{"es": "Valoración (Open Library)", "en": "Rating (Open Library)"}', 'INTEGER', '{"min": 0, "max": 100}', false),
  ('screen', 'MOVIE', 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '{"maxLength": 5}', false),
  ('screen', 'MOVIE', 'cast', '{"es": "Reparto", "en": "Cast"}', 'MULTI_ENUM', '{"maxLength": 120, "maxItems": 8}', true),
  ('screen', 'MOVIE', 'countries', '{"es": "País", "en": "Country"}', 'MULTI_ENUM', '{}', false),
  ('screen', 'MOVIE', 'language', '{"es": "Idioma original", "en": "Original language"}', 'ENUM', '{}', false),
  ('screen', 'MOVIE', 'saga', '{"es": "Saga", "en": "Collection"}', 'ENUM', '{"maxLength": 200}', true),
  ('screen', 'SERIES', 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '{"maxLength": 5}', false),
  ('screen', 'SERIES', 'cast', '{"es": "Reparto", "en": "Cast"}', 'MULTI_ENUM', '{"maxLength": 120, "maxItems": 8}', true),
  ('screen', 'SERIES', 'countries', '{"es": "País", "en": "Country"}', 'MULTI_ENUM', '{}', false),
  ('screen', 'SERIES', 'language', '{"es": "Idioma original", "en": "Original language"}', 'ENUM', '{}', false),
  ('lego', 'SET', 'subtheme', '{"es": "Subtema", "en": "Subtheme"}', 'ENUM', '{"maxLength": 200}', true),
  ('warhammer', 'KIT', 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '{"maxLength": 5}', false),
  ('tcg', 'CARD', 'treatment', '{"es": "Versión", "en": "Version"}', 'MULTI_ENUM', '{}', false),
  ('tcg', 'CARD', 'crew', '{"es": "Banda o tipo", "en": "Crew or type"}', 'MULTI_ENUM', '{"maxLength": 80, "maxItems": 8}', true),
  ('tcg', 'CARD', 'strikeType', '{"es": "Atributo de combate", "en": "Combat attribute"}', 'MULTI_ENUM', '{}', false),
  ('tcg', 'CARD', 'ygoFrame', '{"es": "Clase de monstruo", "en": "Monster kind"}', 'MULTI_ENUM', '{}', false),
  ('tcg', 'CARD', 'subtypes', '{"es": "Subtipo", "en": "Subtype"}', 'MULTI_ENUM', '{"maxLength": 60, "maxItems": 12}', true),
  ('tcg', 'CARD', 'level', '{"es": "Nivel, rango o enlace", "en": "Level, rank or link"}', 'ENUM', '{"maxLength": 3}', false),
  ('tcg', 'CARD', 'archetype', '{"es": "Arquetipo", "en": "Archetype"}', 'ENUM', '{"maxLength": 100}', true),
  ('tcg', 'CARD', 'printedIn', '{"es": "Edición", "en": "Set"}', 'MULTI_ENUM', '{"maxLength": 200, "maxItems": 150}', false),
  ('tcg', 'CARD', 'keywords', '{"es": "Habilidades", "en": "Abilities"}', 'MULTI_ENUM', '{"maxLength": 60, "maxItems": 30}', false),
  ('tcg', 'CARD', 'cost', '{"es": "Coste", "en": "Cost"}', 'ENUM', '{"maxLength": 8}', false),
  ('tcg', 'CARD', 'counter', '{"es": "Counter", "en": "Counter"}', 'ENUM', '{"maxLength": 6}', false),
  ('tcg', 'CARD', 'power', '{"es": "Poder o ataque", "en": "Power or attack"}', 'INTEGER', '{"min": 0, "max": 100000}', false),
  ('tcg', 'CARD', 'defense', '{"es": "Resistencia o defensa", "en": "Toughness or defense"}', 'INTEGER', '{"min": 0, "max": 100000}', false)
) AS a(hobby, type, key, label, data_type, validation, searchable) ON a.hobby = f.hobby AND a.type = f.type
WHERE NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = f.schema_id AND o.key = a.key);

-- Sus opciones

UPDATE attribute_definitions d SET options = '[
    {"value": "WINTER", "label": {"es": "Invierno", "en": "Winter"}},
    {"value": "SPRING", "label": {"es": "Primavera", "en": "Spring"}},
    {"value": "SUMMER", "label": {"es": "Verano", "en": "Summer"}},
    {"value": "FALL", "label": {"es": "Otoño", "en": "Fall"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('anime-manga', 'ANIME', 'season'));

UPDATE attribute_definitions d SET options = '[
    {"value": "SHOUNEN", "label": {"es": "Shounen", "en": "Shounen"}},
    {"value": "SEINEN", "label": {"es": "Seinen", "en": "Seinen"}},
    {"value": "SHOUJO", "label": {"es": "Shoujo", "en": "Shoujo"}},
    {"value": "JOSEI", "label": {"es": "Josei", "en": "Josei"}},
    {"value": "KIDS", "label": {"es": "Infantil", "en": "Kids"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('anime-manga', 'ANIME', 'demographic'), ('anime-manga', 'MANGA', 'demographic'));

UPDATE attribute_definitions d SET options = '[
    {"value": "ORIGINAL", "label": {"es": "Original", "en": "Original"}},
    {"value": "MANGA", "label": {"es": "Manga", "en": "Manga"}},
    {"value": "LIGHT_NOVEL", "label": {"es": "Novela ligera", "en": "Light novel"}},
    {"value": "WEB_NOVEL", "label": {"es": "Novela web", "en": "Web novel"}},
    {"value": "NOVEL", "label": {"es": "Novela", "en": "Novel"}},
    {"value": "VISUAL_NOVEL", "label": {"es": "Novela visual", "en": "Visual novel"}},
    {"value": "VIDEO_GAME", "label": {"es": "Videojuego", "en": "Video game"}},
    {"value": "GAME", "label": {"es": "Juego", "en": "Game"}},
    {"value": "ANIME", "label": {"es": "Anime", "en": "Anime"}},
    {"value": "COMIC", "label": {"es": "Cómic", "en": "Comic"}},
    {"value": "DOUJINSHI", "label": {"es": "Doujinshi", "en": "Doujinshi"}},
    {"value": "LIVE_ACTION", "label": {"es": "Imagen real", "en": "Live action"}},
    {"value": "MULTIMEDIA_PROJECT", "label": {"es": "Proyecto multimedia", "en": "Multimedia project"}},
    {"value": "PICTURE_BOOK", "label": {"es": "Libro ilustrado", "en": "Picture book"}},
    {"value": "OTHER", "label": {"es": "Otro", "en": "Other"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('anime-manga', 'ANIME', 'source'), ('anime-manga', 'MANGA', 'source'));

UPDATE attribute_definitions d SET options = '[
    {"value": "4_KOMA", "label": {"es": "4-koma", "en": "4-koma"}},
    {"value": "ACROBATICS", "label": {"es": "Acrobacias", "en": "Acrobatics"}},
    {"value": "ACTING", "label": {"es": "Interpretación", "en": "Acting"}},
    {"value": "ADOPTION", "label": {"es": "Adopción", "en": "Adoption"}},
    {"value": "AFTERLIFE", "label": {"es": "El más allá", "en": "Afterlife"}},
    {"value": "AGE_REGRESSION", "label": {"es": "Rejuvenecer", "en": "Age Regression"}},
    {"value": "AGRICULTURE", "label": {"es": "Agricultura", "en": "Agriculture"}},
    {"value": "ALCHEMY", "label": {"es": "Alquimia", "en": "Alchemy"}},
    {"value": "ALIENS", "label": {"es": "Extraterrestres", "en": "Aliens"}},
    {"value": "ALTERNATE_UNIVERSE", "label": {"es": "Universo alternativo", "en": "Alternate Universe"}},
    {"value": "AMNESIA", "label": {"es": "Amnesia", "en": "Amnesia"}},
    {"value": "ANGELS", "label": {"es": "Ángeles", "en": "Angels"}},
    {"value": "ANIMALS", "label": {"es": "Animales", "en": "Animals"}},
    {"value": "ANTHOLOGY", "label": {"es": "Antología", "en": "Anthology"}},
    {"value": "ANTHROPOMORPHISM", "label": {"es": "Antropomorfismo", "en": "Anthropomorphism"}},
    {"value": "ANTI_HERO", "label": {"es": "Antihéroe", "en": "Anti-Hero"}},
    {"value": "ARCHERY", "label": {"es": "Tiro con arco", "en": "Archery"}},
    {"value": "ARTIFICIAL_INTELLIGENCE", "label": {"es": "Inteligencia artificial", "en": "Artificial Intelligence"}},
    {"value": "ASSASSINS", "label": {"es": "Asesinos", "en": "Assassins"}},
    {"value": "ATHLETICS", "label": {"es": "Atletismo", "en": "Athletics"}},
    {"value": "AUGMENTED_REALITY", "label": {"es": "Realidad aumentada", "en": "Augmented Reality"}},
    {"value": "AVIATION", "label": {"es": "Aviación", "en": "Aviation"}},
    {"value": "BADMINTON", "label": {"es": "Bádminton", "en": "Badminton"}},
    {"value": "BAND", "label": {"es": "Grupo de música", "en": "Band"}},
    {"value": "BASEBALL", "label": {"es": "Béisbol", "en": "Baseball"}},
    {"value": "BASKETBALL", "label": {"es": "Baloncesto", "en": "Basketball"}},
    {"value": "BATTLE_ROYALE", "label": {"es": "Battle royale", "en": "Battle Royale"}},
    {"value": "BIOGRAPHICAL", "label": {"es": "Biografía", "en": "Biographical"}},
    {"value": "BOARD_GAME", "label": {"es": "Juegos de mesa", "en": "Board Game"}},
    {"value": "BODY_HORROR", "label": {"es": "Horror corporal", "en": "Body Horror"}},
    {"value": "BODY_SWAPPING", "label": {"es": "Cambio de cuerpo", "en": "Body Swapping"}},
    {"value": "BOXING", "label": {"es": "Boxeo", "en": "Boxing"}},
    {"value": "BOYS_LOVE", "label": {"es": "Boys'' love", "en": "Boys'' Love"}},
    {"value": "BULLYING", "label": {"es": "Acoso escolar", "en": "Bullying"}},
    {"value": "BUTLER", "label": {"es": "Mayordomos", "en": "Butler"}},
    {"value": "CALLIGRAPHY", "label": {"es": "Caligrafía", "en": "Calligraphy"}},
    {"value": "CARD_BATTLE", "label": {"es": "Juegos de cartas", "en": "Card Battle"}},
    {"value": "CARS", "label": {"es": "Coches", "en": "Cars"}},
    {"value": "CHIBI", "label": {"es": "Chibi", "en": "Chibi"}},
    {"value": "CHUUNIBYOU", "label": {"es": "Chuunibyou", "en": "Chuunibyou"}},
    {"value": "CIRCUS", "label": {"es": "Circo", "en": "Circus"}},
    {"value": "CLASS_STRUGGLE", "label": {"es": "Lucha de clases", "en": "Class Struggle"}},
    {"value": "CLASSICAL_MUSIC", "label": {"es": "Música clásica", "en": "Classical Music"}},
    {"value": "CLONE", "label": {"es": "Clones", "en": "Clone"}},
    {"value": "COHABITATION", "label": {"es": "Vivir juntos", "en": "Cohabitation"}},
    {"value": "COLLEGE", "label": {"es": "Universidad", "en": "College"}},
    {"value": "COMING_OF_AGE", "label": {"es": "Hacerse mayor", "en": "Coming of Age"}},
    {"value": "CONSPIRACY", "label": {"es": "Conspiraciones", "en": "Conspiracy"}},
    {"value": "COSMIC_HORROR", "label": {"es": "Horror cósmico", "en": "Cosmic Horror"}},
    {"value": "COSPLAY", "label": {"es": "Cosplay", "en": "Cosplay"}},
    {"value": "CREATURE_TAMING", "label": {"es": "Domar criaturas", "en": "Creature Taming"}},
    {"value": "CRIME", "label": {"es": "Crimen", "en": "Crime"}},
    {"value": "CRIMINAL_ORGANIZATION", "label": {"es": "Crimen organizado", "en": "Criminal Organization"}},
    {"value": "CROSSDRESSING", "label": {"es": "Travestismo", "en": "Crossdressing"}},
    {"value": "CROSSOVER", "label": {"es": "Crossover", "en": "Crossover"}},
    {"value": "CULTIVATION", "label": {"es": "Cultivation", "en": "Cultivation"}},
    {"value": "CURSES", "label": {"es": "Maldiciones", "en": "Curses"}},
    {"value": "CUTE_GIRLS_DOING_CUTE_THINGS", "label": {"es": "Chicas adorables", "en": "Cute Girls Doing Cute Things"}},
    {"value": "CYBERPUNK", "label": {"es": "Cyberpunk", "en": "Cyberpunk"}},
    {"value": "CYBORG", "label": {"es": "Cíborgs", "en": "Cyborg"}},
    {"value": "CYCLING", "label": {"es": "Ciclismo", "en": "Cycling"}},
    {"value": "DANCING", "label": {"es": "Baile", "en": "Dancing"}},
    {"value": "DEATH_GAME", "label": {"es": "Juego mortal", "en": "Death Game"}},
    {"value": "DELINQUENTS", "label": {"es": "Delincuentes juveniles", "en": "Delinquents"}},
    {"value": "DEMONS", "label": {"es": "Demonios", "en": "Demons"}},
    {"value": "DETECTIVE", "label": {"es": "Detectives", "en": "Detective"}},
    {"value": "DINOSAURS", "label": {"es": "Dinosaurios", "en": "Dinosaurs"}},
    {"value": "DISABILITY", "label": {"es": "Discapacidad", "en": "Disability"}},
    {"value": "DRAGONS", "label": {"es": "Dragones", "en": "Dragons"}},
    {"value": "DRAWING", "label": {"es": "Dibujo", "en": "Drawing"}},
    {"value": "DRUGS", "label": {"es": "Drogas", "en": "Drugs"}},
    {"value": "DUNGEON", "label": {"es": "Mazmorras", "en": "Dungeon"}},
    {"value": "DYSTOPIAN", "label": {"es": "Distopía", "en": "Dystopian"}},
    {"value": "E_SPORTS", "label": {"es": "E-sports", "en": "E-Sports"}},
    {"value": "ECONOMICS", "label": {"es": "Economía", "en": "Economics"}},
    {"value": "EDUCATIONAL", "label": {"es": "Educativo", "en": "Educational"}},
    {"value": "ELF", "label": {"es": "Elfos", "en": "Elf"}},
    {"value": "ENSEMBLE_CAST", "label": {"es": "Reparto coral", "en": "Ensemble Cast"}},
    {"value": "ENVIRONMENTAL", "label": {"es": "Medio ambiente", "en": "Environmental"}},
    {"value": "EPISODIC", "label": {"es": "Episodios sueltos", "en": "Episodic"}},
    {"value": "ESPIONAGE", "label": {"es": "Espionaje", "en": "Espionage"}},
    {"value": "EXORCISM", "label": {"es": "Exorcismo", "en": "Exorcism"}},
    {"value": "FAIRY", "label": {"es": "Hadas", "en": "Fairy"}},
    {"value": "FAIRY_TALE", "label": {"es": "Cuento de hadas", "en": "Fairy Tale"}},
    {"value": "FAMILY_LIFE", "label": {"es": "Vida en familia", "en": "Family Life"}},
    {"value": "FASHION", "label": {"es": "Moda", "en": "Fashion"}},
    {"value": "FEMALE_HAREM", "label": {"es": "Harén femenino", "en": "Female Harem"}},
    {"value": "FEMALE_PROTAGONIST", "label": {"es": "Protagonista femenina", "en": "Female Protagonist"}},
    {"value": "FISHING", "label": {"es": "Pesca", "en": "Fishing"}},
    {"value": "FOOD", "label": {"es": "Cocina", "en": "Food"}},
    {"value": "FOOTBALL", "label": {"es": "Fútbol", "en": "Football"}},
    {"value": "FOUND_FAMILY", "label": {"es": "Familia encontrada", "en": "Found Family"}},
    {"value": "FUGITIVE", "label": {"es": "Fugitivos", "en": "Fugitive"}},
    {"value": "GAMBLING", "label": {"es": "Apuestas", "en": "Gambling"}},
    {"value": "GANGS", "label": {"es": "Bandas", "en": "Gangs"}},
    {"value": "GENDER_BENDING", "label": {"es": "Cambio de género", "en": "Gender Bending"}},
    {"value": "GHOST", "label": {"es": "Fantasmas", "en": "Ghost"}},
    {"value": "GO", "label": {"es": "Go", "en": "Go"}},
    {"value": "GOBLIN", "label": {"es": "Goblins", "en": "Goblin"}},
    {"value": "GODS", "label": {"es": "Dioses", "en": "Gods"}},
    {"value": "GOLF", "label": {"es": "Golf", "en": "Golf"}},
    {"value": "GORE", "label": {"es": "Gore", "en": "Gore"}},
    {"value": "GUNS", "label": {"es": "Armas de fuego", "en": "Guns"}},
    {"value": "GYARU", "label": {"es": "Gyaru", "en": "Gyaru"}},
    {"value": "HENSHIN", "label": {"es": "Transformaciones", "en": "Henshin"}},
    {"value": "HISTORICAL", "label": {"es": "Histórico", "en": "Historical"}},
    {"value": "HUMAN_EXPERIMENTATION", "label": {"es": "Experimentos con humanos", "en": "Human Experimentation"}},
    {"value": "IDOL", "label": {"es": "Idols", "en": "Idol"}},
    {"value": "ICE_SPORTS", "label": {"es": "Deportes de hielo", "en": "Ice Sports"}},
    {"value": "ISEKAI", "label": {"es": "Isekai", "en": "Isekai"}},
    {"value": "IYASHIKEI", "label": {"es": "Iyashikei (relajante)", "en": "Iyashikei"}},
    {"value": "KAIJU", "label": {"es": "Kaiju", "en": "Kaiju"}},
    {"value": "KARUTA", "label": {"es": "Karuta", "en": "Karuta"}},
    {"value": "KEMONOMIMI", "label": {"es": "Kemonomimi", "en": "Kemonomimi"}},
    {"value": "KINGDOM_MANAGEMENT", "label": {"es": "Gestión de un reino", "en": "Kingdom Management"}},
    {"value": "KUUDERE", "label": {"es": "Kuudere", "en": "Kuudere"}},
    {"value": "LGBTQ_THEMES", "label": {"es": "Temas LGBTQ+", "en": "LGBTQ+ Themes"}},
    {"value": "LOVE_TRIANGLE", "label": {"es": "Triángulo amoroso", "en": "Love Triangle"}},
    {"value": "MAFIA", "label": {"es": "Mafia", "en": "Mafia"}},
    {"value": "MAGIC", "label": {"es": "Magia", "en": "Magic"}},
    {"value": "MAHJONG", "label": {"es": "Mahjong", "en": "Mahjong"}},
    {"value": "MAIDS", "label": {"es": "Maids", "en": "Maids"}},
    {"value": "MALE_HAREM", "label": {"es": "Harén masculino", "en": "Male Harem"}},
    {"value": "MALE_PROTAGONIST", "label": {"es": "Protagonista masculino", "en": "Male Protagonist"}},
    {"value": "MARRIAGE", "label": {"es": "Matrimonio", "en": "Marriage"}},
    {"value": "MARTIAL_ARTS", "label": {"es": "Artes marciales", "en": "Martial Arts"}},
    {"value": "MEDICINE", "label": {"es": "Medicina", "en": "Medicine"}},
    {"value": "MEDIEVAL", "label": {"es": "Medieval", "en": "Medieval"}},
    {"value": "MEMORY_MANIPULATION", "label": {"es": "Manipular la memoria", "en": "Memory Manipulation"}},
    {"value": "MERMAID", "label": {"es": "Sirenas", "en": "Mermaid"}},
    {"value": "MILITARY", "label": {"es": "Militar", "en": "Military"}},
    {"value": "MONSTER_GIRL", "label": {"es": "Chicas monstruo", "en": "Monster Girl"}},
    {"value": "MOTORCYCLES", "label": {"es": "Motos", "en": "Motorcycles"}},
    {"value": "MOUNTAINEERING", "label": {"es": "Montañismo", "en": "Mountaineering"}},
    {"value": "MUSICAL_THEATER", "label": {"es": "Teatro musical", "en": "Musical Theater"}},
    {"value": "MYTHOLOGY", "label": {"es": "Mitología", "en": "Mythology"}},
    {"value": "NECROMANCY", "label": {"es": "Nigromancia", "en": "Necromancy"}},
    {"value": "NEKOMIMI", "label": {"es": "Nekomimi", "en": "Nekomimi"}},
    {"value": "NINJA", "label": {"es": "Ninjas", "en": "Ninja"}},
    {"value": "NOIR", "label": {"es": "Cine negro", "en": "Noir"}},
    {"value": "OFFICE", "label": {"es": "Oficina", "en": "Office"}},
    {"value": "OFFICE_LADY", "label": {"es": "Oficinistas", "en": "Office Lady"}},
    {"value": "ORPHAN", "label": {"es": "Huérfanos", "en": "Orphan"}},
    {"value": "OTAKU_CULTURE", "label": {"es": "Cultura otaku", "en": "Otaku Culture"}},
    {"value": "PANDEMIC", "label": {"es": "Pandemia", "en": "Pandemic"}},
    {"value": "PARENTHOOD", "label": {"es": "Paternidad", "en": "Parenthood"}},
    {"value": "PARODY", "label": {"es": "Parodia", "en": "Parody"}},
    {"value": "PHILOSOPHY", "label": {"es": "Filosofía", "en": "Philosophy"}},
    {"value": "PHOTOGRAPHY", "label": {"es": "Fotografía", "en": "Photography"}},
    {"value": "PIRATES", "label": {"es": "Piratas", "en": "Pirates"}},
    {"value": "POLICE", "label": {"es": "Policía", "en": "Police"}},
    {"value": "POLITICS", "label": {"es": "Política", "en": "Politics"}},
    {"value": "POST_APOCALYPTIC", "label": {"es": "Postapocalíptico", "en": "Post-Apocalyptic"}},
    {"value": "PRIMARILY_ADULT_CAST", "label": {"es": "Protagonistas adultos", "en": "Primarily Adult Cast"}},
    {"value": "PRIMARILY_ANIMAL_CAST", "label": {"es": "Protagonistas animales", "en": "Primarily Animal Cast"}},
    {"value": "PRIMARILY_CHILD_CAST", "label": {"es": "Protagonistas infantiles", "en": "Primarily Child Cast"}},
    {"value": "PRISON", "label": {"es": "Cárcel", "en": "Prison"}},
    {"value": "REAL_ROBOT", "label": {"es": "Mechas realistas", "en": "Real Robot"}},
    {"value": "REHABILITATION", "label": {"es": "Superación", "en": "Rehabilitation"}},
    {"value": "REINCARNATION", "label": {"es": "Reencarnación", "en": "Reincarnation"}},
    {"value": "RELIGION", "label": {"es": "Religión", "en": "Religion"}},
    {"value": "RESTAURANT", "label": {"es": "Restaurante", "en": "Restaurant"}},
    {"value": "REVENGE", "label": {"es": "Venganza", "en": "Revenge"}},
    {"value": "REVERSE_ISEKAI", "label": {"es": "Isekai inverso", "en": "Reverse Isekai"}},
    {"value": "ROBOTS", "label": {"es": "Robots", "en": "Robots"}},
    {"value": "ROCK_MUSIC", "label": {"es": "Música rock", "en": "Rock Music"}},
    {"value": "ROYAL_AFFAIRS", "label": {"es": "Realeza", "en": "Royal Affairs"}},
    {"value": "RUGBY", "label": {"es": "Rugby", "en": "Rugby"}},
    {"value": "RURAL", "label": {"es": "Rural", "en": "Rural"}},
    {"value": "SAMURAI", "label": {"es": "Samuráis", "en": "Samurai"}},
    {"value": "SATIRE", "label": {"es": "Sátira", "en": "Satire"}},
    {"value": "SCHOOL", "label": {"es": "Escolar", "en": "School"}},
    {"value": "SCHOOL_CLUB", "label": {"es": "Club escolar", "en": "School Club"}},
    {"value": "SHAPESHIFTING", "label": {"es": "Cambiaformas", "en": "Shapeshifting"}},
    {"value": "SHIPS", "label": {"es": "Barcos", "en": "Ships"}},
    {"value": "SHOGI", "label": {"es": "Shogi", "en": "Shogi"}},
    {"value": "SHRINE_MAIDEN", "label": {"es": "Sacerdotisas", "en": "Shrine Maiden"}},
    {"value": "SKELETON", "label": {"es": "Esqueletos", "en": "Skeleton"}},
    {"value": "SLAPSTICK", "label": {"es": "Humor físico", "en": "Slapstick"}},
    {"value": "SLAVERY", "label": {"es": "Esclavitud", "en": "Slavery"}},
    {"value": "SPACE", "label": {"es": "Espacio", "en": "Space"}},
    {"value": "SPACE_OPERA", "label": {"es": "Space opera", "en": "Space Opera"}},
    {"value": "SPEARPLAY", "label": {"es": "Lanzas", "en": "Spearplay"}},
    {"value": "STEAMPUNK", "label": {"es": "Steampunk", "en": "Steampunk"}},
    {"value": "STOP_MOTION", "label": {"es": "Stop motion", "en": "Stop Motion"}},
    {"value": "SUPER_POWER", "label": {"es": "Superpoderes", "en": "Super Power"}},
    {"value": "SUPER_ROBOT", "label": {"es": "Super robots", "en": "Super Robot"}},
    {"value": "SUPERHERO", "label": {"es": "Superhéroes", "en": "Superhero"}},
    {"value": "SURREAL_COMEDY", "label": {"es": "Humor surrealista", "en": "Surreal Comedy"}},
    {"value": "SURVIVAL", "label": {"es": "Supervivencia", "en": "Survival"}},
    {"value": "SWIMMING", "label": {"es": "Natación", "en": "Swimming"}},
    {"value": "SWORDPLAY", "label": {"es": "Espadas", "en": "Swordplay"}},
    {"value": "TABLE_TENNIS", "label": {"es": "Tenis de mesa", "en": "Table Tennis"}},
    {"value": "TANKS", "label": {"es": "Tanques", "en": "Tanks"}},
    {"value": "TEACHER", "label": {"es": "Profesores", "en": "Teacher"}},
    {"value": "TENNIS", "label": {"es": "Tenis", "en": "Tennis"}},
    {"value": "TERRORISM", "label": {"es": "Terrorismo", "en": "Terrorism"}},
    {"value": "TIME_LOOP", "label": {"es": "Bucle temporal", "en": "Time Loop"}},
    {"value": "TIME_MANIPULATION", "label": {"es": "Viajes en el tiempo", "en": "Time Manipulation"}},
    {"value": "TIME_SKIP", "label": {"es": "Saltos en el tiempo", "en": "Time Skip"}},
    {"value": "TOKUSATSU", "label": {"es": "Tokusatsu", "en": "Tokusatsu"}},
    {"value": "TOMBOY", "label": {"es": "Tomboy", "en": "Tomboy"}},
    {"value": "TRAGEDY", "label": {"es": "Tragedia", "en": "Tragedy"}},
    {"value": "TRAINS", "label": {"es": "Trenes", "en": "Trains"}},
    {"value": "TRANSGENDER", "label": {"es": "Personajes trans", "en": "Transgender"}},
    {"value": "TRAVEL", "label": {"es": "Viajes", "en": "Travel"}},
    {"value": "TSUNDERE", "label": {"es": "Tsundere", "en": "Tsundere"}},
    {"value": "TWINS", "label": {"es": "Gemelos", "en": "Twins"}},
    {"value": "UNREQUITED_LOVE", "label": {"es": "Amor no correspondido", "en": "Unrequited Love"}},
    {"value": "URBAN", "label": {"es": "Urbano", "en": "Urban"}},
    {"value": "URBAN_FANTASY", "label": {"es": "Fantasía urbana", "en": "Urban Fantasy"}},
    {"value": "VAMPIRE", "label": {"es": "Vampiros", "en": "Vampire"}},
    {"value": "VIDEO_GAMES", "label": {"es": "Videojuegos", "en": "Video Games"}},
    {"value": "VIKINGS", "label": {"es": "Vikingos", "en": "Vikings"}},
    {"value": "VILLAINESS", "label": {"es": "Villana", "en": "Villainess"}},
    {"value": "VIRTUAL_WORLD", "label": {"es": "Mundo virtual", "en": "Virtual World"}},
    {"value": "VOLLEYBALL", "label": {"es": "Voleibol", "en": "Volleyball"}},
    {"value": "VTUBER", "label": {"es": "VTubers", "en": "VTuber"}},
    {"value": "WAR", "label": {"es": "Guerra", "en": "War"}},
    {"value": "WEREWOLF", "label": {"es": "Hombres lobo", "en": "Werewolf"}},
    {"value": "WITCH", "label": {"es": "Brujas", "en": "Witch"}},
    {"value": "WORK", "label": {"es": "Trabajo", "en": "Work"}},
    {"value": "WRESTLING", "label": {"es": "Lucha libre", "en": "Wrestling"}},
    {"value": "WRITING", "label": {"es": "Escritura", "en": "Writing"}},
    {"value": "WUXIA", "label": {"es": "Wuxia", "en": "Wuxia"}},
    {"value": "YAKUZA", "label": {"es": "Yakuza", "en": "Yakuza"}},
    {"value": "YANDERE", "label": {"es": "Yandere", "en": "Yandere"}},
    {"value": "YOUKAI", "label": {"es": "Youkai", "en": "Youkai"}},
    {"value": "YURI", "label": {"es": "Yuri", "en": "Yuri"}},
    {"value": "ZOMBIE", "label": {"es": "Zombis", "en": "Zombie"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('anime-manga', 'ANIME', 'tags'), ('anime-manga', 'MANGA', 'tags'));

UPDATE attribute_definitions d SET options = '[
    {"value": "ACTION", "label": {"es": "Acción", "en": "Action"}},
    {"value": "FANTASY", "label": {"es": "Fantasía", "en": "Fantasy"}},
    {"value": "SCI_FI", "label": {"es": "Ciencia ficción", "en": "Sci-fi"}},
    {"value": "HORROR", "label": {"es": "Terror", "en": "Horror"}},
    {"value": "THRILLER", "label": {"es": "Suspense", "en": "Thriller"}},
    {"value": "SURVIVAL", "label": {"es": "Supervivencia", "en": "Survival"}},
    {"value": "HISTORICAL", "label": {"es": "Histórico", "en": "Historical"}},
    {"value": "STEALTH", "label": {"es": "Sigilo", "en": "Stealth"}},
    {"value": "COMEDY", "label": {"es": "Comedia", "en": "Comedy"}},
    {"value": "BUSINESS", "label": {"es": "Negocios", "en": "Business"}},
    {"value": "DRAMA", "label": {"es": "Drama", "en": "Drama"}},
    {"value": "NON_FICTION", "label": {"es": "No ficción", "en": "Non-fiction"}},
    {"value": "SANDBOX", "label": {"es": "Sandbox", "en": "Sandbox"}},
    {"value": "EDUCATIONAL", "label": {"es": "Educativo", "en": "Educational"}},
    {"value": "KIDS", "label": {"es": "Infantil", "en": "Kids"}},
    {"value": "OPEN_WORLD", "label": {"es": "Mundo abierto", "en": "Open world"}},
    {"value": "WARFARE", "label": {"es": "Bélico", "en": "Warfare"}},
    {"value": "PARTY", "label": {"es": "Para jugar en grupo", "en": "Party"}},
    {"value": "FOUR_X", "label": {"es": "4X (explorar, expandir, explotar, exterminar)", "en": "4X (explore, expand, exploit, exterminate)"}},
    {"value": "MYSTERY", "label": {"es": "Misterio", "en": "Mystery"}},
    {"value": "ROMANCE", "label": {"es": "Romance", "en": "Romance"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('gaming', 'GAME', 'themes'), ('gaming', 'DLC', 'themes'));

UPDATE attribute_definitions d SET options = '[
    {"value": "FIRST_PERSON", "label": {"es": "Primera persona", "en": "First person"}},
    {"value": "THIRD_PERSON", "label": {"es": "Tercera persona", "en": "Third person"}},
    {"value": "BIRD_VIEW", "label": {"es": "Desde arriba o isométrica", "en": "Bird view / isometric"}},
    {"value": "SIDE_VIEW", "label": {"es": "Lateral", "en": "Side view"}},
    {"value": "TEXT", "label": {"es": "Texto", "en": "Text"}},
    {"value": "AUDITORY", "label": {"es": "Por sonido", "en": "Auditory"}},
    {"value": "VR", "label": {"es": "Realidad virtual", "en": "Virtual reality"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('gaming', 'GAME', 'perspectives'), ('gaming', 'DLC', 'perspectives'));

UPDATE attribute_definitions d SET options = '[
    {"value": "FICTION", "label": {"es": "Ficción", "en": "Fiction"}},
    {"value": "FANTASY", "label": {"es": "Fantasía", "en": "Fantasy"}},
    {"value": "SCI_FI", "label": {"es": "Ciencia ficción", "en": "Science fiction"}},
    {"value": "MYSTERY", "label": {"es": "Misterio y detectives", "en": "Mystery & detective"}},
    {"value": "THRILLER", "label": {"es": "Suspense", "en": "Thriller"}},
    {"value": "HORROR", "label": {"es": "Terror", "en": "Horror"}},
    {"value": "ROMANCE", "label": {"es": "Romance", "en": "Romance"}},
    {"value": "HISTORICAL_FICTION", "label": {"es": "Novela histórica", "en": "Historical fiction"}},
    {"value": "ADVENTURE", "label": {"es": "Aventuras", "en": "Adventure"}},
    {"value": "CLASSICS", "label": {"es": "Clásicos", "en": "Classics"}},
    {"value": "SHORT_STORIES", "label": {"es": "Relatos", "en": "Short stories"}},
    {"value": "POETRY", "label": {"es": "Poesía", "en": "Poetry"}},
    {"value": "DRAMA", "label": {"es": "Teatro", "en": "Drama"}},
    {"value": "COMICS", "label": {"es": "Cómic y novela gráfica", "en": "Comics & graphic novels"}},
    {"value": "HUMOR", "label": {"es": "Humor", "en": "Humor"}},
    {"value": "YOUNG_ADULT", "label": {"es": "Juvenil", "en": "Young adult"}},
    {"value": "CHILDREN", "label": {"es": "Infantil", "en": "Children"}},
    {"value": "BIOGRAPHY", "label": {"es": "Biografía y memorias", "en": "Biography & memoir"}},
    {"value": "HISTORY", "label": {"es": "Historia", "en": "History"}},
    {"value": "SCIENCE", "label": {"es": "Ciencia", "en": "Science"}},
    {"value": "PHILOSOPHY", "label": {"es": "Filosofía", "en": "Philosophy"}},
    {"value": "PSYCHOLOGY", "label": {"es": "Psicología", "en": "Psychology"}},
    {"value": "SELF_HELP", "label": {"es": "Autoayuda", "en": "Self-help"}},
    {"value": "BUSINESS", "label": {"es": "Empresa y economía", "en": "Business & economics"}},
    {"value": "POLITICS", "label": {"es": "Política", "en": "Politics"}},
    {"value": "RELIGION", "label": {"es": "Religión y espiritualidad", "en": "Religion & spirituality"}},
    {"value": "HEALTH", "label": {"es": "Salud", "en": "Health"}},
    {"value": "COOKING", "label": {"es": "Cocina", "en": "Cooking"}},
    {"value": "ART", "label": {"es": "Arte", "en": "Art"}},
    {"value": "TRAVEL", "label": {"es": "Viajes", "en": "Travel"}},
    {"value": "TECHNOLOGY", "label": {"es": "Tecnología", "en": "Technology"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('books', 'BOOK', 'genres'));

UPDATE attribute_definitions d SET options = '[
    {"value": "ES", "label": {"es": "Español", "en": "Spanish"}},
    {"value": "EN", "label": {"es": "Inglés", "en": "English"}},
    {"value": "FR", "label": {"es": "Francés", "en": "French"}},
    {"value": "DE", "label": {"es": "Alemán", "en": "German"}},
    {"value": "IT", "label": {"es": "Italiano", "en": "Italian"}},
    {"value": "PT", "label": {"es": "Portugués", "en": "Portuguese"}},
    {"value": "CA", "label": {"es": "Catalán", "en": "Catalan"}},
    {"value": "GL", "label": {"es": "Gallego", "en": "Galician"}},
    {"value": "EU", "label": {"es": "Euskera", "en": "Basque"}},
    {"value": "JA", "label": {"es": "Japonés", "en": "Japanese"}},
    {"value": "KO", "label": {"es": "Coreano", "en": "Korean"}},
    {"value": "ZH", "label": {"es": "Chino", "en": "Chinese"}},
    {"value": "CN", "label": {"es": "Cantonés", "en": "Cantonese"}},
    {"value": "RU", "label": {"es": "Ruso", "en": "Russian"}},
    {"value": "PL", "label": {"es": "Polaco", "en": "Polish"}},
    {"value": "NL", "label": {"es": "Neerlandés", "en": "Dutch"}},
    {"value": "SV", "label": {"es": "Sueco", "en": "Swedish"}},
    {"value": "NO", "label": {"es": "Noruego", "en": "Norwegian"}},
    {"value": "DA", "label": {"es": "Danés", "en": "Danish"}},
    {"value": "FI", "label": {"es": "Finés", "en": "Finnish"}},
    {"value": "TR", "label": {"es": "Turco", "en": "Turkish"}},
    {"value": "AR", "label": {"es": "Árabe", "en": "Arabic"}},
    {"value": "HE", "label": {"es": "Hebreo", "en": "Hebrew"}},
    {"value": "HI", "label": {"es": "Hindi", "en": "Hindi"}},
    {"value": "TH", "label": {"es": "Tailandés", "en": "Thai"}},
    {"value": "EL", "label": {"es": "Griego", "en": "Greek"}},
    {"value": "CS", "label": {"es": "Checo", "en": "Czech"}},
    {"value": "UK", "label": {"es": "Ucraniano", "en": "Ukrainian"}},
    {"value": "RO", "label": {"es": "Rumano", "en": "Romanian"}},
    {"value": "HU", "label": {"es": "Húngaro", "en": "Hungarian"}},
    {"value": "ID", "label": {"es": "Indonesio", "en": "Indonesian"}},
    {"value": "LA", "label": {"es": "Latín", "en": "Latin"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('books', 'BOOK', 'languages'), ('screen', 'MOVIE', 'language'), ('screen', 'SERIES', 'language'));

UPDATE attribute_definitions d SET options = '[
    {"value": "US", "label": {"es": "Estados Unidos", "en": "United States"}},
    {"value": "ES", "label": {"es": "España", "en": "Spain"}},
    {"value": "GB", "label": {"es": "Reino Unido", "en": "United Kingdom"}},
    {"value": "FR", "label": {"es": "Francia", "en": "France"}},
    {"value": "DE", "label": {"es": "Alemania", "en": "Germany"}},
    {"value": "IT", "label": {"es": "Italia", "en": "Italy"}},
    {"value": "PT", "label": {"es": "Portugal", "en": "Portugal"}},
    {"value": "IE", "label": {"es": "Irlanda", "en": "Ireland"}},
    {"value": "BE", "label": {"es": "Bélgica", "en": "Belgium"}},
    {"value": "NL", "label": {"es": "Países Bajos", "en": "Netherlands"}},
    {"value": "SE", "label": {"es": "Suecia", "en": "Sweden"}},
    {"value": "NO", "label": {"es": "Noruega", "en": "Norway"}},
    {"value": "DK", "label": {"es": "Dinamarca", "en": "Denmark"}},
    {"value": "FI", "label": {"es": "Finlandia", "en": "Finland"}},
    {"value": "PL", "label": {"es": "Polonia", "en": "Poland"}},
    {"value": "CZ", "label": {"es": "Chequia", "en": "Czechia"}},
    {"value": "AT", "label": {"es": "Austria", "en": "Austria"}},
    {"value": "CH", "label": {"es": "Suiza", "en": "Switzerland"}},
    {"value": "GR", "label": {"es": "Grecia", "en": "Greece"}},
    {"value": "RU", "label": {"es": "Rusia", "en": "Russia"}},
    {"value": "UA", "label": {"es": "Ucrania", "en": "Ukraine"}},
    {"value": "TR", "label": {"es": "Turquía", "en": "Turkey"}},
    {"value": "JP", "label": {"es": "Japón", "en": "Japan"}},
    {"value": "KR", "label": {"es": "Corea del Sur", "en": "South Korea"}},
    {"value": "CN", "label": {"es": "China", "en": "China"}},
    {"value": "HK", "label": {"es": "Hong Kong", "en": "Hong Kong"}},
    {"value": "TW", "label": {"es": "Taiwán", "en": "Taiwan"}},
    {"value": "IN", "label": {"es": "India", "en": "India"}},
    {"value": "TH", "label": {"es": "Tailandia", "en": "Thailand"}},
    {"value": "ID", "label": {"es": "Indonesia", "en": "Indonesia"}},
    {"value": "PH", "label": {"es": "Filipinas", "en": "Philippines"}},
    {"value": "CA", "label": {"es": "Canadá", "en": "Canada"}},
    {"value": "MX", "label": {"es": "México", "en": "Mexico"}},
    {"value": "AR", "label": {"es": "Argentina", "en": "Argentina"}},
    {"value": "CL", "label": {"es": "Chile", "en": "Chile"}},
    {"value": "CO", "label": {"es": "Colombia", "en": "Colombia"}},
    {"value": "BR", "label": {"es": "Brasil", "en": "Brazil"}},
    {"value": "PE", "label": {"es": "Perú", "en": "Peru"}},
    {"value": "AU", "label": {"es": "Australia", "en": "Australia"}},
    {"value": "NZ", "label": {"es": "Nueva Zelanda", "en": "New Zealand"}},
    {"value": "ZA", "label": {"es": "Sudáfrica", "en": "South Africa"}},
    {"value": "IL", "label": {"es": "Israel", "en": "Israel"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('screen', 'MOVIE', 'countries'), ('screen', 'SERIES', 'countries'));

UPDATE attribute_definitions d SET options = '[
    {"value": "ALTERNATE_ART", "label": {"es": "Arte alternativo", "en": "Alternate art"}},
    {"value": "PARALLEL", "label": {"es": "Paralela", "en": "Parallel"}},
    {"value": "FULL_ART", "label": {"es": "Arte completo", "en": "Full art"}},
    {"value": "MANGA", "label": {"es": "Manga", "en": "Manga"}},
    {"value": "SP", "label": {"es": "SP", "en": "SP"}},
    {"value": "WANTED", "label": {"es": "Wanted", "en": "Wanted"}},
    {"value": "SPECIAL_FOIL", "label": {"es": "Foil especial", "en": "Special foil"}},
    {"value": "REPRINT", "label": {"es": "Reimpresión", "en": "Reprint"}},
    {"value": "EVENT", "label": {"es": "Promo o torneo", "en": "Promo or tournament"}},
    {"value": "BORDERLESS", "label": {"es": "Sin borde", "en": "Borderless"}},
    {"value": "SHOWCASE", "label": {"es": "Showcase", "en": "Showcase"}},
    {"value": "EXTENDED_ART", "label": {"es": "Arte extendido", "en": "Extended art"}},
    {"value": "RETRO", "label": {"es": "Marco antiguo", "en": "Retro frame"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('tcg', 'CARD', 'treatment'));

UPDATE attribute_definitions d SET options = '[
    {"value": "SLASH", "label": {"es": "Corte", "en": "Slash"}},
    {"value": "STRIKE", "label": {"es": "Golpe", "en": "Strike"}},
    {"value": "RANGED", "label": {"es": "Distancia", "en": "Ranged"}},
    {"value": "SPECIAL", "label": {"es": "Especial", "en": "Special"}},
    {"value": "WISDOM", "label": {"es": "Sabiduría", "en": "Wisdom"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('tcg', 'CARD', 'strikeType'));

UPDATE attribute_definitions d SET options = '[
    {"value": "NORMAL", "label": {"es": "Normal", "en": "Normal"}},
    {"value": "EFFECT", "label": {"es": "Efecto", "en": "Effect"}},
    {"value": "FUSION", "label": {"es": "Fusión", "en": "Fusion"}},
    {"value": "SYNCHRO", "label": {"es": "Sincronía", "en": "Synchro"}},
    {"value": "XYZ", "label": {"es": "Xyz", "en": "Xyz"}},
    {"value": "LINK", "label": {"es": "Enlace", "en": "Link"}},
    {"value": "RITUAL", "label": {"es": "Ritual", "en": "Ritual"}},
    {"value": "PENDULUM", "label": {"es": "Péndulo", "en": "Pendulum"}},
    {"value": "TOKEN", "label": {"es": "Ficha", "en": "Token"}},
    {"value": "SKILL", "label": {"es": "Habilidad", "en": "Skill"}}]'::jsonb
FROM filter_types f
WHERE d.schema_id = f.schema_id AND d.options = '[]' AND (f.hobby, f.type, d.key) IN (('tcg', 'CARD', 'ygoFrame'));

-- Más plataformas: las de antes no estaban

UPDATE attribute_definitions d
SET options = d.options || (SELECT coalesce(jsonb_agg(n), '[]'::jsonb) FROM jsonb_array_elements('[
    {"value": "PS1", "label": {"es": "PlayStation", "en": "PlayStation"}},
    {"value": "PS2", "label": {"es": "PlayStation 2", "en": "PlayStation 2"}},
    {"value": "PSP", "label": {"es": "PSP", "en": "PSP"}},
    {"value": "PSVR", "label": {"es": "PlayStation VR", "en": "PlayStation VR"}},
    {"value": "PSVR2", "label": {"es": "PlayStation VR2", "en": "PlayStation VR2"}},
    {"value": "XBOX", "label": {"es": "Xbox", "en": "Xbox"}},
    {"value": "N64", "label": {"es": "Nintendo 64", "en": "Nintendo 64"}},
    {"value": "GAMECUBE", "label": {"es": "GameCube", "en": "GameCube"}},
    {"value": "SNES", "label": {"es": "Super Nintendo", "en": "Super Nintendo"}},
    {"value": "NES", "label": {"es": "NES", "en": "NES"}},
    {"value": "GAME_BOY", "label": {"es": "Game Boy", "en": "Game Boy"}},
    {"value": "GBC", "label": {"es": "Game Boy Color", "en": "Game Boy Color"}},
    {"value": "MEGA_DRIVE", "label": {"es": "Mega Drive", "en": "Mega Drive"}},
    {"value": "MASTER_SYSTEM", "label": {"es": "Master System", "en": "Master System"}},
    {"value": "GAME_GEAR", "label": {"es": "Game Gear", "en": "Game Gear"}},
    {"value": "SATURN", "label": {"es": "Sega Saturn", "en": "Sega Saturn"}},
    {"value": "DREAMCAST", "label": {"es": "Dreamcast", "en": "Dreamcast"}},
    {"value": "DOS", "label": {"es": "MS-DOS", "en": "MS-DOS"}},
    {"value": "WEB", "label": {"es": "Navegador", "en": "Web browser"}},
    {"value": "ARCADE", "label": {"es": "Recreativa", "en": "Arcade"}},
    {"value": "STEAM_VR", "label": {"es": "SteamVR", "en": "SteamVR"}},
    {"value": "QUEST_2", "label": {"es": "Meta Quest 2", "en": "Meta Quest 2"}},
    {"value": "QUEST_3", "label": {"es": "Meta Quest 3", "en": "Meta Quest 3"}}]'::jsonb) n
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(d.options) x WHERE x ->> 'value' = n ->> 'value'))
FROM filter_types f
WHERE d.schema_id = f.schema_id AND f.hobby = 'gaming' AND f.type IN ('GAME', 'DLC') AND d.key = 'platforms';

-- One Piece comparte categoría, colores y rareza con los demás juegos

UPDATE attribute_definitions d
SET options = d.options || (SELECT coalesce(jsonb_agg(n), '[]'::jsonb) FROM jsonb_array_elements('[
    {"value": "LEADER", "label": {"es": "Líder", "en": "Leader"}},
    {"value": "CHARACTER", "label": {"es": "Personaje", "en": "Character"}},
    {"value": "EVENT", "label": {"es": "Evento", "en": "Event"}},
    {"value": "STAGE", "label": {"es": "Escenario", "en": "Stage"}}]'::jsonb) n
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(d.options) x WHERE x ->> 'value' = n ->> 'value'))
FROM filter_types f
WHERE d.schema_id = f.schema_id AND f.hobby = 'tcg' AND f.type IN ('CARD') AND d.key = 'category';

UPDATE attribute_definitions d
SET options = d.options || (SELECT coalesce(jsonb_agg(n), '[]'::jsonb) FROM jsonb_array_elements('[
    {"value": "P", "label": {"es": "Morado", "en": "Purple"}},
    {"value": "Y", "label": {"es": "Amarillo", "en": "Yellow"}},
    {"value": "C", "label": {"es": "Incoloro", "en": "Colorless"}}]'::jsonb) n
    WHERE NOT EXISTS (SELECT 1 FROM jsonb_array_elements(d.options) x WHERE x ->> 'value' = n ->> 'value'))
FROM filter_types f
WHERE d.schema_id = f.schema_id AND f.hobby = 'tcg' AND f.type IN ('CARD') AND d.key = 'colors';

-- 4. Orden de los filtros y de la ficha: primero lo que más se usa

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['origin', 'genres', 'tags', 'year', 'season', 'format', 'status', 'demographic', 'studio', 'source', 'score', 'episodes', 'originalTitle', 'aliases'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'anime-manga' AND f.type = 'ANIME';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['origin', 'genres', 'tags', 'year', 'format', 'status', 'demographic', 'author', 'source', 'score', 'volumes', 'chapters', 'originalTitle', 'aliases'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'anime-manga' AND f.type = 'MANGA';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['platforms', 'genres', 'themes', 'year', 'gameModes', 'perspectives', 'saga', 'developer', 'publisher', 'pegi', 'rating', 'engine', 'website', 'aliases'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'gaming' AND f.type = 'GAME';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['platforms', 'genres', 'themes', 'year', 'perspectives', 'saga', 'developer', 'publisher', 'rating', 'aliases'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'gaming' AND f.type = 'DLC';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['platformType', 'manufacturer', 'generation'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'gaming' AND f.type = 'PLATFORM';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['genres', 'authors', 'year', 'saga', 'languages', 'publisher', 'pages', 'rating', 'isbn'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'books' AND f.type = 'BOOK';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['genres', 'year', 'cast', 'director', 'saga', 'countries', 'language', 'runtime', 'rating', 'originalTitle'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'screen' AND f.type = 'MOVIE';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['genres', 'year', 'status', 'network', 'cast', 'creator', 'countries', 'language', 'seasons', 'episodes', 'rating', 'originalTitle'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'screen' AND f.type = 'SERIES';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['theme', 'subtheme', 'year', 'pieces', 'setNumber'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'lego' AND f.type = 'SET';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['system', 'faction', 'year', 'models', 'sku'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'warhammer' AND f.type = 'KIT';

UPDATE attribute_definitions d SET sort_order = coalesce(array_position(ARRAY['game', 'year', 'set', 'printedIn', 'setCode', 'collectorNumber', 'category', 'ygoFrame', 'pokemon', 'pokemonTypes', 'ygoAttribute', 'colors', 'strikeType', 'crew', 'subtypes', 'archetype', 'level', 'cost', 'manaCost', 'counter', 'power', 'defense', 'keywords', 'rarity', 'rarityDetail', 'treatment', 'marketPrice', 'marketPriceLow', 'cardType', 'artist', 'cardmarketId'], d.key::text), 100 + d.sort_order)
FROM filter_types f WHERE d.schema_id = f.schema_id AND f.hobby = 'tcg' AND f.type = 'CARD';


-- 5. El año ya se sabe por la fecha de salida
UPDATE items i
SET attributes = i.attributes || jsonb_build_object('year', extract(YEAR FROM i.release_date)::int::text)
FROM filter_types f
WHERE i.content_type_id = f.type_id AND i.release_date IS NOT NULL AND i.attributes ->> 'year' IS NULL
  AND EXISTS (SELECT 1 FROM attribute_definitions d WHERE d.schema_id = f.schema_id AND d.key = 'year' AND d.data_type = 'ENUM');

-- 6. Cómo se traduce lo que da cada fuente

UPDATE integrations SET mapping = mapping || '{"themes": {"1": "ACTION", "17": "FANTASY", "18": "SCI_FI", "19": "HORROR", "20": "THRILLER", "21": "SURVIVAL", "22": "HISTORICAL", "23": "STEALTH", "27": "COMEDY", "28": "BUSINESS", "31": "DRAMA", "32": "NON_FICTION", "33": "SANDBOX", "34": "EDUCATIONAL", "35": "KIDS", "38": "OPEN_WORLD", "39": "WARFARE", "40": "PARTY", "41": "FOUR_X", "43": "MYSTERY", "44": "ROMANCE"}, "perspectives": {"1": "FIRST_PERSON", "2": "THIRD_PERSON", "3": "BIRD_VIEW", "4": "SIDE_VIEW", "5": "TEXT", "6": "AUDITORY", "7": "VR"}}'::jsonb
    || jsonb_build_object('platforms', '{"7": "PS1", "8": "PS2", "38": "PSP", "165": "PSVR", "390": "PSVR2", "11": "XBOX", "4": "N64", "21": "GAMECUBE", "19": "SNES", "18": "NES", "33": "GAME_BOY", "22": "GBC", "29": "MEGA_DRIVE", "64": "MASTER_SYSTEM", "35": "GAME_GEAR", "32": "SATURN", "23": "DREAMCAST", "13": "DOS", "82": "WEB", "52": "ARCADE", "163": "STEAM_VR", "386": "QUEST_2", "471": "QUEST_3"}'::jsonb || coalesce(mapping -> 'platforms', '{}'::jsonb))
WHERE code = 'IGDB';

UPDATE integrations SET mapping = mapping || '{"tags": {"4-koma": "4_KOMA", "Acrobatics": "ACROBATICS", "Acting": "ACTING", "Adoption": "ADOPTION", "Afterlife": "AFTERLIFE", "Age Regression": "AGE_REGRESSION", "Agriculture": "AGRICULTURE", "Alchemy": "ALCHEMY", "Aliens": "ALIENS", "Alternate Universe": "ALTERNATE_UNIVERSE", "Amnesia": "AMNESIA", "Angels": "ANGELS", "Animals": "ANIMALS", "Anthology": "ANTHOLOGY", "Anthropomorphism": "ANTHROPOMORPHISM", "Anti-Hero": "ANTI_HERO", "Archery": "ARCHERY", "Artificial Intelligence": "ARTIFICIAL_INTELLIGENCE", "Assassins": "ASSASSINS", "Athletics": "ATHLETICS", "Augmented Reality": "AUGMENTED_REALITY", "Aviation": "AVIATION", "Badminton": "BADMINTON", "Band": "BAND", "Baseball": "BASEBALL", "Basketball": "BASKETBALL", "Battle Royale": "BATTLE_ROYALE", "Biographical": "BIOGRAPHICAL", "Board Game": "BOARD_GAME", "Body Horror": "BODY_HORROR", "Body Swapping": "BODY_SWAPPING", "Boxing": "BOXING", "Boys'' Love": "BOYS_LOVE", "Bullying": "BULLYING", "Butler": "BUTLER", "Calligraphy": "CALLIGRAPHY", "Card Battle": "CARD_BATTLE", "Cars": "CARS", "Chibi": "CHIBI", "Chuunibyou": "CHUUNIBYOU", "Circus": "CIRCUS", "Class Struggle": "CLASS_STRUGGLE", "Classical Music": "CLASSICAL_MUSIC", "Clone": "CLONE", "Cohabitation": "COHABITATION", "College": "COLLEGE", "Coming of Age": "COMING_OF_AGE", "Conspiracy": "CONSPIRACY", "Cosmic Horror": "COSMIC_HORROR", "Cosplay": "COSPLAY", "Creature Taming": "CREATURE_TAMING", "Crime": "CRIME", "Criminal Organization": "CRIMINAL_ORGANIZATION", "Crossdressing": "CROSSDRESSING", "Crossover": "CROSSOVER", "Cultivation": "CULTIVATION", "Curses": "CURSES", "Cute Girls Doing Cute Things": "CUTE_GIRLS_DOING_CUTE_THINGS", "Cyberpunk": "CYBERPUNK", "Cyborg": "CYBORG", "Cycling": "CYCLING", "Dancing": "DANCING", "Death Game": "DEATH_GAME", "Delinquents": "DELINQUENTS", "Demons": "DEMONS", "Detective": "DETECTIVE", "Dinosaurs": "DINOSAURS", "Disability": "DISABILITY", "Dragons": "DRAGONS", "Drawing": "DRAWING", "Drugs": "DRUGS", "Dungeon": "DUNGEON", "Dystopian": "DYSTOPIAN", "E-Sports": "E_SPORTS", "Economics": "ECONOMICS", "Educational": "EDUCATIONAL", "Elf": "ELF", "Ensemble Cast": "ENSEMBLE_CAST", "Environmental": "ENVIRONMENTAL", "Episodic": "EPISODIC", "Espionage": "ESPIONAGE", "Exorcism": "EXORCISM", "Fairy": "FAIRY", "Fairy Tale": "FAIRY_TALE", "Family Life": "FAMILY_LIFE", "Fashion": "FASHION", "Female Harem": "FEMALE_HAREM", "Female Protagonist": "FEMALE_PROTAGONIST", "Fishing": "FISHING", "Food": "FOOD", "Football": "FOOTBALL", "Found Family": "FOUND_FAMILY", "Fugitive": "FUGITIVE", "Gambling": "GAMBLING", "Gangs": "GANGS", "Gender Bending": "GENDER_BENDING", "Ghost": "GHOST", "Go": "GO", "Goblin": "GOBLIN", "Gods": "GODS", "Golf": "GOLF", "Gore": "GORE", "Guns": "GUNS", "Gyaru": "GYARU", "Henshin": "HENSHIN", "Historical": "HISTORICAL", "Human Experimentation": "HUMAN_EXPERIMENTATION", "Idol": "IDOL", "Ice Sports": "ICE_SPORTS", "Isekai": "ISEKAI", "Iyashikei": "IYASHIKEI", "Kaiju": "KAIJU", "Karuta": "KARUTA", "Kemonomimi": "KEMONOMIMI", "Kingdom Management": "KINGDOM_MANAGEMENT", "Kuudere": "KUUDERE", "LGBTQ+ Themes": "LGBTQ_THEMES", "Love Triangle": "LOVE_TRIANGLE", "Mafia": "MAFIA", "Magic": "MAGIC", "Mahjong": "MAHJONG", "Maids": "MAIDS", "Male Harem": "MALE_HAREM", "Male Protagonist": "MALE_PROTAGONIST", "Marriage": "MARRIAGE", "Martial Arts": "MARTIAL_ARTS", "Medicine": "MEDICINE", "Medieval": "MEDIEVAL", "Memory Manipulation": "MEMORY_MANIPULATION", "Mermaid": "MERMAID", "Military": "MILITARY", "Monster Girl": "MONSTER_GIRL", "Motorcycles": "MOTORCYCLES", "Mountaineering": "MOUNTAINEERING", "Musical Theater": "MUSICAL_THEATER", "Mythology": "MYTHOLOGY", "Necromancy": "NECROMANCY", "Nekomimi": "NEKOMIMI", "Ninja": "NINJA", "Noir": "NOIR", "Office": "OFFICE", "Office Lady": "OFFICE_LADY", "Orphan": "ORPHAN", "Otaku Culture": "OTAKU_CULTURE", "Pandemic": "PANDEMIC", "Parenthood": "PARENTHOOD", "Parody": "PARODY", "Philosophy": "PHILOSOPHY", "Photography": "PHOTOGRAPHY", "Pirates": "PIRATES", "Police": "POLICE", "Politics": "POLITICS", "Post-Apocalyptic": "POST_APOCALYPTIC", "Primarily Adult Cast": "PRIMARILY_ADULT_CAST", "Primarily Animal Cast": "PRIMARILY_ANIMAL_CAST", "Primarily Child Cast": "PRIMARILY_CHILD_CAST", "Prison": "PRISON", "Real Robot": "REAL_ROBOT", "Rehabilitation": "REHABILITATION", "Reincarnation": "REINCARNATION", "Religion": "RELIGION", "Restaurant": "RESTAURANT", "Revenge": "REVENGE", "Reverse Isekai": "REVERSE_ISEKAI", "Robots": "ROBOTS", "Rock Music": "ROCK_MUSIC", "Royal Affairs": "ROYAL_AFFAIRS", "Rugby": "RUGBY", "Rural": "RURAL", "Samurai": "SAMURAI", "Satire": "SATIRE", "School": "SCHOOL", "School Club": "SCHOOL_CLUB", "Shapeshifting": "SHAPESHIFTING", "Ships": "SHIPS", "Shogi": "SHOGI", "Shrine Maiden": "SHRINE_MAIDEN", "Skeleton": "SKELETON", "Slapstick": "SLAPSTICK", "Slavery": "SLAVERY", "Space": "SPACE", "Space Opera": "SPACE_OPERA", "Spearplay": "SPEARPLAY", "Steampunk": "STEAMPUNK", "Stop Motion": "STOP_MOTION", "Super Power": "SUPER_POWER", "Super Robot": "SUPER_ROBOT", "Superhero": "SUPERHERO", "Surreal Comedy": "SURREAL_COMEDY", "Survival": "SURVIVAL", "Swimming": "SWIMMING", "Swordplay": "SWORDPLAY", "Table Tennis": "TABLE_TENNIS", "Tanks": "TANKS", "Teacher": "TEACHER", "Tennis": "TENNIS", "Terrorism": "TERRORISM", "Time Loop": "TIME_LOOP", "Time Manipulation": "TIME_MANIPULATION", "Time Skip": "TIME_SKIP", "Tokusatsu": "TOKUSATSU", "Tomboy": "TOMBOY", "Tragedy": "TRAGEDY", "Trains": "TRAINS", "Transgender": "TRANSGENDER", "Travel": "TRAVEL", "Tsundere": "TSUNDERE", "Twins": "TWINS", "Unrequited Love": "UNREQUITED_LOVE", "Urban": "URBAN", "Urban Fantasy": "URBAN_FANTASY", "Vampire": "VAMPIRE", "Video Games": "VIDEO_GAMES", "Vikings": "VIKINGS", "Villainess": "VILLAINESS", "Virtual World": "VIRTUAL_WORLD", "Volleyball": "VOLLEYBALL", "VTuber": "VTUBER", "War": "WAR", "Werewolf": "WEREWOLF", "Witch": "WITCH", "Work": "WORK", "Wrestling": "WRESTLING", "Writing": "WRITING", "Wuxia": "WUXIA", "Yakuza": "YAKUZA", "Yandere": "YANDERE", "Youkai": "YOUKAI", "Yuri": "YURI", "Zombie": "ZOMBIE"}}'::jsonb WHERE code = 'ANILIST';

UPDATE integrations SET mapping = mapping || '{"languages": {"spa": "ES", "eng": "EN", "fre": "FR", "ger": "DE", "ita": "IT", "por": "PT", "cat": "CA", "glg": "GL", "baq": "EU", "jpn": "JA", "kor": "KO", "chi": "ZH", "rus": "RU", "pol": "PL", "dut": "NL", "swe": "SV", "nor": "NO", "dan": "DA", "fin": "FI", "tur": "TR", "ara": "AR", "heb": "HE", "hin": "HI", "tha": "TH", "gre": "EL", "cze": "CS", "ukr": "UK", "rum": "RO", "hun": "HU", "ind": "ID", "lat": "LA"}}'::jsonb WHERE code = 'OPENLIBRARY';

UPDATE integrations SET mapping = mapping || '{"countries": {"US": "US", "ES": "ES", "GB": "GB", "FR": "FR", "DE": "DE", "IT": "IT", "PT": "PT", "IE": "IE", "BE": "BE", "NL": "NL", "SE": "SE", "NO": "NO", "DK": "DK", "FI": "FI", "PL": "PL", "CZ": "CZ", "AT": "AT", "CH": "CH", "GR": "GR", "RU": "RU", "UA": "UA", "TR": "TR", "JP": "JP", "KR": "KR", "CN": "CN", "HK": "HK", "TW": "TW", "IN": "IN", "TH": "TH", "ID": "ID", "PH": "PH", "CA": "CA", "MX": "MX", "AR": "AR", "CL": "CL", "CO": "CO", "BR": "BR", "PE": "PE", "AU": "AU", "NZ": "NZ", "ZA": "ZA", "IL": "IL"}, "languages": {"es": "ES", "en": "EN", "fr": "FR", "de": "DE", "it": "IT", "pt": "PT", "ca": "CA", "gl": "GL", "eu": "EU", "ja": "JA", "ko": "KO", "zh": "ZH", "cn": "CN", "ru": "RU", "pl": "PL", "nl": "NL", "sv": "SV", "no": "NO", "da": "DA", "fi": "FI", "tr": "TR", "ar": "AR", "he": "HE", "hi": "HI", "th": "TH", "el": "EL", "cs": "CS", "uk": "UK", "ro": "RO", "hu": "HU", "id": "ID", "la": "LA"}}'::jsonb WHERE code = 'TMDB';


-- 7. Lo ya importado se vuelve a pedir una vez a su fuente (ADR-138). Pokémon no: ya lo tenía todo
UPDATE external_references r SET checksum = NULL
FROM integrations n
WHERE n.id = r.integration_id AND n.code IN ('IGDB', 'ANILIST', 'OPENLIBRARY', 'TMDB', 'REBRICKABLE', 'SCRYFALL', 'YGOPRODECK');
UPDATE integrations SET last_sync_at = NULL
WHERE code IN ('IGDB', 'ANILIST', 'OPENLIBRARY', 'TMDB', 'REBRICKABLE', 'SCRYFALL', 'YGOPRODECK');

-- 8. One Piece. Donde ya se usan las cartas de Pokémon entra activa y trae su catálogo entero sola:
--    la primera importación queda como cortada y el programador la reanuda (ADR-136)
INSERT INTO integrations (id, code, connector, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
SELECT '01900000-0000-7000-8000-000000000924', 'OPTCG', 'OPTCG', 'OPTCG API (One Piece)', h.id, t.id, '{}',
       coalesce((SELECT active FROM integrations WHERE code = 'TCGDEX'), false), '0 30 5 * * MON'
FROM hobbies h JOIN content_types t ON t.hobby_id = h.id AND t.code = 'CARD'
WHERE h.slug = 'tcg';
INSERT INTO integration_jobs (id, integration_id, type, params, status, stats, error, created_at, finished_at)
SELECT gen_random_uuid(), i.id, 'FULL', '{"all": true}', 'FAILED', '{}', 'Pending first import', now(), now()
FROM integrations i WHERE i.code = 'OPTCG' AND i.active;

-- 9. Lo que se lleva a vender (ADR-232)
ALTER TABLE user_items ADD COLUMN for_sale boolean NOT NULL DEFAULT false;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.11', DATE '2026-12-22', '{"es": "One Piece y más filtros", "en": "One Piece and more filters"}', '[
  {"type": "NEW", "text": {"es": "Cartas de One Piece: todas las expansiones, mazos y promos en inglés, con sus versiones y su precio. El escáner también las lee.", "en": "One Piece cards: every set, deck and promo in English, with their versions and prices. The scanner reads them too."}},
  {"type": "NEW", "text": {"es": "Vender en modo feria, en Compras y ventas: elige en casa las cartas que llevas y allí las tienes delante. Tocas las que te compran, cobras y quedan apuntadas y fuera de tu colección.", "en": "Sell in fair mode, in Buying & selling: pick the cards you are taking and have them at hand there. Tap the ones people buy, get paid, and they are recorded and out of your collection."}},
  {"type": "IMPROVED", "text": {"es": "Filtros mucho más completos en todos los hobbies. En videojuegos, por temática, saga, desarrolladora o año; en anime y manga, por temas, demografía, estudio o autor; en libros, por género, autor o idioma; en series y películas, por reparto, país o plataforma.", "en": "Much more complete filters in every hobby. Video games by theme, series, developer or year; anime and manga by themes, demographic, studio or author; books by genre, author or language; series and films by cast, country or network."}},
  {"type": "IMPROVED", "text": {"es": "Las cartas se filtran también por precio y versión. Magic, por habilidades, subtipo y coste; Yu-Gi-Oh!, por arquetipo, clase, nivel y edición.", "en": "Cards can also be filtered by price and version. Magic by abilities, subtype and cost; Yu-Gi-Oh! by archetype, kind, level and set."}},
  {"type": "IMPROVED", "text": {"es": "En los videojuegos ya no hace falta elegir antes el tipo para ver los filtros.", "en": "In video games you no longer need to pick a type before seeing the filters."}}
]'::jsonb, true);
