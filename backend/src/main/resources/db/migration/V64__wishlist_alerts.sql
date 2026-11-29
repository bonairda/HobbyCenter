-- Fase 24 · Alertas de la lista de deseos (ADR-095).

-- Ajustes por item de la lista de deseos: avisar o no y precio máximo (sin fila: avisar siempre)
CREATE TABLE wishlist_alert_settings
(
    user_id         uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    item_id         uuid        NOT NULL,
    enabled         boolean     NOT NULL DEFAULT true,
    max_price_cents int CHECK (max_price_cents IS NULL OR max_price_cents > 0),
    currency        char(3)     NOT NULL DEFAULT 'EUR',
    updated_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, item_id)
);

-- Alertas enviadas (como mucho una al día por persona, item y tipo)
CREATE TABLE wishlist_alerts_sent
(
    user_id uuid        NOT NULL,
    item_id uuid        NOT NULL,
    kind    varchar(30) NOT NULL,
    sent_at timestamptz NOT NULL,
    PRIMARY KEY (user_id, item_id, kind)
);

-- Aviso ({title}: el item; {where}: dónde, p. ej. el mercado o la tienda)
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('WISHLIST_AVAILABLE', '{"es": "«{title}» está disponible", "en": "\"{title}\" is available"}',
        '{"es": "Algo de tu lista de deseos está a la venta. Ábrelo para verlo.", "en": "Something on your wishlist is for sale. Open it to see."}');
