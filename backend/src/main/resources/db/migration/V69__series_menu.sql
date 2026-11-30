-- Fase 26 · Series y sets por completar (ADR-101): entrada de menú de cada hobby.
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', '{"es": "Mis series", "en": "My series"}', 'collections_bookmark',
        '/h/:hobby/series', 'COLLECTION', NULL, 35);
