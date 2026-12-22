-- 0.28.3: secciones de anime y manga (ADR-195), widgets sin límite (ADR-196), compras y ventas (ADR-197)

-- 1. Un tipo puede decir qué atributo suyo divide el hobby en secciones, aunque no vaya en sets
ALTER TABLE content_types ADD COLUMN section_attribute varchar(60);

UPDATE content_types t SET section_attribute = 'origin'
FROM hobbies h
WHERE h.id = t.hobby_id AND h.slug = 'anime-manga' AND t.code IN ('ANIME', 'MANGA');

INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), t.current_schema_id, 'origin', '{"es": "Categoría", "en": "Category"}', 'ENUM',
       '[{"value": "ANIME", "label": {"es": "Anime", "en": "Anime"}}]', '{}', false, true, 0, 'general'
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'anime-manga' AND t.code = 'ANIME' AND t.current_schema_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM attribute_definitions o WHERE o.schema_id = t.current_schema_id AND o.key = 'origin');

UPDATE attribute_definitions d
SET label_i18n = '{"es": "Categoría", "en": "Category"}',
    options = '[{"value": "MANGA", "label": {"es": "Manga", "en": "Manga"}}, {"value": "MANHWA", "label": {"es": "Manhwa", "en": "Manhwa"}}, {"value": "MANHUA", "label": {"es": "Manhua", "en": "Manhua"}}, {"value": "NOVEL", "label": {"es": "Novelas ligeras", "en": "Light novels"}}]'
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'anime-manga' AND t.code = 'MANGA' AND d.schema_id = t.current_schema_id AND d.key = 'origin';

UPDATE items i
SET attributes = coalesce(i.attributes, '{}'::jsonb) || jsonb_build_object('origin', CASE
        WHEN t.code = 'ANIME' THEN 'ANIME'
        WHEN i.attributes ->> 'format' = 'NOVEL' THEN 'NOVEL'
        ELSE 'MANGA' END)
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'anime-manga' AND t.id = i.content_type_id
  AND ((t.code = 'ANIME' AND i.attributes ->> 'origin' IS DISTINCT FROM 'ANIME')
    OR (t.code = 'MANGA' AND (i.attributes ->> 'format' = 'NOVEL' OR i.attributes ->> 'origin' IS NULL)));

-- Lo del hobby que no es un item se queda en la primera sección
UPDATE communities c SET section = 'ANIME' FROM hobbies h
WHERE h.id = c.hobby_id AND h.slug = 'anime-manga' AND c.section IS NULL;
UPDATE news_sources n SET section = 'ANIME' FROM hobbies h
WHERE h.id = n.hobby_id AND h.slug = 'anime-manga' AND n.section IS NULL;
UPDATE shop_products p SET section = 'ANIME' FROM hobbies h
WHERE h.id = p.hobby_id AND h.slug = 'anime-manga' AND p.item_id IS NULL AND p.section IS NULL;

-- 2. Widgets: 0 = sin límite; en la actividad y las noticias, hasta 50
UPDATE widget_definitions
SET config_schema = jsonb_set(jsonb_set(config_schema::jsonb, '{limit,min}', '0'), '{limit,max}', '1000')
WHERE code IN ('NOW_PLAYING', 'WISHLIST_TOP', 'RECENTLY_ADDED', 'ACHIEVEMENTS', 'MY_COMMUNITIES');
UPDATE widget_definitions
SET config_schema = jsonb_set(config_schema::jsonb, '{limit,max}', '50')
WHERE code IN ('NEWS', 'MY_ACTIVITY');

-- 3. Compras y ventas: cada fila es algo comprado y, cuando se vende, por cuánto
CREATE TABLE ledger_lots
(
    id          uuid PRIMARY KEY,
    user_id     uuid,
    shop_id     uuid,
    item_id     uuid,
    hobby_id    uuid,
    title       varchar(300) NOT NULL,
    quantity    int          NOT NULL CHECK (quantity > 0),
    currency    char(3)      NOT NULL,
    -- Importes del lote entero; buy_cents null = no se sabe lo que costó
    buy_cents   bigint CHECK (buy_cents >= 0),
    bought_on   date,
    sell_cents  bigint CHECK (sell_cents >= 0),
    costs_cents bigint       NOT NULL DEFAULT 0 CHECK (costs_cents >= 0),
    sold_on     date,
    note        varchar(500),
    -- De dónde salió solo: 'market:<id>' o 'shop:<id>'; así no se apunta dos veces
    source      varchar(80),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CHECK (num_nonnulls(user_id, shop_id) = 1),
    CHECK ((sell_cents IS NULL) = (sold_on IS NULL))
);
CREATE INDEX idx_ledger_lots_user ON ledger_lots (user_id, sold_on) WHERE user_id IS NOT NULL;
CREATE INDEX idx_ledger_lots_shop ON ledger_lots (shop_id, sold_on) WHERE shop_id IS NOT NULL;
CREATE INDEX idx_ledger_lots_item ON ledger_lots (item_id) WHERE item_id IS NOT NULL;

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order, parent_id)
SELECT gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Compras y ventas", "en": "Buying & selling"}',
       'currency_exchange', '/ledger', 14,
       (SELECT id FROM menu_items WHERE route = '#collection' AND scope = 'USER' LIMIT 1);
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Compras y ventas", "en": "Buying & selling"}',
        'currency_exchange', '/shop/:shop/ledger', 34);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.3', DATE '2026-12-22', '{"es": "Todo a un toque, y cuánto ganas con lo que vendes", "en": "Everything one tap away, and what you make when you sell"}', '[
  {"type": "NEW", "text": {"es": "Añade a tu colección, suma copias, marca deseos y cambia el estado desde la propia tarjeta, sin entrar en la ficha.", "en": "Add to your collection, add copies, wish and change status right on the card, without opening it."}},
  {"type": "NEW", "text": {"es": "Compras y ventas: apunta lo que compras y lo que vendes y mira cuánto has ganado o perdido. También para tiendas.", "en": "Buying & selling: note what you buy and sell and see what you made or lost. For shops too."}},
  {"type": "NEW", "text": {"es": "Anime, manga, manhwa, manhua y novelas ligeras, cada uno en su sección.", "en": "Anime, manga, manhwa, manhua and light novels, each in its own section."}},
  {"type": "IMPROVED", "text": {"es": "Los paneles mantienen el tamaño de cada widget aunque esté vacío, y puedes quitar el límite de lo que enseñan.", "en": "Dashboards keep each widget the size you gave it even when empty, and you can remove the limit on what they show."}},
  {"type": "IMPROVED", "text": {"es": "Si no dices qué día compraste algo, se apunta el de hoy.", "en": "If you do not say when you bought something, today is used."}}
]'::jsonb, true);
