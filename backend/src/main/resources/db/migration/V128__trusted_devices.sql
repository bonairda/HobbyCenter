-- 0.28.17 (Fase 28)
-- Dispositivos recordados 30 días: no piden el código de la verificación en dos pasos (ADR-258).
CREATE TABLE mfa_trusted_devices
(
    id         uuid PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash varchar(64) NOT NULL, -- la cookie hc_trust; la comparten las cuentas de un mismo navegador
    device_id  uuid,                 -- la cookie hc_device, para olvidarlo al cerrar su sesión
    user_agent varchar(500),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    UNIQUE (token_hash, user_id)
);
CREATE INDEX mfa_trusted_devices_user_idx ON mfa_trusted_devices (user_id);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.17', DATE '2026-12-23', '{"es": "Recordar este dispositivo", "en": "Remember this device"}', '[
  {"type": "NEW", "text": {"es": "Al escribir el código de la verificación en dos pasos puedes marcar «Recordar este dispositivo 30 días». En uno nuevo se pide siempre.", "en": "When you enter your two-step verification code you can tick “Remember this device for 30 days”. New devices always ask for it."}},
  {"type": "SECURITY", "text": {"es": "En Ajustes → Seguridad ves los dispositivos recordados y puedes olvidarlos. También se olvidan al cambiar la contraseña o cerrar las demás sesiones.", "en": "Settings → Security lists the remembered devices and lets you forget them. They are also forgotten when you change your password or sign out of other sessions."}}
]', true);
