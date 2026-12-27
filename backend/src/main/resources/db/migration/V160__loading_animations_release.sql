-- Novedades de la 0.33.5 (ADR-346)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.33.5', DATE '2026-12-27', '{"es": "Esperas con vida", "en": "Livelier loading"}', '[
  {"type": "NEW", "text": {"es": "El logo se monta al entrar en la app.", "en": "The logo assembles itself when you open the app."}},
  {"type": "IMPROVED", "text": {"es": "Tres cartas saltan mientras llegan los datos, y ninguna pantalla se queda en blanco.", "en": "Three cards hop while data loads, and no screen stays blank."}},
  {"type": "FIXED", "text": {"es": "Los iconos de los botones redondos quedan centrados con la letra del móvil agrandada.", "en": "Icons sit in the centre of their round buttons when your phone uses larger text."}}
]', true);

-- La 0.33.4 decía «En iPhone», y no era eso (ADR-345)
UPDATE releases SET changes = '[
  {"type": "FIXED", "text": {"es": "Los iconos de los botones redondos quedan mejor centrados.", "en": "Icons sit better in their round buttons."}}
]' WHERE version = '0.33.4';
