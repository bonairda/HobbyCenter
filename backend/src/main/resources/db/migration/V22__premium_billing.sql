-- Fase 14 · Premium y pagos. Ver Documentacion/04-modelo-datos.md#billing y ADR-051 / ADR-052.
-- Una sola suscripción de pago (PREMIUM, 4,99 €/mes o 49,99 €/año); PREMIUM_PLUS sigue inactivo.
-- El plan gratuito no cambia.

-- Plan Premium ------------------------------------------------------------------------------
UPDATE plans
SET active = true, price_monthly_cents = 499, price_yearly_cents = 4999, currency = 'EUR',
    name_i18n = '{"es": "Premium", "en": "Premium"}'
WHERE code = 'PREMIUM';

-- Ventajas nuevas (solo Premium)
INSERT INTO features (key, type, description)
VALUES ('dashboard.premium_themes', 'BOOLEAN', 'Temas premium para dashboards'),
       ('profile.supporter_badge', 'BOOLEAN', 'Insignia de apoyo en el perfil'),
       ('stats.advanced', 'BOOLEAN', 'Estadísticas avanzadas (gasto y valor de la colección)'),
       ('early_access', 'BOOLEAN', 'Acceso anticipado a hobbies y funciones en pruebas');

-- Límites de Premium (null = sin límite)
INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT p.id, f.id, true, v.limit_value
FROM plans p
         JOIN (VALUES ('collection.max_items', NULL::bigint),
                      ('lists.max_lists', NULL),
                      ('lists.max_items_per_list', NULL),
                      ('dashboard.max_dashboards', 30),
                      ('dashboard.share_template', NULL),
                      ('content.propose', NULL),
                      ('content.max_proposals_per_day', 100),
                      ('files.max_storage_mb', 10240),
                      ('collection.export_csv', NULL),
                      ('marketplace.sell', NULL),
                      ('marketplace.max_active_listings', 200),
                      ('community.create', NULL),
                      ('community.max_owned', 25),
                      ('dashboard.premium_themes', NULL),
                      ('profile.supporter_badge', NULL),
                      ('stats.advanced', NULL),
                      ('early_access', NULL)) AS v(key, limit_value) ON true
         JOIN features f ON f.key = v.key
WHERE p.code = 'PREMIUM';

-- Temas premium
INSERT INTO themes (id, code, name_i18n, tokens, required_feature)
VALUES (gen_random_uuid(), 'AURORA', '{"es": "Aurora", "en": "Aurora"}', '{"accent": "#00897b"}', 'dashboard.premium_themes'),
       (gen_random_uuid(), 'MIDNIGHT', '{"es": "Medianoche", "en": "Midnight"}', '{"accent": "#3949ab"}', 'dashboard.premium_themes'),
       (gen_random_uuid(), 'GOLD', '{"es": "Oro", "en": "Gold"}', '{"accent": "#b8860b"}', 'dashboard.premium_themes');

-- Fundadores de la beta: 3 meses de las ventajas de Premium a quien ya tiene cuenta
INSERT INTO user_entitlements (id, user_id, feature_id, enabled, limit_value, source, valid_from, valid_until, reason)
SELECT gen_random_uuid(), u.id, f.id, true, pf.limit_value, 'PROMOTION', now(), now() + interval '3 months',
       'Fundador de la beta: 3 meses de Premium'
FROM users u
         CROSS JOIN plans p
         JOIN plan_features pf ON pf.plan_id = p.id
         JOIN features f ON f.id = pf.feature_id
WHERE p.code = 'PREMIUM' AND u.deleted_at IS NULL AND u.status IN ('ACTIVE', 'PENDING_VERIFICATION')
  AND f.key IN ('collection.max_items', 'lists.max_lists', 'lists.max_items_per_list', 'dashboard.max_dashboards',
                'content.max_proposals_per_day', 'files.max_storage_mb', 'marketplace.max_active_listings',
                'community.max_owned', 'dashboard.premium_themes', 'profile.supporter_badge', 'stats.advanced',
                'early_access');

-- Billing (Stripe) -----------------------------------------------------------------------------
-- Cliente de Stripe de cada usuario y si ya disfrutó la prueba gratuita
CREATE TABLE billing_customers
(
    user_id            uuid PRIMARY KEY,
    stripe_customer_id varchar(100) NOT NULL UNIQUE,
    trial_used         boolean      NOT NULL DEFAULT false,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now()
);

-- Copia del estado de cada suscripción de Stripe (la fuente de verdad es Stripe)
CREATE TABLE billing_subscriptions
(
    id                   varchar(100) PRIMARY KEY, -- id de la suscripción en Stripe
    user_id              uuid         NOT NULL,
    stripe_customer_id   varchar(100) NOT NULL,
    status               varchar(30)  NOT NULL,     -- trialing, active, past_due, canceled, unpaid…
    billing_interval     varchar(10),               -- month, year
    current_period_end   timestamptz,
    cancel_at_period_end boolean      NOT NULL DEFAULT false,
    trial_end            timestamptz,
    created_at           timestamptz  NOT NULL DEFAULT now(),
    updated_at           timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX billing_subscriptions_user_idx ON billing_subscriptions (user_id, updated_at DESC);

-- Eventos de webhook ya procesados (idempotencia)
CREATE TABLE billing_events
(
    id          varchar(100) PRIMARY KEY, -- id del evento en Stripe
    type        varchar(100) NOT NULL,
    received_at timestamptz  NOT NULL DEFAULT now()
);

-- Menú (Documentacion/06 · Menú por defecto)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Premium", "en": "Premium"}', 'workspace_premium',
        '/premium', NULL, NULL, 18);
