-- Los bloques de un dashboard ya no tienen un tamaño elegido: ocupan lo que piden sus datos (ADR-370)
ALTER TABLE dashboard_widgets DROP COLUMN x, DROP COLUMN y, DROP COLUMN w, DROP COLUMN h;
ALTER TABLE widget_definitions DROP COLUMN default_w, DROP COLUMN default_h, DROP COLUMN min_w, DROP COLUMN min_h;

UPDATE dashboard_templates SET layout = (
    SELECT jsonb_agg(slot - 'w' - 'h' ORDER BY n) FROM jsonb_array_elements(layout) WITH ORDINALITY AS s (slot, n))
WHERE layout <> '[]'::jsonb;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.36.0', DATE '2026-12-30', '{"es": "Dashboards que se ajustan solos y la cámara a tu gusto", "en": "Dashboards that fit themselves and the camera your way"}', '[
  {"type": "IMPROVED", "text": {"es": "Cada bloque de un dashboard ocupa lo que piden sus datos. Si tiene mucho, «Ver más» lo despliega.", "en": "Each dashboard block takes the space its data needs. If there is a lot, “Show more” unfolds it."}},
  {"type": "ADDED", "text": {"es": "La cámara del móvil, desde el ordenador: tamaño, girar, invertir, acercar, resolución y pantalla completa.", "en": "The phone camera, from the computer: size, rotate, mirror, zoom, resolution and full screen."}},
  {"type": "IMPROVED", "text": {"es": "El juego elegido va en la barra de arriba, en todas las pantallas del hobby, y se cambia ahí mismo.", "en": "The chosen game sits in the top bar on every hobby screen, and you switch it right there."}},
  {"type": "FIXED", "text": {"es": "Los importes ya no se cortan en dos líneas.", "en": "Amounts no longer break into two lines."}}
]', true);
