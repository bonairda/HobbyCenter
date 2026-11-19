-- Fase 7 · Hobby piloto Gaming e Integration (IGDB)
-- Ver Documentacion/04-modelo-datos.md#integration y ADR-041 / ADR-043.
-- Gaming se siembra con ids fijos para que staging y producción tengan la misma
-- configuración; después se administra desde /admin como cualquier otro hobby.

-- Hobby Gaming ---------------------------------------------------------------

INSERT INTO hobbies (id, slug, name_i18n, description_i18n, icon, color, status, sort_order)
VALUES ('01900000-0000-7000-8000-000000000701', 'gaming', '{"es": "Videojuegos", "en": "Video games"}',
        '{"es": "Tu biblioteca de videojuegos: colección, wishlist y lo que estás jugando.", "en": "Your video game library: collection, wishlist and what you are playing."}',
        'sports_esports', '#3f51b5', 'ACTIVE', 0);

INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000701', 'COLLECTION', true, '{}'),
       ('01900000-0000-7000-8000-000000000701', 'WISHLIST', true, '{}'),
       ('01900000-0000-7000-8000-000000000701', 'LISTS', true, '{}'),
       ('01900000-0000-7000-8000-000000000701', 'TRACKING', true, '{"states": [
          {"code": "PLAYING", "label": {"es": "Jugando", "en": "Playing"}},
          {"code": "BACKLOG", "label": {"es": "Pendiente", "en": "Backlog"}},
          {"code": "ON_HOLD", "label": {"es": "En pausa", "en": "On hold"}},
          {"code": "COMPLETED", "label": {"es": "Completado", "en": "Completed"}},
          {"code": "DROPPED", "label": {"es": "Abandonado", "en": "Dropped"}}]}');

INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order)
VALUES ('01900000-0000-7000-8000-000000000702', '01900000-0000-7000-8000-000000000701', 'GAME',
        '{"es": "Juego", "en": "Game"}', 'sports_esports', true, true, 0),
       ('01900000-0000-7000-8000-000000000703', '01900000-0000-7000-8000-000000000701', 'DLC',
        '{"es": "DLC / expansión", "en": "DLC / expansion"}', 'extension', true, true, 1),
       ('01900000-0000-7000-8000-000000000704', '01900000-0000-7000-8000-000000000701', 'PLATFORM',
        '{"es": "Plataforma", "en": "Platform"}', 'videogame_asset', true, false, 2);

INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
VALUES ('01900000-0000-7000-8000-000000000712', '01900000-0000-7000-8000-000000000702', 1, 'PUBLISHED', now()),
       ('01900000-0000-7000-8000-000000000713', '01900000-0000-7000-8000-000000000703', 1, 'PUBLISHED', now()),
       ('01900000-0000-7000-8000-000000000714', '01900000-0000-7000-8000-000000000704', 1, 'PUBLISHED', now());

UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000712' WHERE id = '01900000-0000-7000-8000-000000000702';
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000713' WHERE id = '01900000-0000-7000-8000-000000000703';
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000000714' WHERE id = '01900000-0000-7000-8000-000000000704';

