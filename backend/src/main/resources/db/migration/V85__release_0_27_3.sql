-- Cartas (TCG) por juego (ADR-124): las secciones salen de content_types.set_grouping, sin tablas nuevas
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.3', DATE '2026-12-16', '{"es": "Cada juego de cartas, en su sitio", "en": "Every card game in its place"}', '[
  {"type": "NEW", "text": {"es": "El menú de cartas se divide por juego: elige Magic, Pokémon, Yu-Gi-Oh!… y verás solo su catálogo, tu colección, tus sets, sus lanzamientos y su mercado.", "en": "The card menu is split by game: pick Magic, Pokémon, Yu-Gi-Oh!… and see only its catalog, your collection, your sets, its releases and its market."}},
  {"type": "IMPROVED", "text": {"es": "Se recuerda el juego elegido, y lo cambias cuando quieras desde la parte de arriba de cada página.", "en": "Your chosen game is remembered, and you can change it any time at the top of each page."}}
]'::jsonb, true);
