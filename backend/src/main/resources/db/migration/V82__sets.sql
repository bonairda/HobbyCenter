-- Fase 27 · Coleccionar sets (ADR-116)

-- Sets de cartas: qué atributos del tipo de contenido hacen de set, número, rareza y grupo
ALTER TABLE content_types ADD COLUMN set_grouping jsonb;
UPDATE content_types
SET set_grouping = '{"key": "setCode", "name": "set", "number": "collectorNumber", "rarity": "rarity", "group": "game"}'
WHERE id = '01900000-0000-7000-8000-000000000902';

-- Las cartas de un set se buscan por tipo y edición: índice para el caso de las cartas
CREATE INDEX items_card_set_idx ON items (content_type_id, (coalesce(nullif(attributes ->> 'setCode', ''), attributes ->> 'set')))
    WHERE status = 'PUBLISHED' AND deleted_at IS NULL;

-- Sets propios: una lista marcada como set
ALTER TABLE user_lists ADD COLUMN is_set boolean NOT NULL DEFAULT false;

-- Sets que sigue cada persona (de cartas, series o sets propios, suyos o de otros)
CREATE TABLE set_follows
(
    user_id       uuid         NOT NULL,
    set_key       varchar(300) NOT NULL,
    hobby_id      uuid         NOT NULL,
    goal          boolean      NOT NULL DEFAULT false,
    goal_due      date,
    alert_on_sale boolean      NOT NULL DEFAULT false,
    completed_at  timestamptz,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, set_key)
);
CREATE INDEX set_follows_alert_idx ON set_follows (set_key) WHERE alert_on_sale;

-- Avisos
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('SET_COMPLETED', '{"es": "¡Set completo! {name}", "en": "Set complete! {name}"}',
        '{"es": "Ya tienes todo el set. ¿Vas a por otro?", "en": "You have the whole set. Going for another one?"}'),
       ('SET_ITEM_AVAILABLE', '{"es": "Se vende «{title}», que te falta de {set}", "en": "\"{title}\" is for sale and missing from {set}"}',
        '{"es": "Míralo antes de que vuele.", "en": "Take a look before it is gone."}');

-- Logros por completar sets
INSERT INTO achievements (id, code, hobby_id, name_i18n, description_i18n, icon, rule, points, sort_order)
VALUES (gen_random_uuid(), 'SET_COMPLETED_1', NULL, '{"es": "Primer set completo", "en": "First full set"}',
        '{"es": "Completa un set que sigas o uno tuyo.", "en": "Complete a set you follow or one of your own."}',
        'collections_bookmark', '{"metric": "SETS_COMPLETED", "threshold": 1}', 25, 90),
       (gen_random_uuid(), 'SET_COMPLETED_5', NULL, '{"es": "Completista", "en": "Completionist"}',
        '{"es": "Completa cinco sets.", "en": "Complete five sets."}',
        'workspace_premium', '{"metric": "SETS_COMPLETED", "threshold": 5}', 60, 91);

-- «Mis series» pasa a «Mis sets» (la ruta vieja redirige)
UPDATE menu_items
SET route = '/h/:hobby/sets', label_i18n = '{"es": "Mis sets", "en": "My sets"}', updated_at = now()
WHERE scope = 'HOBBY' AND route = '/h/:hobby/series';

-- En los hobbies de historias se siguen llamando series (sin pisar un texto ya cambiado a mano)
INSERT INTO hobby_menu_overrides (hobby_id, menu_item_id, visible, label_i18n, updated_at)
SELECT h.id, m.id, true, '{"es": "Mis series", "en": "My series"}', now()
FROM hobbies h
         JOIN menu_items m ON m.scope = 'HOBBY' AND m.route = '/h/:hobby/sets'
WHERE h.slug IN ('books', 'anime-manga', 'screen')
ON CONFLICT (hobby_id, menu_item_id) DO UPDATE SET label_i18n = EXCLUDED.label_i18n
WHERE hobby_menu_overrides.label_i18n IS NULL;

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.0', DATE '2026-12-14', '{"es": "Coleccionar sets", "en": "Collecting sets"}', '[
  {"type": "NEW", "text": {"es": "Sets de cartas a fondo: la lista numerada de cada set con su rareza, lo que te falta y tus repetidas.", "en": "Card sets in depth: the numbered checklist of each set with rarity, what you are missing and your duplicates."}},
  {"type": "NEW", "text": {"es": "Marca rápido lo que tienes: toca cada carta o escribe los números (1-20, 35) y se añaden a tu colección.", "en": "Mark what you own quickly: tap each card or type the numbers (1-20, 35) and they are added to your collection."}},
  {"type": "NEW", "text": {"es": "Explora todos los sets de un hobby, de cartas y series, y los sets que crea la comunidad.", "en": "Explore every set in a hobby, card sets and series, and the sets the community creates."}},
  {"type": "NEW", "text": {"es": "Crea tus propios sets con las cartas que quieras y sigue tu progreso.", "en": "Create your own sets with the cards you want and follow your progress."}},
  {"type": "NEW", "text": {"es": "Sets como objetivo: ponles fecha, recibe un aviso cuando se venda lo que te falta y logros al completarlos.", "en": "Sets as goals: give them a date, get a notice when something you are missing is for sale and achievements when you complete them."}},
  {"type": "IMPROVED", "text": {"es": "«Mis series» pasa a ser «Mis sets», con todo lo anterior.", "en": "\"My series\" becomes \"My sets\", with all of the above."}}
]'::jsonb, true);
