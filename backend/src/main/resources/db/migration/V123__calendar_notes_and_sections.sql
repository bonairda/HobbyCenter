-- 0.28.13 (Fase 28): apuntes propios en el calendario de cada hobby y paneles por categorías y secciones.

-- 1. Lo que cada persona se apunta en el calendario de un hobby (ADR-244). Solo lo ve ella.
CREATE TABLE calendar_notes
(
    id            uuid PRIMARY KEY,
    user_id       uuid         NOT NULL,
    hobby_id      uuid         NOT NULL,
    -- Sección del hobby (ADR-124), p. ej. el juego de cartas; null = en todas
    section       varchar(60),
    day           date         NOT NULL,
    at_time       time,
    title         varchar(120) NOT NULL,
    notes         varchar(1000),
    -- Días antes del aviso; null = sin aviso
    remind_before int CHECK (remind_before IN (0, 1, 7)),
    reminded_at   timestamptz,
    created_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX calendar_notes_month_idx ON calendar_notes (user_id, hobby_id, day);
CREATE INDEX calendar_notes_due_idx ON calendar_notes (day) WHERE remind_before IS NOT NULL AND reminded_at IS NULL;

INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('CALENDAR_NOTE', '{"es": "{title}", "en": "{title}"}',
        '{"es": "Lo tienes apuntado en tu calendario para el {day}.", "en": "It is in your calendar for {day}."}');

UPDATE menu_items SET label_i18n = '{"es": "Calendario", "en": "Calendar"}' WHERE route = '/h/:hobby/releases';

-- 2. Paneles de una categoría del hobby y con secciones dentro (ADR-245)
ALTER TABLE dashboards ADD COLUMN part varchar(60);
INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h)
VALUES (gen_random_uuid(), 'SECTION', '{"es": "Sección", "en": "Section"}', NULL,
        '{"title": {"type": "string", "max": 60, "default": ""}, "hobby": {"type": "string", "max": 80, "default": ""}, "part": {"type": "string", "max": 60, "default": ""}, "level": {"type": "integer", "min": 1, "max": 2, "default": 1}}',
        12, 1, 12, 1);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.13', DATE '2026-12-22', '{"es": "Tu calendario y tus paneles", "en": "Your calendar and your dashboards"}', '[
  {"type": "NEW", "text": {"es": "Apúntate lo que quieras en el calendario de cada hobby: una feria, un torneo, una quedada. Solo lo ves tú, y puedes pedir que te avise.", "en": "Note anything in the calendar of each hobby: a fair, a tournament, a meetup. Only you see it, and you can ask for a reminder."}},
  {"type": "NEW", "text": {"es": "Un panel para cada juego de cartas, o para anime y manga por separado, sin mezclar. En el inicio, un panel global con secciones dentro de secciones.", "en": "A dashboard for each card game, or for anime and manga apart, with nothing mixed. On the home page, a global one with sections inside sections."}}
]'::jsonb, true);
