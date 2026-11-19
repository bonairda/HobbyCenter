# 09 · Bitácora de fases

Resumen de lo hecho en cada fase y de los cambios decididos. Se añade una entrada al cerrar cada fase (y entradas intermedias si hay cambios de diseño relevantes). La más reciente arriba.

Plantilla:
```
## Fase N · Nombre — AAAA-MM-DD
**Hecho:** …
**Cambios de diseño decididos:** … (enlace a ADR / documento)
**Desviaciones respecto al plan:** …
**Deuda / pendiente para siguientes fases:** …
```

---

## Fase 2 · Identidad y Entitlements — 2026-11-19

**Hecho:**
- **Migraciones** `V2__identity.sql` (usuarios, perfiles, ajustes, roles, permisos, refresh/email tokens + seed RBAC), `V3__entitlements.sql` (planes, features, suscripciones, concesiones + seed FREE de ADR-014) y `V4__audit.sql`.
- **Módulo `identity`**: registro con verificación por email, login por email o username, refresh rotativo con detección de reutilización, logout, recuperación de contraseña, perfil, ajustes, cambio de contraseña, perfil público, export RGPD, baja de cuenta con anonimización diferida, administración de usuarios (búsqueda, estado, roles) y primer admin por configuración. Seguridad (JWT HS256 + Argon2id) y rate limiting movidos aquí desde `shared`.
- **Módulo `entitlements`**: `EntitlementService`, anotación `@RequiresFeature`, `/me/entitlements`, concesiones manuales y listado de planes para admin.
- **Módulos nuevos** `notification` (envío de email SMTP: Mailpit/Resend) y `audit` (registro de acciones sensibles vía eventos).
- **Frontend**: login, registro, verificación, recuperación y reset de contraseña; ajustes (perfil, cuenta, privacidad, apariencia, mis datos); perfil público `/u/:username`; panel de administración con usuarios y diálogo de estado/roles/funciones; textos legales (borrador); interceptor con refresh automático, recuperación de sesión al arrancar, guards `auth`/`guest`/`permission`/`entitlement`; idioma y tema sincronizados con `user_settings`.
- **Tests**: backend 25/25 (flujo completo de autenticación, admin, entitlements con 403 `entitlement-required`, rate limiting, auditoría, modularidad); frontend 8/8 (interceptor, errores, tema). Probado en navegador con Mailpit: registro → verificación → login → sesión tras recarga → admin → ajustes → logout.

**Cambios de diseño decididos:** ADR-020 a ADR-026 ([08](08-registro-decisiones.md)). En resumen: JWT HS256 + refresh en cookie; login solo con email verificado; entitlements calculados (sin proyección, `user_entitlements` solo concesiones); Identity → Entitlements sin evento para evitar ciclo; rate limiting en memoria; RGPD mínimo; primer admin por variable de entorno.

**Desviaciones respecto al plan:**
- `/me/export` es síncrono (el plan hablaba de notificar al terminar): suficiente con los datos actuales.
- Los perfiles con visibilidad `FRIENDS` se tratan como privados hasta que exista Social (Fase 8).
- No hay prueba E2E automatizada de navegador (Playwright): el flujo se cubre con tests de integración del backend + prueba manual. Se añadirá Playwright cuando haya más pantallas.

**Incidencias encontradas y corregidas durante la fase:**
- La búsqueda de usuarios sin filtros daba 500 (PostgreSQL no puede tipar un parámetro nulo en `:q is null`). Reescrita con `Specification`; añadido test.
- La exportación RGPD fallaba al registrar el evento de auditoría dentro de una transacción de solo lectura.
- En la CI, `/actuator/health` daba 503 porque el indicador de salud del correo no encontraba servidor SMTP. Se desactiva (`management.health.mail.enabled: false`): el email es una dependencia degradable y su caída no debe marcar la API como caída.

**Deuda / pendiente para siguientes fases:**
- Login con Google (OAuth2) en la Fase 9.
- Plantillas de email en código; pasar a plantillas (Thymeleaf o similar) cuando haya más tipos.
- Textos legales: revisión legal antes de la beta (Fase 7).
- Caché de entitlements y rate limiting distribuido cuando haya varias instancias.

---

## Fase 1 · Infraestructura y esqueleto — 2026-11-19

**Hecho:**
- Monorepo con `backend/`, `frontend/`, `infra/` y `.github/workflows/`.
- **Backend** Spring Boot 4.1 + Java 21: Spring Modulith 2.1 (módulos `shared` abierto y `system`), Flyway (`V1__shared_baseline.sql`: extensiones `citext`, `pg_trgm` y tabla `event_publication`), springdoc (`/v3/api-docs`, `/swagger-ui.html`), Actuator (health, info, prometheus, modulith), Problem Details, seguridad base stateless (401 sin credenciales), CORS para `localhost:4200`, endpoint público `GET /api/v1/system/info`.
- Tests backend: `ModularityTests` (verificación de límites + documentación PlantUML) e integración con PostgreSQL real vía Testcontainers (health, system info, 401, OpenAPI). 6/6 en verde.
- **Infra local** `infra/docker-compose.yml`: PostgreSQL 16, SeaweedFS (S3) y Mailpit.
- **Frontend** Angular 22 PWA (zoneless): shell responsive (toolbar + menú lateral en escritorio; drawer + barra inferior de 5 accesos en móvil), Angular Material 3, tema sistema/claro/oscuro, i18n `es`/`en` con cambio en caliente, cliente API generado con `ng-openapi-gen`, proxy `/api` → backend, páginas de inicio (estado de la API) y 404. Tests Vitest en verde.
- **CI** GitHub Actions: build + tests de backend (con Testcontainers) y frontend en cada push a `main` y en cada PR.
- Comprobado en navegador: conexión con la API, layout móvil, modo oscuro y cambio de idioma.

