# Cuentas de prueba locales

Solo para el entorno local (`docker compose` + `spring-boot:run`). Nunca usar en staging/prod.

| Cuenta | Email | Contraseña | Notas |
|---|---|---|---|
| Admin | `admin@hobbycenter.local` | `Hobby-Local-2026!` | Recibe SUPER_ADMIN al verificar si el backend arranca con `BOOTSTRAP_ADMIN_EMAILS=admin@hobbycenter.local,e2e-admin@hobbycenter.test` |
| Admin de los E2E | `e2e-admin@hobbycenter.test` | la de `frontend/e2e/support.ts` | La crea `e2e/global-setup.ts` para publicar el item de pruebas; necesita estar en `BOOTSTRAP_ADMIN_EMAILS` |
| Usuario | `ana@hobbycenter.local` | `Hobby-Local-2026!` | Usuario normal |

Los emails de verificación y de recuperación se ven en Mailpit: http://localhost:8025

## Campo de pruebas: 20 personas ([ADR-325](../Documentacion/08-registro-decisiones.md#adr-325))

Con la infra, el backend y la web en marcha, `cd frontend && npm run campo` (o `npm run campo -- --web` para recorrer también las pantallas; las capturas quedan en `test-results/campo`). Al acabar dice cómo se llaman las cuentas: se entra con el nombre (`marta_xxxxx`) y la contraseña de `frontend/e2e/support.ts`.

| Persona | Para mirar |
|---|---|
| `marta` | Moderadora: reportes, disputas y tiendas |
| `luis`, `julia` | Dueño y encargada de una tienda, con pedidos |
| `alba` | Pedido con envío, recibido y valorado |
| `diego`, `sara` | Dueños de una comunidad pública y otra privada |
| `nora`, `pablo` | Ventas, foro y mensajes |
| `irene`, `lucia` | Disputa resuelta |
| `bruno` | Compras, ventas e intercambios |
| `raul` | Cuenta suspendida |

`bash infra/scripts/clean-e2e-data.sh` retira las cuentas y los sorteos cuando pasa una hora.
