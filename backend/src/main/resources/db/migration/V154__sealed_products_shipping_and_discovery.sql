-- 0.32.0 · Productos precintados, envíos con seguimiento y recomendaciones que se pueden quitar

-- 1. «No me interesa» en las recomendaciones (ADR-328)
CREATE TABLE recommendation_dismissals
(
    user_id    uuid        NOT NULL,
    item_id    uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, item_id)
);
CREATE INDEX recommendation_dismissals_item_idx ON recommendation_dismissals (item_id);

-- 2. Lo deseado que llega a la colección se quita de deseados (ADR-155), salvo que se pida lo contrario
ALTER TABLE record_preferences
    ADD COLUMN keep_wished boolean NOT NULL DEFAULT false;

-- 3. Envío de cada parte: empresa, número de seguimiento y fotos del paquete (ADR-331)
CREATE TABLE marketplace_shipments
(
    transaction_id uuid        NOT NULL REFERENCES marketplace_transactions (id) ON DELETE CASCADE,
    user_id        uuid        NOT NULL,
    carrier        varchar(60),
    tracking       varchar(60),
    photo_file_ids jsonb       NOT NULL DEFAULT '[]',
    updated_at     timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (transaction_id, user_id)
);
ALTER TABLE files DROP CONSTRAINT files_purpose_check;
ALTER TABLE files ADD CONSTRAINT files_purpose_check CHECK (purpose IN ('AVATAR', 'BANNER', 'ITEM_IMAGE', 'POST_ATTACHMENT', 'LISTING_PHOTO', 'SUPPORT', 'COPY_PHOTO', 'PACKAGE_PHOTO'));

-- 4. Producto precintado: tiene juego y precio, pero no va en sets (ADR-332)
ALTER TABLE content_types
    ADD COLUMN price_attribute varchar(60);

CREATE TEMPORARY TABLE sealed_card ON COMMIT DROP AS
SELECT t.id AS type_id, t.hobby_id, t.current_schema_id AS schema_id
FROM content_types t JOIN hobbies h ON h.id = t.hobby_id
WHERE h.slug = 'tcg' AND t.code = 'CARD' AND t.current_schema_id IS NOT NULL;

INSERT INTO content_types (id, hobby_id, code, name_i18n, icon, is_collectible, is_trackable, sort_order, section_attribute, price_attribute)
SELECT '01900000-0000-7000-8000-000000001102', c.hobby_id, 'SEALED', '{"es": "Precintado", "en": "Sealed product"}', 'inventory_2', true, false, 50, 'game', 'marketPrice'
FROM sealed_card c;
INSERT INTO content_schemas (id, content_type_id, version, status, published_at)
SELECT '01900000-0000-7000-8000-000000001112', '01900000-0000-7000-8000-000000001102', 1, 'PUBLISHED', now() FROM sealed_card;
UPDATE content_types SET current_schema_id = '01900000-0000-7000-8000-000000001112' WHERE id = '01900000-0000-7000-8000-000000001102';
-- El juego, con las mismas opciones que las cartas
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), '01900000-0000-7000-8000-000000001112', 'game', d.label_i18n, d.data_type, d.options, '{}', false, true, 0, 'general'
FROM sealed_card c JOIN attribute_definitions d ON d.schema_id = c.schema_id AND d.key = 'game';
INSERT INTO attribute_definitions (id, schema_id, key, label_i18n, data_type, options, validation, searchable, filterable, sort_order, group_key)
SELECT gen_random_uuid(), '01900000-0000-7000-8000-000000001112', a.key, a.label::jsonb, a.data_type, a.options::jsonb, a.validation::jsonb, a.key = 'set', a.filterable, a.n, 'general'
FROM sealed_card CROSS JOIN (VALUES
  (1, 'kind', '{"es": "Producto", "en": "Product"}', 'ENUM', '[{"value": "BOOSTER_BOX", "label": {"es": "Caja de sobres", "en": "Booster box"}}, {"value": "BOOSTER_PACK", "label": {"es": "Sobre", "en": "Booster pack"}}, {"value": "ELITE_TRAINER_BOX", "label": {"es": "Caja de Entrenador Élite", "en": "Elite Trainer Box"}}, {"value": "BUNDLE", "label": {"es": "Bundle", "en": "Bundle"}}, {"value": "DECK", "label": {"es": "Mazo", "en": "Deck"}}, {"value": "TIN", "label": {"es": "Lata", "en": "Tin"}}, {"value": "BLISTER", "label": {"es": "Blíster", "en": "Blister"}}, {"value": "COLLECTION", "label": {"es": "Colección", "en": "Collection"}}, {"value": "OTHER", "label": {"es": "Otro", "en": "Other"}}]', '{}', true),
  (2, 'set', '{"es": "Edición", "en": "Set"}', 'STRING', '[]', '{"maxLength": 200}', true),
  (3, 'setCode', '{"es": "Código de edición", "en": "Set code"}', 'STRING', '[]', '{"maxLength": 20}', false),
  (4, 'year', '{"es": "Año", "en": "Year"}', 'ENUM', '[]', '{"maxLength": 5}', true),
  (5, 'marketPrice', '{"es": "Precio medio", "en": "Average price"}', 'MONEY', '[]', '{}', true)
) AS a(n, key, label, data_type, options, validation, filterable);

