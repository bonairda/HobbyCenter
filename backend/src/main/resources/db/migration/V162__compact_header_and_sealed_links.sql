-- 1. De qué tipos de contenido ha traído ya alguien sus datos, o ha dicho que no quiere (ADR-352)
CREATE TABLE import_answers
(
    user_id         uuid        NOT NULL,
    content_type_id uuid        NOT NULL,
    answered_at     timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, content_type_id)
);

-- Quien ya ha vinculado Steam no necesita que se lo ofrezcan
INSERT INTO import_answers (user_id, content_type_id)
SELECT s.user_id, ct.id
FROM steam_accounts s
         JOIN hobbies h ON h.slug = 'gaming'
         JOIN content_types ct ON ct.hobby_id = h.id;

-- 2. Novedades de la 0.34.1 (ADR-349 a ADR-353)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.34.1', DATE '2026-12-27', '{"es": "Noticias principales y cabecera compacta", "en": "Main stories and a compact header"}', '[
  {"type": "IMPROVED", "text": {"es": "Cada página de noticias destaca cuatro principales: anuncios, estrenos y lo que cuentan varias webs.", "en": "Each news page highlights four main stories: announcements, releases and what several sites report."}},
  {"type": "IMPROVED", "text": {"es": "En Steam ves el estado que tendrá cada juego antes de ponerlo, y puedes elegir otro.", "en": "On Steam you see the status each game will get before setting it, and you can pick another one."}},
  {"type": "IMPROVED", "text": {"es": "Solo te ofrecemos traer tus datos de otra web si aún no los has traído, y por separado: anime, manga, juegos…", "en": "We only offer to bring your data from another site if you haven’t yet, separately for anime, manga, games…"}},
  {"type": "IMPROVED", "text": {"es": "La cabecera de cada hobby ocupa una sola fila y lo tuyo queda más arriba. «Dejar de seguir» está en su menú ⋮.", "en": "Each hobby’s header takes a single row, so your things sit higher up. “Unfollow” is in its ⋮ menu."}},
  {"type": "FIXED", "text": {"es": "El enlace a Cardmarket de los productos sellados los busca como se llaman allí.", "en": "The Cardmarket link of sealed products now searches for the name they have there."}},
  {"type": "NEW", "text": {"es": "Gundam y Riftbound también enlazan a Cardmarket.", "en": "Gundam and Riftbound link to Cardmarket too."}}
]', true);
