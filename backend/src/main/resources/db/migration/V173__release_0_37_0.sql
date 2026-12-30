-- Dashboards sin huecos (ADR-373) y la cámara a pantalla completa (ADR-374): solo las novedades
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.37.0', DATE '2026-12-30', '{"es": "Dashboards sin huecos y escanear a lo grande", "en": "Dashboards with no gaps, and bigger scanning"}', '[
  {"type": "IMPROVED", "text": {"es": "Los dashboards llenan toda la pantalla del ordenador: no queda ningún hueco.", "en": "Dashboards now fill the whole computer screen, with no gaps."}},
  {"type": "NEW", "text": {"es": "La cámara del móvil a pantalla completa: enorme arriba, y debajo las cartas según salen, con su precio.", "en": "The phone camera in full screen: huge on top, with the cards and their prices below as they come out."}},
  {"type": "IMPROVED", "text": {"es": "Escanear, con marco nuevo: la cámara a un lado y las cartas al otro, también las que lees con el móvil.", "en": "Scan has a new frame: the camera on one side and the cards on the other, including those you read with your phone."}}
]', true);
