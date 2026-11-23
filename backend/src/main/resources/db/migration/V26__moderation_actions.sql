-- Deuda técnica · Moderación: avisar y suspender al autor desde un reporte, ocultar items y
-- listas, reportar usuarios desde la UI (ver Documentacion/05-api-rest.md#moderation).

-- Textos de los avisos (editables en /admin/notifications). {reason}: nota de la resolución.
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('MODERATION_WARNING',
        '{"es": "Aviso de moderación sobre tu contenido", "en": "Moderation notice about your content"}',
        '{"es": "Hemos revisado un reporte y tu contenido no cumple las normas. Motivo: {reason}", "en": "We reviewed a report and your content breaks the rules. Reason: {reason}"}'),
       ('ACCOUNT_SUSPENDED',
        '{"es": "Tu cuenta de HobbyCenter se ha suspendido", "en": "Your HobbyCenter account has been suspended"}',
        '{"es": "Tras revisar un reporte, moderación ha suspendido tu cuenta. Motivo: {reason}. Si crees que es un error, responde a este email.", "en": "After reviewing a report, moderation suspended your account. Reason: {reason}. If you think this is a mistake, reply to this email."}');
