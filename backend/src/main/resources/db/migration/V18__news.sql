-- Fase 11 · Noticias: fuentes RSS/Atom por hobby, noticias importadas y su relación con
-- items. Ver Documentacion/04-modelo-datos.md#news y ADR-048. Hobbies e items se
-- referencian sin FK (ADR-032).

CREATE TABLE news_sources
(
    id                     uuid PRIMARY KEY,
    name                   varchar(100)  NOT NULL,
    type                   varchar(10)   NOT NULL DEFAULT 'RSS' CHECK (type IN ('RSS')),
    url                    varchar(1000) NOT NULL,
    hobby_id               uuid          NOT NULL,
    language               varchar(5)    NOT NULL DEFAULT 'es',
    active                 boolean       NOT NULL DEFAULT true,
    fetch_interval_minutes int           NOT NULL DEFAULT 60 CHECK (fetch_interval_minutes BETWEEN 15 AND 1440),
    last_fetched_at        timestamptz,
    last_error             varchar(500),
    created_at             timestamptz   NOT NULL DEFAULT now(),
    updated_at             timestamptz   NOT NULL DEFAULT now(),
    created_by             uuid,
    updated_by             uuid,
    version                int           NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX news_sources_url_uk ON news_sources (hobby_id, url);

CREATE TABLE news
(
    id           uuid PRIMARY KEY, -- UUID v7
    source_id    uuid          NOT NULL REFERENCES news_sources (id) ON DELETE CASCADE,
    external_id  varchar(500)  NOT NULL,
    title        varchar(300)  NOT NULL,
    summary      varchar(1000),
    url          varchar(1000) NOT NULL,
    image_url    varchar(1000),
    hobby_id     uuid          NOT NULL,
    language     varchar(5)    NOT NULL,
    published_at timestamptz   NOT NULL,
    created_at   timestamptz   NOT NULL DEFAULT now(),
    hidden_at    timestamptz,
    CONSTRAINT news_source_external_uk UNIQUE (source_id, external_id)
);
-- Deduplicación entre fuentes: la misma URL solo una vez por hobby
CREATE UNIQUE INDEX news_hobby_url_uk ON news (hobby_id, url);
CREATE INDEX news_hobby_published_idx ON news (hobby_id, published_at DESC) WHERE hidden_at IS NULL;

CREATE TABLE news_items
(
    news_id uuid NOT NULL REFERENCES news (id) ON DELETE CASCADE,
    item_id uuid NOT NULL,
    PRIMARY KEY (news_id, item_id)
);
CREATE INDEX news_items_item_idx ON news_items (item_id);

-- Permiso para gestionar fuentes y ocultar noticias
INSERT INTO permissions (code, description)
VALUES ('news.manage', 'Gestionar fuentes de noticias y ocultar noticias');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'news.manage';

-- El módulo NEWS ya existe en código; Gaming lo activa
UPDATE modules SET available = true WHERE code = 'NEWS';
INSERT INTO hobby_modules (hobby_id, module_code, enabled, config)
VALUES ('01900000-0000-7000-8000-000000000701', 'NEWS', true, '{}')
ON CONFLICT DO NOTHING;

-- Widget «Noticias»: del hobby del dashboard o, en el global, de los hobbies que sigue el dueño
INSERT INTO widget_definitions (id, code, name_i18n, module_code, config_schema, default_w, default_h, min_w, min_h)
VALUES (gen_random_uuid(), 'NEWS', '{"es": "Noticias", "en": "News"}', 'NEWS',
        '{"limit": {"type": "integer", "min": 1, "max": 10, "default": 5}}', 6, 2, 4, 2);

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'ALL', '{"es": "Noticias", "en": "News"}', 'newspaper', '/h/:hobby/news', 'NEWS', NULL, 70),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Fuentes de noticias", "en": "News sources"}', 'rss_feed',
        '/admin/news-sources', NULL, 'news.manage', 45);
