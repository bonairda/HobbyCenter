-- Novedades visuales de la versión 0.18.1 (ADR-070)
UPDATE releases
SET changes = changes || '[
  {"type": "IMPROVED", "text": {"es": "Nuevo diseño: campos redondeados, tipografía propia en los títulos y transiciones suaves.", "en": "New design: rounded fields, custom heading font and smooth transitions."}},
  {"type": "IMPROVED", "text": {"es": "Tarjetas con la nota media y la marca «En tu colección» o «En tu wishlist»; vista de cuadrícula o lista.", "en": "Cards with the average rating and an “In your collection” or “In your wishlist” mark; grid or list view."}},
  {"type": "IMPROVED", "text": {"es": "Fichas de item con la portada de fondo, perfiles con cabecera y el color de cada hobby en sus pantallas.", "en": "Item pages with the cover in the background, profiles with a header and each hobby''s color on its screens."}},
  {"type": "IMPROVED", "text": {"es": "Carga con siluetas y pantallas vacías más claras.", "en": "Loading placeholders and clearer empty screens."}}
]'::jsonb
WHERE version = '0.18.1';
