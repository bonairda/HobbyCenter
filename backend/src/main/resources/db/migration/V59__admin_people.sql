-- Fase 23 · Administración (ADR-089): roles personalizados, notas internas y «ver como esta persona»

-- Roles del sistema: no se pueden editar ni borrar; los demás los crea administración
ALTER TABLE roles ADD COLUMN system boolean NOT NULL DEFAULT false;
UPDATE roles SET system = true WHERE code IN ('USER', 'MODERATOR', 'ADMIN', 'SUPER_ADMIN');

INSERT INTO permissions (code, description)
VALUES ('admin.impersonate', 'Ver HobbyCenter como otra persona (solo lectura, para soporte)');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p WHERE r.code = 'SUPER_ADMIN' AND p.code = 'admin.impersonate';

-- Notas internas de administración sobre una persona (no las ve ella)
CREATE TABLE admin_user_notes
(
    id         uuid PRIMARY KEY,
    user_id    uuid          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    author_id  uuid          NOT NULL,
    body       varchar(2000) NOT NULL,
    created_at timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX admin_user_notes_user_idx ON admin_user_notes (user_id, created_at DESC);

-- Aviso a la persona cuando el equipo ve su cuenta (obligatorio: no se puede desactivar)
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('ACCOUNT_VIEWED_BY_SUPPORT',
        '{"es": "El equipo de HobbyCenter ha visto tu cuenta", "en": "The HobbyCenter team viewed your account"}',
        '{"es": "Para darte soporte, alguien del equipo ha visto HobbyCenter como tú, solo en modo lectura. Motivo: {reason}. Si no lo esperabas, responde a este email.", "en": "To help you, a team member viewed HobbyCenter as you, read-only. Reason: {reason}. If you did not expect this, reply to this email."}');

-- Menú: roles dentro de Personas
INSERT INTO menu_items (id, parent_id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-00000000a003', 'ADMIN', 'AUTHENTICATED',
        '{"es": "Roles y permisos", "en": "Roles and permissions"}', 'admin_panel_settings', '/admin/roles', 'admin.user.read', 20);
