-- Fase 10 · Comunidad: comunidades, miembros y roles, foros, topics y posts.
-- Ver Documentacion/04-modelo-datos.md#community y ADR-047. Usuarios, hobbies y
-- ficheros se referencian sin FK (ADR-032).

CREATE TABLE communities
(
    id             uuid PRIMARY KEY,
    slug           varchar(60)  NOT NULL,
    name           varchar(80)  NOT NULL,
    description    varchar(2000),
    hobby_id       uuid,
    visibility     varchar(10)  NOT NULL DEFAULT 'PUBLIC' CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    owner_id       uuid         NOT NULL,
    avatar_file_id uuid,
    member_count   int          NOT NULL DEFAULT 0,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     uuid,
    updated_by     uuid,
    deleted_at     timestamptz,
    version        int          NOT NULL DEFAULT 0,
    CONSTRAINT communities_slug_format CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);
CREATE UNIQUE INDEX communities_slug_uk ON communities (slug) WHERE deleted_at IS NULL;
CREATE INDEX communities_hobby_idx ON communities (hobby_id) WHERE deleted_at IS NULL;

CREATE TABLE community_members
(
    community_id uuid        NOT NULL REFERENCES communities (id),
    user_id      uuid        NOT NULL,
    role         varchar(10) NOT NULL DEFAULT 'MEMBER' CHECK (role IN ('OWNER', 'MODERATOR', 'MEMBER')),
    status       varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'PENDING', 'BANNED')),
    joined_at    timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (community_id, user_id)
);
CREATE INDEX community_members_user_idx ON community_members (user_id, status);

CREATE TABLE forums
(
    id           uuid PRIMARY KEY,
    community_id uuid         NOT NULL REFERENCES communities (id),
    name         varchar(80)  NOT NULL,
    description  varchar(500),
    sort_order   int          NOT NULL DEFAULT 0,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   uuid,
    updated_by   uuid,
    deleted_at   timestamptz
);
CREATE INDEX forums_community_idx ON forums (community_id, sort_order) WHERE deleted_at IS NULL;

CREATE TABLE topics
(
    id           uuid PRIMARY KEY, -- UUID v7
    forum_id     uuid         NOT NULL REFERENCES forums (id),
    community_id uuid         NOT NULL REFERENCES communities (id), -- denormalizado para permisos
    author_id    uuid         NOT NULL,
    title        varchar(200) NOT NULL,
    pinned       boolean      NOT NULL DEFAULT false,
    locked       boolean      NOT NULL DEFAULT false,
    post_count   int          NOT NULL DEFAULT 0,
    last_post_at timestamptz  NOT NULL DEFAULT now(),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    created_by   uuid,
    updated_by   uuid,
    deleted_at   timestamptz
);
CREATE INDEX topics_forum_idx ON topics (forum_id, pinned DESC, last_post_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE posts
(
    id          uuid PRIMARY KEY, -- UUID v7: orden cronológico dentro del topic
    topic_id    uuid        NOT NULL REFERENCES topics (id),
    author_id   uuid        NOT NULL,
    body        text        NOT NULL CHECK (length(body) BETWEEN 1 AND 10000),
    reply_to_id uuid REFERENCES posts (id),
    edited_at   timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_by  uuid,
    deleted_at  timestamptz,
    version     int         NOT NULL DEFAULT 0
);
CREATE INDEX posts_topic_idx ON posts (topic_id, id);
CREATE INDEX posts_author_idx ON posts (author_id, created_at DESC);

-- Entitlements: crear comunidades y cuántas como dueño
INSERT INTO features (key, type, description)
VALUES ('community.create', 'BOOLEAN', 'Crear comunidades'),
       ('community.max_owned', 'LIMIT', 'Comunidades propias como máximo');

INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT p.id, f.id, true, v.limit_value
FROM plans p
         JOIN (VALUES ('community.create', NULL), ('community.max_owned', 3)) AS v(key, limit_value) ON true
         JOIN features f ON f.key = v.key
WHERE p.code = 'FREE';

-- El módulo COMMUNITY ya existe en código; Gaming lo activa
UPDATE modules SET available = true WHERE code = 'COMMUNITY';
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000701', 'COMMUNITY', true, '{}')
ON CONFLICT DO NOTHING;

-- Textos de los avisos nuevos (editables en /admin/notifications). Marcador {community}: nombre.
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('COMMUNITY_REPLY', '{"es": "{actor} respondió en «{title}»", "en": "{actor} replied in \"{title}\""}',
        '{"es": "Abre el tema para leer la respuesta.", "en": "Open the topic to read the reply."}'),
       ('COMMUNITY_MENTION', '{"es": "{actor} te mencionó en «{title}»", "en": "{actor} mentioned you in \"{title}\""}',
        '{"es": "Abre el tema para leerlo.", "en": "Open the topic to read it."}'),
       ('COMMUNITY_JOIN_REQUEST', '{"es": "{actor} quiere unirse a {community}", "en": "{actor} wants to join {community}"}',
        '{"es": "Acepta o rechaza la solicitud en la comunidad.", "en": "Accept or decline the request in the community."}'),
       ('COMMUNITY_JOIN_APPROVED', '{"es": "Ya eres miembro de {community}", "en": "You are now a member of {community}"}',
        '{"es": "Entra y preséntate.", "en": "Come in and say hello."}');

-- Moderación de la plataforma: también se pueden reportar posts (target POST ya admitido)

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'ALL', '{"es": "Comunidades", "en": "Communities"}', 'forum', '/communities', NULL, NULL, 25),
       (gen_random_uuid(), 'HOBBY', 'ALL', '{"es": "Comunidad", "en": "Community"}', 'forum', '/h/:hobby/community', 'COMMUNITY', NULL, 60);
