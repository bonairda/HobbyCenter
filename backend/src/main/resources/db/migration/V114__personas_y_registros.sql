-- 0.28.4: lo que salió de probar la web como varias personas y una tienda (ADR-199 a ADR-202)

INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('MARKETPLACE_OFFER_CLOSED',
        '{"es": "Ya no está disponible «{title}»", "en": "\"{title}\" is no longer available"}',
        '{"es": "El anuncio se cerró con tu oferta sin contestar. Mira si alguien más lo vende.", "en": "The listing closed before your offer was answered. See if someone else is selling it."}');

-- Producto precintado: cajas, sobres, mazos… Solo en las tiendas
ALTER TABLE shop_products DROP CONSTRAINT IF EXISTS shop_products_condition_check;
ALTER TABLE shop_products ADD CONSTRAINT shop_products_condition_check
    CHECK (condition IN ('SEALED', 'MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR'));

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_permission, sort_order, parent_id)
SELECT gen_random_uuid(), 'ADMIN', m.audience, '{"es": "Rendimiento", "en": "Performance"}', 'speed',
       '/admin/performance', 'audit.read', 20, m.parent_id
FROM menu_items m WHERE m.scope = 'ADMIN' AND m.route = '/admin/audit' LIMIT 1;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.4', DATE '2026-12-22', '{"es": "A tu manera, y las cuentas del día", "en": "Your way, and the day''s accounts"}', '[
  {"type": "NEW", "text": {"es": "Balance del día, de la semana o de los días que quieras en Compras y ventas, y se puede descargar.", "en": "Balance for the day, the week or any dates you choose in Buying & selling, ready to download."}},
  {"type": "NEW", "text": {"es": "Paneles de otras personas: míralos y copia el que te guste con un toque.", "en": "Other people''s dashboards: look around and copy the one you like in one tap."}},
  {"type": "NEW", "text": {"es": "Más a tu manera: tamaño de las tarjetas, ancho de la pantalla, qué bloques salen en el inicio de cada hobby y qué pestañas lleva.", "en": "More your way: card size, screen width, which blocks each hobby home shows and which tabs it has."}},
  {"type": "NEW", "text": {"es": "Las tiendas pueden poner sus productos como precintados.", "en": "Shops can mark products as sealed."}},
  {"type": "FIXED", "text": {"es": "Si haces una oferta y se lo lleva otra persona, ahora te avisamos.", "en": "If you make an offer and someone else gets it, we now tell you."}}
]'::jsonb, true);
