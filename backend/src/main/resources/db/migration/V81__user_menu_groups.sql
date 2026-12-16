-- Menú del avatar en bloques (ADR-115): lo de la colección y lo de comprar y vender, en submenús.
-- Los grupos ('#…') no navegan y solo salen si tienen alguna entrada visible (ADR-086).
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES ('6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f51', 'USER', 'AUTHENTICATED',
        '{"es": "Mi colección", "en": "My collection"}', 'collections_bookmark', '#collection', 14),
       ('6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f52', 'USER', 'AUTHENTICATED',
        '{"es": "Compras y ventas", "en": "Buying & selling"}', 'storefront', '#trading', 15);

UPDATE menu_items SET parent_id = '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f51'
WHERE scope = 'USER' AND parent_id IS NULL
  AND route IN ('/u/:username/stats', '/u/:username/year', '/lists', '/goals', '/dashboards',
                '/proposals', '/loans');

UPDATE menu_items SET parent_id = '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f52'
WHERE scope = 'USER' AND parent_id IS NULL
  AND route IN ('/marketplace/me', '/reservations', '/trades');

-- «Buscar» en el menú lateral repetía el buscador de la barra superior; en el móvil sigue en la barra de abajo.
UPDATE menu_items SET visible = false, updated_at = now() WHERE scope = 'MAIN' AND route = '/search';
