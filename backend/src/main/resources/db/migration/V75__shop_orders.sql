-- Fase 26 · Compra directa en tiendas (ADR-107): pedido con pago a la tienda (el dinero no pasa por
-- HobbyCenter). El pedido es una reserva de tipo ORDER: aparta las existencias al hacerlo.

-- Cómo vende cada tienda
ALTER TABLE shops
    ADD COLUMN sale_payment_methods varchar(100) NOT NULL DEFAULT 'IN_STORE', -- lista: IN_STORE,CASH_ON_DELIVERY,BIZUM,TRANSFER
    ADD COLUMN ships                boolean      NOT NULL DEFAULT false,
    ADD COLUMN shipping_cents       int CHECK (shipping_cents IS NULL OR shipping_cents BETWEEN 0 AND 100000),
    ADD COLUMN payment_instructions varchar(500);

ALTER TABLE shop_reservations
    ADD COLUMN kind           varchar(12) NOT NULL DEFAULT 'RESERVATION' CHECK (kind IN ('RESERVATION', 'ORDER')),
    ADD COLUMN fulfilment     varchar(10) CHECK (fulfilment IN ('PICKUP', 'SHIPPING')),
    ADD COLUMN payment_method varchar(20) CHECK (payment_method IN ('IN_STORE', 'CASH_ON_DELIVERY', 'BIZUM', 'TRANSFER')),
    ADD COLUMN shipping_cents int         NOT NULL DEFAULT 0,
    ADD COLUMN ship_name      varchar(100),
    ADD COLUMN ship_address   varchar(300),
    ADD COLUMN ship_phone     varchar(30),
    ADD COLUMN paid_at        timestamptz,
    ADD COLUMN shipped_at     timestamptz,
    ADD COLUMN tracking       varchar(100);
