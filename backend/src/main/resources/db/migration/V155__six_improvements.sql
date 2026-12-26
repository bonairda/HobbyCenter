-- 0.33.0 · Calendario en el móvil, aviso al bajar de precio, buscar en mensajes, varios anuncios e inventario

-- Aviso cuando el precio de mercado baja al máximo que se puso (ADR-337). Se avisa al cruzarlo, no cada noche:
-- la fecha se borra cuando vuelve a subir
ALTER TABLE wishlist_alert_settings ADD COLUMN market_alerted_at timestamptz;
UPDATE notification_templates
SET title_i18n = '{"es": "Novedades de «{title}»", "en": "News about \"{title}\""}'
WHERE code = 'WISHLIST_AVAILABLE' AND title_i18n ->> 'es' = '«{title}» está disponible';

-- Enlace privado del calendario (ADR-340). Solo se guarda su huella: quien lea la tabla no puede abrirlo
CREATE TABLE calendar_feeds
(
    user_id    uuid PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    token_hash char(64)    NOT NULL UNIQUE,
    language   varchar(5)  NOT NULL DEFAULT 'es',
    created_at timestamptz NOT NULL DEFAULT now(),
    read_at    timestamptz
);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.33.0', DATE '2026-12-26', '{"es": "Elige qué toca, vende varias cosas y lleva tu calendario", "en": "Pick what is next, sell several things and carry your calendar"}', '[
  {"type": "NEW", "text": {"es": "«¿Qué toca ahora?» elige algo de lo pendiente o en pausa. Empiézalo ahí mismo o pide otra cosa.", "en": "\"What is next?\" picks something planned or on hold. Start it right there or ask for another."}},
  {"type": "NEW", "text": {"es": "Si pones un precio máximo a algo que quieres, te avisamos cuando su precio de mercado baje hasta ahí.", "en": "Set a maximum price on something you want and we will tell you when its market price drops to it."}},
  {"type": "NEW", "text": {"es": "Anuncia varias cosas a la vez desde tu colección, al porcentaje de su valor que quieras.", "en": "List several things at once from your collection, at the percentage of their value you choose."}},
  {"type": "NEW", "text": {"es": "Inventario en PDF con foto, estado y valor de lo que tienes, por ejemplo para el seguro.", "en": "PDF inventory with photo, condition and value of what you own, for example for insurance."}},
  {"type": "NEW", "text": {"es": "Lleva tu calendario al del móvil con un enlace privado.", "en": "Take your calendar to your phone''s with a private link."}},
  {"type": "NEW", "text": {"es": "Busca dentro de tus mensajes.", "en": "Search inside your messages."}},
  {"type": "IMPROVED", "text": {"es": "Las descripciones en inglés se traducen en la propia ficha.", "en": "Descriptions in English are translated to Spanish on the page itself."}},
  {"type": "IMPROVED", "text": {"es": "Sin conexión, una pantalla dice si es tu red o el servidor, y se quita sola al volver.", "en": "When offline, one screen tells you whether it is your network or the server, and it goes away by itself."}}
]', true);
