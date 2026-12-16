-- Importar el catálogo entero de una fuente (ADR-128): puede durar horas y se puede detener
ALTER TABLE integration_jobs ADD COLUMN heartbeat_at timestamptz;
UPDATE integration_jobs SET heartbeat_at = COALESCE(finished_at, started_at, created_at);
ALTER TABLE integration_jobs ADD COLUMN cancel_requested boolean NOT NULL DEFAULT false;
ALTER TABLE integration_jobs DROP CONSTRAINT integration_jobs_status_check;
ALTER TABLE integration_jobs ADD CONSTRAINT integration_jobs_status_check
    CHECK (status IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED'));

-- Título sin acentos ni signos, para leer cartas en catálogos de decenas de miles (ADR-127). De una
-- carta de dos caras («A // B»), la primera: es la que se enseña.
CREATE FUNCTION hc_title_words(title text) RETURNS text LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE AS $$
    SELECT trim(regexp_replace(public.hc_unaccent(lower(split_part(title, ' // ', 1))), '[^a-z0-9]+', ' ', 'g'))
$$;
CREATE INDEX items_title_words_idx ON items (hc_title_words(title)) WHERE deleted_at IS NULL;

-- Novedades de la 0.27.5: leer cartas enteras (ADR-127), importar una fuente entera (ADR-128) y Google en la app (ADR-129)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.5', DATE '2026-12-16', '{"es": "Escanear cartas, en serio", "en": "Card scanning, for real"}', '[
  {"type": "IMPROVED", "text": {"es": "Escanear una carta lee el nombre y, abajo, la colección, el número y el año, para dar con tu edición exacta aunque la carta esté en otro idioma. Si no está en el catálogo, la busca fuera.", "en": "Scanning a card reads its name and, at the bottom, the set, number and year, to find your exact printing even if the card is in another language. If it is not in the catalogue, it looks it up outside."}},
  {"type": "FIXED", "text": {"es": "El recuadro de la cámara marca exactamente lo que se lee.", "en": "The camera frame now marks exactly what is read."}},
  {"type": "FIXED", "text": {"es": "En la app Android, entrar o vincular la cuenta con Google vuelve a la app.", "en": "In the Android app, signing in or linking your account with Google comes back to the app."}}
]'::jsonb, true);
