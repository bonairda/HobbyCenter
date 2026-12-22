-- ADR-210: en las series también se apunta el episodio, como en el anime. Si aún sale en emisión,
-- llegar al último es ir al día, no haberla terminado.
UPDATE hobby_modules
SET config = coalesce(config, '{}'::jsonb) || jsonb_build_object('progress',
        coalesce(config -> 'progress', '{}'::jsonb) || '{
  "SERIES": [{"code": "EPISODE", "total": "episodes", "ongoing": ["RETURNING", "IN_PRODUCTION"],
              "label": {"es": "Episodio", "en": "Episode"}, "plural": {"es": "Episodios", "en": "Episodes"}}]
}'::jsonb)
WHERE module_code = 'TRACKING'
  AND hobby_id = (SELECT id FROM hobbies WHERE slug = 'screen');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.6', DATE '2026-12-22', '{"es": "Series, anime, manga y videojuegos con otra cara", "en": "A new look for series, anime, manga and video games"}', '[
  {"type": "NEW", "text": {"es": "«Continúa donde lo dejaste» ahora va con portadas grandes, lo que te queda y un botón para apuntar el siguiente episodio o capítulo.", "en": "“Pick up where you left off” now has large covers, what you have left and a button to note the next episode or chapter."}},
  {"type": "NEW", "text": {"es": "Tu cola: lo que tienes pendiente, con sus portadas, en el inicio de cada hobby.", "en": "Your queue: what you have planned, with its covers, on each hobby’s home."}},
  {"type": "NEW", "text": {"es": "Explora por género desde el inicio del hobby y desde la ficha de cada serie, anime, manga o juego.", "en": "Explore by genre from the hobby’s home and from the page of each series, anime, manga or game."}},
  {"type": "NEW", "text": {"es": "En las series puedes apuntar por qué episodio vas y votar cada uno.", "en": "In series you can note which episode you are on and rate each one."}},
  {"type": "IMPROVED", "text": {"es": "El tablero de seguimiento tiene portadas más grandes y se ve cuánto llevas de cada cosa.", "en": "The tracking board has larger covers and shows how far you are in each item."}},
  {"type": "IMPROVED", "text": {"es": "Las tarjetas del catálogo dicen los episodios, tomos o temporadas y la nota.", "en": "Catalog cards show episodes, volumes or seasons and the score."}}
]'::jsonb, true);
