# 08 · Registro de decisiones (ADR)

Formato: contexto → decisión → consecuencias. Una decisión no se borra: se marca **Sustituida por ADR-xxx**.

| ADR | Título | Estado | Fecha |
|---|---|---|---|
| 001 | Backend Java 21 + Spring Boot 3 | Aceptada | 2026-11-19 |
| 002 | Monolito modular con Spring Modulith | Aceptada | 2026-11-19 |
| 003 | PostgreSQL 16 como base de datos única | Aceptada | 2026-11-19 |
| 004 | Atributos dinámicos en JSONB (no EAV) | Aceptada | 2026-11-19 |
| 005 | MVP = usuarios + configuración + contenido + colección + Gaming | Aceptada | 2026-11-19 |
| 006 | Autorización por entitlements, nunca por plan | Aceptada | 2026-11-19 |
| 007 | i18n del contenido configurable con campos `*_i18n` JSONB | Aceptada | 2026-11-19 |
| 008 | Búsqueda con PostgreSQL FTS + pg_trgm | Aceptada | 2026-11-19 |
| 009 | Ficheros en almacenamiento compatible S3 | Aceptada | 2026-11-19 |
| 010 | Monorepo con Angular PWA desde el inicio | Aceptada | 2026-11-19 |

---

### ADR-001 · Backend Java 21 + Spring Boot 3 <a id="adr-001"></a>
**Contexto:** la v3 no fijaba backend. Se plantean Spring Boot, NestJS y .NET.
**Decisión:** Java 21 (LTS) + Spring Boot 3, Maven.
**Consecuencias:** ecosistema maduro para seguridad (Spring Security), modularidad (Modulith), persistencia y tests (Testcontainers). Dos lenguajes en el stack (Java + TypeScript); se mitiga generando el cliente TS desde OpenAPI.

### ADR-002 · Monolito modular con Spring Modulith <a id="adr-002"></a>
**Contexto:** 15+ dominios y un equipo pequeño. Microservicios desde el inicio multiplican infraestructura (gateway, mensajería, trazas distribuidas, despliegues).
**Decisión:** un desplegable; cada bounded context es un módulo Spring Modulith con límites verificados en CI y comunicación por API pública o eventos.
**Consecuencias:** desarrollo y despliegue simples; transacciones locales. Disciplina obligatoria de límites (test `verify()`). Un módulo se puede extraer a servicio más adelante si escala de forma distinta.

### ADR-003 · PostgreSQL 16 <a id="adr-003"></a>
**Contexto:** datos muy relacionales (social, marketplace, transacciones) más atributos flexibles.
**Decisión:** PostgreSQL 16 como única base de datos; Flyway para migraciones.
**Consecuencias:** JSONB, FTS, trigram y particionado en un solo motor. Sin MongoDB ni Elasticsearch hasta que haya una necesidad medida.

### ADR-004 · Atributos dinámicos en JSONB <a id="adr-004"></a>
**Contexto:** la v3 propone `item_attributes` (EAV): una fila por atributo, consultas con múltiples joins y validación de tipos difícil.
**Decisión:** `items.attributes jsonb` validado en la aplicación contra `attribute_definitions` del schema versionado. Índice GIN; índices de expresión para atributos `filterable` muy usados.
**Consecuencias:** lecturas de un item en una fila; filtros con operadores JSONB. La integridad de tipos depende del validador (tests obligatorios). Cambios de schema crean versión nueva; los items antiguos conservan `schema_version` y se migran por job si hace falta.

### ADR-005 · Alcance del MVP <a id="adr-005"></a>
**Contexto:** el roadmap v3 no entrega valor de usuario hasta la Fase 10 (Gaming).
**Decisión:** MVP = Fases 1–7: identidad, configuración, contenido, colección/wishlist/tracking/listas, dashboard y Gaming como hobby piloto con IGDB.
**Consecuencias:** se valida el motor configurable con un hobby real antes de añadir social, marketplace o pagos. Gaming elegido por disponibilidad de API (IGDB) y por ser el primer hobby del roadmap original.

### ADR-006 · Entitlements, nunca plan <a id="adr-006"></a>
**Contexto:** la v3 lo enuncia pero no lo modela, y el Premium llega en Fase 14.
**Decisión:** motor de entitlements desde la Fase 2 con plan FREE; todo gating usa `EntitlementService.has/limit`. Prohibido comprobar `plan == PREMIUM` en código (se revisa en code review).
**Consecuencias:** la Fase 14 solo añade planes de pago y checkout, sin tocar la lógica de negocio. Permite promociones y concesiones manuales.

### ADR-007 · i18n del contenido configurable <a id="adr-007"></a>
**Decisión:** nombres y etiquetas configurables en columnas `*_i18n jsonb`; idiomas iniciales `es` (fallback) y `en`. La UI usa Angular i18n. Los títulos de items se guardan en su idioma original con `title_i18n` opcional.

### ADR-008 · Búsqueda con PostgreSQL <a id="adr-008"></a>
**Decisión:** `tsvector` generado + GIN para texto completo, `pg_trgm` para autocompletado tolerante a errores.
**Consecuencias:** sin infraestructura extra. Se revisará (Meilisearch/OpenSearch) si la latencia p95 de búsqueda supera 300 ms con datos reales.

### ADR-009 · Ficheros en S3 compatible <a id="adr-009"></a>
**Decisión:** API S3 (MinIO en local; proveedor en producción pendiente). Subida a través del backend con validación; descarga por URL firmada o CDN para ficheros públicos.

### ADR-010 · Monorepo y PWA desde el inicio <a id="adr-010"></a>
**Decisión:** `backend/`, `frontend/`, `infra/` y `Documentacion/` en el mismo repositorio. El frontend es PWA responsive desde la Fase 1; Capacitor reutiliza la misma app en la Fase 16.

---

## Pendientes de decidir <a id="pendientes"></a>

| # | Tema | Necesario antes de | Propuesta |
|---|---|---|---|
| P1 | Proveedor de hosting staging/prod | Fase 7 | VPS + Docker Compose, o PaaS gestionado (Railway/Fly.io/Render) |
| P2 | Proveedor de pagos Premium | Fase 14 | Stripe Billing |
| P3 | Pagos del marketplace: en plataforma (escrow) o trato directo | Fase 15 | Primera versión sin pagos en plataforma; Stripe Connect después |
| P4 | Nombre final (HobbyHub vs HobbyCenter, nombre del repo) | Fase 7 (dominio, branding) | Mantener HobbyHub |
| P5 | Proveedor de email transaccional en producción | Fase 7 | Brevo / Amazon SES / Postmark |
| P6 | Features y límites concretos de cada plan | Fase 14 | Definir con datos de uso de la beta |
| P7 | Librería de UI (Angular Material vs. PrimeNG vs. Tailwind + CDK) | Fase 1 | Angular Material + CDK |
