-- 0.30.6 · Una sesión por dispositivo y Steam dentro de Videojuegos (ADR-321)

-- Las que quedaron abiertas al volver a entrar en el mismo dispositivo: solo sigue la última
UPDATE refresh_tokens t SET revoked_at = now()
WHERE t.revoked_at IS NULL AND t.device_id IS NOT NULL
  AND EXISTS (SELECT 1 FROM refresh_tokens n
              WHERE n.user_id = t.user_id AND n.device_id = t.device_id AND n.family_id <> t.family_id
                AND n.revoked_at IS NULL AND n.expires_at > now() AND n.created_at > t.created_at);

UPDATE menu_items SET scope = 'HOBBY', parent_id = NULL, route = '/h/:hobby/steam', sort_order = 63,
       hobby_id = (SELECT id FROM hobbies WHERE slug = 'gaming')
WHERE scope = 'USER' AND route = '/steam' AND EXISTS (SELECT 1 FROM hobbies WHERE slug = 'gaming');

-- Las pestañas propias desaparecen: el menú es el que pone la administración
UPDATE user_settings SET preferences = preferences #- '{appearance,hobbyTabs}'
WHERE preferences -> 'appearance' ? 'hobbyTabs';

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.30.6', DATE '2026-12-26', '{"es": "Todo en su sitio", "en": "Everything in its place"}', '[
  {"type": "NEW", "text": {"es": "Pulsa una actividad para ver todo lo que hizo esa persona ese día, por tipo de actividad o de elemento.", "en": "Tap an activity to see everything that person did that day, by activity or by item type."}},
  {"type": "IMPROVED", "text": {"es": "Gastos y valor se puede mirar en cualquier hobby, y Steam está dentro de Videojuegos.", "en": "Spending and value works for any hobby, and Steam now lives inside Video games."}},
  {"type": "IMPROVED", "text": {"es": "«Personalizar» decide solo qué sale en el inicio de tus hobbies; el menú siempre está completo.", "en": "“Customise” only decides what your hobby homes show; the menu is always complete."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil, buscar está en un solo sitio: la barra de abajo.", "en": "On your phone, search is in one place: the bottom bar."}},
  {"type": "FIXED", "text": {"es": "Un mismo móvil u ordenador ya no sale varias veces en tus sesiones abiertas.", "en": "The same phone or computer no longer shows up several times in your open sessions."}}
]', true);
