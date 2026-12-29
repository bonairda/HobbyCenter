-- Cámara del móvil: más fluida y con aviso al pararse (ADR-365)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.35.4', DATE '2026-12-29', '{"es": "Cámara del móvil más fluida", "en": "Smoother phone camera"}', '[
  {"type": "IMPROVED", "text": {"es": "La cámara del móvil va más fluida en el ordenador.", "en": "Your phone camera plays more smoothly on the computer."}},
  {"type": "IMPROVED", "text": {"es": "Si la cámara del móvil se para, el ordenador te lo dice.", "en": "If your phone camera stops, the computer tells you."}}
]', true);
