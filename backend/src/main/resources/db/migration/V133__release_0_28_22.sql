-- 0.28.22 · Vender o comprar varias cosas de una vez, solo por dinero, y buscar en un hobby (ADR-276 a ADR-278).
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.22', DATE '2026-12-23', '{"es": "Vende varias cartas de una vez", "en": "Sell several cards at once"}', '[
  {"type": "NEW", "text": {"es": "«Venta conjunta» en Compras y ventas: añade todo lo que vendes y lo que cobras por el conjunto, y se registra de una vez.", "en": "Joint sale in Purchases and sales: add everything you are selling and what you get for the lot, and record it in one go."}},
  {"type": "IMPROVED", "text": {"es": "En los intercambios y en el modo feria, un lado puede ser solo dinero: ya no hace falta que te den una carta.", "en": "In trades and fair mode, one side can be just money: you no longer need to get a card back."}},
  {"type": "IMPROVED", "text": {"es": "Al registrar algo eliges antes el hobby y el juego, y el buscador solo enseña lo de ahí.", "en": "When recording something you first choose the hobby and the game, and the search only shows what belongs there."}},
  {"type": "IMPROVED", "text": {"es": "El modo feria ya no abre la cámara al entrar en el móvil: primero ves la mesa y escaneas cuando quieras.", "en": "Fair mode no longer opens the camera as you enter on your phone: you see the table first and scan when you want."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil, el menú del botón central se abre en semicírculo a su alrededor y ya no lo tapa.", "en": "On your phone, the centre button menu now fans out around it and no longer covers it."}}
]'::jsonb, true);