-- Opciones compartidas por juegos y DLC
CREATE TEMPORARY TABLE gaming_options (key varchar(60), options jsonb) ON COMMIT DROP;
INSERT INTO gaming_options
VALUES ('platforms', '[
  {"value": "PC", "label": {"es": "PC (Windows)", "en": "PC (Windows)"}},
  {"value": "MAC", "label": {"es": "Mac", "en": "Mac"}},
  {"value": "LINUX", "label": {"es": "Linux", "en": "Linux"}},
  {"value": "PS5", "label": {"es": "PlayStation 5", "en": "PlayStation 5"}},
  {"value": "PS4", "label": {"es": "PlayStation 4", "en": "PlayStation 4"}},
  {"value": "PS3", "label": {"es": "PlayStation 3", "en": "PlayStation 3"}},
  {"value": "PS_VITA", "label": {"es": "PlayStation Vita", "en": "PlayStation Vita"}},
  {"value": "XBOX_SERIES", "label": {"es": "Xbox Series X|S", "en": "Xbox Series X|S"}},
  {"value": "XBOX_ONE", "label": {"es": "Xbox One", "en": "Xbox One"}},
  {"value": "XBOX_360", "label": {"es": "Xbox 360", "en": "Xbox 360"}},
  {"value": "SWITCH_2", "label": {"es": "Nintendo Switch 2", "en": "Nintendo Switch 2"}},
  {"value": "SWITCH", "label": {"es": "Nintendo Switch", "en": "Nintendo Switch"}},
  {"value": "WII_U", "label": {"es": "Wii U", "en": "Wii U"}},
  {"value": "WII", "label": {"es": "Wii", "en": "Wii"}},
  {"value": "N3DS", "label": {"es": "Nintendo 3DS", "en": "Nintendo 3DS"}},
  {"value": "NDS", "label": {"es": "Nintendo DS", "en": "Nintendo DS"}},
  {"value": "GBA", "label": {"es": "Game Boy Advance", "en": "Game Boy Advance"}},
  {"value": "IOS", "label": {"es": "iOS", "en": "iOS"}},
  {"value": "ANDROID", "label": {"es": "Android", "en": "Android"}}]'),
       ('genres', '[
  {"value": "ADVENTURE", "label": {"es": "Aventura", "en": "Adventure"}},
  {"value": "ARCADE", "label": {"es": "Arcade", "en": "Arcade"}},
  {"value": "CARD_BOARD", "label": {"es": "Cartas y tablero", "en": "Card & board"}},
  {"value": "FIGHTING", "label": {"es": "Lucha", "en": "Fighting"}},
  {"value": "HACK_SLASH", "label": {"es": "Hack and slash", "en": "Hack and slash"}},
  {"value": "INDIE", "label": {"es": "Indie", "en": "Indie"}},
  {"value": "MOBA", "label": {"es": "MOBA", "en": "MOBA"}},
  {"value": "MUSIC", "label": {"es": "Música", "en": "Music"}},
  {"value": "PINBALL", "label": {"es": "Pinball", "en": "Pinball"}},
  {"value": "PLATFORM", "label": {"es": "Plataformas", "en": "Platform"}},
  {"value": "POINT_CLICK", "label": {"es": "Point and click", "en": "Point and click"}},
  {"value": "PUZZLE", "label": {"es": "Puzle", "en": "Puzzle"}},
  {"value": "QUIZ", "label": {"es": "Preguntas", "en": "Quiz"}},
  {"value": "RACING", "label": {"es": "Carreras", "en": "Racing"}},
  {"value": "RPG", "label": {"es": "Rol (RPG)", "en": "Role-playing (RPG)"}},
  {"value": "RTS", "label": {"es": "Estrategia en tiempo real", "en": "Real-time strategy"}},
  {"value": "SHOOTER", "label": {"es": "Disparos", "en": "Shooter"}},
  {"value": "SIMULATOR", "label": {"es": "Simulación", "en": "Simulator"}},
  {"value": "SPORT", "label": {"es": "Deportes", "en": "Sport"}},
  {"value": "STRATEGY", "label": {"es": "Estrategia", "en": "Strategy"}},
  {"value": "TACTICAL", "label": {"es": "Táctico", "en": "Tactical"}},
  {"value": "TURN_BASED", "label": {"es": "Estrategia por turnos", "en": "Turn-based strategy"}},
  {"value": "VISUAL_NOVEL", "label": {"es": "Novela visual", "en": "Visual novel"}}]'),
       ('gameModes', '[
  {"value": "SINGLE_PLAYER", "label": {"es": "Un jugador", "en": "Single player"}},
  {"value": "MULTIPLAYER", "label": {"es": "Multijugador", "en": "Multiplayer"}},
  {"value": "COOP", "label": {"es": "Cooperativo", "en": "Co-operative"}},
  {"value": "SPLIT_SCREEN", "label": {"es": "Pantalla dividida", "en": "Split screen"}},
  {"value": "MMO", "label": {"es": "MMO", "en": "MMO"}},
  {"value": "BATTLE_ROYALE", "label": {"es": "Battle royale", "en": "Battle royale"}}]'),
       ('pegi', '[
  {"value": "PEGI_3", "label": {"es": "PEGI 3", "en": "PEGI 3"}},
  {"value": "PEGI_7", "label": {"es": "PEGI 7", "en": "PEGI 7"}},
  {"value": "PEGI_12", "label": {"es": "PEGI 12", "en": "PEGI 12"}},
  {"value": "PEGI_16", "label": {"es": "PEGI 16", "en": "PEGI 16"}},
  {"value": "PEGI_18", "label": {"es": "PEGI 18", "en": "PEGI 18"}}]');

