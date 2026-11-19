-- Fase 4 · Content: catálogo de items (ver Documentacion/04-modelo-datos.md#content)
-- Las referencias a otros módulos (hobby, content type, categorías, tags, ficheros,
-- usuarios) no llevan FK: cada módulo es dueño de sus tablas (ADR-027, ADR-032).

CREATE EXTENSION IF NOT EXISTS unaccent;

-- unaccent() no es IMMUTABLE; este envoltorio permite usarlo en índices.
CREATE FUNCTION hc_unaccent(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
AS $$ SELECT public.unaccent('public.unaccent'::regdictionary, $1) $$;

CREATE TABLE items
(
    id              uuid PRIMARY KEY,
    hobby_id        uuid         NOT NULL, -- denormalizado del content type para filtrar
    content_type_id uuid         NOT NULL,
    schema_version  int          NOT NULL,
    title           varchar(300) NOT NULL,
    title_i18n      jsonb        NOT NULL DEFAULT '{}'::jsonb,
    slug            varchar(320) NOT NULL,
    description     text,
    attributes      jsonb        NOT NULL DEFAULT '{}'::jsonb,
    cover_file_id   uuid,
    release_date    date,
    origin          varchar(20)  NOT NULL CHECK (origin IN ('ADMIN', 'INTEGRATION', 'USER')),
    status          varchar(20)  NOT NULL CHECK (status IN ('PENDING_REVIEW', 'PUBLISHED', 'REJECTED', 'MERGED')),
    merged_into_id  uuid REFERENCES items (id),
    review_note     varchar(500), -- motivo del rechazo
    reviewed_by     uuid,
    reviewed_at     timestamptz,
    search_vector   tsvector     NOT NULL DEFAULT ''::tsvector, -- lo calcula la aplicación (atributos searchable)
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      uuid,
    updated_by      uuid,
    deleted_at      timestamptz,
    version         int          NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX items_slug_uk ON items (content_type_id, slug) WHERE deleted_at IS NULL;
CREATE INDEX items_catalog_idx ON items (hobby_id, content_type_id, status) WHERE deleted_at IS NULL;
CREATE INDEX items_status_idx ON items (status, created_at) WHERE deleted_at IS NULL;
CREATE INDEX items_created_by_idx ON items (created_by, created_at);
CREATE INDEX items_attributes_idx ON items USING gin (attributes jsonb_path_ops);
CREATE INDEX items_search_idx ON items USING gin (search_vector);
CREATE INDEX items_title_trgm_idx ON items USING gin (hc_unaccent(lower(title)) gin_trgm_ops);

CREATE TABLE item_categories
(
    item_id     uuid NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    category_id uuid NOT NULL,
    PRIMARY KEY (item_id, category_id)
);
CREATE INDEX item_categories_category_idx ON item_categories (category_id);

CREATE TABLE item_tags
(
    item_id uuid NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    tag_id  uuid NOT NULL,
    PRIMARY KEY (item_id, tag_id)
);
CREATE INDEX item_tags_tag_idx ON item_tags (tag_id);

CREATE TABLE item_images
(
    id         uuid PRIMARY KEY,
    item_id    uuid        NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    file_id    uuid        NOT NULL,
    sort_order int         NOT NULL DEFAULT 0,
    kind       varchar(20) NOT NULL CHECK (kind IN ('COVER', 'SCREENSHOT', 'ART', 'PHOTO'))
);
CREATE INDEX item_images_item_idx ON item_images (item_id, sort_order);

CREATE TABLE item_relations
(
    id             uuid PRIMARY KEY,
    source_item_id uuid        NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    target_item_id uuid        NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    relation_type  varchar(20) NOT NULL CHECK (relation_type IN ('PART_OF', 'EXPANSION_OF', 'SEQUEL_OF', 'VARIANT_OF', 'CONTAINS', 'ADAPTATION_OF')),
    sort_order     int         NOT NULL DEFAULT 0,
    metadata       jsonb       NOT NULL DEFAULT '{}'::jsonb,
    created_at     timestamptz NOT NULL DEFAULT now(),
    CHECK (source_item_id <> target_item_id),
    UNIQUE (source_item_id, target_item_id, relation_type)
);
CREATE INDEX item_relations_target_idx ON item_relations (target_item_id);

-- Permisos de contenido
INSERT INTO permissions (code, description)
VALUES ('content.item.write', 'Crear, editar y borrar items del catálogo'),
       ('content.item.moderate', 'Revisar propuestas de items: publicar, rechazar, fusionar');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'MODERATOR' AND p.code IN ('content.item.moderate');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code IN ('content.item.write', 'content.item.moderate');

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'ALL', '{"es": "Buscar", "en": "Search"}', 'search', '/search', NULL, 30),
       (gen_random_uuid(), 'HOBBY', 'ALL', '{"es": "Catálogo", "en": "Catalog"}', 'grid_view', '/h/:hobby/catalog', NULL, 20),
       (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mis propuestas", "en": "My proposals"}', 'rate_review', '/proposals', NULL, 15),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Catálogo", "en": "Catalog"}', 'inventory_2', '/admin/items', 'content.item.write', 25),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Revisión de items", "en": "Item review"}', 'rule', '/admin/items/pending', 'content.item.moderate', 26);

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_feature, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'AUTHENTICATED', '{"es": "Proponer item", "en": "Propose item"}', 'add_circle', '/h/:hobby/items/new', 'content.propose', 90);
