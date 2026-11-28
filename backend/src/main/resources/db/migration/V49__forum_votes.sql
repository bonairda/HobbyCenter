-- Foros (ADR-079): votos en mensajes y respuesta marcada como solución
CREATE TABLE post_votes
(
    post_id    uuid        NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    value      smallint    NOT NULL CHECK (value IN (-1, 1)),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (post_id, user_id)
);
CREATE INDEX post_votes_user_idx ON post_votes (user_id);

ALTER TABLE posts ADD COLUMN score int NOT NULL DEFAULT 0;
ALTER TABLE topics ADD COLUMN score int NOT NULL DEFAULT 0,
                   ADD COLUMN solution_post_id uuid REFERENCES posts (id);
CREATE INDEX topics_forum_score_idx ON topics (forum_id, score DESC) WHERE deleted_at IS NULL;

-- Novedades
UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Foros renovados: vota los mensajes, marca la respuesta que resuelve tu pregunta y ordena los temas por activos, más votados, nuevos o sin respuesta.", "en": "Refreshed forums: vote on posts, mark the reply that solves your question and sort topics by active, top, new or unanswered."}}
]'::jsonb
WHERE version = '0.19.0';
