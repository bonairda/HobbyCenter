-- Mejoras de experiencia tras la Fase 18 (versión 0.18.1; ADR-065 a ADR-067)

-- Menú de cada hobby independiente: ocultar, renombrar u ordenar una entrada solo en ese hobby
CREATE TABLE hobby_menu_overrides
(
    hobby_id     uuid        NOT NULL REFERENCES hobbies (id) ON DELETE CASCADE,
    menu_item_id uuid        NOT NULL REFERENCES menu_items (id) ON DELETE CASCADE,
    visible      boolean     NOT NULL DEFAULT true,
    label_i18n   jsonb,      -- null = el texto de la entrada
    sort_order   int,        -- null = el orden de la entrada
    updated_at   timestamptz NOT NULL DEFAULT now(),
    updated_by   uuid,
    PRIMARY KEY (hobby_id, menu_item_id)
);

-- El anime se sigue (viendo, completado…) pero no se colecciona ni se vende; el manga sí
UPDATE content_types SET is_collectible = false
WHERE code = 'ANIME' AND hobby_id = (SELECT id FROM hobbies WHERE slug = 'anime-manga');

-- Disputas del mercado: cómo y quién las cerró
ALTER TABLE marketplace_transactions
    ADD COLUMN resolution      varchar(30)
        CHECK (resolution IN ('BUYER_CONFIRMED', 'SELLER_REFUNDED', 'MODERATOR_SELLER', 'MODERATOR_BUYER')),
    ADD COLUMN resolution_note varchar(1000),
    ADD COLUMN resolved_at     timestamptz,
    ADD COLUMN resolved_by     uuid;
CREATE INDEX marketplace_transactions_disputed_idx ON marketplace_transactions (disputed_at) WHERE status = 'DISPUTED';

INSERT INTO permissions (code, description)
VALUES ('marketplace.dispute.resolve', 'Resolver disputas del mercado');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('MODERATOR', 'ADMIN', 'SUPER_ADMIN') AND p.code = 'marketplace.dispute.resolve';

-- Fuentes configurables desde administración: conector que atiende cada integración
ALTER TABLE integrations ADD COLUMN connector varchar(30);
UPDATE integrations SET connector = code;
ALTER TABLE integrations ALTER COLUMN connector SET NOT NULL;

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Disputas del mercado", "en": "Marketplace disputes"}',
        'gavel', '/admin/disputes', NULL, 'marketplace.dispute.resolve', 28);

-- Novedades
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.18.1', '2026-11-25', '{"es": "Más tuya", "en": "More yours"}', '[
  {"type": "NEW", "text": {"es": "Personaliza la apariencia: color, esquinas y densidad.", "en": "Personalize the look: color, corners and density."}},
  {"type": "NEW", "text": {"es": "Inicio con tu dashboard fijo o con tus dashboards rotando solos.", "en": "Home with a pinned dashboard or your dashboards rotating automatically."}},
  {"type": "NEW", "text": {"es": "Las disputas del mercado se pueden cerrar: entre comprador y vendedor o con moderación.", "en": "Marketplace disputes can be closed: between buyer and seller or by moderators."}},
  {"type": "IMPROVED", "text": {"es": "Menú lateral plegable y menú propio para cada hobby.", "en": "Collapsible side menu and its own menu for each hobby."}},
  {"type": "IMPROVED", "text": {"es": "Los filtros solo muestran lo que hay (o lo que tienes).", "en": "Filters only show what exists (or what you own)."}},
  {"type": "IMPROVED", "text": {"es": "Con varias fuentes externas, primero eliges la fuente y luego buscas.", "en": "With several external sources, you first pick one and then search."}},
  {"type": "FIXED", "text": {"es": "Las importaciones grandes se quedaban sin imágenes.", "en": "Large imports were left without images."}},
  {"type": "FIXED", "text": {"es": "Las cartas de Pokémon nuevas no traían imagen.", "en": "New Pokémon cards came without an image."}}
]', true);
