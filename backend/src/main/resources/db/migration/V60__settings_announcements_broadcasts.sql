-- Fase 23 · Administración (ADR-090, ADR-091): ajustes con historial, anuncios y comunicaciones a grupos

-- Historial de cambios de los ajustes del sistema (para ver quién cambió qué y volver atrás)
CREATE TABLE system_setting_changes
(
    id         uuid PRIMARY KEY,
    key        varchar(100) NOT NULL,
    old_value  jsonb,
    new_value  jsonb        NOT NULL,
    changed_by uuid,
    changed_by_name varchar(50),
    changed_at timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX system_setting_changes_key_idx ON system_setting_changes (key, changed_at DESC);

-- Anuncios en la cabecera, con fechas, público y nivel (sustituyen a platform.announcement)
CREATE TABLE announcements
(
    id           uuid PRIMARY KEY,
    message_i18n jsonb        NOT NULL,
    level        varchar(10)  NOT NULL DEFAULT 'INFO' CHECK (level IN ('INFO', 'WARNING')),
    audience     varchar(20)  NOT NULL DEFAULT 'ALL' CHECK (audience IN ('ALL', 'AUTHENTICATED', 'PREMIUM', 'SHOP_TEAM')),
    starts_at    timestamptz  NOT NULL DEFAULT now(),
    ends_at      timestamptz,
    created_by   uuid,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    CHECK (ends_at IS NULL OR ends_at > starts_at)
);
CREATE INDEX announcements_active_idx ON announcements (starts_at, ends_at);

-- El aviso global que hubiera pasa a ser un anuncio sin fecha de fin
INSERT INTO announcements (id, message_i18n, level, audience, starts_at)
SELECT gen_random_uuid(), value, 'INFO', 'ALL', now()
FROM system_settings WHERE key = 'platform.announcement' AND jsonb_typeof(value) = 'object';
DELETE FROM system_settings WHERE key = 'platform.announcement';

-- Comunicaciones a grupos de personas
CREATE TABLE broadcasts
(
    id           uuid PRIMARY KEY,
    title_i18n   jsonb        NOT NULL,
    body_i18n    jsonb        NOT NULL,
    link         varchar(300),
    channels     varchar(60)  NOT NULL DEFAULT 'IN_APP',
    segments     jsonb        NOT NULL DEFAULT '[]'::jsonb,
    status       varchar(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SCHEDULED', 'SENDING', 'SENT', 'CANCELLED')),
    scheduled_at timestamptz,
    sent_at      timestamptz,
    recipients   int,
    created_by   uuid,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX broadcasts_due_idx ON broadcasts (scheduled_at) WHERE status = 'SCHEDULED';
CREATE INDEX notifications_broadcast_idx ON notifications ((payload ->> 'broadcastId')) WHERE type = 'ANNOUNCEMENT';

-- Tipo de aviso «Novedades y anuncios» (el email solo con consentimiento: desactivado por defecto)
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('ANNOUNCEMENT', '{"es": "{title}", "en": "{title}"}', '{"es": "{title}", "en": "{title}"}');

INSERT INTO permissions (code, description)
VALUES ('notification.broadcast', 'Publicar anuncios y enviar comunicaciones a grupos de personas');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'notification.broadcast';

-- Área «Comunicación» del panel
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES ('01900000-0000-7000-8000-00000000a007', 'ADMIN', 'AUTHENTICATED', '{"es": "Comunicación", "en": "Communication"}', 'campaign', '#comms', NULL, 45);
INSERT INTO menu_items (id, parent_id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-00000000a007', 'ADMIN', 'AUTHENTICATED', '{"es": "Anuncios", "en": "Announcements"}', 'campaign', '/admin/announcements', 'notification.broadcast', 10),
       (gen_random_uuid(), '01900000-0000-7000-8000-00000000a007', 'ADMIN', 'AUTHENTICATED', '{"es": "Envíos a grupos", "en": "Group messages"}', 'forward_to_inbox', '/admin/broadcasts', 'notification.broadcast', 20);
UPDATE menu_items SET parent_id = '01900000-0000-7000-8000-00000000a007', sort_order = 30
WHERE scope = 'ADMIN' AND route = '/admin/notifications';
