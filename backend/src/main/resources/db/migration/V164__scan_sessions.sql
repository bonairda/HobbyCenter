-- 0.35.0: abrir sobres con el escáner, su historial y verlo en directo (ADR-357, ADR-358); fotos de One Piece (ADR-356)

-- Cada vez que se escanean cartas seguidas: una tanda suelta o una apertura de sobres
CREATE TABLE scan_sessions
(
    -- Lo pone el móvil, con la primera carta
    id         uuid PRIMARY KEY,
    user_id    uuid        NOT NULL,
    hobby_id   uuid        NOT NULL,
    section    varchar(60),
    opening    boolean     NOT NULL,
    name       varchar(120),
    -- Lo que costaron los sobres, en euros
    cost_cents bigint CHECK (cost_cents >= 0),
    started_at timestamptz NOT NULL,
    last_at    timestamptz NOT NULL
);
CREATE INDEX idx_scan_sessions_user ON scan_sessions (user_id, hobby_id, last_at DESC);

-- Siguen aquí cuando la carta ya está revisada y su fila de card_scans se ha borrado
CREATE TABLE scan_session_cards
(
    -- El mismo id que en card_scans
    id          uuid PRIMARY KEY,
    session_id  uuid        NOT NULL REFERENCES scan_sessions (id) ON DELETE CASCADE,
    -- null: aún no se ha dicho cuál es
    item_id     uuid,
    pack        integer     NOT NULL DEFAULT 1,
    language    char(2),
    -- Lo que valía al salir, en euros
    value_cents bigint,
    created_at  timestamptz NOT NULL
);
CREATE INDEX idx_scan_session_cards_session ON scan_session_cards (session_id, created_at);
CREATE INDEX idx_scan_session_cards_item ON scan_session_cards (item_id) WHERE item_id IS NOT NULL;

-- One Piece se vuelve a sincronizar al arrancar: solo cambian las cartas cuya foto o número son otros
UPDATE integrations SET last_sync_at = NULL WHERE code = 'OPTCG';

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.35.0', DATE '2026-12-28', '{"es": "Abre sobres con el escáner", "en": "Open packs with the scanner"}', '[
  {"type": "NEW", "text": {"es": "Abrir sobres: el escáner lee sin parar mientras pasas las cartas, separadas por sobre y con lo que valen.", "en": "Open packs: the scanner keeps reading while you go through the cards, split by pack and with their value."}},
  {"type": "NEW", "text": {"es": "Historial de escaneos: qué salió en cada sobre, cuánto valía y cuánto vale ahora. Si apuntas lo que costó, ves si has ganado.", "en": "Scan history: what came out of each pack, what it was worth and what it is worth now. Add what you paid to see whether you came out ahead."}},
  {"type": "NEW", "text": {"es": "Escanea con el móvil y ve las cartas al momento en el ordenador, con la misma cuenta.", "en": "Scan with your phone and see the cards right away on your computer, with the same account."}},
  {"type": "FIXED", "text": {"es": "One Piece: las versiones manga, SP y de arte alternativo que llevaban el dibujo de la carta normal ya llevan el suyo, y más de cien promos tienen foto.", "en": "One Piece: manga, SP and alternate art versions that showed the regular card now show their own art, and over a hundred promos have a picture."}}
]', true);
