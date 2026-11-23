-- Fase 15 · Marketplace v1 (sin pagos en plataforma, ADR-011). Ver
-- Documentacion/04-modelo-datos.md#marketplace y ADR-053. Usuarios, items y ficheros se
-- referencian sin FK (ADR-032).

CREATE TABLE marketplace_listings
(
    id             uuid PRIMARY KEY, -- UUID v7
    seller_id      uuid         NOT NULL,
    user_item_id   uuid         NOT NULL,
    item_id        uuid         NOT NULL,
    hobby_id       uuid         NOT NULL,
    type           varchar(20)  NOT NULL CHECK (type IN ('SALE', 'TRADE', 'SALE_OR_TRADE')),
    price_cents    bigint CHECK (price_cents >= 0),
    currency       char(3)      NOT NULL DEFAULT 'EUR',
    condition      varchar(20) CHECK (condition IN ('MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR')),
    description    varchar(2000),
    quantity       int          NOT NULL DEFAULT 1 CHECK (quantity >= 1),
    shipping       jsonb        NOT NULL DEFAULT '[]'::jsonb, -- ["IN_PERSON", "SHIPPING"]
    location       varchar(100),
    photo_file_ids jsonb        NOT NULL DEFAULT '[]'::jsonb,
    status         varchar(20)  NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'RESERVED', 'SOLD', 'CANCELLED', 'EXPIRED')),
    expires_at     timestamptz  NOT NULL,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     uuid,
    updated_by     uuid,
    version        int          NOT NULL DEFAULT 0,
    CONSTRAINT marketplace_listings_price CHECK (type = 'TRADE' OR price_cents IS NOT NULL)
);
-- Un anuncio vivo por vendedor e item
CREATE UNIQUE INDEX marketplace_listings_live_uk ON marketplace_listings (seller_id, item_id)
    WHERE status IN ('ACTIVE', 'RESERVED');
CREATE INDEX marketplace_listings_browse_idx ON marketplace_listings (hobby_id, status, id DESC);
CREATE INDEX marketplace_listings_item_idx ON marketplace_listings (item_id, status);
CREATE INDEX marketplace_listings_seller_idx ON marketplace_listings (seller_id, id DESC);

CREATE TABLE marketplace_offers
(
    id               uuid PRIMARY KEY, -- UUID v7
    listing_id       uuid        NOT NULL REFERENCES marketplace_listings (id),
    buyer_id         uuid        NOT NULL, -- comprador de la negociación
    author_id        uuid        NOT NULL, -- quien hace esta oferta (comprador o, en una contraoferta, vendedor)
    amount_cents     bigint CHECK (amount_cents >= 0),
    offered_item_ids jsonb       NOT NULL DEFAULT '[]'::jsonb, -- items del comprador para intercambio
    message          varchar(1000),
    status           varchar(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'COUNTERED', 'WITHDRAWN', 'EXPIRED')),
    parent_offer_id  uuid REFERENCES marketplace_offers (id),
    created_at       timestamptz NOT NULL DEFAULT now(),
    responded_at     timestamptz
);
CREATE INDEX marketplace_offers_listing_idx ON marketplace_offers (listing_id, status);
CREATE INDEX marketplace_offers_buyer_idx ON marketplace_offers (buyer_id, created_at DESC);
-- Una negociación abierta por comprador y anuncio
CREATE UNIQUE INDEX marketplace_offers_pending_uk ON marketplace_offers (listing_id, buyer_id) WHERE status = 'PENDING';

