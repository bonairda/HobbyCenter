-- Fase 21 · Catálogo y comunicación (ADR-083): resumen por email con lo que sigues

-- Con resumen activo, agrupar los avisos en él en lugar de mandar un email por aviso
ALTER TABLE notification_settings ADD COLUMN group_emails boolean NOT NULL DEFAULT false;

-- Seguir tiendas (sus eventos y productos nuevos llegan en el resumen)
CREATE TABLE shop_followers
(
    shop_id    uuid        NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (shop_id, user_id)
);
CREATE INDEX shop_followers_user_idx ON shop_followers (user_id);

UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "El resumen por email trae las novedades de tus comunidades, de las personas que sigues y de las tiendas que sigues.", "en": "The email digest brings news from your communities, the people you follow and the shops you follow."}},
  {"type": "NEW", "text": {"es": "Sigue a tus tiendas favoritas para enterarte de sus eventos y productos nuevos.", "en": "Follow your favourite shops to hear about their events and new products."}},
  {"type": "IMPROVED", "text": {"es": "Puedes recibir todos los avisos en el resumen en lugar de un correo por cada uno, y ver antes cómo será.", "en": "You can get all notices in the digest instead of one email each, and preview it first."}}
]'::jsonb
WHERE version = '0.21.0';
