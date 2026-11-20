-- Fase 9 · Notificaciones externas (email, web push, resumen) y login con Google
-- Ver Documentacion/04-modelo-datos.md y ADR-045 / ADR-046.

-- Identity: cuentas externas (OIDC) ---------------------------------------------

CREATE TABLE oauth_accounts
(
    id               uuid PRIMARY KEY,
    user_id          uuid         NOT NULL REFERENCES users (id),
    provider         varchar(20)  NOT NULL CHECK (provider IN ('GOOGLE')),
    provider_user_id varchar(255) NOT NULL,
    email            varchar(320),
    created_at       timestamptz  NOT NULL DEFAULT now(),
    last_login_at    timestamptz,
    UNIQUE (provider, provider_user_id),
    UNIQUE (user_id, provider)
);

-- Notification: canales, dispositivos, entregas y resumen ---------------------------

CREATE TABLE notification_channels
(
    code    varchar(20) PRIMARY KEY CHECK (code IN ('IN_APP', 'EMAIL', 'WEB_PUSH', 'MOBILE_PUSH')),
    enabled boolean NOT NULL DEFAULT true
);
INSERT INTO notification_channels (code, enabled)
VALUES ('IN_APP', true), ('EMAIL', true), ('WEB_PUSH', true), ('MOBILE_PUSH', false);

-- Suscripciones Web Push (token = endpoint del servicio push) y, en el futuro, tokens móviles
CREATE TABLE device_tokens
(
    id           uuid PRIMARY KEY,
    user_id      uuid          NOT NULL,
    platform     varchar(10)   NOT NULL CHECK (platform IN ('WEB', 'ANDROID', 'IOS')),
    token        varchar(1000) NOT NULL UNIQUE,
    keys         jsonb         NOT NULL DEFAULT '{}'::jsonb, -- WEB: {"p256dh": "...", "auth": "..."}
    user_agent   varchar(300),
    created_at   timestamptz   NOT NULL DEFAULT now(),
    last_seen_at timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX device_tokens_user_idx ON device_tokens (user_id);

CREATE TABLE notification_deliveries
(
    id              uuid PRIMARY KEY,
    notification_id uuid        NOT NULL REFERENCES notifications (id) ON DELETE CASCADE,
    recipient_id    uuid        NOT NULL,
    channel         varchar(20) NOT NULL CHECK (channel IN ('EMAIL', 'WEB_PUSH', 'MOBILE_PUSH')),
    status          varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    attempts        int         NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    last_error      varchar(1000),
    sent_at         timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    UNIQUE (notification_id, channel)
);
CREATE INDEX notification_deliveries_pending_idx ON notification_deliveries (next_attempt_at) WHERE status = 'PENDING';

-- Resumen por email de las notificaciones sin leer
CREATE TABLE notification_settings
(
    user_id        uuid PRIMARY KEY,
    digest         varchar(10) NOT NULL DEFAULT 'NONE' CHECK (digest IN ('NONE', 'DAILY', 'WEEKLY')),
    last_digest_at timestamptz
);
