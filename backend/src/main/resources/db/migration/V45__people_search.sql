-- Buscar personas (ADR-073): por usuario (prefijo) y por nombre (contiene)
CREATE INDEX users_username_lower_idx ON users (lower(username) text_pattern_ops) WHERE deleted_at IS NULL;
CREATE INDEX profiles_display_name_trgm_idx ON profiles USING gin (lower(display_name) gin_trgm_ops);

-- Novedades
UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Busca personas por su usuario o nombre y descubre a quién quizá conozcas por vuestros amigos en común.", "en": "Search people by username or name and discover who you may know through mutual friends."}},
  {"type": "IMPROVED", "text": {"es": "Sigue de vuelta a tus seguidores con un clic, y deshaz al quitar algo de tu colección o wishlist.", "en": "Follow your followers back in one click, and undo when you remove something from your collection or wishlist."}}
]'::jsonb
WHERE version = '0.18.1';
