-- 0.31.1 · Quién puede participar en un sorteo (ADR-327)

ALTER TABLE raffles
    ADD COLUMN access varchar(10) NOT NULL DEFAULT 'OPEN' CHECK (access IN ('OPEN', 'PREMIUM', 'SELECTED'));

-- Personas elegidas, cuando access = SELECTED
CREATE TABLE raffle_invites
(
    raffle_id   uuid NOT NULL REFERENCES raffles (id) ON DELETE CASCADE,
    user_id     uuid NOT NULL,
    notified_at timestamptz,
    PRIMARY KEY (raffle_id, user_id)
);
CREATE INDEX raffle_invites_user_idx ON raffle_invites (user_id);

INSERT INTO notification_templates (code, title_i18n, body_i18n) VALUES
('RAFFLE_INVITED', '{"es": "Puedes participar: {raffle}", "en": "You can join: {raffle}"}',
 '{"es": "{host} te ha elegido para participar en este sorteo.", "en": "{host} picked you to take part in this raffle."}');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.31.1', DATE '2026-12-26', '{"es": "Sorteos para quien tú quieras", "en": "Raffles for whoever you want"}', '[
  {"type": "IMPROVED", "text": {"es": "Quien organiza un sorteo elige si participa todo el mundo, solo Premium o las personas que diga, que reciben un aviso.", "en": "Whoever runs a raffle chooses whether everyone can join, only Premium, or the people they pick, who get a notification."}}
]', true);
