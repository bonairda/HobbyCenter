-- 0.29.0 · Inicio más limpio, noticias en el móvil y campos y botones propios (ADR-288 a ADR-294).
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.29.0', DATE '2026-12-24', '{"es": "Un inicio más limpio y un aspecto propio", "en": "A cleaner home and a look of our own"}', '[
  {"type": "IMPROVED", "text": {"es": "Al entrar solo se ve tu dashboard. Para cambiar a otro, elegir categoría o editarlo, pulsa su nombre arriba.", "en": "Home now shows just your dashboard. Tap its name at the top to switch, pick a category or edit it."}},
  {"type": "IMPROVED", "text": {"es": "Los campos y los botones tienen un diseño nuevo, y en el móvil ya no se aplastan ni se salen del borde.", "en": "Fields and buttons have a new design, and on phones they no longer get squashed or spill over the edge."}},
  {"type": "IMPROVED", "text": {"es": "Las noticias en el móvil se leen mejor: la foto entera arriba, el titular debajo y las opciones en un solo botón, con compartir.", "en": "News reads better on phones: the full picture on top, the headline below and every option in one button, sharing included."}},
  {"type": "NEW", "text": {"es": "Tus juegos de Steam ponen también cuándo los empezaste y cuándo los completaste.", "en": "Your Steam games now also say when you started and when you completed them."}},
  {"type": "FIXED", "text": {"es": "El resumen de colección de un hobby ya no cuenta hobbies.", "en": "The collection summary of a hobby no longer counts hobbies."}},
  {"type": "IMPROVED", "text": {"es": "La web se descarga más rápido la primera vez.", "en": "The site downloads faster the first time."}}
]'::jsonb, true);