**Cambios de diseño decididos:**
- Spring Boot 4.1 en lugar de 3.x ([ADR-016](08-registro-decisiones.md#adr-016)).
- i18n de la UI con Transloco en lugar del i18n nativo de Angular ([ADR-017](08-registro-decisiones.md#adr-017)).
- SeaweedFS en lugar de MinIO para S3 local ([ADR-018](08-registro-decisiones.md#adr-018)).
- Angular 22 + Node 24 LTS ([ADR-019](08-registro-decisiones.md#adr-019)).
- Módulo técnico `system` añadido para endpoints de plataforma.

**Desviaciones respecto al plan:**
- No se ha añadido formateo automático (Spotless) en el backend; el frontend usa Prettier (config generada). Se añadirá cuando haya más código.
- El presupuesto de bundle inicial del frontend se sube a 700 kB de aviso (la shell con Material ocupa ~580 kB sin comprimir, ~140 kB transferidos).

**Deuda / pendiente para siguientes fases:**
- La configuración de seguridad base vive en `shared`; en la Fase 2 pasará al módulo `identity` con JWT.
- El menú lateral es provisional y estático; en la Fase 3 vendrá de `GET /me/navigation`.
- Idioma y tema se guardan en `localStorage`; en la Fase 2 se sincronizarán con `user_settings`.

---

## Fase 0 · Cierre de pendientes — 2026-11-19

**Hecho:** revisión de los 7 temas pendientes de la Fase 0.

**Cambios de diseño decididos:**
- Pagos con Stripe; Marketplace v1 sin pagos en plataforma ([ADR-011](08-registro-decisiones.md#adr-011)). Estados de `transactions` ajustados para v1 ([04](04-modelo-datos.md#marketplace)).
- El producto pasa a llamarse **HobbyCenter**: documentación y paquete `com.hobbycenter` renombrados ([ADR-012](08-registro-decisiones.md#adr-012)).
- Email transaccional con Resend ([ADR-013](08-registro-decisiones.md#adr-013)).
- Solo plan FREE con límites generosos hasta después de la beta; tabla de límites iniciales ([ADR-014](08-registro-decisiones.md#adr-014)).
- UI con Angular Material 3 + CDK ([ADR-015](08-registro-decisiones.md#adr-015)).

**Pendiente:** P1 hosting y P8 S3 de producción (antes de Fase 7); P6b planes de pago (antes de Fase 14).

---

## Fase 0 · Diseño y arquitectura — 2026-11-19

**Hecho:**
- Revisión completa del documento v3 ([01](01-revision-documento-v3.md)): 17 huecos y 15 inconsistencias identificados y resueltos o marcados como pendientes.
- Definidos: visión y alcance ([00](00-vision-y-alcance.md)), arquitectura técnica ([02](02-arquitectura.md)), bounded contexts DDD ([03](03-dominios-ddd.md)), modelo de datos completo ([04](04-modelo-datos.md)), API REST ([05](05-api-rest.md)), navegación y pantallas ([06](06-navegacion-y-pantallas.md)), plan por fases ([07](07-plan-por-fases.md)) y registro de decisiones ([08](08-registro-decisiones.md)).
- Repositorio conectado a `github.com/bonairda/HobbyCenter`.

**Cambios de diseño decididos:**
- Stack: Java 21 + Spring Boot 3, PostgreSQL 16, Angular PWA ([ADR-001](08-registro-decisiones.md#adr-001), [003](08-registro-decisiones.md#adr-003), [010](08-registro-decisiones.md#adr-010)).
- Monolito modular con Spring Modulith ([ADR-002](08-registro-decisiones.md#adr-002)).
- `item_attributes` (EAV) sustituido por JSONB ([ADR-004](08-registro-decisiones.md#adr-004)).
- Modelo de suscripciones rehecho: `plans`, `plan_features`, `user_entitlements`; motor de entitlements adelantado a Fase 2 ([ADR-006](08-registro-decisiones.md#adr-006)).
- Tablas renombradas/eliminadas/añadidas: ver [04 · Resumen de cambios](04-modelo-datos.md#resumen-de-cambios-frente-a-la-lista-de-v3).
- Roadmap reordenado con MVP en Fase 7 (Gaming + IGDB) ([ADR-005](08-registro-decisiones.md#adr-005)).
- Nuevos contextos: Entitlements, Integration, Moderation, Files, Audit, Billing.

**Pendiente:** ver [08 · Pendientes](08-registro-decisiones.md#pendientes) (resueltos en la entrada de cierre de pendientes).
