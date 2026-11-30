-- Fase 26 · Calendario de lanzamientos y «Tu año en HobbyCenter» (ADR-103): entradas de menú.
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'ALL', '{"es": "Lanzamientos", "en": "Releases"}', 'event', '/h/:hobby/releases',
        NULL, NULL, 15),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mi año", "en": "My year"}', 'auto_awesome',
        '/u/:username/year', NULL, NULL, 14);
