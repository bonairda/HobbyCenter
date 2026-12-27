-- Novedades de la 0.34.1 (ADR-349 a ADR-351)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.34.1', DATE '2026-12-27', '{"es": "Noticias principales y cabecera compacta", "en": "Main stories and a compact header"}', '[
  {"type": "IMPROVED", "text": {"es": "Cada página de noticias destaca cuatro principales: anuncios, estrenos y lo que cuentan varias webs.", "en": "Each news page highlights four main stories: announcements, releases and what several sites report."}},
  {"type": "IMPROVED", "text": {"es": "La cabecera de cada hobby ocupa una sola fila y lo tuyo queda más arriba. «Dejar de seguir» está en su menú ⋮.", "en": "Each hobby’s header takes a single row, so your things sit higher up. “Unfollow” is in its ⋮ menu."}},
  {"type": "FIXED", "text": {"es": "El enlace a Cardmarket de los productos sellados los busca como se llaman allí.", "en": "The Cardmarket link of sealed products now searches for the name they have there."}},
  {"type": "NEW", "text": {"es": "Gundam y Riftbound también enlazan a Cardmarket.", "en": "Gundam and Riftbound link to Cardmarket too."}}
]', true);
