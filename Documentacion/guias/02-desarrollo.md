# Guía · Desarrollo

Cómo trabajar en el proyecto: estructura, tests, flujo de ramas y reglas de documentación.

## Estructura

```
backend/        Spring Boot 4.1 (Java 21, Maven) — monolito modular (Spring Modulith)
  src/main/java/com/hobbycenter/<módulo>/   un paquete por bounded context
  src/main/resources/db/migration/          migraciones Flyway V<n>__<modulo>_<desc>.sql
frontend/       Angular 22 PWA (Node 24)
  src/app/api/       cliente generado desde OpenAPI (no editar a mano)
  src/app/core/      sesión, interceptores, guards, idioma, tema, navegación
  src/app/shared/    componentes reutilizables (hc-i18n-input, hc-attribute-form)
  src/app/pages/     pantallas
  public/i18n/       traducciones es / en
  src/app/core/native/  integración con la app móvil (solo se carga dentro de la app)
  android/           proyecto Android de Capacitor (guía móvil)
  mobile/            icono fuente, página sin conexión y generador de iconos
infra/          docker-compose local y cuentas de prueba
Documentacion/  diseño, ADRs, plan, bitácora y estas guías
```

Módulos del backend hoy: `shared`, `system`, `identity`, `entitlements`, `notification`, `audit`, `configuration`, `navigation`, `files`, `content`, `collection`, `moderation`. Un módulo no accede a las tablas ni a las clases internas de otro: solo a su API pública (paquete raíz) o a sus eventos. `ModularityTests` lo comprueba.

## Tests

| Qué | Comando | Notas |
|---|---|---|
| Backend completo | `cd backend && ./mvnw verify` | Necesita Docker (Testcontainers arranca un PostgreSQL propio) |
| Una clase del backend | `./mvnw test -Dtest=ConfigurationFlowTests` | |
| Frontend | `cd frontend && npm run test:ci` | Vitest |
| Build del frontend | `cd frontend && npm run build` | |
| E2E (Playwright) | `cd frontend && npm run e2e` | Con la infraestructura, el backend (`./mvnw spring-boot:run`) y el frontend (`npm start`) en marcha; la primera vez `npx playwright install chromium`. Cada prueba crea sus cuentas y lee el email de verificación en Mailpit |

