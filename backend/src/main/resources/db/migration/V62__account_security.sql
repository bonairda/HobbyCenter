-- Fase 24 · Seguridad de las cuentas (ADR-093): verificación en dos pasos, historial de seguridad
-- y aviso al entrar desde un dispositivo nuevo.

-- Verificación en dos pasos con app de códigos (TOTP, RFC 6238). El secreto va cifrado
-- (INTEGRATION_ENCRYPTION_KEY). Sin confirmed_at, la activación está a medias y no se pide.
CREATE TABLE user_mfa
(
    user_id        uuid PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    secret         bytea       NOT NULL,
    confirmed_at   timestamptz,
    last_used_step bigint      NOT NULL DEFAULT 0, -- no se acepta dos veces el mismo código
    created_at     timestamptz NOT NULL DEFAULT now()
);

-- Códigos de recuperación de un solo uso (se guarda el hash)
CREATE TABLE user_mfa_recovery_codes
(
    id        uuid PRIMARY KEY,
    user_id   uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code_hash varchar(64) NOT NULL,
    used_at   timestamptz
);
CREATE INDEX user_mfa_recovery_codes_user_idx ON user_mfa_recovery_codes (user_id);

-- Paso intermedio del inicio de sesión: contraseña (o Google) correcta, falta el código
CREATE TABLE mfa_challenges
(
    token_hash varchar(64) PRIMARY KEY,
    user_id    uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    return_url varchar(500) NOT NULL DEFAULT '/',
    app        boolean      NOT NULL DEFAULT false, -- vino del navegador del sistema para la app
    attempts   int          NOT NULL DEFAULT 0,
    expires_at timestamptz  NOT NULL,
    used_at    timestamptz
);
CREATE INDEX mfa_challenges_expires_idx ON mfa_challenges (expires_at);

-- La sesión se abrió con el segundo paso (se hereda al rotar el refresh token)
ALTER TABLE refresh_tokens ADD COLUMN mfa boolean NOT NULL DEFAULT false;
-- Dispositivo (cookie hc_device) desde el que se abrió la sesión
ALTER TABLE refresh_tokens ADD COLUMN device_id uuid;

-- Dispositivos conocidos de cada persona, para avisar de un inicio de sesión desde uno nuevo
CREATE TABLE user_devices
(
    user_id    uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    device_id  uuid         NOT NULL,
    user_agent varchar(500),
    first_seen timestamptz  NOT NULL,
    last_seen  timestamptz  NOT NULL,
    PRIMARY KEY (user_id, device_id)
);

-- Historial de seguridad que ve cada persona en Ajustes → Seguridad
CREATE TABLE security_events
(
    id         uuid PRIMARY KEY,
    user_id    uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type       varchar(40)  NOT NULL,
    ip         varchar(64),
    user_agent varchar(500),
    detail     jsonb        NOT NULL DEFAULT '{}',
    created_at timestamptz  NOT NULL
);
CREATE INDEX security_events_user_idx ON security_events (user_id, created_at DESC);

INSERT INTO account_email_templates (code, subject_i18n, intro_i18n, button_i18n, outro_i18n)
VALUES ('NEW_SIGN_IN',
        '{"es": "Nuevo inicio de sesión en tu cuenta de HobbyCenter", "en": "New sign-in to your HobbyCenter account"}',
        '{"es": "Hola {username}, alguien ha entrado en tu cuenta desde un dispositivo nuevo: {device}.", "en": "Hi {username}, someone signed in to your account from a new device: {device}."}',
        '{"es": "Revisar mi seguridad", "en": "Review my security"}',
        '{"es": "Si has sido tú, no tienes que hacer nada. Si no, cambia tu contraseña y cierra esa sesión desde Ajustes → Seguridad.", "en": "If it was you, there is nothing to do. If not, change your password and close that session in Settings → Security."}');
