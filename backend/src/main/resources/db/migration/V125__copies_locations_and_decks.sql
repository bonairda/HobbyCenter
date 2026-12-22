-- 0.28.15 (Fase 28): ficha de cada copia (graduada, con fotos), dónde se guarda lo que se tiene y mazos.

-- 1. Dónde se guarda (ADR-249). Era un dato propio llamado «Ubicación»: pasa a su columna
ALTER TABLE user_items ADD COLUMN location varchar(60);
UPDATE user_items SET location = left(btrim(coalesce(custom_attributes ->> 'Ubicación', custom_attributes ->> 'Location')), 60),
                      custom_attributes = custom_attributes - 'Ubicación' - 'Location'
WHERE btrim(coalesce(custom_attributes ->> 'Ubicación', custom_attributes ->> 'Location', '')) <> '';
CREATE INDEX user_items_location_idx ON user_items (user_id, location) WHERE location IS NOT NULL AND deleted_at IS NULL;

-- 2. Una copia concreta (ADR-248): su nota, su certificado, lo que vale y sus fotos. Solo la ve su dueño
CREATE TABLE item_copies
(
    id             uuid PRIMARY KEY,
    user_id        uuid        NOT NULL,
    item_id        uuid        NOT NULL,
    -- Empresa que la graduó; null = sin graduar
    company        varchar(10),
    grade          numeric(3, 1) CHECK (grade BETWEEN 0 AND 10),
    certificate    varchar(40),
    value_cents    bigint CHECK (value_cents >= 0),
    currency       varchar(3),
    location       varchar(60),
    notes          varchar(1000),
    photo_file_ids jsonb       NOT NULL DEFAULT '[]',
    created_at     timestamptz NOT NULL DEFAULT now(),
    CHECK (value_cents IS NULL OR currency IS NOT NULL)
);
CREATE INDEX item_copies_user_item_idx ON item_copies (user_id, item_id);
CREATE INDEX item_copies_item_idx ON item_copies (item_id);

ALTER TABLE files DROP CONSTRAINT files_purpose_check;
ALTER TABLE files ADD CONSTRAINT files_purpose_check CHECK (purpose IN ('AVATAR', 'BANNER', 'ITEM_IMAGE', 'POST_ATTACHMENT', 'LISTING_PHOTO', 'SUPPORT', 'COPY_PHOTO'));

-- 3. Mazos (ADR-250). section: el juego
CREATE TABLE decks
(
    id         uuid PRIMARY KEY,
    user_id    uuid         NOT NULL,
    hobby_id   uuid         NOT NULL,
    section    varchar(60),
    name       varchar(100) NOT NULL,
    notes      varchar(2000),
    created_at timestamptz  NOT NULL DEFAULT now(),
    updated_at timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX decks_user_idx ON decks (user_id, hobby_id);
CREATE TABLE deck_cards
(
    deck_id  uuid        NOT NULL REFERENCES decks (id) ON DELETE CASCADE,
    item_id  uuid        NOT NULL,
    zone     varchar(10) NOT NULL CHECK (zone IN ('MAIN', 'EXTRA', 'SIDE')),
    quantity int         NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    added_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (deck_id, item_id, zone)
);
CREATE INDEX deck_cards_item_idx ON deck_cards (item_id);

-- Solo en los hobbies de cartas
INSERT INTO menu_items (id, scope, audience, hobby_id, label_i18n, icon, route, required_module, sort_order)
SELECT gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', h.id, '{"es": "Mazos", "en": "Decks"}', 'style', '/h/:hobby/decks', 'COLLECTION', 36
FROM hobbies h WHERE h.slug = 'tcg';

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.15', DATE '2026-12-22', '{"es": "Cartas graduadas, mazos y tu colección sin conexión", "en": "Graded cards, decks and your collection offline"}', '[
  {"type": "NEW", "text": {"es": "Cada copia puede tener su ficha: si está graduada, la empresa, la nota y el certificado, lo que vale y hasta seis fotos tuyas. Ese valor cuenta en el de tu colección.", "en": "Each copy can have its own record: if graded, the company, grade and certificate, what it is worth and up to six photos of yours. That value counts towards your collection."}},
  {"type": "NEW", "text": {"es": "Apunta dónde guardas cada cosa (una caja, una carpeta, una estantería) y filtra tu colección por ese sitio. También de golpe, eligiendo varias.", "en": "Note where you keep each thing (a box, a binder, a shelf) and filter your collection by that place. Several at once too."}},
  {"type": "NEW", "text": {"es": "Mazos en los juegos de cartas: móntalos carta a carta o pegando una lista, mira cuáles tienes, cuáles te faltan y cuánto cuestan, y pasa las que faltan a tu wishlist.", "en": "Decks for card games: build them card by card or by pasting a list, see which ones you own, which are missing and what they cost, and send the missing ones to your wishlist."}},
  {"type": "IMPROVED", "text": {"es": "Sin conexión, lo que añades, quitas o cambias en tu colección se guarda en el dispositivo y se envía solo al volver.", "en": "Offline, whatever you add, remove or change in your collection is kept on the device and sent by itself when you are back."}}
]', true);
