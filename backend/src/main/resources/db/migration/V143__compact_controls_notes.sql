-- 0.30.3 · Controles propios, botón central ordenado y menos trabajo para el servidor (ADR-308 a ADR-310)
UPDATE releases SET changes = changes || '[
  {"type": "IMPROVED", "text": {"es": "Diseño nuevo para campos, desplegables, casillas e interruptores, y listas más compactas.", "en": "Our own look for checkboxes and switches, new fields and dropdowns, and more compact lists."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil, el botón del centro enseña primero lo que más usas y ordena el resto en una tarjeta.", "en": "On phones, the center button shows what you use most first and tidies the rest into a card."}},
  {"type": "FIXED", "text": {"es": "En el móvil, los filtros del catálogo se salían de la pantalla.", "en": "On phones, the catalog filters ran off the screen."}}
]'::jsonb
WHERE version = '0.30.3';
