-- Posibles duplicados preparados en segundo plano, por hobby (ADR-192): compararlos todos al abrir la
-- pantalla tardaba más de medio minuto. La huella guarda lo que distingue a un item (título, fecha,
-- edición…): si cambia, se vuelve a comparar.
CREATE TABLE item_duplicates (
    item_id    uuid NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    other_id   uuid NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    similarity real NOT NULL,
    PRIMARY KEY (item_id, other_id),
    CHECK (item_id < other_id)
);
CREATE INDEX item_duplicates_other_idx ON item_duplicates (other_id);

CREATE TABLE item_duplicate_checks (
    item_id     uuid PRIMARY KEY REFERENCES items (id) ON DELETE CASCADE,
    fingerprint text NOT NULL
);

-- De qué hobby es lo reportado (null: perfiles, mensajes, listas de varios). Se apunta la primera vez
-- que se lee la cola, también para los que ya había.
ALTER TABLE reports ADD COLUMN hobby_id uuid;
ALTER TABLE reports ADD COLUMN hobby_known boolean NOT NULL DEFAULT false;
CREATE INDEX reports_hobby_unknown_idx ON reports (created_at) WHERE NOT hobby_known;
CREATE INDEX reports_hobby_idx ON reports (hobby_id, status, created_at);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.1', DATE '2026-12-20', '{"es": "Cada hobby por su lado y volver atrás desde cualquier sitio", "en": "Each hobby on its own, and go back from anywhere"}', '[
  {"type": "NEW", "text": {"es": "Una flecha arriba para volver atrás en todas las pantallas y un botón para subir arriba en las largas.", "en": "An arrow at the top to go back on every screen, and a button to return to the top of long ones."}},
  {"type": "IMPROVED", "text": {"es": "Tus listas, préstamos, intercambios, compras, propuestas, actividad, el mercado y el buscador enseñan un hobby cada vez, y recuerdan cuál.", "en": "Your lists, loans, trades, purchases, proposals, activity, the market and search show one hobby at a time, and remember which."}},
  {"type": "IMPROVED", "text": {"es": "Las pantallas vacías te llevan al siguiente paso con un botón.", "en": "Empty screens now have a button that takes you to the next step."}},
  {"type": "IMPROVED", "text": {"es": "En el móvil, los resultados de la búsqueda salen de dos en dos.", "en": "On mobile, search results are shown two per row."}}
]'::jsonb, true);
