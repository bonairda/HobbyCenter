-- Las integraciones empiezan a las 23:00, hora de España, y cada una conserva sus días (ADR-343)
UPDATE integrations
SET schedule_cron = regexp_replace(schedule_cron, '^\d+ \d+ \d+ ', '0 0 23 '), updated_at = now()
WHERE schedule_cron ~ '^\d+ \d+ \d+ ';

-- Las que no tenían horario, una vez por semana
UPDATE integrations SET schedule_cron = '0 0 23 * * TUE', updated_at = now()
WHERE code = 'SCRYFALL' AND schedule_cron IS NULL;
UPDATE integrations SET schedule_cron = '0 0 23 * * WED', updated_at = now()
WHERE code = 'YGOPRODECK' AND schedule_cron IS NULL;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.33.2', DATE '2026-12-27', '{"es": "El catálogo se actualiza de noche", "en": "The catalogue updates at night"}', '[
  {"type": "IMPROVED", "text": {"es": "Los datos y precios del catálogo se ponen al día a partir de las 23:00.", "en": "Catalogue details and prices refresh from 11 pm, Spanish time."}}
]', true);
