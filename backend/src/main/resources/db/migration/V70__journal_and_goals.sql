-- Fase 26 · Diario de actividad (Collection) y retos anuales (Engagement) (ADR-102).

-- Diario: cada partida, lectura, visionado o sesión. Sin FK a items (otro módulo); al fusionar
-- items, Collection mueve las entradas.
CREATE TABLE activity_logs
(
    id               uuid PRIMARY KEY,
    user_id          uuid        NOT NULL,
    item_id          uuid        NOT NULL,
    hobby_id         uuid        NOT NULL,
    kind             varchar(16) NOT NULL CHECK (kind IN ('PLAY', 'READ', 'WATCH', 'SESSION')),
    day              date        NOT NULL,
    duration_minutes int CHECK (duration_minutes BETWEEN 1 AND 10000),
    players          text, -- JSON: [{"name": "Ana", "winner": true}]
    notes            text,
    visibility       varchar(10) NOT NULL DEFAULT 'PRIVATE' CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX activity_logs_user_day_idx ON activity_logs (user_id, day DESC);
CREATE INDEX activity_logs_user_item_idx ON activity_logs (user_id, item_id);

-- Retos del año: «terminar 30», «añadir 20», «anotar 50 sesiones»; de un hobby o de todos.
CREATE TABLE user_goals
(
    id         uuid PRIMARY KEY,
    user_id    uuid        NOT NULL,
    year       int         NOT NULL CHECK (year BETWEEN 2000 AND 2100),
    hobby_id   uuid, -- null = todos los hobbies
    metric     varchar(16) NOT NULL CHECK (metric IN ('COMPLETED', 'ADDED', 'SESSIONS')),
    target     int         NOT NULL CHECK (target BETWEEN 1 AND 100000),
    reached_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX user_goals_unique_idx
    ON user_goals (user_id, year, metric, COALESCE(hobby_id, '00000000-0000-0000-0000-000000000000'::uuid));

-- Aviso al cumplir un reto. Marcadores: {target}, {year}.
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('GOAL_REACHED', '{"es": "¡Reto cumplido! {target} en {year}", "en": "Goal reached! {target} in {year}"}',
        '{"es": "Has cumplido uno de tus retos del año. ¿Te pones otro?", "en": "You reached one of your goals for the year. Set another?"}');

-- Logros por cumplir retos
INSERT INTO achievements (id, code, hobby_id, name_i18n, description_i18n, icon, rule, points, sort_order)
VALUES (gen_random_uuid(), 'GOAL_REACHED_1', NULL, '{"es": "Reto cumplido", "en": "Goal reached"}',
        '{"es": "Cumple uno de tus retos del año.", "en": "Reach one of your yearly goals."}',
        'flag', '{"metric": "GOALS_REACHED", "threshold": 1}', 15, 80),
       (gen_random_uuid(), 'GOAL_REACHED_5', NULL, '{"es": "Imparable", "en": "Unstoppable"}',
        '{"es": "Cumple cinco retos.", "en": "Reach five goals."}',
        'military_tech', '{"metric": "GOALS_REACHED", "threshold": 5}', 40, 81);

-- Widget «Mis retos»
INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h)
VALUES (gen_random_uuid(), 'GOALS', '{"es": "Mis retos del año", "en": "My goals this year"}', 'ACHIEVEMENTS',
        '{}', 4, 2, 3, 2);

-- Menú
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', '{"es": "Diario", "en": "Journal"}', 'edit_calendar',
        '/h/:hobby/journal', 'COLLECTION', NULL, 37),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mis retos", "en": "My goals"}', 'flag', '/goals', NULL,
        NULL, 13);
