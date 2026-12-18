-- Novedades de la 0.27.17 (ADR-158)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.17', DATE '2026-12-18', '{"es": "El escáner, más rápido y fiable", "en": "A faster, more reliable scanner"}', '[
  {"type": "IMPROVED", "text": {"es": "El escáner hace una foto de la carta cuando está quieta y la lee: más rápido y con menos errores. La foto se borra al terminar.", "en": "The scanner takes a photo of the card once it is still and reads it: faster and with fewer mistakes. The photo is deleted afterwards."}},
  {"type": "FIXED", "text": {"es": "Las cartas con el dibujo hasta el borde ya se recortan bien y se lee su nombre.", "en": "Full-art cards are now cropped correctly and their name is read."}}
]'::jsonb, true);
