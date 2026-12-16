-- ADR-133: cuenta de Steam de cada persona (juegos, horas y logros)

-- Clave de la API de Steam, una para todo el servidor
CREATE TABLE steam_settings
(
    id         int PRIMARY KEY CHECK (id = 1),
    api_key    bytea, -- cifrada (INTEGRATION_ENCRYPTION_KEY)
    updated_at timestamptz,
    updated_by uuid
);
INSERT INTO steam_settings (id) VALUES (1);

CREATE TABLE steam_accounts
(
    user_id        uuid PRIMARY KEY,
    steam_id       varchar(20)  NOT NULL UNIQUE,
    name           varchar(200) NOT NULL,
    profile_url    varchar(500),
    linked_at      timestamptz  NOT NULL,
    auto_add_since timestamptz,           -- los juegos vistos desde entonces se añaden solos; null = no
    next_sync_at   timestamptz  NOT NULL,
    last_sync_at   timestamptz,           -- última que terminó
    heartbeat_at   timestamptz,           -- actualización en marcha
    phase          varchar(20),
    phase_done     int          NOT NULL DEFAULT 0,
    phase_total    int          NOT NULL DEFAULT 0,
    last_error     varchar(60)
);
CREATE INDEX steam_accounts_next_sync_idx ON steam_accounts (next_sync_at);

-- Lo que es igual para todos: qué item es cada juego y cómo se llaman sus logros
CREATE TABLE steam_apps
(
    app_id       varchar(12) PRIMARY KEY,
    item_id      uuid,
    checked_at   timestamptz,             -- última vez que se buscó en el catálogo
    achievements text                     -- JSON: [{"id", "name": {"es","en"}, "description": {"es","en"}}]
);
CREATE INDEX steam_apps_item_idx ON steam_apps (item_id);

CREATE TABLE steam_games
(
    user_id              uuid         NOT NULL REFERENCES steam_accounts (user_id) ON DELETE CASCADE,
    app_id               varchar(12)  NOT NULL REFERENCES steam_apps (app_id),
    name                 varchar(300) NOT NULL,
    minutes              int          NOT NULL DEFAULT 0,
    minutes_2weeks       int          NOT NULL DEFAULT 0,
    last_played_at       timestamptz,
    first_seen_at        timestamptz  NOT NULL,
    auto_added           boolean      NOT NULL DEFAULT false, -- ya se añadió solo: si lo quita, no vuelve
    unlocked             text,            -- JSON: {"id del logro": segundos (0 = sin fecha)}
    unlocked_count       int          NOT NULL DEFAULT 0,
    achievement_count    int          NOT NULL DEFAULT 0,
    achievements_minutes int,             -- minutos jugados cuando se pidieron los logros; null = nunca
    PRIMARY KEY (user_id, app_id)
);

-- Minutos jugados cada día, desde que se vinculó la cuenta (Steam solo da totales)
CREATE TABLE steam_playtime
(
    user_id uuid        NOT NULL REFERENCES steam_accounts (user_id) ON DELETE CASCADE,
    app_id  varchar(12) NOT NULL,
    day     date        NOT NULL,
    minutes int         NOT NULL,
    PRIMARY KEY (user_id, day, app_id)
);

INSERT INTO menu_items (id, parent_id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f51', 'USER', 'AUTHENTICATED',
        '{"es": "Steam", "en": "Steam"}', 'sports_esports', '/steam', 25);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.8', DATE '2026-12-16', '{"es": "Tus juegos de Steam", "en": "Your Steam games"}', '[
  {"type": "NEW", "text": {"es": "Vincula tu cuenta de Steam y trae tus juegos a la colección, revisando antes la lista.", "en": "Link your Steam account and bring your games to your collection, checking the list first."}},
  {"type": "NEW", "text": {"es": "Horas jugadas, logros y estadísticas de cada juego, que se actualizan solos cada día. Solo los ves tú.", "en": "Hours played, achievements and stats for each game, updated daily on their own. Only you can see them."}}
]'::jsonb, true);
