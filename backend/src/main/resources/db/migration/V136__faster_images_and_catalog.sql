-- 0.28.25 · Imágenes pequeñas, filtros y base de datos más rápidos (ADR-285 a ADR-287).

-- Lo que se sirve en pequeño (máx. 320 px). Null: aún no se ha mirado; se hace al verla
ALTER TABLE files ADD COLUMN small_key varchar(300);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.25', DATE '2026-12-24', '{"es": "Más rápida", "en": "Faster"}', '[
  {"type": "IMPROVED", "text": {"es": "Las imágenes de listas, cartas y avatares pesan mucho menos, y las pantallas con muchas portadas se completan antes.", "en": "Images in lists, cards and avatars are much lighter, so screens with many covers finish loading sooner."}},
  {"type": "IMPROVED", "text": {"es": "Los filtros del catálogo salen antes, sobre todo en las cartas.", "en": "Catalog filters appear sooner, above all for cards."}},
  {"type": "FIXED", "text": {"es": "Cuando muchas personas abrían los filtros a la vez, a algunas les salía un error.", "en": "When many people opened the filters at once, some of them got an error."}}
]'::jsonb, true);
