-- 0.30.2 · El progreso sale de lo que se puede contar (ADR-303) y reseñas nuevas (ADR-304)

-- Los libros y cómics, por páginas. No son partes sueltas: ni se votan ni se suman de una en una.
UPDATE hobby_modules m
SET config = coalesce(m.config, '{}'::jsonb) || jsonb_build_object('progress',
        coalesce(m.config -> 'progress', '{}'::jsonb) || jsonb_build_object(t.code, '[
  {"code": "PAGE", "total": "pages", "parts": false,
   "label": {"es": "Página", "en": "Page"}, "plural": {"es": "Páginas", "en": "Pages"}}
]'::jsonb))
FROM content_types t
JOIN hobbies h ON h.id = t.hobby_id
WHERE m.hobby_id = h.id AND m.module_code = 'TRACKING'
  AND (h.slug, t.code) IN (('books', 'BOOK'), ('comics', 'COMIC'));

-- Los juegos, por logros: lo que ya se sabe de Steam, sin esperar a la próxima actualización
UPDATE user_items ui
SET progress = ui.progress || jsonb_build_object('achievements', a.unlocked, 'achievementsTotal', a.total,
                                                 'percent', a.unlocked * 100 / a.total)
FROM (SELECT DISTINCT ON (g.user_id, s.item_id) g.user_id, s.item_id, g.unlocked_count AS unlocked,
             g.achievement_count AS total
      FROM steam_games g JOIN steam_apps s ON s.app_id = g.app_id
      WHERE s.item_id IS NOT NULL AND g.achievement_count > 0
      ORDER BY g.user_id, s.item_id, g.unlocked_count::numeric / g.achievement_count DESC, g.achievement_count DESC) a
WHERE ui.user_id = a.user_id AND ui.item_id = a.item_id AND ui.deleted_at IS NULL;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.30.2', DATE '2026-12-25', '{"es": "Tu progreso, de verdad", "en": "Your progress, for real"}', '[
  {"type": "NEW", "text": {"es": "El progreso de tus juegos sale solo de los logros de Steam: cuántos llevas y cuántos hay.", "en": "Progress in your games comes straight from Steam achievements: how many you have and how many there are."}},
  {"type": "NEW", "text": {"es": "En los libros y cómics apuntas la página por la que vas.", "en": "In books and comics you note the page you are on."}},
  {"type": "IMPROVED", "text": {"es": "Donde no hay nada que contar ya no sale el progreso.", "en": "Where there is nothing to count, progress no longer shows."}},
  {"type": "IMPROVED", "text": {"es": "Reseñas más claras: la nota media, cuánta gente da cada estrella y quién escribe cada una. Toca «4 estrellas» para leer solo esas.", "en": "Clearer reviews: the average, how many people give each star and who wrote each one. Tap “4 stars” to read just those."}},
  {"type": "FIXED", "text": {"es": "El reparto de estrellas de las reseñas se veía roto en el móvil, y el campo para responder se cortaba.", "en": "The star breakdown in reviews looked broken on phones, and the reply box was cut off."}}
]'::jsonb, true);
