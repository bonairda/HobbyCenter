-- ADR-135: listas de otras webs por nombre de usuario (AniList, MyAnimeList, Letterboxd y Trakt)

-- Claves gratuitas del servidor en las webs que las piden (cifradas, INTEGRATION_ENCRYPTION_KEY)
CREATE TABLE member_list_keys
(
    source     varchar(40) PRIMARY KEY,
    api_key    bytea,
    updated_at timestamptz NOT NULL,
    updated_by uuid
);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.9', DATE '2026-12-16', '{"es": "Trae tus listas de otras webs", "en": "Bring your lists from other sites"}', '[
  {"type": "NEW", "text": {"es": "Escribe tu usuario de AniList, MyAnimeList, Letterboxd o Trakt y trae lo que has visto y leído, con notas, fechas y por dónde vas. Está en la importación de tu colección.", "en": "Type your AniList, MyAnimeList, Letterboxd or Trakt username and bring what you have watched and read, with ratings, dates and progress. Find it when importing your collection."}},
  {"type": "NEW", "text": {"es": "Lo que falte en el catálogo se añade con su portada.", "en": "Anything missing from the catalog is added with its cover."}},
  {"type": "IMPROVED", "text": {"es": "Las portadas se ven enteras, sin recortar. Toca la de una ficha o la foto de un anuncio para verla a pantalla completa y ampliarla.", "en": "Covers are shown whole, without cropping. Tap the one on an item page or a listing photo to see it full screen and zoom in."}},
  {"type": "IMPROVED", "text": {"es": "Las importaciones del catálogo esperan cuando la fuente lo pide y siguen donde estaban.", "en": "Catalog imports wait when the source asks for it and carry on where they were."}},
  {"type": "FIXED", "text": {"es": "La cabecera ya no se encoge en las pantallas largas.", "en": "The header no longer shrinks on long screens."}},
  {"type": "FIXED", "text": {"es": "Importar un fichero con cosas pendientes ya no las quita de tu colección.", "en": "Importing a file with planned items no longer removes them from your collection."}}
]'::jsonb, true);