CREATE TABLE marketplace_transactions
(
    id                uuid PRIMARY KEY, -- UUID v7
    listing_id        uuid        NOT NULL REFERENCES marketplace_listings (id),
    offer_id          uuid REFERENCES marketplace_offers (id),
    seller_id         uuid        NOT NULL,
    buyer_id          uuid        NOT NULL,
    amount_cents      bigint,
    currency          char(3)     NOT NULL,
    offered_item_ids  jsonb       NOT NULL DEFAULT '[]'::jsonb,
    fee_cents         bigint      NOT NULL DEFAULT 0, -- v2 (Stripe Connect)
    status            varchar(20) NOT NULL DEFAULT 'AGREED'
        CHECK (status IN ('AGREED', 'SHIPPED', 'COMPLETED', 'DISPUTED', 'CANCELLED')),
    payment_provider  varchar(20), -- v2
    payment_reference varchar(100), -- v2
    shipped_at        timestamptz,
    completed_at      timestamptz,
    cancelled_at      timestamptz,
    disputed_at       timestamptz,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           int         NOT NULL DEFAULT 0
);
CREATE INDEX marketplace_transactions_seller_idx ON marketplace_transactions (seller_id, created_at DESC);
CREATE INDEX marketplace_transactions_buyer_idx ON marketplace_transactions (buyer_id, created_at DESC);

-- Mensajes entre las dos partes para acordar pago y envío
CREATE TABLE marketplace_messages
(
    id             uuid PRIMARY KEY, -- UUID v7
    transaction_id uuid        NOT NULL REFERENCES marketplace_transactions (id),
    author_id      uuid        NOT NULL,
    body           text        NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX marketplace_messages_transaction_idx ON marketplace_messages (transaction_id, id);

CREATE TABLE marketplace_feedback
(
    id             uuid PRIMARY KEY,
    transaction_id uuid        NOT NULL REFERENCES marketplace_transactions (id),
    from_user_id   uuid        NOT NULL,
    to_user_id     uuid        NOT NULL,
    rating         smallint    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment        varchar(1000),
    created_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT marketplace_feedback_once UNIQUE (transaction_id, from_user_id)
);
CREATE INDEX marketplace_feedback_to_idx ON marketplace_feedback (to_user_id, created_at DESC);

-- El módulo MARKETPLACE ya existe en código; se activa en todos los hobbies
UPDATE modules SET available = true WHERE code = 'MARKETPLACE';
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
SELECT id, 'MARKETPLACE', true, '{}' FROM hobbies
ON CONFLICT DO NOTHING;

-- Textos de los avisos (editables en /admin/notifications). {actor}: la otra parte; {title}: el item.
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('MARKETPLACE_OFFER', '{"es": "{actor} te ha hecho una oferta por «{title}»", "en": "{actor} made you an offer for \"{title}\""}',
        '{"es": "Acéptala, recházala o haz una contraoferta.", "en": "Accept it, reject it or make a counter-offer."}'),
       ('MARKETPLACE_OFFER_ACCEPTED', '{"es": "{actor} ha aceptado la oferta por «{title}»", "en": "{actor} accepted the offer for \"{title}\""}',
        '{"es": "Acordad el pago y el envío en la transacción.", "en": "Agree on payment and shipping in the transaction."}'),
       ('MARKETPLACE_OFFER_REJECTED', '{"es": "{actor} ha rechazado la oferta por «{title}»", "en": "{actor} rejected the offer for \"{title}\""}',
        '{"es": "Puedes hacer otra oferta si el anuncio sigue activo.", "en": "You can make another offer if the listing is still active."}'),
       ('MARKETPLACE_TRANSACTION', '{"es": "Novedades en la transacción de «{title}»", "en": "Update on the transaction for \"{title}\""}',
        '{"es": "{actor} ha cambiado su estado.", "en": "{actor} changed its status."}'),
       ('MARKETPLACE_MESSAGE', '{"es": "{actor} te ha escrito sobre «{title}»", "en": "{actor} wrote to you about \"{title}\""}',
        '{"es": "Abre la transacción para responder.", "en": "Open the transaction to reply."}');

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'ALL', '{"es": "Mercado", "en": "Marketplace"}', 'storefront', '/marketplace', NULL, NULL, 27),
       (gen_random_uuid(), 'HOBBY', 'ALL', '{"es": "Mercado", "en": "Marketplace"}', 'storefront', '/h/:hobby/marketplace',
        'MARKETPLACE', NULL, 75),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mis compras y ventas", "en": "My buying & selling"}', 'sell',
        '/marketplace/me', NULL, NULL, 17);
