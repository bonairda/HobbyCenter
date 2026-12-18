-- Novedades de la 0.27.16 (ADR-154)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.16', DATE '2026-12-18', '{"es": "Tus búsquedas no se pierden", "en": "Your searches stay put"}', '[
  {"type": "NEW", "text": {"es": "Arrastra y suelta imágenes en la ficha de un item o en su formulario, varias a la vez.", "en": "Drag and drop images onto an item or its form, several at a time."}},
  {"type": "IMPROVED", "text": {"es": "Al entrar en una carta y volver, la lista sigue con todo lo que habías cargado y en el mismo sitio, sin esperar.", "en": "Open a card and come back: the list keeps everything you had loaded, in the same place, with no waiting."}},
  {"type": "IMPROVED", "text": {"es": "Al añadir a tu colección algo de tu wishlist, se quita solo de ella.", "en": "Adding something from your wishlist to your collection now takes it off the wishlist."}},
  {"type": "IMPROVED", "text": {"es": "El escáner reconoce antes las cartas y te las enseña en una ventana; si no puede, reintentas o la buscas a mano.", "en": "The scanner recognises cards sooner and shows them in a pop-up; if it can''t, try again or search by hand."}},
  {"type": "IMPROVED", "text": {"es": "El escáner conserva su último resultado al volver de una ficha.", "en": "The scanner keeps its last result when you come back from an item."}},
  {"type": "IMPROVED", "text": {"es": "El enlace de arriba de cada ficha vuelve a la pantalla de la que venías.", "en": "The link at the top of each item takes you back to the screen you came from."}}
]'::jsonb, true);
