-- ADR-131: las cartas de Pokémon vienen de TCGdex. Pokémon TCG API falla en la mitad de las peticiones
-- y sus ids no coinciden, así que sus referencias no sirven (los items importados se quedan).
DELETE FROM external_references WHERE integration_id = (SELECT id FROM integrations WHERE code = 'POKEMONTCG');
UPDATE integrations
SET code = 'TCGDEX',
    connector = 'TCGDEX',
    name = 'TCGdex (Pokémon)',
    last_sync_at = NULL,
    mapping = '{"rarities": {"Common": "COMMON", "Uncommon": "UNCOMMON", "Rare": "RARE", "Promo": "SPECIAL",
                             "Classic Collection": "SPECIAL", "LEGEND": "RARE", "Full Art Trainer": "RARE"}}'
WHERE code = 'POKEMONTCG';

-- «En curso» es un solo estado en los tableros de todos los hobbies (ADR-132)
UPDATE dashboard_widgets w
SET config = jsonb_set(w.config, '{status}', CASE
        WHEN w.config ->> 'status' IN ('PLAYING', 'READING', 'WATCHING', 'BUILDING', 'PAINTING') THEN '"IN_PROGRESS"'::jsonb
        ELSE '"PLANNED"'::jsonb END)
FROM dashboards d
WHERE d.id = w.dashboard_id AND d.hobby_id IS NULL
  AND w.config ->> 'status' IN ('PLAYING', 'READING', 'WATCHING', 'BUILDING', 'PAINTING', 'BACKLOG', 'UNBUILT', 'SEALED');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.7', DATE '2026-12-16', '{"es": "Pokémon en español y menú más corto", "en": "Pokémon cards and a shorter menu"}', '[
  {"type": "IMPROVED", "text": {"es": "Las cartas de Pokémon vienen de otra fuente, TCGdex, que no se corta y trae también los nombres en español.", "en": "Pokémon cards now come from another source, TCGdex, which does not drop out and also has the Spanish names."}},
  {"type": "IMPROVED", "text": {"es": "En el menú, los juegos de cartas salen plegados: se abren con la flecha.", "en": "In the menu, card games are collapsed: open them with the arrow."}},
  {"type": "FIXED", "text": {"es": "Entrar o vincular la cuenta con Google ya no acaba en «Página no encontrada».", "en": "Signing in or linking your account with Google no longer ends in “Page not found”."}},
  {"type": "FIXED", "text": {"es": "«En curso» reúne lo que cada hobby llama a su manera (jugando, leyendo, viendo, montando…): en los tableros de todos los hobbies ya no sale repetido ni se queda nada fuera.", "en": "“In progress” now gathers what each hobby calls its own way (playing, reading, watching, building…): boards for all hobbies no longer repeat it or leave anything out."}}
]'::jsonb, true);
