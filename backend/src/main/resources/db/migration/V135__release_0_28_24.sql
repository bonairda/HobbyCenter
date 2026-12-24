-- 0.28.24 · La web con internet lento (ADR-281 a ADR-283).
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.24', DATE '2026-12-24', '{"es": "Mejor con internet lento", "en": "Better on a slow connection"}', '[
  {"type": "FIXED", "text": {"es": "Cambiar tus copias, tu estado o tus notas ya no bloquea la pantalla con mala cobertura: se ve al momento, se guarda por detrás y no se pierde si cierras la app.", "en": "Changing your copies, status or notes no longer blocks the screen on a poor connection: you see it at once, it is saved behind the scenes and it is not lost if you close the app."}},
  {"type": "IMPROVED", "text": {"es": "Al volver a una pantalla sale enseguida lo de la última vez, y se pone al día solo. La web descarga mucho menos.", "en": "Going back to a screen shows what was there last time straight away, and it updates by itself. The site downloads much less."}},
  {"type": "NEW", "text": {"es": "Ahorro de datos en Ajustes, Apariencia: automático, siempre o nunca.", "en": "Data saver in Settings, Appearance: automatic, always or never."}}
]'::jsonb, true);
