-- Novedades de la versión (ADR-060). Los precios de lo que hay en colecciones se ponen al día cada noche (ADR-181).
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.22', DATE '2026-12-19', '{"es": "El valor de tu colección, al día", "en": "Your collection value, up to date"}', '[
  {"type": "IMPROVED", "text": {"es": "El precio de Cardmarket de las cartas que tienes se actualiza cada noche, en Pokémon, Magic y Yu-Gi-Oh!, sin tener que abrirlas.", "en": "The Cardmarket price of the cards you own is updated every night, for Pokémon, Magic and Yu-Gi-Oh!, without opening them."}},
  {"type": "IMPROVED", "text": {"es": "La gráfica del valor de tu colección apunta todos los días, aunque no entres.", "en": "The chart of your collection value records every day, even if you do not visit."}},
  {"type": "NEW", "text": {"es": "Elige qué dashboard ver en el inicio de cada hobby, y filtra por hobby los de tu inicio.", "en": "Choose which dashboard to see on each hobby page, and filter the ones on your home by hobby."}},
  {"type": "NEW", "text": {"es": "En tu colección puedes ver solo los repetidos, o lo que tienes más o menos veces.", "en": "In your collection you can see only duplicates, or what you own more or fewer times."}},
  {"type": "IMPROVED", "text": {"es": "Las tarjetas de tus listas y expansiones aprovechan todo el espacio.", "en": "The cards of your lists and expansions make the most of the space."}},
  {"type": "FIXED", "text": {"es": "El buscador de arriba también busca cuando ya estás en el catálogo.", "en": "The search at the top also works when you are already in the catalog."}},
  {"type": "FIXED", "text": {"es": "Tras una actualización, las pantallas se abren y los textos nuevos salen traducidos, aunque tuvieras la web abierta de antes.", "en": "After an update, pages open and new texts show translated, even if you already had the site open."}}
]'::jsonb, true);
