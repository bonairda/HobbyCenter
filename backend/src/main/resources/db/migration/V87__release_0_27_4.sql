-- Novedades de la 0.27.4: permisos, ficheros y compartir en la app Android (ADR-126)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.4', DATE '2026-12-16', '{"es": "La app Android, completa", "en": "A complete Android app"}', '[
  {"type": "NEW", "text": {"es": "En la app, Ajustes › App reúne los permisos: avisos, cámara y ubicación, para qué es cada uno y un botón para darlo.", "en": "In the app, Settings › App gathers the permissions: notifications, camera and location, what each one is for and a button to allow it."}},
  {"type": "FIXED", "text": {"es": "La app ya guarda los ficheros que exportas y abre el menú de compartir. Necesita la versión más reciente de la app.", "en": "The app now saves the files you export and opens the share menu. It needs the latest version of the app."}}
]'::jsonb, true);
