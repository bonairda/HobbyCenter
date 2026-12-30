-- La cámara del móvil, más fluida por el servidor (ADR-372): solo las novedades
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.36.1', DATE '2026-12-30', '{"es": "La cámara del móvil, más fluida", "en": "A smoother phone camera"}', '[
  {"type": "IMPROVED", "text": {"es": "La cámara del móvil se ve más fluida en el ordenador también cuando no están en la misma wifi.", "en": "The phone camera looks smoother on the computer, even when they are not on the same Wi-Fi."}},
  {"type": "NEW", "text": {"es": "Si va lenta por falta de luz, te lo dice.", "en": "If it is slow because of low light, it tells you."}},
  {"type": "FIXED", "text": {"es": "«Cámara no conectada» sale a los pocos segundos de cerrarla.", "en": "“Camera not connected” now appears a few seconds after you close it."}},
  {"type": "FIXED", "text": {"es": "«Hacer foto» nada más abrir la cámara ya no se pierde.", "en": "Tapping “Take photo” right after opening the camera now works."}}
]', true);

-- La 0.36.0 usó un tipo que la pantalla de novedades no enseña
UPDATE releases SET changes = replace(changes::text, '"ADDED"', '"NEW"')::jsonb WHERE version = '0.36.0';
