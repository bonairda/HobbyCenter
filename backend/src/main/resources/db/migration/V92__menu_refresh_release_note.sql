-- ADR-134: novedad de la 0.27.8
UPDATE releases SET changes = changes || '[
  {"type": "FIXED", "text": {"es": "Un juego de cartas recién importado sale en el menú sin tener que recargar.", "en": "A newly imported card game shows up in the menu without reloading."}}
]'::jsonb
WHERE version = '0.27.8';
