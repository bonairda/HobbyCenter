-- Deuda técnica · Identity: textos editables de los emails de cuenta (antes en código).
-- Marcador {username}. Se editan en /admin/notifications (pestaña «Emails de cuenta»).
CREATE TABLE account_email_templates
(
    code         varchar(40) PRIMARY KEY,
    subject_i18n jsonb       NOT NULL,
    intro_i18n   jsonb       NOT NULL,
    button_i18n  jsonb       NOT NULL,
    outro_i18n   jsonb       NOT NULL,
    updated_at   timestamptz NOT NULL DEFAULT now(),
    updated_by   uuid
);

INSERT INTO account_email_templates (code, subject_i18n, intro_i18n, button_i18n, outro_i18n)
VALUES ('VERIFY_EMAIL',
        '{"es": "Confirma tu cuenta de HobbyCenter", "en": "Confirm your HobbyCenter account"}',
        '{"es": "Hola {username}, confirma tu email para activar tu cuenta:", "en": "Hi {username}, confirm your email to activate your account:"}',
        '{"es": "Confirmar email", "en": "Confirm email"}',
        '{"es": "El enlace caduca en 24 horas. Si no te has registrado, ignora este email.", "en": "The link expires in 24 hours. If you did not sign up, ignore this email."}'),
       ('PASSWORD_RESET',
        '{"es": "Restablece tu contraseña de HobbyCenter", "en": "Reset your HobbyCenter password"}',
        '{"es": "Hola {username}, usa este enlace para elegir una contraseña nueva:", "en": "Hi {username}, use this link to choose a new password:"}',
        '{"es": "Restablecer contraseña", "en": "Reset password"}',
        '{"es": "El enlace caduca en 1 hora. Si no lo has pedido, ignora este email.", "en": "The link expires in 1 hour. If you did not request it, ignore this email."}');
