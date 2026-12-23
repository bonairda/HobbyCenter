-- 0.28.19 · Avisos de lo que cambia en una cuenta (ADR-266), «Importar» en el menú (ADR-267) y noticias en bloques.

-- Nombre de cada función, para decirle a la persona qué se le ha dado
ALTER TABLE features ADD COLUMN name_i18n jsonb NOT NULL DEFAULT '{}'::jsonb;
UPDATE features f SET name_i18n = jsonb_build_object('es', v.es, 'en', v.en)
FROM (VALUES
    ('ai.assist', 'Ayudas de IA', 'AI help'),
    ('ai.daily_requests', 'Peticiones de IA al día', 'AI requests per day'),
    ('collection.export_csv', 'Exportar tu colección', 'Export your collection'),
    ('collection.max_items', 'Items en tu colección', 'Items in your collection'),
    ('community.create', 'Crear comunidades', 'Create communities'),
    ('community.max_owned', 'Comunidades propias', 'Communities you own'),
    ('content.max_proposals_per_day', 'Propuestas de items al día', 'Item proposals per day'),
    ('content.propose', 'Proponer items al catálogo', 'Propose items for the catalog'),
    ('dashboard.max_dashboards', 'Dashboards', 'Dashboards'),
    ('dashboard.premium_themes', 'Temas premium para tus dashboards', 'Premium themes for your dashboards'),
    ('dashboard.share_template', 'Publicar dashboards como plantilla', 'Publish dashboards as templates'),
    ('early_access', 'Acceso anticipado a lo nuevo', 'Early access to new things'),
    ('files.max_storage_mb', 'Espacio para imágenes, en MB', 'Image storage, in MB'),
    ('lists.max_items_per_list', 'Items por lista', 'Items per list'),
    ('lists.max_lists', 'Listas', 'Lists'),
    ('marketplace.max_active_listings', 'Anuncios activos en el mercado', 'Active marketplace listings'),
    ('marketplace.sell', 'Vender en el mercado', 'Sell in the marketplace'),
    ('profile.supporter_badge', 'Insignia de apoyo en tu perfil', 'Supporter badge on your profile'),
    ('recommendations', 'Recomendaciones de items', 'Item recommendations'),
    ('shop.events', 'Eventos y torneos de tu tienda', 'Your shop''s events and tournaments'),
    ('shop.featured', 'Tienda destacada', 'Featured shop'),
    ('shop.inventory.import', 'Importar el inventario de tu tienda', 'Import your shop''s inventory'),
    ('shop.manage', 'Crear y gestionar tiendas', 'Create and manage shops'),
    ('shop.max_products', 'Productos por tienda', 'Products per shop'),
    ('shop.stats', 'Estadísticas de tu tienda', 'Your shop''s statistics'),
    ('stats.advanced', 'Estadísticas avanzadas de tu colección', 'Advanced statistics of your collection')
) AS v (key, es, en)
WHERE f.key = v.key;

INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('ACCOUNT_CHANGED', '{"es": "Hay cambios en tu cuenta", "en": "There are changes to your account"}',
        '{"es": "{change}", "en": "{change}"}');

-- Quien ya tiene un plan dado a mano no se enteró: se le avisa ahora, solo en la bandeja
INSERT INTO notifications (id, recipient_id, type, payload)
SELECT (lpad(to_hex((extract(epoch FROM clock_timestamp()) * 1000)::bigint), 12, '0') || '7' || substr(r.h, 1, 3)
        || '8' || substr(r.h, 4, 15))::uuid,
       s.user_id, 'ACCOUNT_CHANGED',
       jsonb_build_object('route', '/settings/subscription', 'change', jsonb_build_object(
           'es', 'Te hemos dado ' || (p.name_i18n ->> 'es') || coalesce(' hasta el ' || to_char(s.ends_at, 'DD/MM/YYYY'), '')
                 || '. Ya puedes usar todas sus ventajas.',
           'en', 'We have given you ' || (p.name_i18n ->> 'en') || coalesce(' until ' || to_char(s.ends_at, 'YYYY-MM-DD'), '')
                 || '. You can use all its benefits now.'))
FROM user_subscriptions s
         JOIN plans p ON p.id = s.plan_id AND p.code <> 'FREE'
         JOIN users u ON u.id = s.user_id AND u.status = 'ACTIVE'
         CROSS JOIN LATERAL (SELECT md5(s.id::text) AS h) r
WHERE s.status = 'ACTIVE' AND s.provider = 'MANUAL' AND (s.ends_at IS NULL OR s.ends_at > now());

-- «Importar» pasa del menú de la cuenta al principal
UPDATE menu_items SET scope = 'MAIN', parent_id = NULL, sort_order = 13, updated_at = now(),
                      label_i18n = '{"es": "Importar", "en": "Import"}', icon = 'cloud_download'
WHERE scope = 'USER' AND route = '/import';

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.19', DATE '2026-12-23', '{"es": "Importar a mano y avisos de tu cuenta", "en": "Import at hand and account notices"}', '[
  {"type": "NEW", "text": {"es": "Te avisamos cuando el equipo te da o cambia algo en tu cuenta: Premium, permisos, funciones o tu tienda.", "en": "We let you know when the team gives you something or changes your account: Premium, permissions, features or your shop."}},
  {"type": "NEW", "text": {"es": "«Importar» está en el menú principal: elige de dónde vienen tus datos y te contamos qué se trae y qué necesitas.", "en": "“Import” is in the main menu: choose where your data comes from and we tell you what is brought in and what you need."}},
  {"type": "IMPROVED", "text": {"es": "Las noticias se ven en bloques y ocupan todo el ancho, también en los dashboards, con el título siempre entero.", "en": "News is shown in blocks using the full width, on dashboards too, and titles are never cut."}},
  {"type": "IMPROVED", "text": {"es": "En el mercado eliges el hobby y, dentro, el juego o el tipo, desde un solo menú.", "en": "In the marketplace you choose the hobby and, inside it, the game or type, from a single menu."}},
  {"type": "IMPROVED", "text": {"es": "Comunidades enseña solo las que hay, sin una tarjeta vacía por cada hobby.", "en": "Communities shows only the ones that exist, without an empty card for every hobby."}},
  {"type": "FIXED", "text": {"es": "La burbuja de avisos ya no se queda atrás en el móvil, y baja sola al leer el chat.", "en": "The notification bubble no longer falls behind on phones, and goes down by itself when you read the chat."}},
  {"type": "FIXED", "text": {"es": "Los temas Retro, Pastel y Oscuro intenso se ven con cualquier color principal, no solo con el azul.", "en": "The Retro, Pastel and Deep dark themes work with any main colour, not just blue."}},
  {"type": "IMPROVED", "text": {"es": "Al importar una lista, cada título dice con qué estado va a quedar. Lo que está en pausa o abandonado ya sale marcado en las tarjetas.", "en": "When you import a list, each title shows the state it will have. What is on hold or dropped is now marked on the cards."}},
  {"type": "FIXED", "text": {"es": "Una noticia ya no repite varias veces la misma etiqueta.", "en": "A news story no longer repeats the same tag several times."}}
]'::jsonb, true);
