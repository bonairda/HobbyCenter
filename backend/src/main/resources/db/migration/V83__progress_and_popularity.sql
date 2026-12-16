-- ADR-121: por dónde vas (episodios, capítulos y tomos), votos por episodio y orden por popularidad

-- Unidades de progreso por tipo de contenido, en la configuración del módulo TRACKING de cada hobby.
-- La primera es la que manda: calcula el porcentaje y es la que se vota.
UPDATE hobby_modules
SET config = coalesce(config, '{}'::jsonb) || '{"progress": {
  "ANIME": [{"code": "EPISODE", "total": "episodes", "label": {"es": "Episodio", "en": "Episode"}, "plural": {"es": "Episodios", "en": "Episodes"}}],
  "MANGA": [{"code": "CHAPTER", "total": "chapters", "label": {"es": "Capítulo", "en": "Chapter"}, "plural": {"es": "Capítulos", "en": "Chapters"}},
            {"code": "VOLUME", "total": "volumes", "label": {"es": "Tomo", "en": "Volume"}, "plural": {"es": "Tomos", "en": "Volumes"}}]
}}'::jsonb
WHERE module_code = 'TRACKING'
  AND hobby_id = (SELECT id FROM hobbies WHERE slug = 'anime-manga');

-- Votos por episodio o capítulo (módulo Engagement)
CREATE TABLE item_part_ratings (
    item_id    uuid        NOT NULL,
    unit       varchar(30) NOT NULL,
    number     integer     NOT NULL CHECK (number BETWEEN 1 AND 20000),
    user_id    uuid        NOT NULL,
    rating     smallint    NOT NULL CHECK (rating BETWEEN 1 AND 10),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (item_id, unit, number, user_id)
);
CREATE INDEX item_part_ratings_user_idx ON item_part_ratings (user_id);

-- Puesto del item en la lista de populares de su fuente (1 = el más popular; null = sin dato)
ALTER TABLE items ADD COLUMN popularity_rank integer;
CREATE INDEX items_popularity_idx ON items (hobby_id, popularity_rank) WHERE deleted_at IS NULL;

-- Lo ya importado llegó por orden de popularidad: vale como primer puesto hasta la próxima sincronización
UPDATE items i
SET popularity_rank = r.n
FROM (SELECT e.item_id, row_number() OVER (PARTITION BY e.integration_id ORDER BY it.created_at, it.id) AS n
      FROM external_references e
               JOIN items it ON it.id = e.item_id) r
WHERE i.id = r.item_id;

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.1', DATE '2026-12-16', '{"es": "Episodio a episodio", "en": "Episode by episode"}', '[
  {"type": "NEW", "text": {"es": "Anime y manga: apunta por qué episodio, capítulo o tomo vas, y suma uno con un toque desde la ficha o el seguimiento.", "en": "Anime and manga: note which episode, chapter or volume you are on, and add one with a tap from the item page or the tracking board."}},
  {"type": "NEW", "text": {"es": "Vota cada episodio o capítulo y mira la nota que le da la comunidad.", "en": "Rate each episode or chapter and see how the community rates it."}},
  {"type": "IMPROVED", "text": {"es": "Al importar de MyAnimeList se conserva por dónde ibas.", "en": "Importing from MyAnimeList keeps the episode you were on."}},
  {"type": "FIXED", "text": {"es": "Ordenar el catálogo por relevancia enseña primero lo más popular, y al buscar, lo que mejor coincide.", "en": "Sorting the catalogue by relevance shows the most popular first and, when searching, the best matches."}},
  {"type": "FIXED", "text": {"es": "App móvil: ya no se cierra al entrar, llega hasta el borde de la pantalla y no corta iconos.", "en": "Mobile app: it no longer closes after signing in, reaches the edge of the screen and no longer clips icons."}}
]'::jsonb, true);
