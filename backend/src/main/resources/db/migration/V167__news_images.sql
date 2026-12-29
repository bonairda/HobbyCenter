-- Cuándo se buscó la foto en el artículo de una noticia que llegó sin ella (ADR-363)
ALTER TABLE news ADD COLUMN image_checked_at timestamptz;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.35.3', DATE '2026-12-29', '{"es": "Noticias con más imagen y tu móvil, de cámara", "en": "News with more pictures, and your phone as a camera"}', '[
  {"type": "IMPROVED", "text": {"es": "Todas las noticias salen en grande, con el titular sobre su foto, también en tus dashboards.", "en": "Every story now shows large, with its headline over the photo, on your dashboards too."}},
  {"type": "NEW", "text": {"es": "Al entrar en Escanear en el ordenador, la cámara del móvil se abre sola: ya no hace falta el código QR.", "en": "Open Scan on your computer and your phone camera opens by itself: no QR code needed."}},
  {"type": "IMPROVED", "text": {"es": "La cámara del móvil se ve más fluida en el ordenador.", "en": "Your phone camera now plays more smoothly on the computer."}},
  {"type": "FIXED", "text": {"es": "Las noticias de webs que no envían su foto ahora también la tienen.", "en": "Stories from sites that do not send a photo now have one too."}}
]', true);
