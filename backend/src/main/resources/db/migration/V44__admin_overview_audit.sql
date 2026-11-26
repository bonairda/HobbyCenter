-- Resumen del panel y consulta de la auditoría (ADR-072)
INSERT INTO permissions (code, description)
VALUES ('audit.read', 'Consultar el registro de auditoría');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'audit.read';

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Auditoría", "en": "Audit log"}',
        'policy', '/admin/audit', NULL, 'audit.read', 42);

-- Novedades
UPDATE releases
SET changes = changes || '[
  {"type": "NEW", "text": {"es": "Administración: resumen con lo que hay por atender (propuestas, reportes, disputas), señales de seguridad y cifras de actividad.", "en": "Admin: overview of what needs attention (proposals, reports, disputes), security signals and activity figures."}},
  {"type": "NEW", "text": {"es": "Administración: registro de auditoría consultable con filtros por acción, persona, objeto y fechas.", "en": "Admin: searchable audit log filtered by action, person, target and dates."}}
]'::jsonb
WHERE version = '0.18.1';
