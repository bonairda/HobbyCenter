-- 0.31.0 · Sorteos de tiendas y de personas con permiso (ADR-326)

-- Quién lo organiza: una tienda, una persona o, sin ninguna de las dos, el equipo de HobbyCenter
ALTER TABLE raffles
    ADD COLUMN shop_id  uuid,
    ADD COLUMN owner_id uuid,
    ADD CHECK (shop_id IS NULL OR owner_id IS NULL);
CREATE INDEX raffles_shop_idx ON raffles (shop_id) WHERE shop_id IS NOT NULL;
CREATE INDEX raffles_owner_idx ON raffles (owner_id) WHERE owner_id IS NOT NULL;

INSERT INTO features (key, type, description)
VALUES ('shop.raffles', 'BOOLEAN', 'Sorteos de sus tiendas verificadas'),
       ('raffles.create', 'BOOLEAN', 'Organizar sorteos a su nombre');

-- Las tiendas verificadas, con cualquier plan. A las personas se les da una a una, en su ficha.
INSERT INTO plan_features (plan_id, feature_id, enabled)
SELECT p.id, f.id, true FROM plans p JOIN features f ON f.key = 'shop.raffles';

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), 'SHOP', 'AUTHENTICATED', '{"es": "Sorteos", "en": "Raffles"}', 'redeem', '/shop/:shop/raffles', 27);

UPDATE notification_templates
SET body_i18n = '{"es": "Eres una de las personas ganadoras del sorteo. {host} se pondrá en contacto contigo.", "en": "You are one of the winners of the raffle. {host} will get in touch with you."}'
WHERE code = 'RAFFLE_WON';

UPDATE releases
SET changes = jsonb_insert(changes, '{1}', '{"type": "NEW", "text": {"es": "Las tiendas verificadas pueden organizar sus propios sorteos desde su panel.", "en": "Verified shops can run their own raffles from their dashboard."}}')
WHERE version = '0.31.0';
