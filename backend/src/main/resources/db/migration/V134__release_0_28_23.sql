-- 0.28.23 · Más fuentes de noticias y sincronizar a mano (ADR-279 y ADR-280).
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.23', DATE '2026-12-24', '{"es": "Más noticias para cada hobby", "en": "More news for every hobby"}', '[
  {"type": "IMPROVED", "text": {"es": "El equipo tiene muchas más fuentes de noticias listas para añadir: Magic, Yu-Gi-Oh!, One Piece, libros, cine, juegos de mesa, cómics, LEGO y Warhammer, entre otras.", "en": "The team has many more news sources ready to add: Magic, Yu-Gi-Oh!, One Piece, books, films, board games, comics, LEGO and Warhammer, among others."}}
]'::jsonb, true);
