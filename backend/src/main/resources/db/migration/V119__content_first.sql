-- 0.28.9: en el móvil, lo tuyo arriba (ADR-222), y precio por idioma sin apuntarlo (ADR-223)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.9', DATE '2026-12-22', '{"es": "Lo tuyo, arriba", "en": "Your things first"}', '[
  {"type": "IMPROVED", "text": {"es": "En el móvil, «Mi colección» y la wishlist enseñan tus cartas nada más entrar: las cifras van en una línea, los filtros tras un botón, e importar y exportar en el menú de los tres puntos.", "en": "On a phone, your collection and wishlist show your items as soon as you open them: figures take one line, filters sit behind a button, and import and export are in the three-dot menu."}},
  {"type": "IMPROVED", "text": {"es": "En una expansión, serie o lista, en el móvil quedan a la vista tu progreso y qué te falta; lo demás está en «Opciones».", "en": "In an expansion, series or list on a phone, you see your progress and what is missing; everything else is under Options."}},
  {"type": "IMPROVED", "text": {"es": "Los iconos de los hobbies se ven bien en los menús, también los de color oscuro.", "en": "Hobby icons are easy to see in the menus, including the dark ones."}},
  {"type": "IMPROVED", "text": {"es": "El precio de una carta en cada idioma sale solo: con lo que apuntan otros en esa carta o, si nadie la ha apuntado, estimado con las de su expansión o su juego. Lo que apuntes tú manda.", "en": "A card''s price in each language now fills in by itself: from what others noted for that card or, if nobody has, estimated from its expansion or game. What you note always wins."}},
  {"type": "IMPROVED", "text": {"es": "«Compras y ventas» está en el menú principal.", "en": "Purchases and sales are now in the main menu."}},
  {"type": "IMPROVED", "text": {"es": "Ayuda y sugerencias: te avisa cuando el equipo responde o cierra tu solicitud, y la burbuja de mensajes sale siempre, aunque tengas los avisos desactivados. Una solicitud cerrada ya no admite mensajes: si sigue pasando, abre otra.", "en": "Help and suggestions: you are notified when the team replies to or closes your request, and the message bubble always shows, even with notifications off. A closed request takes no more messages: if it still happens, open a new one."}},
  {"type": "IMPROVED", "text": {"es": "En los chats, los mensajes seguidos de una persona van juntos, con la hora una sola vez.", "en": "In chats, consecutive messages from the same person are grouped, with the time shown once."}}
]'::jsonb, true);

-- «Compras y ventas» (/ledger) estaba dentro de «Mi colección», en el menú del avatar, y había otro
-- grupo con el mismo nombre que era del mercado (ADR-224)
UPDATE menu_items SET scope = 'MAIN', parent_id = NULL, sort_order = 26, audience = 'AUTHENTICATED'
WHERE scope = 'USER' AND route = '/ledger';
UPDATE menu_items SET label_i18n = '{"es": "Mercado y pedidos", "en": "Market and orders"}' WHERE scope = 'USER' AND route = '#trading';
UPDATE menu_items SET label_i18n = '{"es": "Mis anuncios y ofertas", "en": "My listings and offers"}' WHERE scope = 'USER' AND route = '/marketplace/me';

-- Lo último que hizo el equipo (o su autor al darla por solucionada) en una solicitud: mueve su hilo en
-- la bandeja de mensajes (ADR-225)
ALTER TABLE support_tickets ADD COLUMN moved_at timestamptz;
ALTER TABLE support_tickets ADD COLUMN moved_by uuid;

INSERT INTO notification_templates (code, title_i18n, body_i18n) VALUES
('SUPPORT_CLOSED', '{"es": "Solucionada: {title}", "en": "Solved: {title}"}',
 '{"es": "Quien la abrió dice que ya está solucionada.", "en": "The person who opened it says it is solved."}');
UPDATE notification_templates SET body_i18n = '{"es": "Ahora está {status}.", "en": "It is now {status}."}'
WHERE code = 'SUPPORT_STATUS' AND body_i18n ->> 'es' = 'Su estado ha cambiado. Ábrelo para verlo.';