-- GAME
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), '01900000-0000-7000-8000-000000000712', a.key, a.label::jsonb, a.data_type,
       COALESCE((SELECT o.options FROM gaming_options o WHERE o.key = a.key), '[]'::jsonb), a.validation::jsonb,
       a.searchable, a.filterable, a.sort_order, a.group_key
FROM (VALUES ('platforms', '{"es": "Plataformas", "en": "Platforms"}', 'MULTI_ENUM', '{}', true, true, 0, 'general'),
             ('genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '{}', true, true, 1, 'general'),
             ('gameModes', '{"es": "Modos de juego", "en": "Game modes"}', 'MULTI_ENUM', '{}', false, true, 2, 'general'),
             ('developer', '{"es": "Desarrolladora", "en": "Developer"}', 'STRING', '{"maxLength": 200}', true, false, 3, 'credits'),
             ('publisher', '{"es": "Editora", "en": "Publisher"}', 'STRING', '{"maxLength": 200}', true, false, 4, 'credits'),
             ('pegi', '{"es": "PEGI", "en": "PEGI"}', 'ENUM', '{}', false, true, 5, 'general'),
             ('rating', '{"es": "Valoración (IGDB)", "en": "Rating (IGDB)"}', 'INTEGER', '{"min": 0, "max": 100}', false, false, 6, 'general'),
             ('website', '{"es": "Web oficial", "en": "Official website"}', 'URL', '{"maxLength": 500}', false, false, 7, 'credits'))
         AS a(key, label, data_type, validation, searchable, filterable, sort_order, group_key);

-- DLC
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), '01900000-0000-7000-8000-000000000713', a.key, a.label::jsonb, a.data_type,
       COALESCE((SELECT o.options FROM gaming_options o WHERE o.key = a.key), '[]'::jsonb), a.validation::jsonb,
       a.searchable, a.filterable, a.sort_order, a.group_key
FROM (VALUES ('platforms', '{"es": "Plataformas", "en": "Platforms"}', 'MULTI_ENUM', '{}', true, true, 0, 'general'),
             ('genres', '{"es": "Géneros", "en": "Genres"}', 'MULTI_ENUM', '{}', true, true, 1, 'general'),
             ('developer', '{"es": "Desarrolladora", "en": "Developer"}', 'STRING', '{"maxLength": 200}', true, false, 2, 'credits'),
             ('publisher', '{"es": "Editora", "en": "Publisher"}', 'STRING', '{"maxLength": 200}', true, false, 3, 'credits'),
             ('rating', '{"es": "Valoración (IGDB)", "en": "Rating (IGDB)"}', 'INTEGER', '{"min": 0, "max": 100}', false, false, 4, 'general'))
         AS a(key, label, data_type, validation, searchable, filterable, sort_order, group_key);

-- PLATFORM
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-000000000714', 'manufacturer', '{"es": "Fabricante", "en": "Manufacturer"}',
        'STRING', '[]', '{"maxLength": 100}', true, false, 0, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000714', 'platformType', '{"es": "Tipo", "en": "Type"}',
        'ENUM', '[{"value": "CONSOLE", "label": {"es": "Consola de sobremesa", "en": "Home console"}},
                  {"value": "HANDHELD", "label": {"es": "Portátil", "en": "Handheld"}},
                  {"value": "HYBRID", "label": {"es": "Híbrida", "en": "Hybrid"}},
                  {"value": "PC", "label": {"es": "Ordenador", "en": "Computer"}},
                  {"value": "MOBILE", "label": {"es": "Móvil", "en": "Mobile"}}]', '{}', false, true, 1, 'general'),
       (gen_random_uuid(), '01900000-0000-7000-8000-000000000714', 'generation', '{"es": "Generación", "en": "Generation"}',
        'INTEGER', '[]', '{"min": 1, "max": 20}', false, true, 2, 'general');

-- Integration ----------------------------------------------------------------
-- El item y el hobby se referencian sin FK (tablas de otros módulos, ADR-032).

