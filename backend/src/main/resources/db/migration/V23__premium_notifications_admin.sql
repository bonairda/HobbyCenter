-- Fase 14 (cierre de pendientes): avisos propios de Premium y administración de planes y
-- suscripciones. Ver Documentacion/04-modelo-datos.md y ADR-052.

-- Textos de los avisos (editables en /admin/notifications). Marcador {date}: fecha (fin de la prueba).
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('PREMIUM_STARTED', '{"es": "¡Bienvenido a Premium!", "en": "Welcome to Premium!"}',
        '{"es": "Ya tienes todas las ventajas de Premium. Gracias por apoyar HobbyCenter.", "en": "All the Premium benefits are yours. Thanks for supporting HobbyCenter."}'),
       ('PREMIUM_TRIAL_ENDING', '{"es": "Tu prueba de Premium termina pronto", "en": "Your Premium trial ends soon"}',
        '{"es": "La prueba gratuita termina el {date}. Si no cancelas, se cobrará la suscripción.", "en": "The free trial ends on {date}. Unless you cancel, the subscription will be charged."}'),
       ('PREMIUM_PAYMENT_FAILED', '{"es": "No hemos podido cobrar Premium", "en": "We could not charge Premium"}',
        '{"es": "Revisa tu método de pago en Ajustes › Suscripción para no perder las ventajas.", "en": "Check your payment method in Settings › Subscription to keep the benefits."}'),
       ('PREMIUM_ENDED', '{"es": "Tu suscripción Premium ha terminado", "en": "Your Premium subscription has ended"}',
        '{"es": "Vuelves al plan gratuito; no se borra nada. Puedes volver a Premium cuando quieras.", "en": "You are back on the free plan; nothing is deleted. You can come back to Premium anytime."}');

-- Editar los límites y features de los planes desde administración
INSERT INTO permissions (code, description)
VALUES ('admin.billing.write', 'Editar los límites y features de los planes');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'admin.billing.write';

-- Menú
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Planes y suscripciones", "en": "Plans & subscriptions"}',
        'workspace_premium', '/admin/billing', NULL, 'admin.billing.read', 55);
