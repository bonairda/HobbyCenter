-- Fase 19 · Tiendas (ADR-077): productos, plan «Tienda Pro» y moderación
CREATE TABLE shop_products
(
    id          uuid PRIMARY KEY,
    shop_id     uuid        NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    item_id     uuid        NOT NULL, -- item de Content (sin FK, ADR-032)
    price_cents int         NOT NULL CHECK (price_cents >= 0),
    currency    char(3)     NOT NULL DEFAULT 'EUR',
    condition   varchar(20) CHECK (condition IN ('MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR')),
    stock       int         NOT NULL DEFAULT 1 CHECK (stock >= 0),
    note        varchar(300),
    visible     boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid,
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX shop_products_shop_idx ON shop_products (shop_id, updated_at DESC);
CREATE INDEX shop_products_item_idx ON shop_products (item_id) WHERE visible AND stock > 0;

-- Ventajas de tienda
INSERT INTO features (key, type, description)
VALUES ('shop.max_products', 'LIMIT', 'Productos por tienda'),
       ('shop.inventory.import', 'BOOLEAN', 'Importar el inventario por CSV'),
       ('shop.events', 'BOOLEAN', 'Eventos y torneos de la tienda'),
       ('shop.featured', 'BOOLEAN', 'Tienda destacada en búsquedas y fichas'),
       ('shop.stats', 'BOOLEAN', 'Estadísticas de la tienda');

-- Gratis y Premium: 20 productos por tienda
INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT p.id, f.id, true, 20 FROM plans p JOIN features f ON f.key = 'shop.max_products'
WHERE p.code IN ('FREE', 'PREMIUM', 'PREMIUM_PLUS');

-- Tienda Pro: todo lo de Premium y las ventajas de tienda (precio editable en administración)
INSERT INTO plans (code, name_i18n, price_monthly_cents, price_yearly_cents, currency, active)
VALUES ('SHOP_PRO', '{"es": "Tienda Pro", "en": "Shop Pro"}', 1499, 14990, 'EUR', true);
INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT sp.id, pf.feature_id, pf.enabled, pf.limit_value
FROM plans sp, plans p JOIN plan_features pf ON pf.plan_id = p.id
WHERE sp.code = 'SHOP_PRO' AND p.code = 'PREMIUM';
INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT p.id, f.id, true, NULL FROM plans p JOIN features f ON f.key IN ('shop.inventory.import', 'shop.events', 'shop.featured', 'shop.stats')
WHERE p.code = 'SHOP_PRO';
UPDATE plan_features SET limit_value = NULL
WHERE plan_id = (SELECT id FROM plans WHERE code = 'SHOP_PRO')
  AND feature_id = (SELECT id FROM features WHERE key = 'shop.max_products');

-- Moderación de tiendas
INSERT INTO permissions (code, description)
VALUES ('shop.moderate', 'Verificar y suspender tiendas');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('MODERATOR', 'ADMIN', 'SUPER_ADMIN') AND p.code = 'shop.moderate';
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Tiendas", "en": "Shops"}', 'storefront', '/admin/shops', NULL, 'shop.moderate', 29),
       (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Productos", "en": "Products"}', 'inventory_2', '/shop/:shop/products', NULL, NULL, 15);

-- Novedades
UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Las tiendas publican sus productos con precio, estado y existencias, y aparecen en la ficha de cada item.", "en": "Shops list their products with price, condition and stock, shown on each item page."}},
  {"type": "NEW", "text": {"es": "Tienda Pro: productos ilimitados, importación por CSV, eventos, tienda destacada y estadísticas.", "en": "Shop Pro: unlimited products, CSV import, events, featured shop and statistics."}}
]'::jsonb
WHERE version = '0.19.0';
