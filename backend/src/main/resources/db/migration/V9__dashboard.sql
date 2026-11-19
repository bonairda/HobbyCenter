-- Fase 6 · Dashboard: dashboards del usuario, sus widgets y plantillas.
-- Ver Documentacion/04-modelo-datos.md#dashboard. Los widgets y temas se referencian por
-- código (son tablas de Configuration, sin FK: ADR-032); usuarios y hobbies, por id sin FK.

CREATE TABLE dashboards
(
    id          uuid PRIMARY KEY,
    user_id     uuid         NOT NULL,
    name        varchar(80)  NOT NULL,
    hobby_id    uuid,
    is_default  boolean      NOT NULL DEFAULT false,
    visibility  varchar(20)  NOT NULL DEFAULT 'PRIVATE' CHECK (visibility IN ('PRIVATE', 'PUBLIC')),
    template_id uuid,
    theme_code  varchar(50),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_by  uuid,
    deleted_at  timestamptz,
    version     int          NOT NULL DEFAULT 0
);
CREATE INDEX dashboards_user_idx ON dashboards (user_id) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX dashboards_default_uk ON dashboards (user_id) WHERE is_default AND deleted_at IS NULL;

-- x, y los calcula el servidor colocando los widgets en orden (position) en una rejilla
-- de 12 columnas (ADR-039).
CREATE TABLE dashboard_widgets
(
    id           uuid PRIMARY KEY,
    dashboard_id uuid        NOT NULL REFERENCES dashboards (id) ON DELETE CASCADE,
    widget_code  varchar(50) NOT NULL,
    position     int         NOT NULL,
    x            int         NOT NULL CHECK (x BETWEEN 0 AND 11),
    y            int         NOT NULL CHECK (y >= 0),
    w            int         NOT NULL CHECK (w BETWEEN 1 AND 12),
    h            int         NOT NULL CHECK (h BETWEEN 1 AND 6),
    config       jsonb       NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX dashboard_widgets_dashboard_idx ON dashboard_widgets (dashboard_id, position);

-- layout: [{"widget": "CODE", "w": 6, "h": 2, "config": {}}] en orden de colocación.
-- code: plantillas del sistema (HOME = dashboard por defecto de un usuario nuevo).
CREATE TABLE dashboard_templates
(
    id               uuid PRIMARY KEY,
    code             varchar(50) UNIQUE,
    name_i18n        jsonb       NOT NULL DEFAULT '{}'::jsonb,
    description_i18n jsonb       NOT NULL DEFAULT '{}'::jsonb,
    hobby_id         uuid,
    layout           jsonb       NOT NULL DEFAULT '[]'::jsonb,
    is_public        boolean     NOT NULL DEFAULT true,
    author_user_id   uuid,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    created_by       uuid,
    updated_by       uuid
);
CREATE INDEX dashboard_templates_hobby_idx ON dashboard_templates (hobby_id);

-- Catálogo de widgets (tabla de Configuration creada en V5) ---------------------------
-- config_schema: opciones editables {clave: {type: integer|string|text, min, max, default}}.
INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h)
VALUES (gen_random_uuid(), 'COLLECTION_SUMMARY', '{"es": "Resumen de colección", "en": "Collection summary"}',
        'COLLECTION', '{}', 12, 1, 4, 1),
       (gen_random_uuid(), 'NOW_PLAYING', '{"es": "Jugando ahora", "en": "Now playing"}', 'TRACKING',
        '{"status": {"type": "string", "default": "IN_PROGRESS"}, "limit": {"type": "integer", "min": 1, "max": 12, "default": 6}}',
        8, 2, 4, 2),
       (gen_random_uuid(), 'WISHLIST_TOP', '{"es": "Wishlist top", "en": "Top wishlist"}', 'WISHLIST',
        '{"limit": {"type": "integer", "min": 1, "max": 12, "default": 5}}', 4, 2, 3, 2),
       (gen_random_uuid(), 'RECENTLY_ADDED', '{"es": "Últimos añadidos", "en": "Recently added"}', 'COLLECTION',
        '{"limit": {"type": "integer", "min": 1, "max": 12, "default": 6}}', 8, 2, 4, 2),
       (gen_random_uuid(), 'TRACKING_STATS', '{"es": "Estadísticas de seguimiento", "en": "Tracking stats"}', 'TRACKING',
        '{}', 4, 2, 3, 2),
       (gen_random_uuid(), 'MY_HOBBIES', '{"es": "Mis hobbies", "en": "My hobbies"}', NULL, '{}', 12, 1, 4, 1),
       (gen_random_uuid(), 'NOTE', '{"es": "Nota", "en": "Note"}', NULL,
        '{"text": {"type": "text", "max": 2000, "default": ""}}', 4, 1, 2, 1);

-- tokens.accent: color de acento de las tarjetas del dashboard; DEFAULT usa el del hobby.
INSERT INTO themes (id, code, name_i18n, tokens)
VALUES (gen_random_uuid(), 'DEFAULT', '{"es": "Predeterminado", "en": "Default"}', '{}'),
       (gen_random_uuid(), 'OCEAN', '{"es": "Océano", "en": "Ocean"}', '{"accent": "#0277bd"}'),
       (gen_random_uuid(), 'FOREST', '{"es": "Bosque", "en": "Forest"}', '{"accent": "#2e7d32"}'),
       (gen_random_uuid(), 'SUNSET', '{"es": "Atardecer", "en": "Sunset"}', '{"accent": "#e65100"}'),
       (gen_random_uuid(), 'BERRY', '{"es": "Frutos rojos", "en": "Berry"}', '{"accent": "#ad1457"}');

INSERT INTO dashboard_templates (id, code, name_i18n, description_i18n, layout)
VALUES (gen_random_uuid(), 'HOME', '{"es": "Inicio", "en": "Home"}',
        '{"es": "Tus hobbies, tu colección y lo que tienes entre manos.", "en": "Your hobbies, your collection and what you are into right now."}',
        '[{"widget": "MY_HOBBIES", "w": 12, "h": 1, "config": {}},
          {"widget": "COLLECTION_SUMMARY", "w": 12, "h": 1, "config": {}},
          {"widget": "NOW_PLAYING", "w": 8, "h": 2, "config": {}},
          {"widget": "WISHLIST_TOP", "w": 4, "h": 2, "config": {}},
          {"widget": "RECENTLY_ADDED", "w": 8, "h": 2, "config": {}},
          {"widget": "TRACKING_STATS", "w": 4, "h": 2, "config": {}}]'),
       (gen_random_uuid(), 'COLLECTOR', '{"es": "Coleccionista", "en": "Collector"}',
        '{"es": "Centrado en la colección y la wishlist.", "en": "Focused on collection and wishlist."}',
        '[{"widget": "COLLECTION_SUMMARY", "w": 12, "h": 1, "config": {}},
          {"widget": "RECENTLY_ADDED", "w": 8, "h": 3, "config": {"limit": 12}},
          {"widget": "WISHLIST_TOP", "w": 4, "h": 3, "config": {"limit": 10}}]');

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Dashboards", "en": "Dashboards"}', 'dashboard', '/dashboards', NULL, NULL, 14),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Widgets y temas", "en": "Widgets and themes"}', 'widgets', '/admin/widgets', NULL, 'config.read', 35);
