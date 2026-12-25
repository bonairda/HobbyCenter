-- 0.30.5 · La app se actualiza sola, el orden del menú también en el móvil y acciones rápidas (ADR-317 a ADR-319)

-- No la da ningún plan: los marcos se ganan con logros, salvo que el equipo se los desbloquee a alguien
INSERT INTO features (key, type, description, name_i18n)
VALUES ('profile.all_frames', 'BOOLEAN', 'Todos los marcos del avatar, sin conseguir sus logros',
        '{"es": "Todos los marcos para tu foto", "en": "Every frame for your photo"}');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.30.5', DATE '2026-12-25', '{"es": "La app se pone al día sola", "en": "The app updates itself"}', '[
  {"type": "NEW", "text": {"es": "Cuando hay una versión nueva, la app se actualiza sola en cuanto no estás a mitad de algo.", "en": "When there is a new version, the app updates itself as soon as you are not in the middle of something."}},
  {"type": "FIXED", "text": {"es": "En el móvil, las secciones de cada hobby salen en el mismo orden que en el ordenador.", "en": "On your phone, the sections of each hobby now follow the same order as on a computer."}},
  {"type": "IMPROVED", "text": {"es": "El inicio de cada hobby es más corto: solo lo tuyo y lo que hay de nuevo.", "en": "Each hobby home is shorter: just your things and what is new."}},
  {"type": "NEW", "text": {"es": "Si una búsqueda no encuentra nada, puedes buscarlo en otras webs y añadirlo desde ahí.", "en": "If a search finds nothing, you can look for it on other sites and add it from there."}},
  {"type": "IMPROVED", "text": {"es": "Las notificaciones salen por días y los mensajes de un mismo chat, juntos.", "en": "Notifications are grouped by day, and messages from the same chat are shown together."}}
]', true);
