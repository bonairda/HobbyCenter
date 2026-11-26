-- Fase 19 · Tiendas (ADR-075, ADR-076): tiendas gestionadas por sus miembros
CREATE TABLE shops
(
    id            uuid PRIMARY KEY,
    slug          varchar(60)  NOT NULL UNIQUE,
    name          varchar(80)  NOT NULL,
    description   varchar(2000),
    logo_file_id  uuid,
    city          varchar(80),
    address       varchar(200),
    country       varchar(2),
    website       varchar(300),
    phone         varchar(30),
    email         varchar(200),
    opening_hours varchar(500),
    verified      boolean      NOT NULL DEFAULT false,
    verified_at   timestamptz,
    status        varchar(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    created_by    uuid,
    updated_at    timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE shop_members
(
    shop_id    uuid        NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL, -- usuario de Identity (sin FK, ADR-032)
    role       varchar(10) NOT NULL CHECK (role IN ('OWNER', 'MANAGER', 'STAFF')),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (shop_id, user_id)
);
CREATE INDEX shop_members_user_idx ON shop_members (user_id);

-- Gestionar tiendas: de serie en todos los planes (ADR-075)
INSERT INTO features (key, type, description)
VALUES ('shop.manage', 'BOOLEAN', 'Crear y gestionar tiendas');
INSERT INTO plan_features (plan_id, feature_id, enabled)
SELECT p.id, f.id, true FROM plans p JOIN features f ON f.key = 'shop.manage';

-- Menú de tienda: nuevo scope SHOP con ':shop' (el slug de la tienda activa)
ALTER TABLE menu_items DROP CONSTRAINT menu_items_scope_check;
ALTER TABLE menu_items ADD CONSTRAINT menu_items_scope_check CHECK (scope IN ('MAIN', 'HOBBY', 'USER', 'ADMIN', 'SHOP'));
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Panel de la tienda", "en": "Shop dashboard"}', 'storefront', '/shop/:shop', NULL, NULL, 10),
       (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Datos de la tienda", "en": "Shop details"}', 'edit_note', '/shop/:shop/profile', NULL, NULL, 20),
       (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Equipo", "en": "Team"}', 'badge', '/shop/:shop/team', NULL, NULL, 30),
       (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Ver página pública", "en": "View public page"}', 'open_in_new', '/s/:shop', NULL, NULL, 40);

-- Novedades de la versión 0.19.0 (sin publicar hasta cerrar la fase)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.19.0', CURRENT_DATE, '{"es": "Tiendas", "en": "Shops"}', '[
  {"type": "NEW", "text": {"es": "Crea la página de tu tienda y gestiónala con tu equipo: propietarios, encargados y dependientes.", "en": "Create your shop page and run it with your team: owners, managers and staff."}},
  {"type": "NEW", "text": {"es": "Cambia entre tu cuenta y tus tiendas desde el menú de tu perfil.", "en": "Switch between your account and your shops from your profile menu."}}
]'::jsonb, false);
