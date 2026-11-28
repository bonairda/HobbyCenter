-- Fase 20 · Descubrir y empezar: novedades de 0.20.0 (ADR-060, ADR-081)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.20.0', DATE '2026-11-29', '{"es": "Descubrir y empezar", "en": "Discover and get started"}', '[
  {"type": "NEW", "text": {"es": "Un solo buscador para todo: items, personas, tiendas, comunidades y temas del foro, con sugerencias agrupadas mientras escribes.", "en": "One search for everything: items, people, shops, communities and forum topics, with grouped suggestions as you type."}},
  {"type": "NEW", "text": {"es": "En la búsqueda, filtra por tipo con un toque y ve todos los resultados de cada uno.", "en": "In search, filter by type with one tap and see every result of each type."}},
  {"type": "IMPROVED", "text": {"es": "Al empezar, te proponemos lo más coleccionado de tus hobbies para que marques «Lo tengo» o «Lo quiero» y tu colección arranque en un minuto.", "en": "When you start, we suggest the most collected items of your hobbies so you can mark «I have it» or «I want it» and get your collection going in a minute."}},
  {"type": "IMPROVED", "text": {"es": "La aplicación carga más rápido al abrirla.", "en": "The app loads faster when you open it."}}
]'::jsonb, true);
