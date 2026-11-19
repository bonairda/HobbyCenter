-- Fase 3 · Configuration y Navigation (Documentacion/04-modelo-datos.md#configuration)
-- Las referencias a permisos, features y módulos se guardan por código (no por id):
-- son identificadores estables de otros módulos y así no hay FKs entre módulos (ADR-027).

CREATE TABLE hobbies
(
    id               uuid PRIMARY KEY,
    slug             varchar(60) NOT NULL,
    name_i18n        jsonb       NOT NULL DEFAULT '{}'::jsonb,
    description_i18n jsonb       NOT NULL DEFAULT '{}'::jsonb,
    icon             varchar(100),
    color            varchar(7),
    status           varchar(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    sort_order       int         NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    created_by       uuid,
    updated_by       uuid,
    deleted_at       timestamptz,
    version          int         NOT NULL DEFAULT 0,
    CONSTRAINT hobbies_slug_format CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT hobbies_color_format CHECK (color IS NULL OR color ~ '^#[0-9a-fA-F]{6}$')
);
CREATE UNIQUE INDEX hobbies_slug_uk ON hobbies (slug) WHERE deleted_at IS NULL;

CREATE TABLE modules
(
    code          varchar(30) PRIMARY KEY,
    name_i18n     jsonb       NOT NULL DEFAULT '{}'::jsonb,
    available     boolean     NOT NULL DEFAULT false, -- true cuando el módulo existe en código
    available_in  varchar(20)                         -- fase prevista, informativo
);

CREATE TABLE hobby_modules
(
    hobby_id         uuid        NOT NULL REFERENCES hobbies (id),
    module_code      varchar(30) NOT NULL REFERENCES modules (code),
    enabled          boolean     NOT NULL DEFAULT true,
    config           jsonb       NOT NULL DEFAULT '{}'::jsonb,
    required_feature varchar(100),
    PRIMARY KEY (hobby_id, module_code)
);

CREATE TABLE content_types
(
    id                uuid PRIMARY KEY,
    hobby_id          uuid        NOT NULL REFERENCES hobbies (id),
    code              varchar(50) NOT NULL,
    name_i18n         jsonb       NOT NULL DEFAULT '{}'::jsonb,
    icon              varchar(100),
    is_collectible    boolean     NOT NULL DEFAULT true,
    is_trackable      boolean     NOT NULL DEFAULT false,
    current_schema_id uuid,
    sort_order        int         NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    created_by        uuid,
    updated_by        uuid,
    deleted_at        timestamptz,
    version           int         NOT NULL DEFAULT 0,
    CONSTRAINT content_types_code_format CHECK (code ~ '^[A-Z][A-Z0-9_]{1,49}$')
);
CREATE UNIQUE INDEX content_types_code_uk ON content_types (hobby_id, code) WHERE deleted_at IS NULL;

CREATE TABLE content_schemas
(
    id              uuid PRIMARY KEY,
    content_type_id uuid        NOT NULL REFERENCES content_types (id),
    version         int         NOT NULL,
    status          varchar(20) NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'DEPRECATED')),
    published_at    timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    created_by      uuid,
    updated_by      uuid,
    lock_version    int         NOT NULL DEFAULT 0,
    UNIQUE (content_type_id, version)
);
-- Como mucho un borrador por tipo de contenido
CREATE UNIQUE INDEX content_schemas_one_draft_uk ON content_schemas (content_type_id) WHERE status = 'DRAFT';

ALTER TABLE content_types
    ADD CONSTRAINT content_types_current_schema_fk FOREIGN KEY (current_schema_id) REFERENCES content_schemas (id);

CREATE TABLE attribute_definitions
(
    id          uuid PRIMARY KEY,
    schema_id   uuid        NOT NULL REFERENCES content_schemas (id) ON DELETE CASCADE,
    key         varchar(60) NOT NULL,
    label_i18n  jsonb       NOT NULL DEFAULT '{}'::jsonb,
    data_type   varchar(20) NOT NULL CHECK (data_type IN ('STRING', 'TEXT', 'INTEGER', 'DECIMAL', 'BOOLEAN', 'DATE',
                                                          'ENUM', 'MULTI_ENUM', 'URL', 'ITEM_REF', 'MONEY')),
    required    boolean     NOT NULL DEFAULT false,
    options     jsonb       NOT NULL DEFAULT '[]'::jsonb, -- [{"value": "PS5", "label": {"es": "PS5"}}]
    validation  jsonb       NOT NULL DEFAULT '{}'::jsonb, -- {"min":..,"max":..,"minLength":..,"maxLength":..,"pattern":..}
    searchable  boolean     NOT NULL DEFAULT false,
    filterable  boolean     NOT NULL DEFAULT false,
    sort_order  int         NOT NULL DEFAULT 0,
    group_key   varchar(60),
    UNIQUE (schema_id, key),
    CONSTRAINT attribute_definitions_key_format CHECK (key ~ '^[a-z][a-zA-Z0-9_]{0,59}$')
);

CREATE TABLE categories
(
    id         uuid PRIMARY KEY,
    hobby_id   uuid        NOT NULL REFERENCES hobbies (id),
    parent_id  uuid REFERENCES categories (id),
    slug       varchar(80) NOT NULL,
    name_i18n  jsonb       NOT NULL DEFAULT '{}'::jsonb,
    sort_order int         NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid,
    updated_by uuid,
    deleted_at timestamptz
);
CREATE UNIQUE INDEX categories_slug_uk ON categories (hobby_id, slug) WHERE deleted_at IS NULL;

