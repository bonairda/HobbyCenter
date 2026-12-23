-- 0.28.16 (Fase 28)
-- Cualquier bloque de un dashboard puede medir una sola fila (ADR-253): con ese alto enseña su versión compacta.
UPDATE widget_definitions SET min_h = 1 WHERE min_h > 1;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.16', DATE '2026-12-23', '{"es": "Dashboards más compactos", "en": "More compact dashboards"}', '[
  {"type": "IMPROVED", "text": {"es": "Los dashboards tienen otro aspecto: portadas más grandes, menos espacio en blanco y el color de cada hobby.", "en": "Dashboards have a new look: bigger covers, less blank space and the colour of each hobby."}},
  {"type": "NEW", "text": {"es": "Cualquier bloque de un dashboard puede medir 1 de alto: enseña lo principal en una sola fila.", "en": "Any dashboard block can now be 1 row high: it shows the essentials in a single row."}},
  {"type": "IMPROVED", "text": {"es": "En el calendario de cada hobby, pulsa cualquier día para añadir un recordatorio.", "en": "In each hobby calendar, press any day to add a reminder."}},
  {"type": "IMPROVED", "text": {"es": "Más limpio en el móvil: el hobby se elige con un solo botón, la ficha enseña las acciones sin bajar y Compras y ventas deja a mano lo que más se usa.", "en": "Tidier on the phone: pick the hobby with a single button, item pages show their actions without scrolling, and Buys and sales keeps the most used ones at hand."}},
  {"type": "IMPROVED", "text": {"es": "Al empezar un juego verás sus expansiones; Buscar enseña más portadas; y el mercado vacío te propone qué vender.", "en": "Starting a game now shows its expansions; Search shows more covers; and an empty market suggests what you could sell."}},
  {"type": "FIXED", "text": {"es": "La marca de «En tu colección» ya no se monta sobre los botones de estado, y la actividad cuenta solo lo que enseña.", "en": "The \"In your collection\" mark no longer covers the status buttons, and activity only counts what it shows."}},
  {"type": "FIXED", "text": {"es": "Dentro de un juego de cartas, tus dashboards enseñan solo ese juego. Fuera, eliges cuál, también en anime y manga y en Gastos y valor.", "en": "Inside a card game, your dashboards show that game only. Elsewhere you choose which one, also for anime and manga and in Spending and value."}},
  {"type": "FIXED", "text": {"es": "El enlace a Cardmarket de las cartas de One Piece busca por su número, así que también encuentra las versiones especiales.", "en": "The Cardmarket link on One Piece cards now searches by card number, so special versions are found too."}}
]', true);
