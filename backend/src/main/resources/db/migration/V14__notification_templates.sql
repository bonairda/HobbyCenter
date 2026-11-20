-- Fase 9 (cierre de deuda): textos de email y push configurables y administración de
-- canales. Ver Documentacion/04-modelo-datos.md y ADR-045.
-- Marcadores: {actor} (quien provoca el aviso), {title} (título del item),
-- {reason} (motivo de un rechazo), {count} (número de avisos del resumen).

CREATE TABLE notification_templates
(
    code       varchar(60) PRIMARY KEY, -- tipo de notificación o DIGEST
    title_i18n jsonb       NOT NULL,    -- asunto del email y título del push
    body_i18n  jsonb       NOT NULL,    -- texto del email y del push
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid
);

INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('NEW_FOLLOWER', '{"es": "{actor} empezó a seguirte", "en": "{actor} started following you"}',
        '{"es": "Abre HobbyCenter para ver su perfil.", "en": "Open HobbyCenter to see their profile."}'),
       ('FRIEND_REQUEST', '{"es": "{actor} quiere ser tu amigo", "en": "{actor} wants to be your friend"}',
        '{"es": "Acepta o rechaza la solicitud en HobbyCenter.", "en": "Accept or decline the request on HobbyCenter."}'),
       ('FRIEND_ACCEPTED', '{"es": "{actor} aceptó tu solicitud de amistad", "en": "{actor} accepted your friend request"}',
        '{"es": "Ya sois amigos en HobbyCenter.", "en": "You are now friends on HobbyCenter."}'),
       ('ACTIVITY_COMMENT', '{"es": "{actor} comentó tu actividad", "en": "{actor} commented on your activity"}',
        '{"es": "Abre HobbyCenter para leerlo.", "en": "Open HobbyCenter to read it."}'),
       ('ACTIVITY_REACTION', '{"es": "{actor} reaccionó a tu actividad", "en": "{actor} reacted to your activity"}',
        '{"es": "Abre HobbyCenter para verlo.", "en": "Open HobbyCenter to see it."}'),
       ('MENTION', '{"es": "{actor} te mencionó en un comentario", "en": "{actor} mentioned you in a comment"}',
        '{"es": "Abre HobbyCenter para leerlo.", "en": "Open HobbyCenter to read it."}'),
       ('PROPOSAL_PUBLISHED', '{"es": "Tu propuesta «{title}» se ha publicado", "en": "Your proposal \"{title}\" was published"}',
        '{"es": "Gracias por ayudar a completar el catálogo.", "en": "Thanks for helping complete the catalog."}'),
       ('PROPOSAL_REJECTED', '{"es": "Tu propuesta «{title}» se ha rechazado", "en": "Your proposal \"{title}\" was rejected"}',
        '{"es": "Motivo: {reason}", "en": "Reason: {reason}"}'),
       ('DIGEST', '{"es": "Tienes {count} notificaciones sin leer en HobbyCenter", "en": "You have {count} unread notifications on HobbyCenter"}',
        '{"es": "Esto es lo que te has perdido:", "en": "Here is what you missed:"}');

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Notificaciones", "en": "Notifications"}', 'notifications',
        '/admin/notifications', NULL, 'config.read', 38);