CREATE TABLE integrations
(
    id                     uuid PRIMARY KEY,
    code                   varchar(30)  NOT NULL UNIQUE,
    name                   varchar(100) NOT NULL,
    hobby_id               uuid         NOT NULL,
    target_content_type_id uuid         NOT NULL,
    credentials_encrypted  bytea,
    mapping                jsonb        NOT NULL DEFAULT '{}'::jsonb,
    active                 boolean      NOT NULL DEFAULT false,
    schedule_cron          varchar(100),
    last_sync_at           timestamptz,
    created_at             timestamptz  NOT NULL DEFAULT now(),
    updated_at             timestamptz  NOT NULL DEFAULT now(),
    updated_by             uuid,
    version                int          NOT NULL DEFAULT 0
);

CREATE TABLE integration_jobs
(
    id             uuid PRIMARY KEY,
    integration_id uuid        NOT NULL REFERENCES integrations (id),
    type           varchar(20) NOT NULL CHECK (type IN ('FULL', 'INCREMENTAL', 'SINGLE')),
    status         varchar(20) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    params         jsonb       NOT NULL DEFAULT '{}'::jsonb,
    requested_by   uuid,
    created_at     timestamptz NOT NULL DEFAULT now(),
    started_at     timestamptz,
    finished_at    timestamptz,
    stats          jsonb       NOT NULL DEFAULT '{}'::jsonb,
    error          text
);
CREATE INDEX integration_jobs_integration_idx ON integration_jobs (integration_id, created_at DESC);

CREATE TABLE external_references
(
    id                  uuid PRIMARY KEY,
    item_id             uuid         NOT NULL,
    integration_id      uuid         NOT NULL REFERENCES integrations (id),
    external_id         varchar(100) NOT NULL,
    external_url        varchar(500),
    external_updated_at timestamptz,
    last_synced_at      timestamptz  NOT NULL DEFAULT now(),
    checksum            varchar(64),
    media               jsonb        NOT NULL DEFAULT '{}'::jsonb, -- {"url de imagen": "file id"} ya descargadas
    UNIQUE (integration_id, external_id),
    UNIQUE (integration_id, item_id)
);
CREATE INDEX external_references_item_idx ON external_references (item_id);

-- Conector IGDB, inactivo hasta que administración guarde las credenciales de Twitch.
-- mapping: id de IGDB → valor de las opciones del schema (editable desde admin).
INSERT INTO integrations (id, code, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
VALUES ('01900000-0000-7000-8000-000000000721', 'IGDB', 'IGDB (Twitch)', '01900000-0000-7000-8000-000000000701',
        '01900000-0000-7000-8000-000000000702', '{
  "dlcType": "DLC",
  "platforms": {"6": "PC", "14": "MAC", "3": "LINUX", "167": "PS5", "48": "PS4", "9": "PS3", "46": "PS_VITA",
                "169": "XBOX_SERIES", "49": "XBOX_ONE", "12": "XBOX_360", "508": "SWITCH_2", "130": "SWITCH",
                "41": "WII_U", "5": "WII", "37": "N3DS", "20": "NDS", "24": "GBA", "39": "IOS", "34": "ANDROID"},
  "genres": {"31": "ADVENTURE", "33": "ARCADE", "35": "CARD_BOARD", "4": "FIGHTING", "25": "HACK_SLASH", "32": "INDIE",
             "36": "MOBA", "7": "MUSIC", "30": "PINBALL", "8": "PLATFORM", "2": "POINT_CLICK", "9": "PUZZLE", "26": "QUIZ",
             "10": "RACING", "12": "RPG", "11": "RTS", "5": "SHOOTER", "13": "SIMULATOR", "14": "SPORT", "15": "STRATEGY",
             "24": "TACTICAL", "16": "TURN_BASED", "34": "VISUAL_NOVEL"},
  "gameModes": {"1": "SINGLE_PLAYER", "2": "MULTIPLAYER", "3": "COOP", "4": "SPLIT_SCREEN", "5": "MMO", "6": "BATTLE_ROYALE"}
}', false, '0 0 4 * * *');

INSERT INTO permissions (code, description)
VALUES ('integration.manage', 'Configurar integraciones externas y lanzar importaciones');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'integration.manage';

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Integraciones", "en": "Integrations"}', 'sync',
        '/admin/integrations', NULL, 'integration.manage', 40);
