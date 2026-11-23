-- Deuda técnica · Dashboard: las plantillas que comparten los usuarios se revisan antes de
-- publicarse. reviewed_at null = pendiente de revisión (no la ve nadie más que su autor).
ALTER TABLE dashboard_templates ADD COLUMN reviewed_at timestamptz;
UPDATE dashboard_templates SET reviewed_at = created_at;
