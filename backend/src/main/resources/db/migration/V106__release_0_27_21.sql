-- 0.27.21 (ADR-173): la portada de una expansión es su carta más cara, sin preferir las SAR.
-- Si alguien eligió otra rareza en la administración, se respeta.
UPDATE content_types
SET set_grouping = set_grouping - 'cover' - 'coverValue'
WHERE id = '01900000-0000-7000-8000-000000000902'
  AND set_grouping ->> 'coverValue' = 'Special illustration rare';

-- La portada que elige la administración; sin ella, la más cara. set_value es el valor del atributo de
-- set (set_grouping.key). Si la carta deja de estar publicada o cambia de expansión, no cuenta.
CREATE TABLE set_covers (
    content_type_id uuid NOT NULL REFERENCES content_types (id) ON DELETE CASCADE,
    set_value       text NOT NULL,
    item_id         uuid NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    chosen_at       timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (content_type_id, set_value)
);
CREATE INDEX ix_set_covers_item ON set_covers (item_id);

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.21', DATE '2026-12-19', '{"es": "La carta más cara, en portada", "en": "The most expensive card on the cover"}', '[
  {"type": "IMPROVED", "text": {"es": "La portada de cada expansión es su carta más cara, sea cual sea su rareza, salvo que el equipo elija otra.", "en": "The cover of each expansion is its most expensive card, whatever its rarity, unless the team picks another one."}},
  {"type": "NEW", "text": {"es": "Tus cartas valen lo que dice Cardmarket: el valor de tu colección ya las cuenta.", "en": "Your cards are worth what Cardmarket says: the value of your collection now counts them."}},
  {"type": "NEW", "text": {"es": "Para anunciar algo, elígelo directamente de tu colección: te decimos cuánto vale para ponerle precio.", "en": "To list something, pick it straight from your collection: we tell you what it is worth to set a price."}},
  {"type": "NEW", "text": {"es": "Busca y añade a una lista sin salir de ella.", "en": "Search and add to a list without leaving it."}},
  {"type": "IMPROVED", "text": {"es": "Cada comunidad enseña de qué se está hablando y tiene «Nuevo tema» a mano.", "en": "Each community shows what people are talking about, with “New topic” at hand."}},
  {"type": "IMPROVED", "text": {"es": "El inicio puede enseñar todo lo que tienes en curso, sea juego, serie o manga, y deja menos huecos.", "en": "Home can show everything you have in progress, be it a game, a series or a manga, with fewer gaps."}},
  {"type": "IMPROVED", "text": {"es": "Perfil, actividad, avisos y mensajes aprovechan toda la pantalla, y el escáner se abre leyendo cartas donde las hay.", "en": "Profile, activity, notifications and messages use the whole screen, and the scanner opens ready for cards where there are cards."}},
  {"type": "FIXED", "text": {"es": "Lo que aún no ha salido no se puede valorar, y «Tu año» te explica qué entradas del diario no cuenta.", "en": "What is not out yet cannot be reviewed, and “Your year” explains which journal entries it leaves out."}}
]'::jsonb, true);
