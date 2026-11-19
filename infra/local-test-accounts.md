# Cuentas de prueba locales

Solo para el entorno local (`docker compose` + `spring-boot:run`). Nunca usar en staging/prod.

| Cuenta | Email | Contraseña | Notas |
|---|---|---|---|
| Admin | `admin@hobbycenter.local` | `Hobby-Local-2026!` | Recibe SUPER_ADMIN al verificar si el backend arranca con `BOOTSTRAP_ADMIN_EMAILS=admin@hobbycenter.local` |
| Usuario | `ana@hobbycenter.local` | `Hobby-Local-2026!` | Usuario normal |

Los emails de verificación y de recuperación se ven en Mailpit: http://localhost:8025
