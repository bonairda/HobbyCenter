-- Fase 22 · Comunidad segura (ADR-084): antispam y moderación preventiva

-- Reportes automáticos de la revisión preventiva (los hace el sistema, no una persona)
ALTER TABLE reports ADD COLUMN automatic boolean NOT NULL DEFAULT false;
CREATE INDEX reports_automatic_idx ON reports (automatic, status, created_at);

-- Aportaciones públicas de cada cuenta (para revisar las primeras de las cuentas nuevas)
CREATE TABLE moderation_contributions
(
    user_id uuid PRIMARY KEY,
    count   int         NOT NULL DEFAULT 0,
    last_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO system_settings (key, value, description)
VALUES ('moderation.guard_enabled', 'true', 'Antispam y revisión preventiva activados'),
       ('moderation.new_account_days', '7', 'Días durante los que una cuenta se considera nueva (0 = sin reglas de cuenta nueva)'),
       ('moderation.first_contributions_review', '3', 'Cuántas aportaciones públicas de una cuenta nueva pasan por revisión preventiva'),
       ('moderation.new_account_hourly_limits', '{"POST": 10, "COMMENT": 20, "REVIEW": 10, "LISTING": 5, "REPLY": 20, "MESSAGE": 30}', 'Máximo por hora de cada tipo de contenido para cuentas nuevas'),
       ('moderation.blocked_domains', '[]', 'Dominios que no se pueden enlazar (también sus subdominios)'),
       ('moderation.suspicious_domains', '["bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "rebrand.ly", "ow.ly", "shorturl.at", "t.me"]', 'Dominios que mandan el contenido a revisión (acortadores de enlaces…)');

-- Novedades de 0.22.0 (se publican al cerrar la fase)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.22.0', CURRENT_DATE, '{"es": "Comunidad segura", "en": "Safer community"}', '[
  {"type": "SECURITY", "text": {"es": "Freno al spam: las cuentas nuevas tienen límites por hora y los enlaces dudosos pasan por moderación.", "en": "Spam brake: new accounts have hourly limits and dubious links go through moderation."}}
]'::jsonb, false);
