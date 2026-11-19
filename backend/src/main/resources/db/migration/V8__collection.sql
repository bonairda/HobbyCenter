-- Fase 5 · Collection (colección, wishlist, seguimiento, listas) y Moderation (reportes)
-- Ver Documentacion/04-modelo-datos.md#collection. Las referencias a usuarios, hobbies
-- e items no llevan FK: son tablas de otros módulos (ADR-032).

CREATE TABLE user_hobbies
(
    user_id     uuid        NOT NULL,
    hobby_id    uuid        NOT NULL,
    followed_at timestamptz NOT NULL DEFAULT now(),
    sort_order  int         NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, hobby_id)
);
CREATE INDEX user_hobbies_hobby_idx ON user_hobbies (hobby_id);

CREATE TABLE user_items
(
    id                   uuid PRIMARY KEY,
    user_id              uuid        NOT NULL,
    item_id              uuid        NOT NULL,
    hobby_id             uuid        NOT NULL, -- denormalizado del item para filtrar
    content_type_id      uuid        NOT NULL,
    in_collection        boolean     NOT NULL DEFAULT false,
    in_wishlist          boolean     NOT NULL DEFAULT false,
    wishlist_priority    smallint CHECK (wishlist_priority BETWEEN 1 AND 5),
    tracking_status      varchar(30),
    progress             jsonb       NOT NULL DEFAULT '{}'::jsonb,
    quantity             int         NOT NULL DEFAULT 1 CHECK (quantity >= 1),
    condition            varchar(20) CHECK (condition IN ('MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR')),
    acquired_at          date,
    purchase_price_cents bigint CHECK (purchase_price_cents >= 0),
    currency             varchar(3),
    personal_rating      smallint CHECK (personal_rating BETWEEN 1 AND 10),
    notes                text,
    custom_attributes    jsonb       NOT NULL DEFAULT '{}'::jsonb,
    visibility           varchar(20) CHECK (visibility IN ('PUBLIC', 'PRIVATE')), -- null = según ajustes
    started_at           date,
    finished_at          date,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    created_by           uuid,
    updated_by           uuid,
    deleted_at           timestamptz,
    version              int         NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX user_items_user_item_uk ON user_items (user_id, item_id) WHERE deleted_at IS NULL;
CREATE INDEX user_items_user_hobby_idx ON user_items (user_id, hobby_id) WHERE deleted_at IS NULL;
CREATE INDEX user_items_item_idx ON user_items (item_id);

CREATE TABLE user_lists
(
    id          uuid PRIMARY KEY,
    user_id     uuid         NOT NULL,
    hobby_id    uuid,
    name        varchar(100) NOT NULL,
    description varchar(1000),
    visibility  varchar(20)  NOT NULL DEFAULT 'PUBLIC' CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    is_ranked   boolean      NOT NULL DEFAULT false,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_by  uuid,
    deleted_at  timestamptz
);
CREATE INDEX user_lists_user_idx ON user_lists (user_id) WHERE deleted_at IS NULL;

CREATE TABLE user_list_items
(
    list_id  uuid        NOT NULL REFERENCES user_lists (id) ON DELETE CASCADE,
    item_id  uuid        NOT NULL,
    position int         NOT NULL DEFAULT 0,
    note     varchar(500),
    added_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (list_id, item_id)
);
CREATE INDEX user_list_items_item_idx ON user_list_items (item_id);

-- Moderation -----------------------------------------------------------------

CREATE TABLE reports
(
    id          uuid PRIMARY KEY,
    reporter_id uuid        NOT NULL,
    target_type varchar(20) NOT NULL CHECK (target_type IN ('ITEM', 'USER', 'LIST', 'POST', 'ACTIVITY', 'LISTING')),
    target_id   uuid        NOT NULL,
    reason      varchar(20) NOT NULL CHECK (reason IN ('SPAM', 'ABUSE', 'WRONG_DATA', 'DUPLICATE', 'ILLEGAL', 'OTHER')),
    details     varchar(1000),
    status      varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_REVIEW', 'RESOLVED', 'DISMISSED')),
    resolution  varchar(1000),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_by  uuid
);
-- Un usuario no puede tener dos reportes abiertos sobre lo mismo
CREATE UNIQUE INDEX reports_open_uk ON reports (reporter_id, target_type, target_id) WHERE status IN ('OPEN', 'IN_REVIEW');
CREATE INDEX reports_status_idx ON reports (status, created_at);

CREATE TABLE moderation_actions
(
    id           uuid PRIMARY KEY,
    report_id    uuid REFERENCES reports (id),
    moderator_id uuid         NOT NULL,
    action       varchar(20)  NOT NULL CHECK (action IN ('APPROVE', 'REJECT', 'MERGE', 'HIDE', 'WARN', 'SUSPEND', 'RESOLVE', 'DISMISS')),
    target_type  varchar(20)  NOT NULL,
    target_id    uuid         NOT NULL,
    reason       varchar(1000),
    created_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX moderation_actions_target_idx ON moderation_actions (target_type, target_id);

INSERT INTO permissions (code, description)
VALUES ('moderation.report.manage', 'Revisar y cerrar reportes de usuarios');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('MODERATOR', 'ADMIN', 'SUPER_ADMIN') AND p.code = 'moderation.report.manage';

-- Los módulos de esta fase ya existen en código
UPDATE modules SET available = true WHERE code IN ('COLLECTION', 'WISHLIST', 'TRACKING', 'LISTS');

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', '{"es": "Mi colección", "en": "My collection"}', 'inventory', '/h/:hobby/collection', 'COLLECTION', NULL, 30),
       (gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', '{"es": "Wishlist", "en": "Wishlist"}', 'favorite', '/h/:hobby/wishlist', 'WISHLIST', NULL, 40),
       (gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', '{"es": "Seguimiento", "en": "Tracking"}', 'view_kanban', '/h/:hobby/tracking', 'TRACKING', NULL, 50),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mis listas", "en": "My lists"}', 'list', '/lists', NULL, NULL, 12),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Reportes", "en": "Reports"}', 'flag', '/admin/reports', NULL, 'moderation.report.manage', 27);
