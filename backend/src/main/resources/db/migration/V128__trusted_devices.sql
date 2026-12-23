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

-- Los bloques de dinero nacen de una fila: la cifra y la gráfica al lado
UPDATE widget_definitions SET default_h = 1 WHERE code IN ('COLLECTION_VALUE', 'SPENDING');

-- Valoraciones de los paneles públicos (ADR-262): una por persona, de 1 a 5
CREATE TABLE dashboard_ratings
(
    dashboard_id uuid        NOT NULL REFERENCES dashboards (id) ON DELETE CASCADE,
    user_id      uuid        NOT NULL,
    stars        smallint    NOT NULL CHECK (stars BETWEEN 1 AND 5),
    rated_at     timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (dashboard_id, user_id)
);
CREATE INDEX dashboard_ratings_user_idx ON dashboard_ratings (user_id);

-- Página de contacto (ADR-261): sin correo hasta que lo ponga la administración
INSERT INTO system_settings (key, value, description) VALUES
('contact.email', '""', 'Correo que se enseña en Contacto; vacío = no se enseña'),
('contact.text', '{}', 'Texto de la página de contacto');
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Contacto", "en": "Contact"}', 'mail', '/contact', 19);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.17', DATE '2026-12-23', '{"es": "Recordar este dispositivo", "en": "Remember this device"}', '[
  {"type": "NEW", "text": {"es": "Al escribir el código de la verificación en dos pasos puedes marcar «Recordar este dispositivo 30 días». En uno nuevo se pide siempre.", "en": "When you enter your two-step verification code you can tick “Remember this device for 30 days”. New devices always ask for it."}},
  {"type": "SECURITY", "text": {"es": "En Ajustes → Seguridad ves los dispositivos recordados y puedes olvidarlos. También se olvidan al cambiar la contraseña o cerrar las demás sesiones.", "en": "Settings → Security lists the remembered devices and lets you forget them. They are also forgotten when you change your password or sign out of other sessions."}},
  {"type": "IMPROVED", "text": {"es": "La barra de desplazamiento tiene diseño propio en toda la aplicación, con el color de cada hobby.", "en": "The scroll bar has its own design across the app, in each hobby''s colour."}},
  {"type": "NEW", "text": {"es": "Nueva página de Contacto, en tu menú y al entrar, para escribirnos por correo.", "en": "New Contact page, in your menu and on the sign-in screen, to email us."}},
  {"type": "NEW", "text": {"es": "Valora con estrellas los paneles públicos de otras personas, ordénalos por los mejor valorados y fíltralos por persona o por hobby.", "en": "Rate other people''s public dashboards with stars, sort them by best rated and filter them by person or hobby."}}
]', true);
