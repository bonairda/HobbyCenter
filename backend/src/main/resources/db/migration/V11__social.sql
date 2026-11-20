-- Fase 8 · Social y notificaciones in-app (Documentacion/04-modelo-datos.md#social, ADR-044)
-- Grafo social (seguir, amistad, bloqueo) en Identity: lo necesita la privacidad del
-- perfil. Actividad, comentarios, reacciones y menciones en Social; bandeja y
-- preferencias en Notification. Entre módulos, los usuarios se referencian sin FK.

-- Identity: grafo social -----------------------------------------------------

CREATE TABLE follows
(
    follower_id uuid        NOT NULL REFERENCES users (id),
    followee_id uuid        NOT NULL REFERENCES users (id),
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (follower_id, followee_id),
    CONSTRAINT follows_not_self CHECK (follower_id <> followee_id)
);
CREATE INDEX follows_followee_idx ON follows (followee_id, created_at DESC);

CREATE TABLE friendships
(
    id           uuid PRIMARY KEY,
    requester_id uuid        NOT NULL REFERENCES users (id),
    addressee_id uuid        NOT NULL REFERENCES users (id),
    status       varchar(20) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED')),
    created_at   timestamptz NOT NULL DEFAULT now(),
    responded_at timestamptz,
    CONSTRAINT friendships_not_self CHECK (requester_id <> addressee_id)
);
-- Una sola relación por pareja, en cualquier sentido
CREATE UNIQUE INDEX friendships_pair_uk ON friendships (LEAST(requester_id, addressee_id), GREATEST(requester_id, addressee_id));
CREATE INDEX friendships_addressee_idx ON friendships (addressee_id, status);
CREATE INDEX friendships_requester_idx ON friendships (requester_id, status);

CREATE TABLE user_blocks
(
    blocker_id uuid        NOT NULL REFERENCES users (id),
    blocked_id uuid        NOT NULL REFERENCES users (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT user_blocks_not_self CHECK (blocker_id <> blocked_id)
);
CREATE INDEX user_blocks_blocked_idx ON user_blocks (blocked_id);

-- Social: actividad -------------------------------------------------------------

CREATE TABLE activities
(
    id          uuid PRIMARY KEY, -- UUID v7: el orden por id es cronológico (cursor del feed)
    actor_id    uuid        NOT NULL,
    verb        varchar(40) NOT NULL,
    object_type varchar(20),
    object_id   uuid,
    hobby_id    uuid,
    payload     jsonb       NOT NULL DEFAULT '{}'::jsonb,
    visibility  varchar(20) NOT NULL DEFAULT 'PUBLIC' CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    created_at  timestamptz NOT NULL DEFAULT now(),
    deleted_at  timestamptz
);
CREATE INDEX activities_actor_idx ON activities (actor_id, id DESC) WHERE deleted_at IS NULL;
CREATE INDEX activities_object_idx ON activities (object_type, object_id);

CREATE TABLE activity_comments
(
    id          uuid PRIMARY KEY,
    activity_id uuid        NOT NULL REFERENCES activities (id),
    author_id   uuid        NOT NULL,
    body        text        NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
    parent_id   uuid REFERENCES activity_comments (id),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_by  uuid,
    deleted_at  timestamptz
);
CREATE INDEX activity_comments_activity_idx ON activity_comments (activity_id, created_at) WHERE deleted_at IS NULL;

CREATE TABLE activity_reactions
(
    activity_id uuid        NOT NULL REFERENCES activities (id),
    user_id     uuid        NOT NULL,
    reaction    varchar(10) NOT NULL CHECK (reaction IN ('LIKE', 'LOVE', 'FIRE', 'LAUGH', 'WOW')),
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (activity_id, user_id)
);

CREATE TABLE mentions
(
    id                uuid PRIMARY KEY,
    mentioned_user_id uuid        NOT NULL,
    author_id         uuid        NOT NULL,
    source_type       varchar(20) NOT NULL CHECK (source_type IN ('ACTIVITY_COMMENT', 'POST')),
    source_id         uuid        NOT NULL,
    created_at        timestamptz NOT NULL DEFAULT now(),
    UNIQUE (source_type, source_id, mentioned_user_id)
);
CREATE INDEX mentions_user_idx ON mentions (mentioned_user_id, created_at DESC);

-- Notification: bandeja in-app ----------------------------------------------------

CREATE TABLE notifications
(
    id           uuid PRIMARY KEY,
    recipient_id uuid        NOT NULL,
    type         varchar(60) NOT NULL,
    actor_id     uuid,
    payload      jsonb       NOT NULL DEFAULT '{}'::jsonb,
    read_at      timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX notifications_recipient_idx ON notifications (recipient_id, id DESC);
CREATE INDEX notifications_unread_idx ON notifications (recipient_id) WHERE read_at IS NULL;

CREATE TABLE notification_preferences
(
    user_id uuid        NOT NULL,
    type    varchar(60) NOT NULL,
    channel varchar(20) NOT NULL CHECK (channel IN ('IN_APP', 'EMAIL', 'WEB_PUSH', 'MOBILE_PUSH')),
    enabled boolean     NOT NULL,
    PRIMARY KEY (user_id, type, channel)
);

-- Menú (Documentacion/06 · Menú por defecto) -------------------------------------

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'AUTHENTICATED', '{"es": "Actividad", "en": "Activity"}', 'dynamic_feed', '/feed', NULL, NULL, 15),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Amigos", "en": "Friends"}', 'group', '/friends', NULL, NULL, 11),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Notificaciones", "en": "Notifications"}', 'notifications', '/notifications', NULL, NULL, 13);
