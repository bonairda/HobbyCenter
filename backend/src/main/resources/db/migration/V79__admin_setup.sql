-- Puesta en marcha (ADR-110): lo que le falta a la instalación y la carga inicial del catálogo, justo
-- debajo del resumen del panel.
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Puesta en marcha", "en": "Getting started"}',
        'rocket_launch', '/admin/setup', NULL, 'admin.access', 15);
