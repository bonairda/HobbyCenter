-- Sección de un hobby que se divide (ADR-124), p. ej. el juego de cartas; null = el hobby no se divide
ALTER TABLE communities ADD COLUMN section varchar(60);
ALTER TABLE news_sources ADD COLUMN section varchar(60);

UPDATE releases SET changes = jsonb_set(changes, '{0,text}',
  '{"es": "El menú de cartas se divide por juego: elige Magic, Pokémon, Yu-Gi-Oh!… y todo lo que verás será de ese juego: catálogo, colección, sets, lanzamientos, mercado, comunidades, noticias y diario.", "en": "The card menu is split by game: pick Magic, Pokémon, Yu-Gi-Oh!… and everything you see is about that game: catalog, collection, sets, releases, market, communities, news and journal."}'::jsonb)
WHERE version = '0.27.3';
