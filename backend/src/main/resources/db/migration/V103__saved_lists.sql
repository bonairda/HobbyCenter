-- ADR-160: guardar en Mis listas la lista de otra persona (por ejemplo, la que te pasan con un enlace).
-- No da ningún permiso: sigue saliendo mientras sea pública o te la compartan.

CREATE TABLE user_list_saves
(
    list_id    uuid        NOT NULL REFERENCES user_lists (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (list_id, user_id)
);
CREATE INDEX user_list_saves_user_idx ON user_list_saves (user_id, created_at DESC);
