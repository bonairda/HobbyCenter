-- Lo que salió al usar la aplicación entre cuatro personas (ADR-193).

-- Mercado: cada oferta y cada acuerdo dicen por cuántas unidades son. Lo de antes era siempre por todo
-- el anuncio.
ALTER TABLE marketplace_offers ADD COLUMN quantity int NOT NULL DEFAULT 1 CHECK (quantity >= 1);
UPDATE marketplace_offers o SET quantity = l.quantity FROM marketplace_listings l WHERE l.id = o.listing_id;
ALTER TABLE marketplace_transactions ADD COLUMN quantity int NOT NULL DEFAULT 1 CHECK (quantity >= 1);
UPDATE marketplace_transactions t SET quantity = l.quantity FROM marketplace_listings l WHERE l.id = t.listing_id;
-- En un intercambio también manda algo quien compra
ALTER TABLE marketplace_transactions ADD COLUMN buyer_shipped_at timestamptz;

-- Equipo de una tienda: se invita y la persona acepta
CREATE TABLE shop_invitations
(
    shop_id    uuid        NOT NULL REFERENCES shops (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL, -- usuario de Identity (sin FK, ADR-032)
    role       varchar(10) NOT NULL CHECK (role IN ('OWNER', 'MANAGER', 'STAFF')),
    invited_by uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (shop_id, user_id)
);
CREATE INDEX shop_invitations_user_idx ON shop_invitations (user_id);

-- Reportes: destripar algo también es un motivo
ALTER TABLE reports DROP CONSTRAINT IF EXISTS reports_reason_check;
ALTER TABLE reports ADD CONSTRAINT reports_reason_check
    CHECK (reason IN ('SPAM', 'ABUSE', 'SPOILER', 'WRONG_DATA', 'DUPLICATE', 'ILLEGAL', 'OTHER'));

-- Avisos: el asunto dice qué ha pasado (solo si nadie había cambiado la plantilla)
UPDATE notification_templates
SET title_i18n = '{"es": "{shop}: «{title}», {status}", "en": "{shop}: \"{title}\", {status}"}',
    body_i18n  = '{"es": "Tu pedido o reserva de «{title}» en {shop}: {status}. Ábrelo para ver los detalles o escribir.", "en": "Your order or reservation of \"{title}\" at {shop}: {status}. Open it to see the details or write."}'
WHERE code = 'SHOP_RESERVATION'
  AND title_i18n = '{"es": "Novedades de «{title}» en {shop}", "en": "News about \"{title}\" at {shop}"}'::jsonb;

INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('LOAN_RECEIVED', '{"es": "{actor} te ha prestado «{title}»", "en": "{actor} lent you \"{title}\""}',
        '{"es": "Lo tienes apuntado en Préstamos, en «Me han prestado».", "en": "It is in Loans, under \"Lent to me\"."}'),
       ('SHOP_INVITATION', '{"es": "{actor} te invita al equipo de {shop}", "en": "{actor} invites you to the team of {shop}"}',
        '{"es": "No formas parte del equipo hasta que aceptes. Ábrelo para responder.", "en": "You are not part of the team until you accept. Open it to reply."}'),
       ('REPORT_CLOSED', '{"es": "Hemos revisado tu reporte: {status}", "en": "We reviewed your report: {status}"}',
        '{"es": "Gracias por avisar: ayuda a cuidar la comunidad.", "en": "Thank you for letting us know: it helps us look after the community."}'),
       ('STAFF_REVIEW', '{"es": "Hay algo por revisar", "en": "There is something to review"}',
        '{"es": "Un reporte, una propuesta o una tienda espera al equipo.", "en": "A report, a proposal or a shop is waiting for the team."}');

-- Actividad: lo que una persona hace de golpe (añadir 12 cartas) es una sola novedad
ALTER TABLE activities ADD COLUMN group_id uuid REFERENCES activities (id);
CREATE INDEX activities_group_idx ON activities (group_id) WHERE group_id IS NOT NULL;
CREATE INDEX activities_head_idx ON activities (actor_id, id DESC) WHERE deleted_at IS NULL AND group_id IS NULL;
-- Lo que ya había se junta por horas; lo que tiene comentarios o reacciones se queda suelto
WITH loose AS (
  SELECT a.id, a.actor_id, a.verb, a.hobby_id, a.visibility, a.payload ->> 'status' AS status,
         date_trunc('hour', a.created_at) AS hour
  FROM activities a
  WHERE a.verb IN ('ADDED_TO_COLLECTION', 'ADDED_TO_WISHLIST', 'TRACKING_CHANGED') AND a.deleted_at IS NULL
    AND NOT EXISTS (SELECT 1 FROM activity_comments c WHERE c.activity_id = a.id)
    AND NOT EXISTS (SELECT 1 FROM activity_reactions r WHERE r.activity_id = a.id)
), heads AS (
  SELECT id, first_value(id) OVER (PARTITION BY actor_id, verb, hobby_id, visibility, status, hour ORDER BY id) AS head
  FROM loose
)
UPDATE activities a SET group_id = h.head FROM heads h WHERE h.id = a.id AND h.head <> a.id;

-- Cómo era lo reportado y de quién: si se borra, el reporte sigue diciendo de qué iba
ALTER TABLE reports ADD COLUMN target_label varchar(300);
ALTER TABLE reports ADD COLUMN target_author_id uuid;
