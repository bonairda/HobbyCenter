-- Cierre de la Fase 22 · Comunidad segura: novedades y publicación de 0.22.0 (ADR-060)
UPDATE releases
SET changes = changes || '[
  {"type": "IMPROVED", "text": {"es": "Más accesible: enlace para saltar al contenido y nombres claros en botones y filtros para lectores de pantalla.", "en": "More accessible: a skip-to-content link and clear names on buttons and filters for screen readers."}},
  {"type": "IMPROVED", "text": {"es": "Si el equipo te da Premium, en tu suscripción ves hasta cuándo dura.", "en": "If the team gives you Premium, your subscription shows when it ends."}}
]'::jsonb,
    published = true, released_on = DATE '2026-11-29'
WHERE version = '0.22.0';
