-- Fase 26 · Pago protegido en el mercado, PREPARADO Y DESACTIVADO (ADR-106).
-- Las tablas existen para que activar el pago protegido no necesite migraciones, pero no se usan
-- mientras hobbycenter.marketplace.protected-payments.enabled sea false (por defecto) y no haya una
-- pasarela configurada (Stripe Connect).

-- Cuenta de cobro de cada vendedor en la pasarela (Stripe Connect: cuenta Express)
CREATE TABLE seller_payout_accounts
(
    user_id             uuid PRIMARY KEY,
    provider            varchar(20)  NOT NULL,
    provider_account_id varchar(100) NOT NULL UNIQUE,
    status              varchar(20)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACTIVE', 'RESTRICTED')),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);

-- Pago retenido de una transacción: se cobra al comprador y se entrega al vendedor al confirmar la
-- recepción (o al acabar el plazo); con una disputa queda congelado hasta resolverla.
CREATE TABLE marketplace_payments
(
    id                   uuid PRIMARY KEY,
    transaction_id       uuid        NOT NULL UNIQUE REFERENCES marketplace_transactions (id),
    buyer_id             uuid        NOT NULL,
    seller_id            uuid        NOT NULL,
    amount_cents         bigint      NOT NULL CHECK (amount_cents > 0),
    fee_cents            bigint      NOT NULL CHECK (fee_cents >= 0),
    currency             char(3)     NOT NULL,
    status               varchar(20) NOT NULL DEFAULT 'REQUIRES_PAYMENT'
        CHECK (status IN ('REQUIRES_PAYMENT', 'HELD', 'DISPUTED', 'RELEASED', 'REFUNDED', 'CANCELLED', 'FAILED')),
    provider             varchar(20) NOT NULL,
    provider_payment_id  varchar(100),
    provider_transfer_id varchar(100),
    hold_until           timestamptz,
    paid_at              timestamptz,
    released_at          timestamptz,
    refunded_at          timestamptz,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX marketplace_payments_release_idx ON marketplace_payments (hold_until) WHERE status = 'HELD';
