-- Fase 26 · Compra directa (ADR-107): la entrada de menú de las reservas reúne también los pedidos.
UPDATE menu_items SET label_i18n = '{"es": "Mis pedidos y reservas", "en": "My orders and reservations"}'
WHERE route = '/reservations' AND scope = 'USER';
UPDATE menu_items SET label_i18n = '{"es": "Pedidos y reservas", "en": "Orders and reservations"}'
WHERE route = '/shop/:shop/reservations' AND scope = 'SHOP';
