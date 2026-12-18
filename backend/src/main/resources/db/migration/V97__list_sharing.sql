-- ADR-141: compartir una lista con personas concretas (aunque sea privada), para verla o también
-- para añadir y quitar. ADR-142: las importaciones de otras webs, en el menú

CREATE TABLE user_list_shares
(
    list_id    uuid        NOT NULL REFERENCES user_lists (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    can_edit   boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (list_id, user_id)
);
CREATE INDEX user_list_shares_user_idx ON user_list_shares (user_id);

INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('LIST_SHARED', '{"es": "{actor} ha compartido contigo la lista «{title}»", "en": "{actor} shared the list \"{title}\" with you"}',
        '{"es": "Está en Mis listas, en «Compartidas conmigo».", "en": "Find it in My lists, under \"Shared with me\"."}');

INSERT INTO menu_items (id, parent_id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f51', 'USER', 'AUTHENTICATED',
        '{"es": "Traer de otras webs", "en": "Import from other sites"}', 'cloud_download', '/import', 11);

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', '{"es": "Importar mis datos", "en": "Import my data"}',
        'cloud_download', '/h/:hobby/collection/import', 'COLLECTION', 62);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.13', DATE '2026-12-18', '{"es": "Listas compartidas y hobbies con más vida", "en": "Shared lists and livelier hobbies"}', '[
  {"type": "NEW", "text": {"es": "Comparte una lista con quien quieras, aunque sea privada, y decide si solo la ve o también puede añadir y quitar. También puedes guardarte una copia de la lista de otra persona.", "en": "Share a list with anyone you like, even a private one, and decide whether they can only see it or also add and remove. You can save a copy of someone else''s list too."}},
  {"type": "NEW", "text": {"es": "El inicio de cada hobby enseña por dónde vas, lo más popular, lo que sale pronto, tus sets, noticias, comunidades y lo que se vende.", "en": "Each hobby home now shows where you left off, what is popular, what is coming soon, your sets, news, communities and items for sale."}},
  {"type": "NEW", "text": {"es": "«¿Qué toca ahora?» elige por ti algo de lo que tienes pendiente.", "en": "\"What''s next?\" picks something from your backlog for you."}},
  {"type": "IMPROVED", "text": {"es": "Todas las webs y apps de las que puedes traer tus datos, juntas en «Traer de otras webs», en tu menú.", "en": "Every site and app you can bring your data from, together in \"Import from other sites\" in your menu."}},
  {"type": "FIXED", "text": {"es": "En la app, «Reintentar» dice qué está pasando cuando no se puede conectar y vuelve a entrar sola en cuanto hay conexión.", "en": "In the app, \"Try again\" says what is going on when it cannot connect and comes back by itself as soon as there is a connection."}}
]'::jsonb, true);
