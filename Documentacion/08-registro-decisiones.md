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
| 011 | Pagos con Stripe; Marketplace v1 sin pagos en plataforma | Aceptada | 2026-11-19 |
| 012 | Nombre del producto: HobbyCenter | Aceptada | 2026-11-19 |
| 013 | Email transaccional con Resend | Aceptada | 2026-11-19 |
| 014 | Solo plan FREE (con límites generosos) hasta después de la beta | Aceptada | 2026-11-19 |
| 015 | UI con Angular Material + CDK | Aceptada | 2026-11-19 |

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

### ADR-011 · Pagos con Stripe; Marketplace v1 sin pagos en plataforma <a id="adr-011"></a>
**Contexto:** Premium necesita cobro recurrente; el Marketplace con dinero en la plataforma implica custodia de fondos, KYC, disputas y fiscalidad.
**Decisión:** Stripe Billing (Checkout + Customer Portal + webhooks) para Premium. Marketplace v1 **sin pagos en plataforma**: listings, ofertas, chat/acuerdo y feedback; el pago y el envío los acuerdan los usuarios fuera de la plataforma. Stripe Connect (pagos con comisión y retención hasta entrega) en una v2 del Marketplace.
**Consecuencias:** `transactions` en v1 registra el acuerdo con estados `AGREED → SHIPPED → COMPLETED / CANCELLED / DISPUTED` y sin `payment_*`; las columnas de pago se usan en la v2. Es necesario un aviso claro de que la plataforma no interviene en el pago. El módulo `billing` solo integra Stripe.

### ADR-012 · Nombre del producto: HobbyCenter <a id="adr-012"></a>
**Contexto:** el documento v3 usaba "HobbyHub" y el repositorio se llama HobbyCenter.
**Decisión:** el producto se llama **HobbyCenter**. Paquete Java raíz `com.hobbycenter`, artefacto Maven `hobbycenter`, base de datos `hobbycenter`, dominio de problemas `https://hobbycenter.app/problems/...` (dominio definitivo por comprar).
**Consecuencias:** documentación renombrada. El documento v3 conserva su nombre original como histórico. La carpeta local de trabajo (`D:\Develop\HobbyHub`) puede renombrarse sin efecto en el repo.

### ADR-013 · Email transaccional con Resend <a id="adr-013"></a>
**Decisión:** Resend en staging/prod (API HTTP; SMTP como alternativa). Mailpit en local. El envío se abstrae tras una interfaz `EmailSender` en el módulo `notification` (y `identity` lo usa vía esa API) para poder cambiar de proveedor.
**Consecuencias:** requiere verificar el dominio (SPF, DKIM, DMARC) antes de la Fase 7. El plan gratuito (3.000 emails/mes, 100/día) basta para la beta cerrada.

### ADR-014 · Solo plan FREE hasta después de la beta <a id="adr-014"></a>
**Contexto:** no hay datos de uso para fijar precios ni límites de pago.
**Decisión:** la Fase 2 crea el motor de entitlements y **solo** el plan FREE con límites generosos. Se crean ya los registros `PREMIUM` y `PREMIUM_PLUS` inactivos para que el modelo esté completo. Límites iniciales de FREE:

| Feature | Tipo | FREE |
|---|---|---|
| `collection.max_items` | LIMIT | 5.000 |
| `lists.max_lists` | LIMIT | 10 |
| `lists.max_items_per_list` | LIMIT | 500 |
| `dashboard.max_dashboards` | LIMIT | 3 |
| `dashboard.share_template` | BOOLEAN | sí |
| `content.propose` | BOOLEAN | sí |
| `content.max_proposals_per_day` | LIMIT | 20 |
| `files.max_storage_mb` | LIMIT | 500 |
| `collection.export_csv` | BOOLEAN | sí |
| `marketplace.sell` | BOOLEAN | sí (cuando exista) |
| `marketplace.max_active_listings` | LIMIT | 20 |

**Consecuencias:** los límites se ajustan sin código (datos en `plan_features`). PREMIUM/PREMIUM_PLUS se definen con datos de la beta antes de la Fase 14 (pendiente P6b).

### ADR-015 · UI con Angular Material + CDK <a id="adr-015"></a>
**Decisión:** Angular Material (Material 3) + CDK. Tema propio de HobbyCenter definido con design tokens (colores, tipografía, forma) y un color de acento por hobby (`hobbies.color`). CDK para drag & drop (kanban de tracking, editor de schema, dashboard).
**Consecuencias:** componentes accesibles y mantenidos por el equipo de Angular. Para la rejilla del dashboard se evaluará `gridstack` frente a CDK en la Fase 6.

---

## Pendientes de decidir <a id="pendientes"></a>

| # | Tema | Necesario antes de | Propuesta |
|---|---|---|---|
| P1 | Proveedor de hosting staging/prod | Fase 7 | VPS + Docker Compose (Hetzner/OVH + Caddy), o PaaS gestionado (Railway/Fly.io/Render). Se decide antes del despliegue en staging. |
| P6b | Features y límites de PREMIUM / PREMIUM_PLUS | Fase 14 | Definir con datos de uso de la beta ([ADR-014](#adr-014)) |
| P8 | Proveedor S3 de producción | Fase 7 | Depende de P1 (Hetzner Object Storage, Cloudflare R2, AWS S3) |

### Resueltas

| # | Tema | Resolución |
|---|---|---|
| P2 | Proveedor de pagos Premium | [ADR-011](#adr-011) · Stripe Billing |
| P3 | Pagos del marketplace | [ADR-011](#adr-011) · v1 sin pagos en plataforma; Stripe Connect en v2 |
| P4 | Nombre final | [ADR-012](#adr-012) · HobbyCenter |
| P5 | Email transaccional | [ADR-013](#adr-013) · Resend |
| P6 | Límites de planes | [ADR-014](#adr-014) · solo FREE generoso hasta la beta |
| P7 | Librería de UI | [ADR-015](#adr-015) · Angular Material + CDK |
