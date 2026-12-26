-- 0.31.0 · Sorteos y anuncios principales y secundarios (ADR-323, ADR-324)

ALTER TABLE announcements
    ADD COLUMN placement   varchar(10) NOT NULL DEFAULT 'MAIN' CHECK (placement IN ('MAIN', 'SECONDARY')),
    ADD COLUMN dismissible boolean     NOT NULL DEFAULT true;

CREATE TABLE raffles
(
    id            uuid PRIMARY KEY,
    title_i18n    jsonb       NOT NULL,
    text_i18n     jsonb       NOT NULL DEFAULT '{}',
    terms_i18n    jsonb       NOT NULL DEFAULT '{}',
    image_file_id uuid,
    link          varchar(500),
    segments      jsonb       NOT NULL DEFAULT '[]',
    starts_at     timestamptz NOT NULL DEFAULT now(),
    ends_at       timestamptz NOT NULL,
    prizes        int         NOT NULL DEFAULT 1 CHECK (prizes BETWEEN 1 AND 100),
    popup         boolean     NOT NULL DEFAULT true,
    auto_draw     boolean     NOT NULL DEFAULT false,
    published     boolean     NOT NULL DEFAULT false,
    drawn_at      timestamptz,
    created_by    uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at)
);
CREATE INDEX raffles_published_idx ON raffles (ends_at) WHERE published;

CREATE TABLE raffle_entries
(
    raffle_id  uuid        NOT NULL REFERENCES raffles (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL,
    won        boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (raffle_id, user_id)
);
CREATE INDEX raffle_entries_user_idx ON raffle_entries (user_id);

-- A quién se le enseñó ya la ventana
CREATE TABLE raffle_views
(
    raffle_id uuid        NOT NULL REFERENCES raffles (id) ON DELETE CASCADE,
    user_id   uuid        NOT NULL,
    seen_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (raffle_id, user_id)
);
CREATE INDEX raffle_views_user_idx ON raffle_views (user_id);

-- Sorteos solo sale en el menú mientras hay alguno para quien mira (MenuCondition)
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, sort_order)
VALUES (gen_random_uuid(), 'MAIN', 'AUTHENTICATED', '{"es": "Sorteos", "en": "Raffles"}', 'redeem', '/raffles', 14);
INSERT INTO menu_items (id, parent_id, scope, audience, label_i18n, icon, route, required_permission, sort_order)
VALUES (gen_random_uuid(), '01900000-0000-7000-8000-00000000a007', 'ADMIN', 'AUTHENTICATED',
        '{"es": "Sorteos", "en": "Raffles"}', 'redeem', '/admin/raffles', 'notification.broadcast', 12);

INSERT INTO notification_templates (code, title_i18n, body_i18n) VALUES
('RAFFLE_WON', '{"es": "¡Te ha tocado! {raffle}", "en": "You won! {raffle}"}',
 '{"es": "Eres una de las personas ganadoras del sorteo. El equipo se pondrá en contacto contigo.", "en": "You are one of the winners of the raffle. The team will get in touch with you."}');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.31.0', DATE '2026-12-26', '{"es": "Sorteos", "en": "Raffles"}', '[
  {"type": "NEW", "text": {"es": "Sorteos: cuando haya uno para ti, lo verás al entrar y en el menú. Apuntarse es gratis.", "en": "Raffles: when there is one for you, you will see it when you open the app and in the menu. Joining is free."}},
  {"type": "IMPROVED", "text": {"es": "«Traer de mi colección» puede traer también lo que no tiene precio de compra, con lo que vale hoy.", "en": "“Bring from my collection” can also bring items without a purchase price, at today’s value."}},
  {"type": "IMPROVED", "text": {"es": "Todas las actividades se ven del mismo tamaño y, al pulsarlas, abren su detalle.", "en": "All activities now look the same size and open their details when tapped."}},
  {"type": "IMPROVED", "text": {"es": "Los campos de fecha abren el calendario al pulsarlos.", "en": "Date fields open the calendar when tapped."}},
  {"type": "FIXED", "text": {"es": "El porcentaje de un intercambio cuenta el dinero que te dan: si te pagan, es una venta.", "en": "The percentage of a trade counts the money you are given: if you get paid, it is a sale."}},
  {"type": "FIXED", "text": {"es": "Los miembros de una comunidad, los votos y las notas medias ya no se quedan cortos cuando mucha gente participa a la vez.", "en": "Community members, votes and average ratings no longer fall short when many people take part at once."}}
]', true);

-- Cifras que podían quedarse cortas con varias personas a la vez (ADR-325)
UPDATE communities c SET member_count = n.total
FROM (SELECT m.community_id, count(*) AS total FROM community_members m WHERE m.status = 'ACTIVE' GROUP BY 1) n
WHERE n.community_id = c.id AND c.member_count <> n.total;

UPDATE posts p SET score = n.total
FROM (SELECT v.post_id, sum(v.value) AS total FROM post_votes v GROUP BY 1) n
WHERE n.post_id = p.id AND p.score <> n.total;

UPDATE items i SET rating_avg = n.average, rating_count = n.total
FROM (SELECT r.item_id, round(avg(r.rating)::numeric, 2) AS average, count(*) AS total
      FROM item_reviews r WHERE r.deleted_at IS NULL GROUP BY 1) n
WHERE n.item_id = i.id AND (i.rating_count <> n.total OR i.rating_avg IS DISTINCT FROM n.average);
