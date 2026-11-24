# 02 · Arquitectura técnica

## Stack

| Capa | Tecnología |
|------|-----------|
| Backend | Java 21, Spring Boot 4.1 ([ADR-016](08-registro-decisiones.md#adr-016)), Spring Modulith 2.1, Spring Web MVC, Spring Security, Spring Data JPA (Hibernate 7), Bean Validation |
| Base de datos | PostgreSQL 16 (JSONB, FTS, `pg_trgm`), migraciones con Flyway |
| Caché / rate limiting | Redis (a partir de la fase que lo necesite; Bucket4j para rate limiting) |
| Ficheros | Almacenamiento compatible S3 (SeaweedFS en local, [ADR-018](08-registro-decisiones.md#adr-018)) |
| Frontend | Angular 22 (Node 24 LTS) standalone components, zoneless, Angular Material 3 + CDK ([ADR-015](08-registro-decisiones.md#adr-015)), signals, PWA (`@angular/service-worker`), i18n `es`/`en` con Transloco ([ADR-017](08-registro-decisiones.md#adr-017)) |
| Móvil | Capacitor sobre la misma app Angular, Firebase Cloud Messaging |
| Documentación API | springdoc-openapi (OpenAPI 3) — el contrato se publica en `/v3/api-docs`; el frontend genera su cliente con `ng-openapi-gen` (`npm run api:generate`) |
| Build | Maven (backend), npm + Angular CLI (frontend) |
| Tests | JUnit 5, Mockito, Testcontainers (PostgreSQL), Spring Modulith tests; Vitest + Playwright en frontend |
| CI | GitHub Actions |
| Entorno local | Docker Compose (`infra/docker-compose.yml`): PostgreSQL 16, SeaweedFS (S3), Mailpit; Redis cuando haga falta |
| Email | Resend en staging/prod, Mailpit en local ([ADR-013](08-registro-decisiones.md#adr-013)) |
| Pagos | Stripe (Billing; Connect en Marketplace v2) ([ADR-011](08-registro-decisiones.md#adr-011)) |

## Estilo: monolito modular

Un único desplegable Spring Boot. Cada bounded context ([03](03-dominios-ddd.md)) es un **módulo de Spring Modulith**:

- Paquete raíz `com.hobbycenter.<modulo>`; solo el paquete raíz del módulo (y `api/`) es público. Todo lo demás es `internal`.
- Un módulo **no** accede a repositorios ni entidades de otro. Comunicación:
  - **Síncrona**: interfaz pública del módulo (p.ej. `EntitlementService.check(userId, feature)`).
  - **Asíncrona**: eventos de dominio (`ApplicationEventPublisher` + `@ApplicationModuleListener`), con *event publication registry* de Modulith para entrega fiable.
- Cada módulo es dueño de sus tablas. Las FK entre tablas de distintos módulos se permiten solo hacia `users.id` e `items.id` (identidades estables); el resto se referencia por id sin FK.
- `ApplicationModules.verify()` en un test bloquea dependencias ilegales en CI.

Esto permite extraer un módulo a microservicio más adelante sin reescribir el dominio.

### Estructura de un módulo

```
com.hobbycenter.collection
├── CollectionApi.java            // fachada pública (interfaz)
├── events/                       // eventos publicados por el módulo (públicos)
├── web/                          // controllers REST + DTOs
├── application/                  // casos de uso, servicios de aplicación
├── domain/                       // agregados, value objects, reglas
└── infrastructure/               // JPA, clientes externos, mappers
```

## Estructura del repositorio (monorepo)

```
/
├── backend/                 # Spring Boot (Maven)
├── frontend/                # Angular PWA
│   ├── android/             # app Android (Capacitor, Fase 16)
│   └── mobile/              # icono, página sin conexión y recursos de la app
├── infra/                   # docker-compose, scripts, config de despliegue
├── Documentacion/           # esta documentación
├── .github/workflows/       # CI
├── CLAUDE.md
└── README.md
```

## Aspectos transversales

| Aspecto | Decisión |
|---------|----------|
| Identificadores | UUID v7 (ordenables por tiempo), generados en la aplicación |
| Auditoría de filas | `created_at`, `updated_at`, `created_by`, `updated_by` en tablas mutables |
| Borrado | Soft delete (`deleted_at`) en entidades de usuario y catálogo; borrado físico en datos efímeros |
| Concurrencia | Bloqueo optimista con columna `version` en agregados editables |
| Fechas | `timestamptz` en BD, ISO-8601 UTC en API |
| Errores API | RFC 9457 *Problem Details* (`application/problem+json`) |
| Validación | Bean Validation en DTOs + validación de atributos dinámicos contra `attribute_definitions` |
| Seguridad | JWT de acceso HS256 (15 min) con roles y permisos como autoridades + refresh token opaco rotativo (30 días, solo se guarda su hash SHA-256, cookie `hc_refresh` HttpOnly/SameSite=Strict en `/api/v1/auth`). Contraseñas con Argon2id. Ver [ADR-020](08-registro-decisiones.md#adr-020). |
| Autorización | RBAC (`roles`/`permissions`) para acciones administrativas + entitlements para capacidades de producto + reglas de propiedad (dueño del recurso) |
| Rate limiting | Por IP en endpoints públicos de auth (10/min, Bucket4j en memoria, [ADR-024](08-registro-decisiones.md#adr-024)); por usuario en escritura cuando haga falta |
| Logs y trazas | Logs JSON estructurados con `traceId` (Micrometer Tracing); `audit_logs` para acciones sensibles |
| Observabilidad | Spring Boot Actuator (`/actuator/health`, métricas Prometheus) |
| i18n | UI con Transloco (cambio de idioma en caliente, [ADR-017](08-registro-decisiones.md#adr-017)); contenido configurable con campos `*_i18n` JSONB (`{"es": "...", "en": "..."}`) |
| Configuración | `application.yml` por perfil (`local`, `test`, `prod`); secretos por variables de entorno |

## Entornos

| Entorno | Propósito | Infraestructura |
|---------|-----------|-----------------|
| local | Desarrollo | Docker Compose |
| test (CI) | Tests automáticos | Testcontainers en GitHub Actions |
| staging | Pruebas previas a release y beta cerrada | VPS Hetzner + Docker Compose + Caddy, R2 para ficheros ([ADR-041](08-registro-decisiones.md#adr-041), [ADR-042](08-registro-decisiones.md#adr-042), [guía](guias/03-despliegue.md)) |
| prod | Producción | Igual que staging, con su propio VPS, `.env` y bucket |
