-- Ideas, errores y ayuda (módulo Support, ADR-122)

CREATE TABLE support_tickets (
    id             uuid PRIMARY KEY,
    user_id        uuid, -- null: cuenta borrada (solo en ideas publicadas)
    kind           varchar(20)   NOT NULL CHECK (kind IN ('FEATURE', 'IMPROVEMENT', 'BUG', 'HELP')),
    title          varchar(120)  NOT NULL,
    body           varchar(4000) NOT NULL,
    status         varchar(20)   NOT NULL DEFAULT 'NEW'
        CHECK (status IN ('NEW', 'REVIEWING', 'PLANNED', 'IN_PROGRESS', 'WAITING', 'DONE', 'DECLINED')),
    note           varchar(1000), -- respuesta que se ve junto a la solicitud
    image_ids      jsonb         NOT NULL DEFAULT '[]'::jsonb,
    context        jsonb,         -- página, pantalla, idioma y navegador desde donde se envió
    awaiting_staff boolean       NOT NULL DEFAULT true,
    created_at     timestamptz   NOT NULL,
    updated_at     timestamptz   NOT NULL
);
CREATE INDEX support_tickets_user_idx ON support_tickets (user_id, updated_at DESC);
CREATE INDEX support_tickets_status_idx ON support_tickets (status, awaiting_staff, updated_at);

CREATE TABLE support_messages (
    id         uuid PRIMARY KEY, -- UUID v7: ordena por fecha
    ticket_id  uuid          NOT NULL REFERENCES support_tickets (id) ON DELETE CASCADE,
    author_id  uuid          NOT NULL,
    staff      boolean       NOT NULL,
    body       varchar(2000) NOT NULL,
    created_at timestamptz   NOT NULL
);
CREATE INDEX support_messages_ticket_idx ON support_messages (ticket_id, id);

CREATE TABLE support_votes (
    ticket_id  uuid        NOT NULL REFERENCES support_tickets (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (ticket_id, user_id)
);
CREATE INDEX support_votes_user_idx ON support_votes (user_id);

-- Capturas de pantalla
ALTER TABLE files DROP CONSTRAINT IF EXISTS files_purpose_check;
ALTER TABLE files ADD CONSTRAINT files_purpose_check
    CHECK (purpose IN ('AVATAR', 'BANNER', 'ITEM_IMAGE', 'POST_ATTACHMENT', 'LISTING_PHOTO', 'SUPPORT'));

INSERT INTO permissions (code, description)
VALUES ('support.manage', 'Atender las ideas, errores y peticiones de ayuda');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'support.manage';

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Ayuda y sugerencias", "en": "Help and suggestions"}',
        'support_agent', '/support', 18);
INSERT INTO menu_items (id, parent_id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-00000000a003', 'ADMIN', 'AUTHENTICATED',
        '{"es": "Ayuda y sugerencias", "en": "Help and suggestions"}', 'support_agent', '/admin/support',
        'support.manage', 5);

INSERT INTO notification_templates (code, title_i18n, body_i18n) VALUES
('SUPPORT_NEW', '{"es": "Ayuda y sugerencias: {title}", "en": "Help and suggestions: {title}"}',
 '{"es": "Hay algo nuevo por atender.", "en": "There is something new to look at."}'),
('SUPPORT_REPLY', '{"es": "Respuesta a «{title}»", "en": "Reply to “{title}”"}',
 '{"es": "El equipo de HobbyCenter te ha respondido.", "en": "The HobbyCenter team has replied to you."}'),
('SUPPORT_STATUS', '{"es": "Novedades en «{title}»", "en": "Update on “{title}”"}',
 '{"es": "Su estado ha cambiado. Ábrelo para verlo.", "en": "Its status has changed. Open it to see."}');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.2', DATE '2026-12-16', '{"es": "Cuéntanos qué te falta", "en": "Tell us what you need"}', '[
  {"type": "NEW", "text": {"es": "Ayuda y sugerencias, en el menú de tu cuenta: propón funciones, vota las ideas de los demás, avisa de un error con capturas o pide ayuda.", "en": "Help and suggestions, in your account menu: propose features, vote for other people''s ideas, report a bug with screenshots or ask for help."}},
  {"type": "NEW", "text": {"es": "Sigue cada solicitud y habla con el equipo hasta que quede resuelta; las respuestas también salen en Mensajes.", "en": "Follow each request and talk to the team until it is solved; replies also show up in Messages."}},
  {"type": "IMPROVED", "text": {"es": "Ajustes de notificaciones: comprueba con un aviso de prueba que te llegan al móvil y al navegador.", "en": "Notification settings: check with a test notification that they reach your phone and browser."}}
]'::jsonb, true);
