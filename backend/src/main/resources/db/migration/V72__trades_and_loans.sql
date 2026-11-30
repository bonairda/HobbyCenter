-- Fase 26 · Intercambios sugeridos y préstamos (ADR-104).

-- Copias que la persona ofrece para intercambiar
ALTER TABLE user_items ADD COLUMN for_trade boolean NOT NULL DEFAULT false;
CREATE INDEX user_items_for_trade_idx ON user_items (item_id) WHERE for_trade AND deleted_at IS NULL;

-- Préstamos: a quién (persona de HobbyCenter o un nombre), desde cuándo, hasta cuándo y si avisar
CREATE TABLE item_loans
(
    id               uuid PRIMARY KEY,
    owner_id         uuid        NOT NULL,
    item_id          uuid        NOT NULL,
    borrower_id      uuid,
    borrower_name    varchar(80),
    lent_on          date        NOT NULL,
    due_on           date,
    remind           boolean     NOT NULL DEFAULT false,
    reminded_at      timestamptz,
    notes            text,
    returned_on      date,
    borrower_hidden  boolean     NOT NULL DEFAULT false,
    created_at       timestamptz NOT NULL DEFAULT now(),
    CHECK (borrower_id IS NOT NULL OR borrower_name IS NOT NULL),
    CHECK (due_on IS NULL OR due_on >= lent_on)
);
CREATE INDEX item_loans_owner_idx ON item_loans (owner_id, returned_on);
CREATE INDEX item_loans_borrower_idx ON item_loans (borrower_id) WHERE returned_on IS NULL;
CREATE INDEX item_loans_due_idx ON item_loans (due_on) WHERE remind AND returned_on IS NULL AND reminded_at IS NULL;

-- Aviso: toca pedir que te devuelvan algo. Marcadores: {title}, {borrower}.
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('LOAN_DUE', '{"es": "Toca recuperar «{title}»", "en": "Time to get \"{title}\" back"}',
        '{"es": "Se lo prestaste a {borrower} y hoy acaba el plazo que pusiste.", "en": "You lent it to {borrower} and the date you set is today."}');

-- Menú
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Intercambios", "en": "Trades"}', 'swap_horiz', '/trades',
        NULL, NULL, 15),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Préstamos", "en": "Loans"}', 'handshake', '/loans', NULL,
        NULL, 16);