El E2E `smoke.spec.ts` recorre las pantallas principales y falla si alguna da una excepción o una petición con error ([ADR-109](../08-registro-decisiones.md#adr-109)).

Para probar como en producción (build de producción con la política de contenido del Caddyfile, lo que hace el CI): `npm run e2e:serve-prod` en una terminal y `E2E_BASE_URL=http://localhost:4300 npm run e2e` en otra. Los bloqueos de la política quedan en `frontend/csp-violations.ndjson` ([ADR-112](../08-registro-decisiones.md#adr-112)).

Los E2E dejan cuentas, tiendas e items en la base local. Para retirarlos (solo la base del `docker-compose` y lo que tiene más de una hora): `bash infra/scripts/clean-e2e-data.sh`.

Utilidades de test del backend: anotación `@IntegrationTest` (contexto completo + PostgreSQL + buzón de email y almacenamiento S3 en memoria) y `AuthTestSupport` (registrar, verificar, iniciar sesión, admin de pruebas).

## Cambios en la API

1. Cambia el controller (el **nombre del método** es el `operationId`: único y descriptivo).
2. Arranca el backend y regenera el cliente: `cd frontend && npm run api:generate`.
3. Haz commit del cliente generado junto con el cambio.

## Cambios en la base de datos

Nunca se modifica una migración ya fusionada en `main`: se añade una nueva `V<n+1>__...sql`. (Si cambias una migración de tu rama que ya se aplicó en tu BD local, Flyway falla por checksum: repite el cambio a mano o recrea la BD.) Las entradas de menú, permisos y datos semilla de cada fase van en su migración.

## Flujo de trabajo

1. Rama por fase o tarea desde `main`: `fase-N-nombre`.
2. Commits con mensaje descriptivo en español.
3. PR a `main`; la CI (GitHub Actions) ejecuta los tests de backend, frontend y E2E. Solo en los PR, y no si únicamente cambia documentación ([ADR-153](../08-registro-decisiones.md#adr-153)).
4. Fusionar con la CI en verde.

## Versión y novedades

Cada entrega sube la versión del backend (`pom.xml`: un cambio grande → `0.N.0`, uno pequeño → `0.N.x`; la `1.0.0`, para el lanzamiento, ADR-294) y añade en su migración la fila de `releases` con sus novedades para usuarios, en español e inglés ([ADR-060](../08-registro-decisiones.md#adr-060)). También se pueden escribir desde `/admin/releases`.

## Fuentes externas sin código

Una API REST con JSON se añade desde `/admin/integrations` («Añadir una fuente desde una API», conector `GENERIC_REST`, [ADR-065](../08-registro-decisiones.md#adr-065)); solo hace falta código para APIs que no sean REST con JSON o que necesiten un flujo propio (OAuth, GraphQL…).

## Componentes visuales comunes

Para listas de items, `hc-item-card` (con `layout`), `hc-view-toggle`, `hc-skeleton-grid` mientras cargan y `hc-empty-state` cuando no hay nada (`shared/states.ts`). Los buscadores llevan `class="hc-search"`. Ver [ADR-070](../08-registro-decisiones.md#adr-070).

## Documentación (obligatoria en cada cambio)

| Si cambias… | Actualiza |
|---|---|
| Una decisión | ADR en `08-registro-decisiones.md` |
| Tablas | `04-modelo-datos.md` |
| Endpoints | `05-api-rest.md` |
| Rutas o pantallas | `06-navegacion-y-pantallas.md` |
| Dominios / módulos | `03-dominios-ddd.md` |
| Inicio o cierre de fase | estado en `07-plan-por-fases.md`, entrada en `09-bitacora-fases.md` y [`estado-actual.md`](estado-actual.md) |

## Añadir un widget de dashboard

1. Migración: fila en `widget_definitions` (código, nombre i18n, módulo, `config_schema`, tamaños por defecto y mínimos).
2. Backend: caso en `WidgetDataService` (y, si hace falta, ampliar la API pública del módulo que da los datos). Respetar la vista pública (ADR-040).
3. Frontend: caso en `hc-widget-body` (`pages/dashboard/widget-body.ts`); si tiene opciones nuevas, su campo en el editor.

## Añadir un conector de integración

1. Migración: fila en `integrations` (código, hobby y tipo destino, `mapping` de ids externos a opciones del schema, `active = false`).
2. Backend: un `@Component` que implemente `CatalogConnector` en `integration/internal` con `code()` igual al de la fila; devuelve `ExternalRecord` con los atributos ya traducidos. El motor común (`ImportEngine`) se encarga de items, imágenes, referencias y huellas (ADR-043).
3. Test con un servidor falso del proveedor (ver `IntegrationFlowTests`); nunca contra la API real.
4. Las credenciales se introducen en `/admin/integrations` (se guardan cifradas con `INTEGRATION_ENCRYPTION_KEY`).

## Varias instancias y ficheros

- Una tarea `@Scheduled` nueva que no deba ejecutarse dos veces va dentro de `ClusterLock.exclusively("modulo.tarea", lease, …)` ([ADR-054](../08-registro-decisiones.md#adr-054)).
- Límites de peticiones con `RateLimiter.tryAcquire(clave, límite, ventana)`, nunca contadores en memoria.
- Avisos entre instancias (vaciar una caché local, enviar a SSE) con `ClusterEvents.publish/subscribe`.
- Un módulo que guarde ids de ficheros **debe** implementar `files.FileReferences` o la limpieza nocturna los borrará ([ADR-056](../08-registro-decisiones.md#adr-056)).

## Convenciones que conviene recordar

- **Plurales:** en los textos, `{count, plural, one {# vez} other {# veces}}` (también `=0 {…}`). Lo resuelve `PluralTranspiler` con la regla del idioma; nada de «Etiqueta: N» para esquivarlo.

- Textos configurables en BD: campos `*_i18n` `{"es","en"}`; `es` obligatorio. La API pública los resuelve con `Accept-Language`.
- Gating de funciones solo por entitlements (`@RequiresFeature`, `EntitlementService`), nunca comprobando el plan.
- Errores de la API: Problem Details con `type` corto (`.../problems/<código>`); el frontend los traduce en `errors.<código>`.
- JPQL: no usar `:param is null`; usar `Specification`.
- Hibernate JSON: records y mapas sí; listas de records, como texto JSON.
- Módulos: sin ciclos (`ModularityTests`). Si dos módulos se necesitan mutuamente, la API va al de más abajo (p.ej. el grafo social en Identity, ADR-044).
- Frontend sin zone.js: no deshabilitar el botón de envío de un formulario según un campo `ngModel` que no es una señal (Enter dejaría de enviar); validar en el método de envío.
- Si el servidor de desarrollo da errores NG0203 tras añadir una dependencia de Material, borrar `frontend/.angular/cache` y reiniciarlo.
