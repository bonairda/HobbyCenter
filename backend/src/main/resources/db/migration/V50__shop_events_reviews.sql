-- Fase 19 · Tiendas (ADR-080): eventos, reseñas, visitas y ubicación para «cerca de mí»
ALTER TABLE shops ADD COLUMN latitude double precision, ADD COLUMN longitude double precision;

CREATE TABLE shop_events
(
    id          uuid PRIMARY KEY,
    shop_id     uuid          NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    title       varchar(120)  NOT NULL,
    description varchar(2000),
    starts_at   timestamptz   NOT NULL,
    ends_at     timestamptz,
    capacity    int CHECK (capacity > 0),
    price_cents int CHECK (price_cents >= 0),
    currency    char(3)       NOT NULL DEFAULT 'EUR',
    status      varchar(20)   NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'CANCELLED')),
    created_at  timestamptz   NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_at  timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX shop_events_shop_idx ON shop_events (shop_id, starts_at);
CREATE INDEX shop_events_upcoming_idx ON shop_events (starts_at) WHERE status = 'ACTIVE';

CREATE TABLE shop_event_signups
(
    event_id   uuid        NOT NULL REFERENCES shop_events (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (event_id, user_id)
);
CREATE INDEX shop_event_signups_user_idx ON shop_event_signups (user_id);

CREATE TABLE shop_reviews
(
    id             uuid PRIMARY KEY,
    shop_id        uuid          NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    user_id        uuid          NOT NULL,
    reservation_id uuid          NOT NULL UNIQUE REFERENCES shop_reservations (id) ON DELETE CASCADE,
    rating         smallint      NOT NULL CHECK (rating BETWEEN 1 AND 5),
    body           varchar(1000),
    created_at     timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX shop_reviews_shop_idx ON shop_reviews (shop_id, created_at DESC);

CREATE TABLE shop_daily_views
(
    shop_id uuid NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    day     date NOT NULL,
    views   int  NOT NULL DEFAULT 0,
    PRIMARY KEY (shop_id, day)
);

-- Aviso al cancelar un evento
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('SHOP_EVENT_CANCELLED', '{"es": "{shop} ha cancelado «{title}»", "en": "{shop} cancelled \"{title}\""}',
        '{"es": "El evento al que te apuntaste no se celebrará.", "en": "The event you signed up for will not take place."}');

-- Menú: directorio de tiendas y, en la tienda, eventos y estadísticas
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'ALL', '{"es": "Tiendas", "en": "Shops"}', 'store', '/shops', NULL, NULL, 28),
       (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Eventos", "en": "Events"}', 'event', '/shop/:shop/events', NULL, NULL, 25),
       (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Estadísticas", "en": "Statistics"}', 'insights', '/shop/:shop/stats', NULL, NULL, 35);

-- Novedades
UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Encuentra tiendas cerca de ti y sus próximos eventos y torneos; apúntate con un clic.", "en": "Find shops near you and their upcoming events and tournaments; sign up in one click."}},
  {"type": "NEW", "text": {"es": "Valora la tienda después de comprar.", "en": "Rate the shop after buying."}},
  {"type": "NEW", "text": {"es": "Tienda Pro: importa tu inventario desde un CSV y consulta las estadísticas de visitas, reservas y ventas.", "en": "Shop Pro: import your inventory from a CSV and see visit, reservation and sales statistics."}}
]'::jsonb
WHERE version = '0.19.0';
