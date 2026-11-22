-- Fase 12 · Reseñas, estadísticas y logros. Ver Documentacion/04-modelo-datos.md#engagement
-- y ADR-049. Usuarios, items y hobbies se referencian sin FK (ADR-032).

CREATE TABLE item_reviews
(
    id                uuid PRIMARY KEY, -- UUID v7
    item_id           uuid         NOT NULL,
    hobby_id          uuid         NOT NULL, -- denormalizado del item para filtrar
    user_id           uuid         NOT NULL,
    rating            smallint     NOT NULL CHECK (rating BETWEEN 1 AND 10),
    title             varchar(150),
    body              text CHECK (length(body) BETWEEN 1 AND 10000),
    contains_spoilers boolean      NOT NULL DEFAULT false,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    created_by        uuid,
    updated_by        uuid,
    deleted_at        timestamptz,
    version           int          NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX item_reviews_item_user_uk ON item_reviews (item_id, user_id) WHERE deleted_at IS NULL;
CREATE INDEX item_reviews_item_idx ON item_reviews (item_id, id DESC) WHERE deleted_at IS NULL;
CREATE INDEX item_reviews_user_idx ON item_reviews (user_id, id DESC) WHERE deleted_at IS NULL;

CREATE TABLE achievements
(
    id               uuid PRIMARY KEY,
    code             varchar(40)  NOT NULL UNIQUE CHECK (code ~ '^[A-Z0-9_]+$'),
    hobby_id         uuid, -- null = de todos los hobbies
    name_i18n        jsonb        NOT NULL,
    description_i18n jsonb        NOT NULL DEFAULT '{}'::jsonb,
    icon             varchar(40)  NOT NULL DEFAULT 'emoji_events',
    rule             jsonb        NOT NULL, -- {"metric": "COLLECTION_SIZE", "threshold": 10}
    points           int          NOT NULL DEFAULT 10 CHECK (points BETWEEN 0 AND 1000),
    active           boolean      NOT NULL DEFAULT true,
    sort_order       int          NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       uuid,
    updated_by       uuid,
    version          int          NOT NULL DEFAULT 0
);

CREATE TABLE user_achievements
(
    user_id        uuid        NOT NULL,
    achievement_id uuid        NOT NULL REFERENCES achievements (id) ON DELETE CASCADE,
    unlocked_at    timestamptz NOT NULL DEFAULT now(),
    progress       jsonb       NOT NULL DEFAULT '{}'::jsonb, -- {"value": n} al desbloquear
    PRIMARY KEY (user_id, achievement_id)
);
CREATE INDEX user_achievements_recent_idx ON user_achievements (user_id, unlocked_at DESC);

-- Logros iniciales (editables en /admin/achievements)
INSERT INTO achievements (id, code, hobby_id, name_i18n, description_i18n, icon, rule, points, sort_order)
VALUES (gen_random_uuid(), 'FIRST_ITEM', NULL, '{"es": "Primera pieza", "en": "First piece"}',
        '{"es": "Añade tu primer item a la colección.", "en": "Add your first item to your collection."}',
        'inventory_2', '{"metric": "COLLECTION_SIZE", "threshold": 1}', 5, 10),
       (gen_random_uuid(), 'COLLECTOR_25', NULL, '{"es": "Coleccionista", "en": "Collector"}',
        '{"es": "Ten 25 items en tu colección.", "en": "Have 25 items in your collection."}',
        'collections', '{"metric": "COLLECTION_SIZE", "threshold": 25}', 20, 20),
       (gen_random_uuid(), 'COLLECTOR_100', NULL, '{"es": "Gran coleccionista", "en": "Great collector"}',
        '{"es": "Ten 100 items en tu colección.", "en": "Have 100 items in your collection."}',
        'museum', '{"metric": "COLLECTION_SIZE", "threshold": 100}', 50, 30),
       (gen_random_uuid(), 'WISHFUL_10', NULL, '{"es": "Lista de deseos", "en": "Wishful"}',
        '{"es": "Guarda 10 items en tu wishlist.", "en": "Save 10 items to your wishlist."}',
        'favorite', '{"metric": "WISHLIST_SIZE", "threshold": 10}', 10, 40),
       (gen_random_uuid(), 'FINISHER_10', NULL, '{"es": "Hasta el final", "en": "Finisher"}',
        '{"es": "Completa 10 items.", "en": "Complete 10 items."}',
        'task_alt', '{"metric": "COMPLETED", "threshold": 10}', 25, 50),
       (gen_random_uuid(), 'FIRST_REVIEW', NULL, '{"es": "Primera reseña", "en": "First review"}',
        '{"es": "Escribe tu primera reseña.", "en": "Write your first review."}',
        'rate_review', '{"metric": "REVIEWS", "threshold": 1}', 5, 60),
       (gen_random_uuid(), 'CRITIC_10', NULL, '{"es": "Crítico", "en": "Critic"}',
        '{"es": "Escribe 10 reseñas.", "en": "Write 10 reviews."}',
        'reviews', '{"metric": "REVIEWS", "threshold": 10}', 25, 70),
       (gen_random_uuid(), 'CONVERSATIONALIST', NULL, '{"es": "Conversador", "en": "Conversationalist"}',
        '{"es": "Publica 25 mensajes en comunidades.", "en": "Post 25 messages in communities."}',
        'forum', '{"metric": "COMMUNITY_POSTS", "threshold": 25}', 15, 80),
       (gen_random_uuid(), 'GAMER_10', '01900000-0000-7000-8000-000000000701', '{"es": "Jugón", "en": "Gamer"}',
        '{"es": "Ten 10 videojuegos en tu colección.", "en": "Have 10 video games in your collection."}',
        'sports_esports', '{"metric": "COLLECTION_SIZE", "threshold": 10}', 15, 90);

-- Los módulos ya existen en código; Gaming los activa
UPDATE modules SET available = true WHERE code IN ('REVIEWS', 'STATISTICS', 'ACHIEVEMENTS');
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000701', 'REVIEWS', true, '{}'),
       ('01900000-0000-7000-8000-000000000701', 'STATISTICS', true, '{}'),
       ('01900000-0000-7000-8000-000000000701', 'ACHIEVEMENTS', true, '{}')
ON CONFLICT DO NOTHING;

-- Permiso para gestionar los logros
INSERT INTO permissions (code, description)
VALUES ('achievement.manage', 'Crear y editar logros');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'achievement.manage';

-- Moderación: también se pueden reportar reseñas
ALTER TABLE reports DROP CONSTRAINT IF EXISTS reports_target_type_check;
ALTER TABLE reports ADD CONSTRAINT reports_target_type_check
    CHECK (target_type IN ('ITEM', 'USER', 'LIST', 'POST', 'ACTIVITY', 'COMMENT', 'LISTING', 'REVIEW'));

-- Aviso de logro desbloqueado (editable en /admin/notifications). Marcador {achievement}: nombre.
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('ACHIEVEMENT_UNLOCKED', '{"es": "Logro desbloqueado: {achievement}", "en": "Achievement unlocked: {achievement}"}',
        '{"es": "Míralo junto a tus estadísticas.", "en": "See it with your statistics."}');

-- Widget «Logros recientes»
INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h)
VALUES (gen_random_uuid(), 'ACHIEVEMENTS', '{"es": "Logros", "en": "Achievements"}', 'ACHIEVEMENTS',
        '{"limit": {"type": "integer", "min": 1, "max": 12, "default": 6}}', 4, 2, 3, 2);

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Estadísticas y logros", "en": "Stats & achievements"}',
        'insights', '/u/:username/stats', NULL, NULL, 12),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Logros", "en": "Achievements"}', 'emoji_events',
        '/admin/achievements', NULL, 'achievement.manage', 47);
