-- Revisión general: el aviso de reservas también sirve para los pedidos (ADR-107); texto neutro.
-- Solo si la plantilla sigue como venía (el equipo puede haberla editado en /admin/notifications).
UPDATE notification_templates
SET title_i18n = '{"es": "Novedades de «{title}» en {shop}", "en": "News about \"{title}\" at {shop}"}',
    body_i18n  = '{"es": "Hay novedades en tu pedido o reserva. Ábrelo para verlo.", "en": "There is news about your order or reservation. Open it to see."}'
WHERE code = 'SHOP_RESERVATION'
  AND title_i18n = '{"es": "Reserva de «{title}» en {shop}", "en": "Reservation of \"{title}\" at {shop}"}'::jsonb;
