-- Deuda técnica · Catálogo ordenado por nota: copia de la nota media de las reseñas en items
-- (la mantiene Engagement con la API ItemRatings de Content).
ALTER TABLE items
    ADD COLUMN rating_avg   numeric(4, 2),
    ADD COLUMN rating_count int NOT NULL DEFAULT 0;

UPDATE items i
SET rating_avg   = r.avg,
    rating_count = r.cnt
FROM (SELECT item_id, round(avg(rating)::numeric, 2) AS avg, count(*) AS cnt
      FROM item_reviews WHERE deleted_at IS NULL GROUP BY item_id) r
WHERE r.item_id = i.id;

CREATE INDEX items_rating_idx ON items (content_type_id, rating_avg DESC NULLS LAST) WHERE deleted_at IS NULL;
