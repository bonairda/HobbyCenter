-- Gastos y valor (ADR-194): lo que se gasta y lo que vale por semanas, meses y años, con su diferencia.

-- El valor de cada noche, también por hobby (el de todos juntos ya estaba en collection_value_snapshots)
CREATE TABLE collection_value_by_hobby
(
    user_id     uuid    NOT NULL,
    hobby_id    uuid    NOT NULL,
    day         date    NOT NULL,
    currency    char(3) NOT NULL,
    value_cents bigint  NOT NULL,
    items       int     NOT NULL,
    PRIMARY KEY (user_id, hobby_id, day, currency)
);

-- Lo que valía un item cada día; solo se apunta cuando cambia
CREATE TABLE item_price_days
(
    item_id     uuid    NOT NULL,
    day         date    NOT NULL,
    currency    char(3) NOT NULL,
    price_cents bigint  NOT NULL,
    PRIMARY KEY (item_id, day)
);

INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h,
                                required_feature)
VALUES (gen_random_uuid(), 'SPENDING', '{"es": "Lo que gasto", "en": "What I spend"}', 'COLLECTION',
        '{"period": {"type": "string", "default": "MONTH", "max": 5}}', 6, 2, 3, 2, 'stats.advanced'),
       (gen_random_uuid(), 'COLLECTION_VALUE', '{"es": "Lo que vale mi colección", "en": "What my collection is worth"}',
        'COLLECTION', '{"period": {"type": "string", "default": "MONTH", "max": 5}}', 6, 2, 3, 2, 'stats.advanced');

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order, parent_id)
SELECT gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Gastos y valor", "en": "Spending & value"}', 'payments',
       '/money', 14, (SELECT id FROM menu_items WHERE route = '#collection' AND scope = 'USER' LIMIT 1);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.2', DATE '2026-12-20', '{"es": "Cuánto gastas, cuánto vale y todo más fácil entre varios", "en": "What you spend, what it is worth, and everything easier together"}', '[
  {"type": "NEW", "text": {"es": "Gastos y valor: lo que gastas por semanas, meses y años comparado con antes, y qué ha subido o bajado de precio.", "en": "Spending & value: what you spend by week, month and year compared with before, and what went up or down in price."}},
  {"type": "NEW", "text": {"es": "Dos widgets nuevos para tus paneles: lo que gasto y lo que vale mi colección.", "en": "Two new dashboard widgets: what I spend and what my collection is worth."}},
  {"type": "NEW", "text": {"es": "Cada expansión dice lo que vale, lo que tienes y lo que costaría acabarla.", "en": "Each expansion tells you what it is worth, what you own and what it would cost to complete."}},
  {"type": "NEW", "text": {"es": "En el mercado eliges cuántas unidades compras u ofreces, y en un intercambio las dos partes marcan su envío.", "en": "In the market you choose how many units you buy or offer, and both sides mark their parcel in a trade."}},
  {"type": "NEW", "text": {"es": "Menciona a alguien con @, esconde un destripe con ||así|| y recomienda algo a una amistad.", "en": "Mention someone with @, hide a spoiler ||like this|| and recommend something to a friend."}},
  {"type": "IMPROVED", "text": {"es": "La actividad junta lo que alguien añade de golpe, y puedes ver solo tus amistades o solo lo tuyo.", "en": "Activity groups what someone adds in one go, and you can see only your friends or only yourself."}},
  {"type": "IMPROVED", "text": {"es": "Al equipo de una tienda se entra por invitación: la persona la acepta.", "en": "You join a shop team by invitation: the person accepts it."}}
]'::jsonb, true);
