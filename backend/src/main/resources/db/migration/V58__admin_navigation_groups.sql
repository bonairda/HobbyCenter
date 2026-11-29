-- Fase 23 · Administración (ADR-086): el menú del panel se agrupa por áreas.
-- Cada grupo es una entrada padre con ruta '#…' (no navega); si quien mira no ve ninguna de
-- sus pantallas, el grupo no aparece.
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES ('01900000-0000-7000-8000-00000000a001', 'ADMIN', 'AUTHENTICATED', '{"es": "Catálogo", "en": "Catalog"}', 'category', '#catalog', NULL, 20),
       ('01900000-0000-7000-8000-00000000a002', 'ADMIN', 'AUTHENTICATED', '{"es": "Comunidad", "en": "Community"}', 'forum', '#community', NULL, 30),
       ('01900000-0000-7000-8000-00000000a003', 'ADMIN', 'AUTHENTICATED', '{"es": "Personas", "en": "People"}', 'group', '#people', NULL, 40),
       ('01900000-0000-7000-8000-00000000a004', 'ADMIN', 'AUTHENTICATED', '{"es": "Contenido editorial", "en": "Editorial content"}', 'newspaper', '#editorial', NULL, 50),
       ('01900000-0000-7000-8000-00000000a005', 'ADMIN', 'AUTHENTICATED', '{"es": "Configuración", "en": "Settings"}', 'tune', '#config', NULL, 60),
       ('01900000-0000-7000-8000-00000000a006', 'ADMIN', 'AUTHENTICATED', '{"es": "Sistema", "en": "System"}', 'monitor_heart', '#system', NULL, 70);

UPDATE menu_items m SET parent_id = g.parent, sort_order = g.ord
FROM (VALUES ('/admin/items', '01900000-0000-7000-8000-00000000a001'::uuid, 10),
             ('/admin/items/pending', '01900000-0000-7000-8000-00000000a001'::uuid, 20),
             ('/admin/catalog-quality', '01900000-0000-7000-8000-00000000a001'::uuid, 30),
             ('/admin/import', '01900000-0000-7000-8000-00000000a001'::uuid, 40),
             ('/admin/integrations', '01900000-0000-7000-8000-00000000a001'::uuid, 50),
             ('/admin/reports', '01900000-0000-7000-8000-00000000a002'::uuid, 10),
             ('/admin/disputes', '01900000-0000-7000-8000-00000000a002'::uuid, 20),
             ('/admin/shops', '01900000-0000-7000-8000-00000000a002'::uuid, 30),
             ('/admin/users', '01900000-0000-7000-8000-00000000a003'::uuid, 10),
             ('/admin/news-sources', '01900000-0000-7000-8000-00000000a004'::uuid, 10),
             ('/admin/releases', '01900000-0000-7000-8000-00000000a004'::uuid, 20),
             ('/admin/achievements', '01900000-0000-7000-8000-00000000a004'::uuid, 30),
             ('/admin/hobbies', '01900000-0000-7000-8000-00000000a005'::uuid, 10),
             ('/admin/navigation', '01900000-0000-7000-8000-00000000a005'::uuid, 20),
             ('/admin/widgets', '01900000-0000-7000-8000-00000000a005'::uuid, 30),
             ('/admin/notifications', '01900000-0000-7000-8000-00000000a005'::uuid, 40),
             ('/admin/ai', '01900000-0000-7000-8000-00000000a005'::uuid, 50),
             ('/admin/billing', '01900000-0000-7000-8000-00000000a005'::uuid, 60),
             ('/admin/settings', '01900000-0000-7000-8000-00000000a005'::uuid, 70),
             ('/admin/audit', '01900000-0000-7000-8000-00000000a006'::uuid, 10)) AS g(route, parent, ord)
WHERE m.scope = 'ADMIN' AND m.route = g.route;
