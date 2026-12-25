-- 0.30.3 · Animación al pasar a la versión nueva (ADR-311)
UPDATE releases SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Al actualizar la app, las piezas de cada hobby entran en el logo y la versión nueva se abre desde él.", "en": "When the app updates, pieces from every hobby fly into the logo and the new version opens up from it."}}
]'::jsonb
WHERE version = '0.30.3';
