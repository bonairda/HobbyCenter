-- Deuda técnica · Reseñas: votos «útil» y respuestas.
CREATE TABLE review_votes
(
    review_id  uuid        NOT NULL REFERENCES item_reviews (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (review_id, user_id)
);
CREATE INDEX review_votes_user_idx ON review_votes (user_id);

CREATE TABLE review_replies
(
    id         uuid PRIMARY KEY, -- UUID v7
    review_id  uuid        NOT NULL REFERENCES item_reviews (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    body       text        NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
    created_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz
);
CREATE INDEX review_replies_review_idx ON review_replies (review_id, id) WHERE deleted_at IS NULL;
CREATE INDEX review_replies_user_idx ON review_replies (user_id);

-- Aviso al autor de la reseña (editable en /admin/notifications). {actor}: quien responde; {title}: el item.
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('REVIEW_REPLY', '{"es": "{actor} ha respondido a tu reseña de «{title}»", "en": "{actor} replied to your review of \"{title}\""}',
        '{"es": "Abre HobbyCenter para leerla.", "en": "Open HobbyCenter to read it."}');
