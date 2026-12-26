-- Al borrar un item, PostgreSQL comprueba si otro se fusionó en él: sin índice, leía el catálogo entero (ADR-342)
CREATE INDEX items_merged_into_idx ON items (merged_into_id) WHERE merged_into_id IS NOT NULL;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.33.1', DATE '2026-12-26', '{"es": "Todo más rápido", "en": "Everything is faster"}', '[
  {"type": "IMPROVED", "text": {"es": "Las colecciones grandes, las tiendas y el buscador cargan mucho antes.", "en": "Large collections, shops and search load much sooner."}},
  {"type": "FIXED", "text": {"es": "Al pasar de página en tu colección ya no se repite ni se salta nada de lo importado a la vez.", "en": "Paging through your collection no longer repeats or skips things imported together."}}
]', true);
