-- Limpieza de los datos que dejan los E2E en la base LOCAL (ADR-109). No borra filas: las retira
-- (borrado lógico, suspensión o cancelación) para no romper relaciones. Solo toca lo que tiene más de
-- una hora, para no estorbar a unos E2E en marcha. Las cuentas de los E2E son @example.com
-- (e2e/support.ts); la de administración de los E2E (@hobbycenter.test) no se toca.
BEGIN;

CREATE TEMP TABLE e2e_users ON COMMIT DROP AS
SELECT id FROM users
WHERE email LIKE '%@example.com' AND deleted_at IS NULL AND created_at < now() - interval '1 hour';

-- Tiendas de cuentas de prueba: fuera del directorio y de «En tiendas»
UPDATE shops SET status = 'SUSPENDED', updated_at = now()
WHERE status = 'ACTIVE' AND created_by IN (SELECT id FROM e2e_users);

-- Anuncios del mercado
UPDATE marketplace_listings SET status = 'CANCELLED', updated_at = now()
WHERE status IN ('ACTIVE', 'RESERVED') AND seller_id IN (SELECT id FROM e2e_users);

-- Comunidades y listas
UPDATE communities SET deleted_at = now()
WHERE deleted_at IS NULL AND created_by IN (SELECT id FROM e2e_users);
UPDATE user_lists SET deleted_at = now()
WHERE deleted_at IS NULL AND user_id IN (SELECT id FROM e2e_users);

-- Items que crea la preparación de los E2E y las pruebas
UPDATE items SET deleted_at = now()
WHERE deleted_at IS NULL AND created_at < now() - interval '1 hour'
  AND title ~ '^(Juego E2E|Expansión E2E) ';

-- Hobbies en borrador que crea el E2E del escáner (ADR-114) si no llegó a borrarlos
UPDATE hobbies SET deleted_at = now()
WHERE deleted_at IS NULL AND status <> 'ACTIVE' AND slug LIKE 'e2e-scan-%'
  AND created_at < now() - interval '1 hour';

-- Revisiones preventivas automáticas que nadie va a atender
UPDATE reports SET status = 'DISMISSED', resolution = 'Limpieza de datos de prueba E2E', updated_at = now()
WHERE status = 'OPEN' AND automatic AND created_at < now() - interval '1 hour';

-- Sorteos de los E2E y del campo de pruebas
UPDATE raffles SET published = false, updated_at = now()
WHERE published AND created_at < now() - interval '1 hour'
  AND title_i18n ->> 'es' ~ '^Sorteo (E2E|del campo) ';

-- Las cuentas de prueba, al final (dejan de salir en búsquedas y sugerencias)
UPDATE users SET deleted_at = now() WHERE id IN (SELECT id FROM e2e_users);

COMMIT;
