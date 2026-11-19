-- Fase 2 · Identity (Documentacion/04-modelo-datos.md#identity)

CREATE TABLE users
(
    id                uuid PRIMARY KEY,
    email             citext       NOT NULL,
    username          citext       NOT NULL,
    password_hash     varchar(255),
    status            varchar(30)  NOT NULL
        CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'SUSPENDED', 'DELETED')),
    email_verified_at timestamptz,
    last_login_at     timestamptz,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    created_by        uuid,
    updated_by        uuid,
    deleted_at        timestamptz,
    version           int          NOT NULL DEFAULT 0,
    CONSTRAINT users_username_format CHECK (username ~ '^[a-z0-9_.]{3,30}$')
);
CREATE UNIQUE INDEX users_email_uk ON users (email) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX users_username_uk ON users (username) WHERE deleted_at IS NULL;
CREATE INDEX users_status_idx ON users (status);

CREATE TABLE profiles
(
    user_id        uuid PRIMARY KEY REFERENCES users (id),
    display_name   varchar(60),
    bio            varchar(500),
    avatar_file_id uuid,
    banner_file_id uuid,
    location       varchar(100),
    visibility     varchar(20) NOT NULL DEFAULT 'PUBLIC'
        CHECK (visibility IN ('PUBLIC', 'FRIENDS', 'PRIVATE')),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid,
    updated_by     uuid,
    version        int         NOT NULL DEFAULT 0
);

CREATE TABLE user_settings
(
    user_id     uuid PRIMARY KEY REFERENCES users (id),
    language    varchar(5)  NOT NULL DEFAULT 'es',
    theme       varchar(10) NOT NULL DEFAULT 'SYSTEM' CHECK (theme IN ('SYSTEM', 'LIGHT', 'DARK')),
    timezone    varchar(50) NOT NULL DEFAULT 'Europe/Madrid',
    privacy     jsonb       NOT NULL DEFAULT '{}'::jsonb,
    preferences jsonb       NOT NULL DEFAULT '{}'::jsonb,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_by  uuid
);

CREATE TABLE roles
(
    id        uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code      varchar(50) NOT NULL UNIQUE,
    name_i18n jsonb       NOT NULL DEFAULT '{}'::jsonb
);

CREATE TABLE permissions
(
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code        varchar(100) NOT NULL UNIQUE,
    description varchar(255)
);

CREATE TABLE role_permissions
(
    role_id       uuid NOT NULL REFERENCES roles (id),
    permission_id uuid NOT NULL REFERENCES permissions (id),
    PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE user_roles
(
    user_id    uuid        NOT NULL REFERENCES users (id),
    role_id    uuid        NOT NULL REFERENCES roles (id),
    granted_at timestamptz NOT NULL DEFAULT now(),
    granted_by uuid,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE refresh_tokens
(
    id          uuid PRIMARY KEY,
    user_id     uuid         NOT NULL REFERENCES users (id),
    token_hash  varchar(128) NOT NULL UNIQUE,
    family_id   uuid         NOT NULL,
    expires_at  timestamptz  NOT NULL,
    revoked_at  timestamptz,
    replaced_by uuid,
    user_agent  varchar(255),
    ip          inet,
    created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);
CREATE INDEX refresh_tokens_family_idx ON refresh_tokens (family_id);

CREATE TABLE email_tokens
(
    id         uuid PRIMARY KEY,
    user_id    uuid         NOT NULL REFERENCES users (id),
    type       varchar(20)  NOT NULL CHECK (type IN ('VERIFY_EMAIL', 'RESET_PASSWORD')),
    token_hash varchar(128) NOT NULL UNIQUE,
    expires_at timestamptz  NOT NULL,
    used_at    timestamptz,
    created_at timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX email_tokens_user_type_idx ON email_tokens (user_id, type);

-- Seed RBAC ------------------------------------------------------------------

INSERT INTO roles (code, name_i18n)
VALUES ('USER', '{"es": "Usuario", "en": "User"}'),
       ('MODERATOR', '{"es": "Moderador", "en": "Moderator"}'),
       ('ADMIN', '{"es": "Administrador", "en": "Administrator"}'),
       ('SUPER_ADMIN', '{"es": "Superadministrador", "en": "Super administrator"}');

INSERT INTO permissions (code, description)
VALUES ('admin.access', 'Acceder al panel de administración'),
       ('admin.user.read', 'Ver y buscar usuarios'),
       ('admin.user.write', 'Cambiar estado y roles básicos de usuarios'),
       ('admin.role.manage', 'Asignar roles ADMIN y SUPER_ADMIN'),
       ('admin.entitlement.grant', 'Conceder entitlements manualmente'),
       ('admin.billing.read', 'Ver planes y features');

-- MODERATOR: acceso al panel (sus permisos de moderación llegan en Fases 4-5)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'MODERATOR' AND p.code IN ('admin.access');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'ADMIN'
  AND p.code IN ('admin.access', 'admin.user.read', 'admin.user.write', 'admin.entitlement.grant', 'admin.billing.read');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'SUPER_ADMIN';
