-- 0.28.5: intercambios, compras conjuntas, precio por idioma y preferencias al apuntar (ADR-203 a ADR-206)

CREATE TABLE ledger_trades
(
    id                  uuid PRIMARY KEY,
    user_id             uuid,
    shop_id             uuid,
    traded_on           date        NOT NULL,
    place               varchar(120),
    person              varchar(120),
    note                varchar(500),
    currency            char(3)     NOT NULL,
    given_cash_cents    bigint      NOT NULL DEFAULT 0 CHECK (given_cash_cents >= 0),
    received_cash_cents bigint      NOT NULL DEFAULT 0 CHECK (received_cash_cents >= 0),
    -- También en las compras y ventas: lo dado, vendido; lo recibido, comprado
    in_accounts         boolean     NOT NULL DEFAULT false,
    -- 'market:<id>' si lo apuntó el mercado
    source              varchar(80),
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CHECK (num_nonnulls(user_id, shop_id) = 1)
);
CREATE INDEX idx_ledger_trades_user ON ledger_trades (user_id, traded_on DESC) WHERE user_id IS NOT NULL;
CREATE INDEX idx_ledger_trades_shop ON ledger_trades (shop_id, traded_on DESC) WHERE shop_id IS NOT NULL;
CREATE UNIQUE INDEX uq_ledger_trades_source ON ledger_trades (coalesce(user_id, shop_id), source) WHERE source IS NOT NULL;

CREATE TABLE ledger_trade_lines
(
    id              uuid PRIMARY KEY,
    trade_id        uuid         NOT NULL REFERENCES ledger_trades (id) ON DELETE CASCADE,
    side            varchar(8)   NOT NULL CHECK (side IN ('GIVEN', 'RECEIVED')),
    position        int          NOT NULL,
    item_id         uuid,
    hobby_id        uuid,
    title           varchar(300) NOT NULL,
    quantity        int          NOT NULL CHECK (quantity > 0),
    language        char(2),
    -- Lo que valía cada una al cambiarla, en la moneda del intercambio: no se vuelve a tocar solo
    unit_cents      bigint CHECK (unit_cents >= 0),
    -- Precio de mercado ese día: con él se sigue cuánto sube o baja desde entonces
    market_cents    bigint CHECK (market_cents > 0),
    market_currency char(3)
);
CREATE INDEX idx_ledger_trade_lines_trade ON ledger_trade_lines (trade_id, position);
CREATE INDEX idx_ledger_trade_lines_item ON ledger_trade_lines (item_id) WHERE item_id IS NOT NULL;

-- Lo comprado de una vez: varios lotes con la misma compra
ALTER TABLE ledger_lots ADD COLUMN purchase_id uuid;
CREATE INDEX idx_ledger_lots_purchase ON ledger_lots (purchase_id) WHERE purchase_id IS NOT NULL;

-- Lo que vale una carta en un idioma, apuntado por la persona; market_cents, lo que valía la carta entonces
CREATE TABLE card_language_prices
(
    user_id         uuid    NOT NULL,
    item_id         uuid    NOT NULL,
    language        char(2) NOT NULL,
    currency        char(3) NOT NULL,
    cents           bigint  NOT NULL CHECK (cents > 0),
    market_cents    bigint CHECK (market_cents > 0),
    market_currency char(3),
    noted_on        date    NOT NULL,
    PRIMARY KEY (user_id, item_id, language)
);
CREATE INDEX idx_card_language_prices_item ON card_language_prices (item_id);

-- Lo que sale ya puesto al apuntar algo
CREATE TABLE record_preferences
(
    user_id            uuid PRIMARY KEY,
    currency           char(3)    NOT NULL DEFAULT 'EUR',
    card_language      char(2),
    update_collection  boolean    NOT NULL DEFAULT true,
    trades_in_accounts boolean    NOT NULL DEFAULT true,
    split_by           varchar(8) NOT NULL DEFAULT 'VALUE' CHECK (split_by IN ('VALUE', 'EQUAL'))
);

-- Cambio del euro del Banco Central Europeo, una vez al día
CREATE TABLE exchange_rates
(
    currency   char(3) PRIMARY KEY,
    per_euro   numeric(18, 6) NOT NULL CHECK (per_euro > 0),
    fetched_at timestamptz    NOT NULL
);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.5', DATE '2026-12-22', '{"es": "Intercambios, compras conjuntas y precio por idioma", "en": "Trades, joint purchases and price by language"}', '[
  {"type": "NEW", "text": {"es": "Apunta los intercambios que haces en eventos: qué das, qué recibes y cuánto valía cada cosa ese día. Después verás cómo va cambiando el precio de cada parte.", "en": "Note the trades you make at events: what you give, what you get and what each was worth that day. Then watch how the price of each side changes."}},
  {"type": "NEW", "text": {"es": "Compras conjuntas: pon lo que pagaste en total y se reparte entre las cartas según lo que vale cada una, o escribe tú los importes que sepas.", "en": "Joint purchases: enter the total you paid and it is split among the cards by what each is worth, or type the amounts you know."}},
  {"type": "NEW", "text": {"es": "Precio por idioma: abre Cardmarket en el idioma que quieras y apunta lo que vale; tu colección lo tiene en cuenta.", "en": "Price by language: open Cardmarket in the language you want and note its price; your collection takes it into account."}},
  {"type": "NEW", "text": {"es": "En Ajustes, elige la moneda, el idioma de tus cartas y lo que quieres que salga ya puesto al apuntar.", "en": "In Settings, choose the currency, the language of your cards and what is already filled in when you note something."}}
]'::jsonb, true);
