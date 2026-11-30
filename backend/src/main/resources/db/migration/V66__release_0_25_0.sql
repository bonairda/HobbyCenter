-- Cierre de la Fase 25 · Visibilidad y personalización: novedades de 0.25.0 (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.25.0', DATE '2026-11-30', '{"es": "HobbyCenter con más color y a tu manera", "en": "HobbyCenter with more colour, your way"}', '[
  {"type": "NEW", "text": {"es": "Más color: barras, fondos y tarjetas con el color de cada hobby. Elige entre los temas Vivo, Sobrio, Pastel, Retro y Oscuro intenso.", "en": "More colour: bars, backgrounds and cards with each hobby colour. Choose between the Vivid, Calm, Pastel, Retro and Deep dark themes."}},
  {"type": "NEW", "text": {"es": "Cambia el color de cada hobby, el tamaño y el tipo de letra, el fondo y cómo se ven las listas y las tarjetas en Ajustes → Apariencia. Ves el cambio al momento y se guarda solo.", "en": "Change each hobby colour, the text size and font, the background and how lists and cards look in Settings → Appearance. You see the change right away and it saves itself."}},
  {"type": "NEW", "text": {"es": "Botones a tu gusto: con icono y texto, solo con icono o solo con texto.", "en": "Buttons your way: icon and text, icon only or text only."}},
  {"type": "IMPROVED", "text": {"es": "En los foros, las respuestas caen en cascada bajo el mensaje al que contestan.", "en": "In forums, replies cascade under the message they answer."}},
  {"type": "IMPROVED", "text": {"es": "Accesibilidad: contraste alto, colores pensados para el daltonismo y animaciones reducidas.", "en": "Accessibility: high contrast, colours designed for colour blindness and reduced animations."}}
]'::jsonb, true);
