-- Novedades de navegación de la versión 0.18.1 (ADR-071)
UPDATE releases
SET changes = changes || '[
  {"type": "IMPROVED", "text": {"es": "Al volver atrás regresas al punto de la lista donde estabas, y cada página nueva empieza arriba.", "en": "Going back returns you to where you were in the list, and every new page starts at the top."}},
  {"type": "IMPROVED", "text": {"es": "Las pestañas y el historial del navegador muestran el nombre de la página o del item.", "en": "Browser tabs and history show the name of the page or item."}},
  {"type": "IMPROVED", "text": {"es": "Aviso cuando no hay conexión.", "en": "A notice when you are offline."}},
  {"type": "IMPROVED", "text": {"es": "Pulsa / o Ctrl+K para ir al buscador.", "en": "Press / or Ctrl+K to jump to search."}}
]'::jsonb
WHERE version = '0.18.1';
