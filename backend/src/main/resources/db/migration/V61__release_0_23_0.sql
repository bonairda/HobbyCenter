-- Cierre de la Fase 23 · Administración: novedades de 0.23.0 (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.23.0', DATE '2026-11-29', '{"es": "Un panel de administración renovado", "en": "A renewed admin panel"}', '[
  {"type": "IMPROVED", "text": {"es": "Los avisos de la cabecera tienen fechas y puedes cerrarlos cuando los hayas leído.", "en": "Header notices have dates and you can dismiss them once read."}},
  {"type": "NEW", "text": {"es": "Novedades y anuncios del equipo en tu bandeja; por email solo si lo activas en tus ajustes de notificaciones.", "en": "News and announcements from the team in your inbox; by email only if you turn it on in your notification settings."}},
  {"type": "SECURITY", "text": {"es": "Si alguien del equipo necesita ver tu cuenta para ayudarte, solo puede mirar, y te avisamos con el motivo.", "en": "If a team member needs to view your account to help you, they can only look, and we notify you with the reason."}},
  {"type": "IMPROVED", "text": {"es": "El equipo de HobbyCenter tiene herramientas nuevas para atender antes los reportes, las propuestas y el spam.", "en": "The HobbyCenter team has new tools to handle reports, proposals and spam faster."}}
]'::jsonb, true);