-- Un conector por juego. Entra activo en los juegos que ya tienen cartas, y el catálogo viene solo
INSERT INTO integrations (id, code, connector, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
SELECT gen_random_uuid(), 'SEALED_' || g.game, 'SEALED_' || g.game, 'TCGCSV · Precintados (' || g.name || ')', c.hobby_id,
       '01900000-0000-7000-8000-000000001102', '{}',
       coalesce((SELECT active FROM integrations WHERE code = 'TCGDEX'), false)
         AND EXISTS (SELECT 1 FROM items i WHERE i.content_type_id = c.type_id AND i.attributes ->> 'game' = g.game),
       g.cron
FROM sealed_card c CROSS JOIN (VALUES
  ('POKEMON', 'Pokémon', '0 45 22 * * MON'),
  ('MAGIC', 'Magic', '0 45 22 * * TUE'),
  ('YUGIOH', 'Yu-Gi-Oh!', '0 45 22 * * WED'),
  ('ONE_PIECE', 'One Piece', '0 45 22 * * THU'),
  ('LORCANA', 'Disney Lorcana', '0 45 22 * * THU'),
  ('DIGIMON', 'Digimon', '0 45 22 * * FRI'),
  ('STAR_WARS_UNLIMITED', 'Star Wars: Unlimited', '0 45 22 * * FRI'),
  ('RIFTBOUND', 'Riftbound', '0 45 22 * * SAT'),
  ('DRAGON_BALL', 'Dragon Ball Super Fusion World', '0 45 22 * * SAT'),
  ('FLESH_AND_BLOOD', 'Flesh and Blood', '0 45 22 * * SAT'),
  ('GUNDAM', 'Gundam', '0 45 22 * * SUN'),
  ('UNION_ARENA', 'Union Arena', '0 45 22 * * SUN')
) AS g(game, name, cron);
-- La primera importación queda como cortada y el programador la reanuda (ADR-136)
INSERT INTO integration_jobs (id, integration_id, type, params, status, stats, error, created_at, finished_at)
SELECT gen_random_uuid(), i.id, 'FULL', '{"all": true}', 'FAILED', '{}', 'Pending first import', now(), now()
FROM integrations i WHERE i.code LIKE 'SEALED\_%' AND i.active;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.32.0', DATE '2026-12-26', '{"es": "Sobres y cajas en el catálogo", "en": "Boosters and boxes in the catalogue"}', '[
  {"type": "NEW", "text": {"es": "Sobres, cajas, mazos y latas sin abrir, con su precio: en el catálogo de cada juego, al lado de las cartas. Suman en el valor de tu colección.", "en": "Unopened boosters, boxes, decks and tins, with their price: in each game''s catalogue, next to the cards. They count towards your collection value."}},
  {"type": "NEW", "text": {"es": "En una venta o un intercambio puedes poner la empresa, el número de seguimiento y fotos del paquete. Si hay una disputa, también los ve quien la revisa.", "en": "In a sale or a trade you can add the carrier, the tracking number and photos of the parcel. If there is a dispute, whoever reviews it sees them too."}},
  {"type": "NEW", "text": {"es": "Listas de otras personas, en la pestaña «De la gente» de las listas de cada hobby.", "en": "Lists from other people, in the \"From people\" tab of each hobby''s lists."}},
  {"type": "NEW", "text": {"es": "Quita de «Te puede interesar» lo que no te interese: no vuelve a salir.", "en": "Remove what you do not care about from \"You might like\": it will not come back."}},
  {"type": "IMPROVED", "text": {"es": "Si dejas una reseña a medias, sigue ahí cuando vuelvas.", "en": "If you leave a review half written, it is still there when you come back."}},
  {"type": "IMPROVED", "text": {"es": "En Ajustes eliges si lo que entra en tu colección se queda también en deseados.", "en": "In Settings you choose whether what enters your collection also stays on your wishlist."}}
]', true);
