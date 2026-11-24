-- Fase 16 · App móvil (ADR-058).

-- Inicio de sesión con Google desde la app: Google no permite el login dentro de un WebView,
-- así que se hace en el navegador del sistema y la vuelta (enlace de la app) trae un código de
-- un solo uso que la app canjea por la sesión. Se guarda solo el hash; caduca en 2 minutos.
CREATE TABLE app_login_codes
(
    code_hash  varchar(64) PRIMARY KEY,
    user_id    uuid         NOT NULL,
    return_url varchar(500) NOT NULL DEFAULT '/',
    expires_at timestamptz  NOT NULL,
    used_at    timestamptz
);
CREATE INDEX app_login_codes_expires_idx ON app_login_codes (expires_at);

-- Push a la app (FCM): el canal se activa; sin cuenta de servicio de Firebase no envía nada.
UPDATE notification_channels SET enabled = true WHERE code = 'MOBILE_PUSH';
