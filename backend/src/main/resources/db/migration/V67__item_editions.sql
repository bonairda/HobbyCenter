-- Fase 26 · Ediciones y variantes de un item (ADR-099): año, idioma, formato, acabado y código.
CREATE TABLE item_editions
(
    id         uuid PRIMARY KEY,
    item_id    uuid         NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    label      varchar(120) NOT NULL,
    year       smallint CHECK (year BETWEEN 1800 AND 2200),
    language   varchar(10),
    format     varchar(60),
    finish     varchar(60),
    code       varchar(20),
    created_by uuid,
    created_at timestamptz  NOT NULL DEFAULT now(),
    deleted_at timestamptz
);
CREATE INDEX item_editions_item_idx ON item_editions (item_id) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX item_editions_label_uk ON item_editions (item_id, lower(label)) WHERE deleted_at IS NULL;

-- Qué edición es cada copia (Collection), cada anuncio (Marketplace) y cada producto (Shops).
-- Sin FK: cada módulo es dueño de sus tablas (la edición se comprueba con ItemCatalog).
ALTER TABLE user_items ADD COLUMN edition_id uuid;
ALTER TABLE marketplace_listings ADD COLUMN edition_id uuid;
ALTER TABLE shop_products ADD COLUMN edition_id uuid;
