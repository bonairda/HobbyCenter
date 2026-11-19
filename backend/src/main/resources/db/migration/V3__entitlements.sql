-- Fase 2 · Entitlements (Documentacion/04-modelo-datos.md#entitlements, ADR-006, ADR-014)

CREATE TABLE plans
(
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code                varchar(30) NOT NULL UNIQUE,
    name_i18n           jsonb       NOT NULL DEFAULT '{}'::jsonb,
    price_monthly_cents int,
    price_yearly_cents  int,
    currency            char(3),
    active              boolean     NOT NULL DEFAULT false
);

CREATE TABLE features
(
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    key         varchar(100) NOT NULL UNIQUE,
    type        varchar(10)  NOT NULL CHECK (type IN ('BOOLEAN', 'LIMIT')),
    description varchar(255)
);

CREATE TABLE plan_features
(
    plan_id     uuid    NOT NULL REFERENCES plans (id),
    feature_id  uuid    NOT NULL REFERENCES features (id),
    enabled     boolean NOT NULL DEFAULT true,
    limit_value bigint, -- null = ilimitado (solo features LIMIT)
    PRIMARY KEY (plan_id, feature_id)
);

CREATE TABLE user_subscriptions
(
    id                       uuid PRIMARY KEY,
    user_id                  uuid        NOT NULL,
    plan_id                  uuid        NOT NULL REFERENCES plans (id),
    status                   varchar(20) NOT NULL CHECK (status IN ('ACTIVE', 'CANCELLED', 'EXPIRED', 'PAST_DUE')),
    started_at               timestamptz NOT NULL DEFAULT now(),
    ends_at                  timestamptz,
    provider                 varchar(20),
    provider_subscription_id varchar(100),
    provider_customer_id     varchar(100),
    created_at               timestamptz NOT NULL DEFAULT now(),
    updated_at               timestamptz NOT NULL DEFAULT now(),
    created_by               uuid,
    updated_by               uuid
);
CREATE UNIQUE INDEX user_subscriptions_active_uk ON user_subscriptions (user_id) WHERE status = 'ACTIVE';

-- Solo concesiones manuales y promociones. Lo que aporta el plan se calcula desde plan_features.
CREATE TABLE user_entitlements
(
    id          uuid PRIMARY KEY,
    user_id     uuid        NOT NULL,
    feature_id  uuid        NOT NULL REFERENCES features (id),
    enabled     boolean     NOT NULL DEFAULT true,
    limit_value bigint,
    source      varchar(20) NOT NULL CHECK (source IN ('GRANT', 'PROMOTION')),
    valid_from  timestamptz NOT NULL DEFAULT now(),
    valid_until timestamptz,
    reason      varchar(255),
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid
);
CREATE INDEX user_entitlements_user_idx ON user_entitlements (user_id);

-- Seed ADR-014 ----------------------------------------------------------------

INSERT INTO plans (code, name_i18n, active)
VALUES ('FREE', '{"es": "Gratis", "en": "Free"}', true),
       ('PREMIUM', '{"es": "Premium", "en": "Premium"}', false),
       ('PREMIUM_PLUS', '{"es": "Premium Plus", "en": "Premium Plus"}', false);

INSERT INTO features (key, type, description)
VALUES ('collection.max_items', 'LIMIT', 'Máximo de items en colección'),
       ('lists.max_lists', 'LIMIT', 'Máximo de listas personalizadas'),
       ('lists.max_items_per_list', 'LIMIT', 'Máximo de items por lista'),
       ('dashboard.max_dashboards', 'LIMIT', 'Máximo de dashboards'),
       ('dashboard.share_template', 'BOOLEAN', 'Publicar dashboards como plantilla'),
       ('content.propose', 'BOOLEAN', 'Proponer items al catálogo'),
       ('content.max_proposals_per_day', 'LIMIT', 'Propuestas de items por día'),
       ('files.max_storage_mb', 'LIMIT', 'Almacenamiento de ficheros (MB)'),
       ('collection.export_csv', 'BOOLEAN', 'Exportar colección a CSV'),
       ('marketplace.sell', 'BOOLEAN', 'Vender en el marketplace'),
       ('marketplace.max_active_listings', 'LIMIT', 'Anuncios activos en el marketplace');

INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT p.id, f.id, true, v.limit_value
FROM plans p
         JOIN (VALUES ('collection.max_items', 5000),
                      ('lists.max_lists', 10),
                      ('lists.max_items_per_list', 500),
                      ('dashboard.max_dashboards', 3),
                      ('dashboard.share_template', NULL),
                      ('content.propose', NULL),
                      ('content.max_proposals_per_day', 20),
                      ('files.max_storage_mb', 500),
                      ('collection.export_csv', NULL),
                      ('marketplace.sell', NULL),
                      ('marketplace.max_active_listings', 20)) AS v(key, limit_value) ON true
         JOIN features f ON f.key = v.key
WHERE p.code = 'FREE';
