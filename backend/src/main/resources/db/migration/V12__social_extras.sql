-- Fase 8 (cierre de deuda): reportes de comentarios y widget de actividad.
-- Ver Documentacion/04-modelo-datos.md y ADR-044.

ALTER TABLE reports DROP CONSTRAINT reports_target_type_check;
ALTER TABLE reports
    ADD CONSTRAINT reports_target_type_check
        CHECK (target_type IN ('ITEM', 'USER', 'LIST', 'POST', 'ACTIVITY', 'COMMENT', 'LISTING'));

-- Widget «Mi actividad»: últimas actividades del dueño, con la privacidad del feed
INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h)
VALUES (gen_random_uuid(), 'MY_ACTIVITY', '{"es": "Mi actividad", "en": "My activity"}', NULL,
        '{"limit": {"type": "integer", "min": 1, "max": 10, "default": 5}}', 4, 2, 3, 2);
