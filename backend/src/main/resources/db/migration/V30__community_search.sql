-- Deuda técnica · Comunidad: búsqueda de texto completo (antes LIKE sin índice). Columnas
-- generadas sin acentos ni mayúsculas (la puntuación cuenta como espacio: «PICO-8» → pico 8),
-- con índice GIN; la consulta usa prefijos (palabra:*).
ALTER TABLE communities ADD COLUMN search_vector tsvector GENERATED ALWAYS AS (
    setweight(to_tsvector('simple', hc_unaccent(lower(regexp_replace(coalesce(name, ''), '[^[:alnum:]]+', ' ', 'g')))), 'A')
        || setweight(to_tsvector('simple', hc_unaccent(lower(regexp_replace(coalesce(description, ''), '[^[:alnum:]]+', ' ', 'g')))), 'B')) STORED;
CREATE INDEX communities_search_idx ON communities USING gin (search_vector);

ALTER TABLE topics ADD COLUMN search_vector tsvector GENERATED ALWAYS AS (
    to_tsvector('simple', hc_unaccent(lower(regexp_replace(coalesce(title, ''), '[^[:alnum:]]+', ' ', 'g'))))) STORED;
CREATE INDEX topics_search_idx ON topics USING gin (search_vector);

ALTER TABLE posts ADD COLUMN search_vector tsvector GENERATED ALWAYS AS (
    to_tsvector('simple', hc_unaccent(lower(regexp_replace(coalesce(body, ''), '[^[:alnum:]]+', ' ', 'g'))))) STORED;
CREATE INDEX posts_search_idx ON posts USING gin (search_vector);
