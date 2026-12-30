-- Dashboards que llenan la pantalla (ADR-375), copias repetidas en los sobres (ADR-376), elegir la carta en
-- el ordenador (ADR-377) y la pantalla completa del escáner (ADR-378): solo las novedades
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.38.0', DATE '2026-12-30', '{"es": "Todo a pantalla llena", "en": "Filling the whole screen"}', '[
  {"type": "IMPROVED", "text": {"es": "En el ordenador, los dashboards llenan justo la pantalla, con las portadas y las noticias más grandes.", "en": "On a computer, dashboards fit your screen exactly, with bigger covers and news."}},
  {"type": "NEW", "text": {"es": "Si escaneas con el móvil y tienes el ordenador delante, la carta se elige en el ordenador y el móvil sigue leyendo.", "en": "Scanning with your phone next to your computer? Choose the card on the computer while the phone keeps reading."}},
  {"type": "IMPROVED", "text": {"es": "El escáner a pantalla completa ya no tiene barras negras: toma los colores de cada carta y enseña cuánto llevas.", "en": "The full-screen scanner no longer has black bars: it takes on the colours of each card and shows your running total."}},
  {"type": "FIXED", "text": {"es": "Abriendo sobres, una carta repetida se añade como otra copia.", "en": "When opening packs, a duplicate card is now added as another copy."}}
]', true);
