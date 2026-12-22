-- 0.28.8: escáner en directo, confirmar cada carta y pantalla completa (ADR-216 a ADR-218)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.8', DATE '2026-12-22', '{"es": "Escáner de cartas más rápido", "en": "Faster card scanner"}', '[
  {"type": "IMPROVED", "text": {"es": "El escáner reconoce la carta mientras la enseñas, aunque te tiemble la mano o tenga un brillo. En automático la foto se hace en cuanto sabe cuál es.", "en": "The scanner recognises the card while you show it, even with a shaky hand or some glare. In automatic mode the photo is taken as soon as it knows which card it is."}},
  {"type": "NEW", "text": {"es": "Al detectar una carta sale en medio de la pantalla para elegir cuál es, su idioma y su estado, y confirmarla. Se puede quitar para escanear muchas seguidas.", "en": "When a card is detected it appears in the middle of the screen, so you can pick which one it is, its language and condition, and confirm it. You can turn it off to scan many in a row."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil, con la cámara abierta solo se ve el escáner.", "en": "On a phone, with the camera open you only see the scanner."}},
  {"type": "IMPROVED", "text": {"es": "La barra de abajo del móvil tiene siempre cinco botones, en el mismo sitio.", "en": "The bottom bar on phones always has five buttons, in the same place."}},
  {"type": "IMPROVED", "text": {"es": "En una expansión, serie o lista, tocar una carta abre su ficha. Para añadirla o cambiar las copias está el botón de debajo.", "en": "In an expansion, series or list, tapping a card opens its page. Use the button below it to add it or change your copies."}}
]'::jsonb, true);
