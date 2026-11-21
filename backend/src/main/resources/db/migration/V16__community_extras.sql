-- Fase 10 (cierre de deuda): marcas de leído por topic y widget «Mis comunidades».
-- Ver Documentacion/04-modelo-datos.md y ADR-047.

-- Hasta dónde ha leído cada usuario cada topic (fecha del último post visto)
CREATE TABLE community_topic_reads (
    user_id UUID        NOT NULL,
    topic_id UUID       NOT NULL REFERENCES topics (id) ON DELETE CASCADE,
    read_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, topic_id)
);

CREATE INDEX idx_community_topic_reads_topic ON community_topic_reads (topic_id);

-- Widget «Mis comunidades»: comunidades del dueño con su última actividad
INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h)
VALUES (gen_random_uuid(), 'MY_COMMUNITIES', '{"es": "Mis comunidades", "en": "My communities"}', NULL,
        '{"limit": {"type": "integer", "min": 1, "max": 10, "default": 5}}', 4, 2, 3, 2);
