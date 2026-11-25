-- Fase 18: ayudas de IA para Premium (ADR-061 a ADR-064)

-- Configuración del proveedor (una sola fila; se edita en /admin/ai). Por defecto Claude Haiku 5.5,
-- sin clave: las ayudas no están disponibles hasta introducirla.
CREATE TABLE ai_settings
(
    id                    int PRIMARY KEY CHECK (id = 1),
    provider              varchar(30)   NOT NULL,
    base_url              varchar(300),
    model                 varchar(100)  NOT NULL,
    api_key               bytea,                         -- cifrada (INTEGRATION_ENCRYPTION_KEY)
    price_input_per_mtok  numeric(10, 4),                -- dólares por millón de tokens, para estimar el coste
    price_output_per_mtok numeric(10, 4),
    monthly_budget_usd    numeric(10, 2),                -- null = sin tope
    features              jsonb         NOT NULL DEFAULT '[]'::jsonb,
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    updated_by            uuid
);
INSERT INTO ai_settings (id, provider, model, price_input_per_mtok, price_output_per_mtok, monthly_budget_usd, features)
VALUES (1, 'ANTHROPIC', 'claude-haiku-5-5', 0.10, 0.50, 20.00, '["AUTOCOMPLETE", "NEWS_SUMMARY"]');

-- Registro de uso (límite diario por usuario, gasto del mes)
CREATE TABLE ai_usage
(
    id            uuid PRIMARY KEY,
    user_id       uuid,                                  -- null tras anonimizar la cuenta
    feature       varchar(30)    NOT NULL,
    input_tokens  bigint         NOT NULL,
    output_tokens bigint         NOT NULL,
    cost_usd      numeric(12, 6) NOT NULL,
    created_at    timestamptz    NOT NULL DEFAULT now()
);
CREATE INDEX ai_usage_user_idx ON ai_usage (user_id, created_at);
CREATE INDEX ai_usage_created_idx ON ai_usage (created_at);

-- Resúmenes de noticias ya generados, por idioma: {"es": ["punto", ...], "en": [...]}
ALTER TABLE news ADD COLUMN ai_summary_i18n jsonb;

-- Permisos del plan: las ayudas de IA solo en Premium; «Te puede interesar» (sin IA) en todos
INSERT INTO features (key, type, description)
VALUES ('ai.assist', 'BOOLEAN', 'Ayudas de IA: autocompletar fichas y resumir noticias'),
       ('ai.daily_requests', 'LIMIT', 'Peticiones de IA por día'),
       ('recommendations', 'BOOLEAN', 'Recomendaciones de items según colecciones parecidas');

INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT p.id, f.id, true, v.limit_value
FROM plans p
         JOIN (VALUES ('ai.assist', NULL::bigint), ('ai.daily_requests', 100), ('recommendations', NULL)) AS v(key, limit_value)
              ON true
         JOIN features f ON f.key = v.key
WHERE p.code = 'PREMIUM';

INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value)
SELECT p.id, f.id, true, NULL
FROM plans p
         JOIN features f ON f.key = 'recommendations'
WHERE p.code = 'FREE';

-- Administración
INSERT INTO permissions (code, description)
VALUES ('ai.manage', 'Configurar el proveedor de IA y ver su uso');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'ai.manage';

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Inteligencia artificial", "en": "Artificial intelligence"}',
        'auto_awesome', '/admin/ai', NULL, 'ai.manage', 57);

-- Novedades de la versión
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.18.0', '2026-11-25', '{"es": "Ayudas de IA", "en": "AI assistance"}', '[
  {"type": "NEW", "text": {"es": "Premium: rellena la ficha de un item con IA al proponerlo.", "en": "Premium: fill in an item''s details with AI when you propose it."}},
  {"type": "NEW", "text": {"es": "Premium: resume cualquier noticia en tu idioma con IA.", "en": "Premium: summarize any news story in your language with AI."}},
  {"type": "NEW", "text": {"es": "«Te puede interesar»: items que tienen coleccionistas con gustos parecidos a los tuyos.", "en": "“You might like”: items owned by collectors with tastes similar to yours."}},
  {"type": "IMPROVED", "text": {"es": "Al proponer un item, aviso si ya existe uno parecido.", "en": "When proposing an item, you are warned if a similar one already exists."}}
]', true);