CREATE TABLE tags
(
    id        uuid PRIMARY KEY,
    hobby_id  uuid REFERENCES hobbies (id), -- null = global
    slug      varchar(80) NOT NULL,
    name_i18n jsonb       NOT NULL DEFAULT '{}'::jsonb
);
CREATE UNIQUE INDEX tags_slug_uk ON tags (COALESCE(hobby_id, '00000000-0000-0000-0000-000000000000'::uuid), slug);

CREATE TABLE menu_items
(
    id                  uuid PRIMARY KEY,
    parent_id           uuid REFERENCES menu_items (id),
    scope               varchar(10)  NOT NULL CHECK (scope IN ('MAIN', 'HOBBY', 'USER', 'ADMIN')),
    audience            varchar(15)  NOT NULL DEFAULT 'ALL' CHECK (audience IN ('ALL', 'ANONYMOUS', 'AUTHENTICATED')),
    hobby_id            uuid REFERENCES hobbies (id), -- HOBBY: null = se aplica a todos los hobbies
    label_i18n          jsonb        NOT NULL DEFAULT '{}'::jsonb,
    icon                varchar(100),
    route               varchar(200) NOT NULL,     -- ':hobby' se sustituye por el slug en scope HOBBY
    required_module     varchar(30) REFERENCES modules (code),
    required_permission varchar(100),
    required_feature    varchar(100),
    sort_order          int          NOT NULL DEFAULT 0,
    visible             boolean      NOT NULL DEFAULT true,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    created_by          uuid,
    updated_by          uuid
);

CREATE TABLE widget_definitions
(
    id               uuid PRIMARY KEY,
    code             varchar(50) NOT NULL UNIQUE,
    name_i18n        jsonb       NOT NULL DEFAULT '{}'::jsonb,
    module_code      varchar(30) REFERENCES modules (code),
    required_feature varchar(100),
    config_schema    jsonb       NOT NULL DEFAULT '{}'::jsonb,
    default_w        int         NOT NULL DEFAULT 4,
    default_h        int         NOT NULL DEFAULT 3,
    min_w            int         NOT NULL DEFAULT 2,
    min_h            int         NOT NULL DEFAULT 2,
    active           boolean     NOT NULL DEFAULT true
);

CREATE TABLE themes
(
    id               uuid PRIMARY KEY,
    code             varchar(50) NOT NULL UNIQUE,
    name_i18n        jsonb       NOT NULL DEFAULT '{}'::jsonb,
    tokens           jsonb       NOT NULL DEFAULT '{}'::jsonb,
    required_feature varchar(100),
    active           boolean     NOT NULL DEFAULT true
);

CREATE TABLE system_settings
(
    key         varchar(100) PRIMARY KEY,
    value       jsonb        NOT NULL,
    description varchar(255),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  uuid
);

-- Seed ----------------------------------------------------------------------

INSERT INTO modules (code, name_i18n, available, available_in)
VALUES ('COLLECTION', '{"es": "Colección", "en": "Collection"}', false, 'F5'),
       ('WISHLIST', '{"es": "Wishlist", "en": "Wishlist"}', false, 'F5'),
       ('TRACKING', '{"es": "Seguimiento", "en": "Tracking"}', false, 'F5'),
       ('LISTS', '{"es": "Listas", "en": "Lists"}', false, 'F5'),
       ('REVIEWS', '{"es": "Reseñas", "en": "Reviews"}', false, 'F12'),
       ('STATISTICS', '{"es": "Estadísticas", "en": "Statistics"}', false, 'F12'),
       ('ACHIEVEMENTS', '{"es": "Logros", "en": "Achievements"}', false, 'F12'),
       ('MARKETPLACE', '{"es": "Mercado", "en": "Marketplace"}', false, 'F15'),
       ('COMMUNITY', '{"es": "Comunidad", "en": "Community"}', false, 'F10'),
       ('NEWS', '{"es": "Noticias", "en": "News"}', false, 'F11');

INSERT INTO system_settings (key, value, description)
VALUES ('registration.open', 'true', 'Permite registrar cuentas nuevas'),
       ('platform.announcement', 'null', 'Aviso global opcional {"es": "...", "en": "..."} mostrado en la cabecera');

-- Menú por defecto (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'ALL', '{"es": "Inicio", "en": "Home"}', 'home', '/', NULL, 10),
       (gen_random_uuid(), 'MAIN', 'ALL', '{"es": "Explorar", "en": "Explore"}', 'explore', '/explore', NULL, 20),
       (gen_random_uuid(), 'HOBBY', 'ALL', '{"es": "Inicio del hobby", "en": "Hobby home"}', 'dashboard', '/h/:hobby', NULL, 10),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mi perfil", "en": "My profile"}', 'person', '/u/:username', NULL, 10),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Ajustes", "en": "Settings"}', 'settings', '/settings', NULL, 20),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Administración", "en": "Administration"}', 'admin_panel_settings', '/admin', 'admin.access', 30),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Resumen", "en": "Overview"}', 'space_dashboard', '/admin', 'admin.access', 10),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Hobbies", "en": "Hobbies"}', 'interests', '/admin/hobbies', 'config.read', 20),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Navegación", "en": "Navigation"}', 'menu', '/admin/navigation', 'config.read', 30),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Usuarios", "en": "Users"}', 'group', '/admin/users', 'admin.user.read', 40),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Ajustes del sistema", "en": "System settings"}', 'tune', '/admin/settings', 'config.settings.write', 50);

-- Permisos de configuración
INSERT INTO permissions (code, description)
VALUES ('config.read', 'Ver la configuración de la plataforma'),
       ('config.write', 'Gestionar hobbies, tipos de contenido, schemas, taxonomías, menús, widgets y temas'),
       ('config.settings.write', 'Cambiar los ajustes del sistema');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'ADMIN' AND p.code IN ('config.read', 'config.write');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'SUPER_ADMIN' AND p.code IN ('config.read', 'config.write', 'config.settings.write');
