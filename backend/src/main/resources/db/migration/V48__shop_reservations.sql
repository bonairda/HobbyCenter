-- Fase 19 · Tiendas (ADR-078): reservas, su conversación y tiendas en el mercado
ALTER TABLE shop_products ADD COLUMN hobby_id uuid, ADD COLUMN item_title varchar(300);
UPDATE shop_products p SET hobby_id = i.hobby_id, item_title = i.title FROM items i WHERE i.id = p.item_id;
CREATE INDEX shop_products_market_idx ON shop_products (hobby_id, updated_at DESC) WHERE visible AND stock > 0;

CREATE TABLE shop_reservations
(
    id                uuid PRIMARY KEY,
    shop_id           uuid         NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    product_id        uuid         NOT NULL REFERENCES shop_products (id) ON DELETE CASCADE,
    item_id           uuid         NOT NULL,
    item_title        varchar(300) NOT NULL,
    user_id           uuid         NOT NULL, -- usuario de Identity (sin FK, ADR-032)
    quantity          int          NOT NULL CHECK (quantity BETWEEN 1 AND 20),
    price_cents       int          NOT NULL,
    currency          char(3)      NOT NULL,
    status            varchar(20)  NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'EXPIRED')),
    message           varchar(500),
    sold_amount_cents int,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    confirmed_at      timestamptz,
    completed_at      timestamptz,
    expires_at        timestamptz
);
CREATE INDEX shop_reservations_shop_idx ON shop_reservations (shop_id, status, created_at DESC);
CREATE INDEX shop_reservations_user_idx ON shop_reservations (user_id, created_at DESC);
CREATE INDEX shop_reservations_due_idx ON shop_reservations (expires_at) WHERE status IN ('PENDING', 'CONFIRMED');

CREATE TABLE shop_reservation_messages
(
    id             uuid PRIMARY KEY,
    reservation_id uuid          NOT NULL REFERENCES shop_reservations (id) ON DELETE CASCADE,
    author_id      uuid          NOT NULL,
    as_shop        boolean       NOT NULL,
    body           varchar(2000) NOT NULL,
    created_at     timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX shop_reservation_messages_idx ON shop_reservation_messages (reservation_id, created_at);

-- Avisos ({actor}: quien actúa; {title}: el item; {shop}: la tienda)
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('SHOP_RESERVATION', '{"es": "Reserva de «{title}» en {shop}", "en": "Reservation of \"{title}\" at {shop}"}',
        '{"es": "Hay novedades en la reserva. Ábrela para verla.", "en": "There is news about the reservation. Open it to see."}'),
       ('SHOP_MESSAGE', '{"es": "Mensaje sobre «{title}» en {shop}", "en": "Message about \"{title}\" at {shop}"}',
        '{"es": "Abre la reserva para responder.", "en": "Open the reservation to reply."}');

-- Menú: mis reservas y las de la tienda
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mis reservas", "en": "My reservations"}', 'shopping_bag', '/reservations', NULL, NULL, 18),
       (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Reservas", "en": "Reservations"}', 'shopping_bag', '/shop/:shop/reservations', NULL, NULL, 12);

-- Novedades
UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Reserva productos de las tiendas y habla con ellas; la tienda confirma, te lo aparta y lo recoges.", "en": "Reserve shop products and chat with the shop; it confirms, sets it aside and you pick it up."}},
  {"type": "NEW", "text": {"es": "El mercado muestra también los productos de las tiendas.", "en": "The marketplace also shows shop products."}}
]'::jsonb
WHERE version = '0.19.0';
