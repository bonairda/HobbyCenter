-- Fase 26 · Novedades de 0.26.0: compra directa en tiendas y formularios con más aire (ADR-107)
UPDATE releases SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Compra directa en las tiendas: elige recoger o envío y paga a la tienda (en tienda, contra reembolso, Bizum o transferencia). El producto queda apartado al momento.", "en": "Buy directly from shops: choose pick-up or delivery and pay the shop (in store, cash on delivery, Bizum or transfer). The product is set aside right away."}},
  {"type": "IMPROVED", "text": {"es": "Formularios con más aire entre campos en toda la app.", "en": "More breathing room between form fields across the app."}}
]'::jsonb
WHERE version = '0.26.0';
