-- Novedades de la 0.27.14 (ADR-145, 146 y 147)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.14', DATE '2026-12-18', '{"es": "Listas a partir de otras y mejor conexión en el móvil", "en": "Lists from other lists and a more reliable connection on your phone"}', '[
  {"type": "NEW", "text": {"es": "Crea una lista a partir de otras, o añade de una vez todo lo de una lista a otra tuya.", "en": "Create a list from other lists, or add a whole list to another of yours in one go."}},
  {"type": "FIXED", "text": {"es": "En el móvil, «Añadir» abre un menú con lo que puedes añadir y solo sale donde tiene sentido.", "en": "On your phone, \"Add\" opens a menu with what you can add, and only shows where it makes sense."}},
  {"type": "FIXED", "text": {"es": "El aviso «Sin conexión» ya no se queda puesto cuando todo funciona, por ejemplo con una VPN.", "en": "The \"Can''t reach HobbyCenter\" notice no longer stays on when everything works, for example with a VPN."}},
  {"type": "FIXED", "text": {"es": "Un corte de conexión o un reinicio del servidor ya no te obliga a volver a entrar en tu cuenta.", "en": "A connection drop or a server restart no longer makes you sign in again."}}
]'::jsonb, true);
