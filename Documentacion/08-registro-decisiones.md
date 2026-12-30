# 08 · Registro de decisiones (ADR)

Formato: contexto → decisión → consecuencias. Una decisión no se borra: se marca **Sustituida por ADR-xxx**.

| ADR | Título | Estado | Fecha |
|---|---|---|---|
| 001 | Backend Java 21 + Spring Boot 3 | Sustituida en parte por ADR-016 | 2026-11-19 |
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
| 016 | Spring Boot 4.1 en lugar de 3.x | Aceptada | 2026-11-19 |
| 017 | i18n de la UI con Transloco | Aceptada | 2026-11-19 |
| 018 | SeaweedFS como S3 local en lugar de MinIO | Aceptada | 2026-11-19 |
| 019 | Angular 22 y Node 24 LTS | Aceptada | 2026-11-19 |
| 020 | Tokens: JWT HS256 de acceso + refresh opaco rotativo en cookie | Aceptada | 2026-11-19 |
| 021 | Solo las cuentas con email verificado pueden iniciar sesión | Aceptada | 2026-11-19 |
| 022 | Entitlements efectivos calculados al consultar (sin proyección) | Aceptada | 2026-11-19 |
| 023 | Identity invoca a Entitlements para asignar el plan FREE | Aceptada | 2026-11-19 |
| 024 | Rate limiting de auth en memoria con Bucket4j | Aceptada | 2026-11-19 |
| 025 | RGPD mínimo: export síncrono y anonimización a los 30 días | Aceptada | 2026-11-19 |
| 026 | Primer administrador por configuración (BOOTSTRAP_ADMIN_EMAILS) | Aceptada | 2026-11-19 |
| 027 | Referencias entre módulos por código, sin FK | Aceptada | 2026-11-19 |
| 028 | JSON de entrada: los primitivos ausentes toman su valor por defecto | Aceptada | 2026-11-19 |
| 029 | Caché en memoria de la configuración con invalidación total | Aceptada | 2026-11-19 |
| 030 | Formato de los valores de atributos dinámicos | Aceptada | 2026-11-19 |
| 031 | Menú: audiencia y plantillas de ruta por hobby | Aceptada | 2026-11-19 |

---

### ADR-001 · Backend Java 21 + Spring Boot 3 <a id="adr-001"></a>
**Contexto:** la v3 no fijaba backend. Se plantean Spring Boot, NestJS y .NET.
**Decisión:** Java 21 (LTS) + Spring Boot 3, Maven. **Versión de Spring Boot sustituida por [ADR-016](#adr-016).**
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
**Decisión:** nombres y etiquetas configurables en columnas `*_i18n jsonb`; idiomas iniciales `es` (fallback) y `en`. La UI usa Angular i18n (**sustituido por [ADR-017](#adr-017)**: Transloco). Los títulos de items se guardan en su idioma original con `title_i18n` opcional.

### ADR-008 · Búsqueda con PostgreSQL <a id="adr-008"></a>
**Decisión:** `tsvector` generado + GIN para texto completo, `pg_trgm` para autocompletado tolerante a errores.
**Consecuencias:** sin infraestructura extra. Se revisará (Meilisearch/OpenSearch) si la latencia p95 de búsqueda supera 300 ms con datos reales.

### ADR-009 · Ficheros en S3 compatible <a id="adr-009"></a>
**Decisión:** API S3 (local: SeaweedFS, ver [ADR-018](#adr-018); proveedor en producción: Cloudflare R2, [ADR-042](#adr-042)). Subida a través del backend con validación; descarga por URL firmada o CDN para ficheros públicos.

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

**Consecuencias:** los límites se ajustan sin código (datos en `plan_features`). PREMIUM se definió en la Fase 14 ([ADR-051](#adr-051)); PREMIUM_PLUS sigue inactivo.

### ADR-015 · UI con Angular Material + CDK <a id="adr-015"></a>
**Decisión:** Angular Material (Material 3) + CDK. Tema propio de HobbyCenter definido con design tokens (colores, tipografía, forma) y un color de acento por hobby (`hobbies.color`). CDK para drag & drop (kanban de tracking, editor de schema, dashboard).
**Consecuencias:** componentes accesibles y mantenidos por el equipo de Angular. La rejilla del dashboard usa CDK ([ADR-039](#adr-039)).

### ADR-016 · Spring Boot 4.1 en lugar de 3.x <a id="adr-016"></a>
**Contexto:** al iniciar la Fase 1, Spring Initializr solo ofrece Spring Boot 4.x (4.1.2 estable); la rama 3.x ya no tiene soporte OSS.
**Decisión:** Spring Boot 4.1 (Spring Framework 7, Hibernate 7, Jackson 3) con Java 21 y Spring Modulith 2.1. Se mantiene Java 21 (instalado); Java 25 LTS se valorará más adelante.
**Consecuencias:** paquetes de test de Boot 4 reorganizados (p.ej. `spring-boot-starter-webmvc-test`); los tests de integración usan `MockMvcTester`. El resto del diseño no cambia.

### ADR-017 · i18n de la UI con Transloco <a id="adr-017"></a>
**Contexto:** el i18n nativo de Angular compila un bundle por idioma; cambiar de idioma exige recargar otra build, lo que complica la preferencia `user_settings.language` y la app Capacitor (un solo bundle).
**Decisión:** Transloco (`@jsverse/transloco`) con ficheros `public/i18n/{es,en}.json` y cambio de idioma en caliente. `registerLocaleData` para formatos de fecha/número por idioma. Los campos `*_i18n` del contenido configurable no cambian (ADR-007).
**Consecuencias:** una sola build; las claves de traducción se mantienen a mano en los JSON.

### ADR-018 · SeaweedFS como S3 local en lugar de MinIO <a id="adr-018"></a>
**Contexto:** MinIO dejó de publicar imágenes Docker de la edición comunitaria (`minio/minio` ya no está disponible en Docker Hub).
**Decisión:** SeaweedFS (`chrislusf/seaweedfs`, API S3 en el puerto 8333) para desarrollo local. El código usará solo la API S3 estándar, por lo que el proveedor de producción ([ADR-042](#adr-042), Cloudflare R2) es independiente.
**Consecuencias:** sin autenticación en local; las credenciales y buckets se configurarán en la Fase 4 al crear el módulo `files`.

### ADR-019 · Angular 22 y Node 24 LTS <a id="adr-019"></a>
**Contexto:** Angular 22 requiere Node ≥ 22.22.3 o ≥ 24.15.
**Decisión:** Angular 22 (standalone, zoneless, Vitest como test runner) y Node 24 LTS en desarrollo y CI.
**Consecuencias:** los desarrolladores con nvm deben usar `nvm use 24.22.3` (o superior 24.x).

### ADR-020 · Tokens: JWT HS256 + refresh opaco rotativo <a id="adr-020"></a>
**Contexto:** API stateless consumida por la PWA y, más adelante, por Capacitor.
**Decisión:** access token JWT firmado con HS256 (secreto `JWT_SECRET`, ≥ 32 bytes), 15 min, con `sub` = id de usuario y `authorities` = `ROLE_*` + permisos. Refresh token opaco de 256 bits, 30 días, guardado como hash SHA-256 con `family_id`; se rota en cada uso y reutilizar uno ya rotado revoca la familia. Viaja en la cookie `hc_refresh` (HttpOnly, SameSite=Strict, `Path=/api/v1/auth`, `Secure` salvo en local). El frontend guarda el access token solo en memoria y recupera la sesión al arrancar con `/auth/refresh`.
**Consecuencias:** sin estado de sesión en servidor. Un cambio de roles/permisos o un bloqueo tarda hasta 15 min en reflejarse en el access token (el refresh ya falla al instante para cuentas no activas). Si en el futuro hay servicios separados que validen tokens, se pasará a RS256 con JWKS.

### ADR-021 · Login solo con email verificado <a id="adr-021"></a>
**Decisión:** las cuentas nacen `PENDING_VERIFICATION`; el login devuelve 403 `email-not-verified` hasta confirmar el email (enlace válido 24 h, reenviable). **Consecuencias:** evita cuentas con emails ajenos y spam; un paso más en el registro.

### ADR-022 · Entitlements efectivos calculados al consultar <a id="adr-022"></a>
**Contexto:** el modelo v3 proponía `user_entitlements` como proyección recalculada, lo que obliga a reprocesar a todos los usuarios al cambiar un plan.
**Decisión:** `user_entitlements` guarda solo concesiones (`GRANT`, `PROMOTION`); el efectivo se calcula con tres consultas (plan activo, `plan_features`, concesiones vigentes).
**Consecuencias:** cambiar límites de un plan es inmediato y no requiere jobs. Si el coste de consulta crece, se añadirá caché por usuario (invalidada con `EntitlementGranted`/cambios de plan).

### ADR-023 · Identity invoca a Entitlements <a id="adr-023"></a>
**Contexto:** `/me` necesita los entitlements (Identity → Entitlements); si además Entitlements escuchara `UserRegistered` habría un ciclo entre módulos, que Spring Modulith rechaza.
**Decisión:** Identity llama a `EntitlementService.assignDefaultPlan` en la misma transacción del registro. Entitlements no depende de ningún módulo.

### ADR-024 · Rate limiting de auth en memoria <a id="adr-024"></a>
**Decisión:** filtro con Bucket4j por IP y endpoint (`login`, `register`, `password/forgot`, `password/reset`, `verify-email/resend`), 10 peticiones/minuto (configurable con `hobbycenter.identity.auth-rate-limit-per-minute`). Respuesta 429 Problem Details `rate-limited` con `Retry-After`.
**Consecuencias:** válido con una sola instancia; con varias se moverá a Redis (Bucket4j tiene backend Redis).

### ADR-025 · RGPD mínimo <a id="adr-025"></a>
**Decisión:** `POST /me/export` devuelve al momento un JSON con cuenta, perfil, ajustes y entitlements. `DELETE /me` (con contraseña) da de baja al instante, revoca sesiones y libera el email; un job diario anonimiza (email, username, contraseña, perfil) las cuentas borradas hace más de 30 días.
**Consecuencias:** el export crecerá con cada fase (colección, listas…) y pasará a asíncrono con notificación cuando sea pesado.

### ADR-026 · Primer administrador por configuración <a id="adr-026"></a>
**Decisión:** la variable `BOOTSTRAP_ADMIN_EMAILS` (lista) da SUPER_ADMIN a esas cuentas al verificar su email o al arrancar si ya existen. **Consecuencias:** no hay credenciales por defecto ni usuarios sembrados; en producción se configura una sola vez.

### ADR-027 · Referencias entre módulos por código <a id="adr-027"></a>
**Contexto:** el modelo v3 enlazaba `menu_items`, `hobby_modules`, `widget_definitions` y `themes` con `permissions`, `features` y `modules` por id, lo que crea FKs entre módulos (Identity, Entitlements, Configuration).
**Decisión:** se guardan los **códigos** (`required_permission = 'admin.access'`, `required_feature = 'collection.export_csv'`, `module_code = 'COLLECTION'`). Solo `modules` (propiedad de Configuration) tiene FK.
**Consecuencias:** sin acoplamiento de esquema entre módulos; un código mal escrito no rompe nada (la entrada simplemente no se muestra). La UI de administración ofrece los códigos conocidos.

### ADR-028 · Primitivos ausentes en el JSON de entrada <a id="adr-028"></a>
**Contexto:** Jackson 3 (Spring Boot 4) rechaza por defecto un JSON al que le falta un campo primitivo (`int`, `boolean`), devolviendo un 400 poco claro.
**Decisión:** `spring.jackson.deserialization.fail-on-null-for-primitives: false`: un campo ausente toma su valor por defecto (0 / false). Los campos obligatorios se marcan con Bean Validation.

### ADR-029 · Caché de configuración <a id="adr-029"></a>
**Decisión:** caché en memoria (Spring Cache, mapa concurrente) para hobbies activos, definiciones de menú y ajustes, que se leen en cada petición; cualquier escritura de configuración vacía todas. La composición del menú por usuario no se cachea.
**Consecuencias:** simple y sin invalidaciones parciales. Con varias instancias habrá que invalidar por evento (o pasar a Redis).

### ADR-030 · Formato de los valores de atributos <a id="adr-030"></a>
**Decisión:** ver la tabla de [03 · Formato de los valores](03-dominios-ddd.md#valores-atributos). Importes en céntimos con moneda ISO 4217; fechas ISO; listas sin duplicados; referencias a items por UUID; claves desconocidas son error. El validador devuelve códigos (`REQUIRED`, `ABOVE_MAX`, …) que la UI traduce.
**Consecuencias:** Content (Fase 4) guarda los valores tal cual en `items.attributes` y puede indexarlos sin conversiones.

### ADR-031 · Menú: audiencia y plantillas por hobby <a id="adr-031"></a>
**Decisión:** cada entrada tiene `audience` (`ALL`, `ANONYMOUS`, `AUTHENTICATED`). Las entradas `HOBBY` sin hobby concreto son plantillas que se repiten en cada hobby activo (`/h/:hobby/...`), condicionadas por el módulo correspondiente; así cada fase añade su entrada (Catálogo, Colección…) una sola vez para todos los hobbies. Un nivel de anidación.

### ADR-032 · Content sin FKs hacia otros módulos <a id="adr-032"></a>
**Contexto:** `items` referencia hobby, tipo de contenido, categorías, tags, ficheros y usuarios, que son tablas de Configuration, Files e Identity.
**Decisión:** se guardan como ids **sin FK** (como en [ADR-027](#adr-027)); la integridad la garantiza Content al escribir usando las APIs públicas (`HobbyCatalog`, `FileCatalog`). `hobby_id` se denormaliza en `items` para filtrar por hobby sin consultar Configuration. Las FKs internas de Content (imágenes, categorías, tags, relaciones → items) sí existen.
**Consecuencias:** un módulo puede extraerse sin romper el esquema. Una categoría o tag borrado deja ids huérfanos, que la API ignora al pintar el item.

### ADR-033 · Migración de items al publicar una versión de schema <a id="adr-033"></a>
**Contexto:** pendiente desde la Fase 3: qué pasa con los items existentes cuando se publica una versión nueva del schema de su tipo.
**Decisión:** **migración perezosa**. Publicar no reescribe items. Cada item guarda `schema_version`. Al **editar** o **publicar** un item se valida contra el schema publicado **actual** y se actualiza `schema_version`; si no lo cumple (p.ej. un atributo nuevo obligatorio), la moderación recibe 422 `invalid-attributes` y debe corregirlo. La ficha muestra los atributos del schema actual y, al final, los valores de claves que ya no existen; el formulario de edición los descarta.
**Consecuencias:** publicar es instantáneo aunque haya miles de items. Los filtros por un atributo nuevo no encuentran items antiguos hasta que se completan. Si hiciera falta una migración masiva (renombrar una clave) se hará con un job explícito cuando aparezca el caso.

### ADR-034 · Búsqueda del catálogo <a id="adr-034"></a>
**Decisión:** PostgreSQL sin motor externo. `search_vector` lo calcula la aplicación al guardar (los atributos `searchable` dependen del schema, así que no puede ser una columna generada), con configuración `simple` (multi-idioma, sin stemming) y sin acentos (`hc_unaccent`). La consulta convierte cada palabra en prefijo (`zeld:* & bre:*`) y añade coincidencia parcial del título (trigram) para que funcione mientras se escribe. Filtros sobre atributos con `@>` (índice GIN `jsonb_path_ops`) para valores exactos y comparaciones numéricas o de fecha para rangos. Sintaxis: `attr=clave:v1|v2` y `attr=clave:min..max` (cambia el `attr.clave=` del borrador: un parámetro repetible lo puede generar el cliente OpenAPI; se usa `|` porque Spring parte por comas las listas).
**Consecuencias:** sin infraestructura extra. Cambiar los atributos `searchable` de un schema no reindexa los items hasta que se editan (deuda). Si la búsqueda crece (facetas, relevancia multilingüe) se evaluará OpenSearch/Meilisearch.

### ADR-035 · Ficheros: imágenes detectadas por contenido y URLs firmadas <a id="adr-035"></a>
**Decisión:** el backend recibe la subida (multipart, máx. 5 MB), detecta el tipo por los primeros bytes (JPEG, PNG, GIF, WebP; no se confía en el `Content-Type` del cliente), lee las dimensiones y la guarda en S3 con clave `<propósito>/<uuid>.<ext>`. `GET /files/{id}` responde 302 a una URL firmada de 1 h; el frontend usa siempre la URL de la API (`/api/v1/files/{id}`). En local, SeaweedFS sin autenticación con credenciales fijas de desarrollo; el bucket se crea solo (`hobbycenter.files.create-bucket`). En los tests el almacenamiento es en memoria (`ObjectStorage`).
**Consecuencias:** el bucket puede ser privado en producción. Pendiente: miniaturas, borrado de ficheros huérfanos y límite de subidas por usuario.

### ADR-036 · Estados de seguimiento configurables por hobby <a id="adr-036"></a>
**Contexto:** cada hobby necesita estados distintos (jugando, leyendo, viendo…).
**Decisión:** los estados viven en la configuración del módulo `TRACKING` del hobby: `hobby_modules.config = {"states": [{"code": "PLAYING", "label": {"es": "Jugando", "en": "Playing"}}, …]}`, en el orden del tablero. Si no hay, se usan unos genéricos (`BACKLOG`, `IN_PROGRESS`, `ON_HOLD`, `COMPLETED`, `DROPPED`). El seguimiento solo se permite en tipos con `is_trackable`. Los estados son los mismos para todos los tipos de un hobby (lo bastante para el MVP; si un hobby necesita estados por tipo se añadirá `byType` a la misma config).
**Consecuencias:** un hobby nuevo funciona sin configurar nada; Gaming (Fase 7) definirá los suyos en su seed. Quitar un estado de la config no cambia los items que lo tienen (dejan de aparecer en el tablero hasta que se cambien).

### ADR-037 · Collection denormaliza y filtra en memoria <a id="adr-037"></a>
**Contexto:** los títulos y atributos de los items están en Content y un módulo no consulta las tablas de otro.
**Decisión:** `user_items` guarda `hobby_id` y `content_type_id` del item. Los listados del usuario cargan sus relaciones del hobby (como mucho `collection.max_items`, 5000 en FREE), piden los resúmenes a `ItemCatalog` en bloque y filtran por texto, ordenan y paginan en memoria.
**Consecuencias:** sin acoplamiento de esquema y suficiente para colecciones personales. Si los límites crecen mucho, se pasará a una proyección de lectura (tabla de Collection con el título actualizado por eventos de Content).

### ADR-038 · Privacidad de colección, wishlist y listas <a id="adr-038"></a>
**Decisión:** otra persona ve una sección (colección, wishlist, listas) si el perfil es `PUBLIC` **y** el ajuste correspondiente (`showCollection`, `showWishlist`, `showLists`) está activo; si no, 403 `private-content`. `FRIENDS` cuenta como privado hasta que exista Social (Fase 8). Además, cada item puede ocultarse (`user_items.visibility = PRIVATE`) y cada lista es `PUBLIC` o `PRIVATE`. Las vistas públicas no incluyen precios ni notas. El dueño siempre lo ve todo.
**Consecuencias:** las reglas viven en un único sitio (`UserDirectory.PublicUser.visibleTo`) para reutilizarlas en actividad y dashboards públicos.

### ADR-039 · Rejilla del dashboard: orden + colocación en el servidor <a id="adr-039"></a>

> Los tamaños elegidos y la colocación en el servidor los sustituye el [ADR-370](#adr-370).
**Contexto:** el editor necesita mover y redimensionar widgets sin solapes, en escritorio y en móvil. `gridstack` permite colocación libre pero añade una dependencia grande y su propia gestión del DOM, que encaja mal con Angular sin zonas.
**Decisión:** el usuario decide el **orden** (arrastrando con `cdkDropList` en orientación `mixed`) y el **tamaño** (ancho 3/4/6/8/12 de 12 columnas, alto 1–4 filas, respetando los mínimos del widget). El servidor coloca cada widget, en ese orden, en el primer hueco libre de una rejilla de 12 columnas (`GridLayout`) y guarda `position`, `x`, `y`, `w`, `h`. Es el mismo algoritmo que CSS Grid con `grid-auto-flow: dense`, así que el frontend pinta con `span` y coincide con lo guardado. En móvil, una columna en el mismo orden.
**Consecuencias:** sin solapes ni validación de posiciones en el cliente; no hay huecos voluntarios ni posiciones arbitrarias (un widget pequeño puede subir a rellenar un hueco). `x, y` quedan disponibles para clientes que no usen CSS Grid (app móvil).

### ADR-040 · Datos de widgets y dashboards públicos <a id="adr-040"></a>
**Decisión:** cada widget pide sus datos con `GET /dashboards/{id}/widgets/{widgetId}/data` (dueño o visitante) y el editor usa `POST /me/widgets/preview` para los que aún no están guardados. Los datos los calcula Dashboard a partir de `CollectionInsights` (API pública de Collection). Un dashboard lo ve otra persona si es `PUBLIC` y el perfil del dueño es público ([ADR-038](#adr-038)); dentro, los widgets de colección y seguimiento exigen `showCollection` y el de wishlist `showWishlist` (si no, `state: PRIVATE`), nunca salen importes ni items privados, y un widget cuyo módulo, catálogo o feature ya no está disponible devuelve `UNAVAILABLE` en lugar de romper el dashboard. Widgets y temas se referencian por código, sin FK ([ADR-032](#adr-032)).
**Consecuencias:** un widget lento o caído no bloquea el resto; varias peticiones por dashboard (una por widget). Un widget nuevo necesita su migración (definición), su caso en `WidgetDataService` y su caso en `hc-widget-body`.

### ADR-041 · Hosting: VPS Hetzner + Docker Compose + Caddy <a id="adr-041"></a>
**Contexto:** P1. La beta cerrada necesita un entorno de staging barato y reproducible; el equipo es pequeño y el sistema es un monolito con PostgreSQL.
**Decisión:** un VPS de Hetzner Cloud por entorno (staging primero; producción igual) con `infra/deploy/docker-compose.yml`: imagen `web` (Caddy: sirve la SPA, proxy inverso de `/api` y `/actuator/health*`, HTTPS automático con Let's Encrypt), imagen `backend` (perfil `prod`) y PostgreSQL 16 en un volumen local. Las imágenes se construyen en GitHub Actions y se publican en GHCR (`deploy.yml`); el despliegue a staging es por SSH (`docker compose pull && up -d`) y solo corre si el repositorio tiene `STAGING_HOST`. Copias de PostgreSQL diarias con `backup.sh` (pg_dump comprimido, retención local y subida a un bucket de R2). Guía: [despliegue](guias/03-despliegue.md).
**Alternativas descartadas:** PaaS (Railway, Render, Fly.io): sin servidor que mantener, pero 3-5 veces más caro con base de datos gestionada y menos control; Kubernetes: desproporcionado para un monolito.
**Consecuencias:** coste fijo bajo y el mismo Compose que en local; a cambio, actualizaciones del sistema, copias y monitorización son responsabilidad propia. Una sola instancia del backend (caché, rate limiting y jobs programados en memoria siguen siendo válidos); escalar horizontalmente exigirá revisar esa deuda.

### ADR-042 · Almacenamiento S3 de producción: Cloudflare R2 <a id="adr-042"></a>
**Contexto:** P8. Las imágenes de usuarios y las portadas importadas viven en S3 ([ADR-009](#adr-009)); el código solo usa la API S3 estándar.
**Decisión:** Cloudflare R2 en staging y producción (un bucket por entorno y otro para copias de seguridad, con tokens separados). Configuración con `S3_ENDPOINT=https://<account-id>.r2.cloudflarestorage.com`, `S3_REGION=auto` y path-style (ya activado en `S3ObjectStorage`). Las descargas siguen siendo por URL firmada.
**Alternativas descartadas:** Hetzner Object Storage (mismo proveedor que el VPS, pero cuota mínima mensual y sin CDN); AWS S3 (se paga la salida de datos, lo más caro para servir imágenes).
**Consecuencias:** sin coste de salida y 10 GB gratis; más adelante se puede servir lo público por un dominio propio de R2 con CDN en vez de URLs firmadas.

### ADR-043 · Integraciones con catálogos externos <a id="adr-043"></a>
**Contexto:** la Fase 7 importa juegos de IGDB, y otras fases traerán más proveedores (AniList, Scryfall…).
**Decisión:**
- Módulo `integration` con un **conector por proveedor** (`CatalogConnector`: buscar, obtener registros, populares, cambiados desde una fecha, descargar imagen) y un **motor común** (`ImportEngine`) que crea o actualiza el item, descarga las imágenes nuevas y mantiene `external_references`.
- Content expone `ItemImporter` (API pública): los items importados se publican con origen `INTEGRATION`; los atributos que no pasan el schema se descartan uno a uno en vez de rechazar el item; al reimportar se sobrescriben los campos que trae el proveedor y se conservan categorías, tags y el resto de atributos. Files expone `ImageStore` para guardar imágenes con las mismas validaciones que una subida.
- La **traducción de ids** del proveedor a opciones del schema (plataformas, géneros, modos, tipo para DLC) es dato (`integrations.mapping`, editable desde admin); un id sin entrada se ignora.
- **Credenciales** cifradas con AES-256-GCM (`INTEGRATION_ENCRYPTION_KEY`), nunca devueltas por la API.
- **Jobs**: `FULL` (importa o refresca los N más populares), `INCREMENTAL` (refresca los ya importados que cambiaron desde la última sincronización; programable con `schedule_cron`, en UTC hasta [ADR-343](#adr-343)) y `SINGLE` (importación a petición). Se ejecutan de uno en uno en un hilo propio; una huella (`checksum`) evita reescribir lo que no cambió y las imágenes ya descargadas se reutilizan (`external_references.media`). Un item importado que se borró no se recrea en la sincronización incremental.
- **Usuarios**: con la feature `content.propose` pueden buscar en el proveedor (20 búsquedas/min) e importar un item (cuenta para `content.max_proposals_per_day`); si ya estaba importado se devuelve el existente. Un DLC importa también su juego base y los relaciona (`EXPANSION_OF`).
- **IGDB**: token de Twitch (client credentials) en memoria hasta poco antes de caducar, peticiones espaciadas para no pasar de 4/s, solo campos estables de la API; un DLC se detecta por `parent_game` (o por el campo de tipo configurado en el mapping: `typeField` + `dlcTypeIds`).
**Consecuencias:** añadir un proveedor es un conector y su fila en `integrations`; los datos importados pasan a ser del catálogo y se pueden editar, pero la siguiente sincronización con cambios en el proveedor sobrescribe los campos importados.

### ADR-044 · Grafo social en Identity, actividad desde eventos y bandeja in-app <a id="adr-044"></a>
**Contexto:** la Fase 8 añade seguir, amistades, bloqueos, feed, comentarios, reacciones, menciones y notificaciones. La visibilidad «solo amigos» del perfil y los bloqueos afectan a Collection y Dashboard (que leen la privacidad de Identity), mientras que el feed de Social escucha eventos de Collection: con el grafo en Social habría un ciclo Collection → Social → Collection. Además Identity usaba `EmailSender` de Notification, y Notification escucha eventos de Identity: otro ciclo.
**Decisión:**
- El **grafo social** (`follows`, `friendships`, `user_blocks`) vive en **Identity**, con la API pública `SocialGraph` y los eventos `UserFollowed`, `FriendRequestSent`, `FriendRequestAccepted` y `UserBlocked`. `UserDirectory` decide la visibilidad del perfil: el dueño siempre; nadie si hay bloqueo en cualquier sentido; PUBLIC todos, FRIENDS solo amigos, PRIVATE nadie (`canViewProfile`, `canSee` para cada sección). Collection y Dashboard pasan a usar `canSee`, así que «solo amigos» funciona ya en colección, wishlist, listas y dashboards.
- Un **bloqueo** borra los follows y la amistad entre los dos e impide seguir, pedir amistad y ver perfil, actividad y comentarios en ambos sentidos.
- **Social** genera la actividad escuchando eventos (Collection: añadido a colección / wishlist, cambio de estado, lista pública; Identity: seguir) con `@ApplicationModuleListener` y evita duplicados en 12 h. La **visibilidad se decide al leer** (bloqueos, perfil, ajuste de la sección y `showActivity`, item marcado privado al crearla), así un cambio de privacidad afecta también a la actividad pasada. El feed (propia + seguidos + amigos) se pagina por cursor con el id (UUID v7).
- **Notification** guarda la bandeja in-app (`notifications`) y las preferencias por tipo (`notification_preferences`, canal `IN_APP`; Fase 9 añade email y push). Escucha eventos de Identity, Social y Content (propuesta publicada o rechazada); no notifica a uno mismo, ni con bloqueo, ni tipos desactivados. El contador de no leídas se consulta cada minuto (sin WebSocket).
- `EmailSender` pasa a `shared.mail` (infraestructura SMTP, sin lógica de negocio).
- **Tiempo real con Server-Sent Events**: `GET /me/notifications/stream` envía el contador de no leídas al conectar y cada vez que cambia (aviso nuevo o marcar como leídas), con un comentario cada 25 s para mantener la conexión. El frontend lo lee con `fetch` (EventSource no permite la cabecera `Authorization`), reconecta con espera creciente y renueva el token si caducó; queda un sondeo cada 5 minutos de respaldo. Se eligió SSE frente a WebSocket porque el canal es de servidor a cliente y pasa por Caddy y el proxy de desarrollo sin configuración.
- **Datos personales**: Identity define `PersonalDataContributor`; cada módulo aporta su sección a la exportación (`social`, `activity`, `notifications`) y borra lo suyo al recibir `UserAnonymized` (Identity borra el grafo en la misma transacción).
- **Moderación de lo social**: se pueden reportar actividades y comentarios (`ActivityCatalog`, API pública de Social, comprueba que el reportante los ve); moderación ve y borra cualquier actividad o comentario desde `/activity/:id`.
**Consecuencias:** sin ciclos entre módulos (verificado por `ModularityTests`). Las consultas del feed filtran en memoria por privacidad (hasta 5 lotes por página); suficiente para la beta, revisar con muchos seguidos. Los streams SSE viven en memoria: con varias instancias del backend hará falta repartir los avisos (Redis o `LISTEN/NOTIFY` de PostgreSQL).

### ADR-045 · Notificaciones externas: entregas con reintentos, Web Push propio y resumen <a id="adr-045"></a>
**Contexto:** la Fase 9 lleva los avisos fuera de la app (email y push) sin perder ninguno si el proveedor falla, y sin molestar más de la cuenta.
**Decisión:**
- Cada notificación in-app genera una **entrega** por canal externo (`notification_deliveries`) si el canal está activo globalmente (`notification_channels`) y en las preferencias del usuario para ese tipo. Un proceso cada 15 s reserva lotes (`FOR UPDATE SKIP LOCKED` y un plazo de un minuto), vuelve a comprobar canal, preferencia y que no se haya leído ya, y envía; si falla reintenta con espera creciente (1 min, 5 min, 30 min, 2 h, 12 h) hasta 5 intentos (`FAILED`). Sin destinatario, sin suscripciones o con el canal desactivado queda `SKIPPED`.
- **Valores por defecto por tipo**: la bandeja siempre; email solo para lo que pide acción o respuesta (solicitud de amistad, mención, revisión de propuestas); push casi todo salvo reacciones (la suscripción del navegador ya es una aceptación explícita).
- **Web Push sin dependencias**: cifrado `aes128gcm` (RFC 8291/8188) y VAPID (RFC 8292, JWT ES256) con el JDK; claves VAPID por configuración (sin ellas, canal desactivado). Las suscripciones que el servicio da por caducadas (404/410) o con claves inválidas se borran. El aviso usa el formato del service worker de Angular (abre la página al pulsar).
- **Resumen por email** de lo no leído, opcional (diario o semanal; **desactivado por defecto**), solo si hay novedades desde el último.
- `EmailSender.deliver` lanza al fallar (para reintentar); `send` sigue sin lanzar para los emails que el usuario puede volver a pedir.
**Alternativas descartadas:** librería `web-push` (dependencias antiguas de HTTP y BouncyCastle); colas externas (innecesarias con una instancia: la tabla de entregas es la cola).
- **Textos configurables**: asunto/título y texto de cada tipo (y del resumen) en `notification_templates` (`*_i18n`), editables en `/admin/notifications` con marcadores `{actor}`, `{title}`, `{reason}`, `{count}`; cacheados en memoria.
- **Baja en un clic** (RFC 8058): cada email lleva `List-Unsubscribe` (URL de la API con token) y `List-Unsubscribe-Post`, y un enlace a `/unsubscribe?token=` que pide confirmación (los antivirus que abren enlaces no dan de baja). El token, firmado con HMAC, no caduca y solo desactiva el email de ese tipo (o el resumen).
- **Interruptor global por canal** en administración (la bandeja no se puede apagar) con estadísticas de entregas de 7 días.
**Consecuencias:** entrega fiable y auditable por canal; la lógica de reintentos es propia. Los emails de Identity (verificación, recuperación) siguen con textos en código.

### ADR-046 · Login con Google (OIDC) en el backend <a id="adr-046"></a>
**Contexto:** la Fase 9 añade «Continuar con Google» y la vinculación de cuentas, manteniendo el modelo de sesión existente (access token JWT + refresh en cookie HttpOnly, [ADR-020](#adr-020)).
**Decisión:**
- **Flujo de código con PKCE en el backend**: `GET /auth/oauth/google/start` redirige a Google con `state`, `nonce` y `code_challenge`; el estado viaja en una cookie firmada (HMAC con el secreto JWT, `SameSite=Lax`, 10 min). `GET /auth/oauth/google/callback` canjea el código, valida el ID token con las claves públicas de Google (firma, emisor, audiencia, caducidad y `nonce`), deja la cookie de refresh y redirige a `/auth/callback` de la web, que recupera la sesión como al arrancar. El token nunca pasa por la URL.
- **Correspondencia de cuentas**: cuenta Google ya vinculada → entra; si no, y Google confirma el email, se vincula a la cuenta con ese email (si estaba sin verificar se verifica y **se le quita la contraseña**, para cerrar la toma de cuenta por pre-registro); si no existe, se crea (con el registro abierto; nombre de usuario a partir del email, idioma del `locale`). Un email no verificado por Google no crea ni vincula nada.
- **Vincular desde la cuenta**: `POST /me/oauth/google/link-token` da un token firmado de 5 min que se pasa a `start?link=`; una cuenta de Google solo puede estar en un usuario. **Desvincular** exige otra forma de entrar (contraseña). Las cuentas sin contraseña pueden crear una sin la actual y borrarse sin contraseña (basta la sesión).
- Configuración por `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`; sin ellas el botón no aparece (`GET /auth/providers`).
**Alternativas descartadas:** `spring-security-oauth2-client` con sesión de servidor (la API es sin estado y la sesión es propia); flujo implícito o tokens en el frontend (peor seguridad).
**Consecuencias:** un solo modelo de sesión para todos los métodos de entrada; añadir otro proveedor OIDC es configuración más su correspondencia de claims.

### ADR-047 · Comunidades: permisos, roles, moderación y relación con otros módulos <a id="adr-047"></a>
**Contexto:** la Fase 10 añade comunidades (ligadas a un hobby o libres) con foros, topics y posts, que deben convivir con la moderación de plataforma, las notificaciones, la actividad y el RGPD sin crear ciclos entre módulos.
**Decisión:**
- **Lectura**: una comunidad pública la lee cualquiera (también sin sesión); una privada solo sus miembros activos (los demás ven la ficha, no los foros). **Escritura**: solo miembros `ACTIVE`; en un topic bloqueado solo escriben los moderadores (422 `topic-locked`).
- **Alta**: unirse a una pública es inmediato; a una privada crea una solicitud `PENDING` que aprueban los moderadores (aviso a ellos y al solicitante). Un `BANNED` no puede volver a unirse (403 `community-banned`).
- **Roles**: `OWNER` (uno, no puede abandonarla: 422 `owner-cannot-leave`; edita y borra la comunidad, nombra moderadores), `MODERATOR` (aprueba, expulsa, banea miembros —no a otros moderadores—, fija, bloquea y borra topics y posts, gestiona foros), `MEMBER`. Los moderadores de plataforma (`moderation.report.manage`) moderan cualquier comunidad. Nadie modera al propietario (422 `cannot-moderate-owner`).
- **Crear comunidades** por entitlements: `community.create` y `community.max_owned` (FREE: 3). Una comunidad de hobby exige el módulo `COMMUNITY` activo en ese hobby. Cada comunidad nace con el foro «General»; un foro solo se borra vacío (422 `forum-not-empty`).
- **Posts**: el primero de un topic es su mensaje inicial; las respuestas pueden citar otro post (`reply_to_id`). Borrar un post lo marca como eliminado (se mantiene el hueco para no romper el hilo); borrar el post inicial borra el topic. Los posts de usuarios bloqueados se ocultan. Paginación de 20 posts; la vista del topic abre en la última página.
- **Integración** por eventos y APIs del módulo `community` (que solo depende de Identity, Configuration y Entitlements): Notification avisa de respuestas al autor del topic y al citado, menciones `@usuario`, solicitudes y aprobaciones (`COMMUNITY_*`, textos editables); Social genera la actividad `POSTED_TOPIC` solo en comunidades públicas y la oculta si el topic deja de ser visible; Moderation admite reportes de tipo `POST` (con enlace al post en administración) usando `CommunityCatalog`.
- **Leído por topic** (`community_topic_reads`): se guarda la fecha del último post visto por usuario y topic; ver una página avanza la marca y lo propio cuenta como leído. Sin sesión no hay marcas.
- **Búsqueda** en los foros de una comunidad con `LIKE` (un resultado por topic): suficiente para el volumen esperado; un índice de texto completo queda para cuando haga falta.
- La moderación de la plataforma puede **borrar el contenido al resolver un reporte** (actividades, comentarios y posts), quedando registrado como acción `HIDE`.
- **RGPD**: la exportación incluye membresías, topics y posts. Al anonimizar: sus posts pasan a «[eliminado]», sus topics sin respuestas se borran, la propiedad pasa al moderador más antiguo (o al miembro más antiguo; sin nadie, la comunidad se borra) y se eliminan sus membresías.
**Alternativas descartadas:** permisos de comunidad como permisos RBAC de plataforma (no son globales, dependen de la membresía); borrado físico de posts (rompe citas y paginación); topics privados por foro (complejidad sin necesidad en v1).
**Consecuencias:** el módulo es autónomo y otros lo consumen por eventos; la lógica de permisos está centralizada en un único cálculo de acceso por comunidad.

### ADR-048 · Noticias: fuentes RSS/Atom, importación, deduplicación y relación con items <a id="adr-048"></a>
**Contexto:** la Fase 11 añade noticias por hobby importadas de fuentes externas, relacionadas con items del catálogo y con un widget en el dashboard, sin depender de servicios de pago ni de librerías nuevas.
**Decisión:**
- **Fuentes**: feeds **RSS 2.0, RSS 1.0 (RDF) y Atom** que da de alta la administración (permiso `news.manage`) por hobby, con idioma e intervalo de importación (15-1440 min). El tipo `API` del modelo se deja para cuando haya un proveedor concreto (el `CHECK` solo admite `RSS`).
- **Importación**: un programador revisa cada minuto qué fuentes activas tocan según su intervalo (solo de hobbies con el módulo `NEWS`); también «Importar ahora» desde administración. Se leen las 50 primeras entradas; sin enlace http(s) o sin título se descartan. La fecha que falta o está en el futuro pasa a ser la de importación. El resultado (o el error) queda en la fuente (`last_fetched_at`, `last_error`).
- **Lectura segura**: parser XML de la JDK sin DTD ni entidades externas (XXE); descarga con tiempo máximo (15 s) y tamaño máximo (2 MB); redirecciones seguidas a mano (3 como máximo) comprobando cada destino; **se rechazan las direcciones locales, privadas y de enlace local** salvo con `hobbycenter.news.allow-private-addresses` (solo perfil local y tests). Título y resumen se guardan como texto plano (sin HTML) y el resumen se recorta a 500 caracteres.
- **Deduplicación**: única por (`source_id`, `external_id`) —`guid`/`id` o, si falta, la URL— y por (`hobby_id`, `url`) entre fuentes; se inserta con `ON CONFLICT DO NOTHING`. Una noticia oculta sigue en la tabla para no volver a importarse.
- **Relación con items** automática al importar: items publicados del hobby cuyo título (4 caracteres o más) aparece como palabras completas en el **título** de la noticia, sin acentos ni mayúsculas, como mucho 5 (`ItemCatalog.mentionedIn`). No se mira el resumen para evitar falsos positivos.
- **Imágenes**: se enlaza la URL de la fuente (enclosure, `media:content`/`media:thumbnail` o la primera `<img>`), sin descargarla; el navegador la pide sin `Referer`. La noticia abre la web original en otra pestaña.
- **Moderación**: `news.manage` oculta una noticia (`hidden_at`); borrar una fuente borra sus noticias. **Retención**: cada noche se borran las de más de 365 días (configurable).
- **Lectura pública** `GET /news?hobby=&item=` (también sin sesión) y widget `NEWS` vía `NewsCatalog`: del hobby del dashboard o, en el global, de los hobbies que sigue el dueño.
**Alternativas descartadas:** librería de feeds (Rome) —una dependencia más para un formato pequeño—; descargar y servir las imágenes —coste de almacenamiento y derechos—; relacionar por texto completo o por el resumen —demasiados falsos positivos—; un job por fuente con cron propio —un intervalo en minutos basta—.
**Consecuencias:** el módulo `news` solo depende de Configuration y Content, y Dashboard lo consume; el programador está pensado para una instancia (como el resto de jobs); la comprobación de direcciones privadas se hace al resolver el nombre, no protege contra un DNS que cambie entre la comprobación y la conexión (riesgo aceptado: las fuentes solo las da de alta la administración).

### ADR-049 · Reseñas, estadísticas y logros: reglas, privacidad y relación con otros módulos <a id="adr-049"></a>
**Contexto:** la Fase 12 (beta abierta) añade reseñas con nota media, estadísticas personales y logros configurables, que tocan Content, Collection, Community, Social, Notification, Moderation y Dashboard sin crear ciclos entre módulos.
**Decisión:**
- **Un módulo `engagement`** con tres partes. Depende de Identity, Configuration, Content, Collection, Community y Files; Social, Notification, Moderation y Dashboard dependen de él (eventos y `EngagementCatalog`). **La nota media no se guarda en `items`**: Content no puede depender de Engagement (ciclo), así que la ficha la pide a `GET /items/{id}/reviews` (resumen + reparto). Ordenar el catálogo por nota queda como deuda.
- **Reseñas**: una por usuario e item (`PUT /items/{id}/reviews/me` crea o edita), nota 1-10 obligatoria, título y texto opcionales, aviso de spoilers (solo con texto). Solo en items publicados de hobbies con el módulo `REVIEWS`. Las de usuarios bloqueados en cualquier sentido no se muestran ni cuentan para quien mira. Borrado lógico; al anonimizar se borran. Se pueden reportar (`REVIEW`) y borrar al resolver el reporte. La reseña nueva (no sus ediciones) genera la actividad `REVIEWED` con la nota como etiqueta; al borrarla se borra la actividad.
- **Logros**: regla `{"metric", "threshold"}` sobre una métrica del usuario —`COLLECTION_SIZE`, `WISHLIST_SIZE`, `COMPLETED` (seguimiento `COMPLETED`), `REVIEWS`, `COMMUNITY_POSTS`— en un hobby o en todos, en lugar de contar eventos: el valor se calcula del estado actual, así que no hay contadores que se desincronicen. Se evalúan al llegar un evento que puede cambiar la métrica (colección, wishlist, seguimiento, reseña nueva, topic o respuesta) y **al consultar los propios logros**, con lo que un logro nuevo (o los usuarios anteriores a la fase) se conceden sin migraciones. Un logro desbloqueado no se pierde si la métrica baja. Cuentan los activos cuyo hobby (o alguno, si es global) tiene el módulo `ACHIEVEMENTS`. Al desbloquear: aviso `ACHIEVEMENT_UNLOCKED` (bandeja y push por defecto, editable). Los gestiona la administración (`achievement.manage`).
- **Estadísticas**: proyección de lectura sobre la colección (`CollectionInsights.stats`), sin tablas propias: totales, por hobby (solo hobbies con el módulo `STATISTICS`), añadidos por mes (12 meses, por la fecha de alta de la entrada), completados por año (`finished_at`) y reparto de la puntuación personal; más la nota media de sus reseñas y sus logros.
- **Privacidad**: estadísticas, logros y reseñas de otro usuario solo si se puede ver su perfil (y no hay bloqueo); la parte de colección solo si la muestra (`showCollection`), sin items privados ni importes. A otros solo se les muestran los logros desbloqueados; el progreso, solo al dueño.
**Alternativas descartadas:** nota media desnormalizada en `items` (ciclo Content ↔ Engagement, o un evento de vuelta que solo la mantendría eventualmente); reglas por conteo de eventos (se desincronizan al borrar y no sirven para logros nuevos); un módulo por cada parte (tres módulos pequeños con las mismas dependencias).
**Consecuencias:** sin contadores ni jobs; evaluar un logro cuesta unas consultas de agregación por evento, aceptable con el volumen esperado. Un usuario que no genera eventos ni consulta sus logros no recibe los nuevos hasta que lo haga.

### ADR-050 · Hobbies adicionales: configuración sembrada y conectores sin cambios de esquema <a id="adr-050"></a>
**Contexto:** la Fase 13 añade seis hobbies (Anime y manga, TCG, LEGO, Libros, Series y películas, Warhammer) con el criterio de aceptación de no cambiar el esquema de la base de datos: cada uno debe ser configuración más, si existe, una integración.
**Decisión:**
- **Solo datos** (`V20__additional_hobbies.sql`): hobbies activos con ids fijos (como Gaming en V10), tipos de contenido, schemas v1 publicados con sus atributos y opciones es/en, estados de seguimiento propios (todos usan `COMPLETED` como estado final, así funcionan las estadísticas y los logros de la Fase 12), módulos Colección, Wishlist, Listas, Seguimiento (salvo TCG), Reseñas, Estadísticas, Logros, Comunidad y Noticias, integraciones inactivas y un logro por hobby. No hay ninguna tabla ni columna nueva.
- **Un conector por proveedor** con un ayudante HTTP común (`ConnectorHttp`: ritmo de peticiones por proveedor, hasta 4 intentos con espera creciente ante 429 y errores 5xx —la API de Pokémon TCG falla a menudo de forma pasajera—, descarga de imágenes solo desde su CDN) y propiedades por proveedor (`hobbycenter.integration.<proveedor>.api-url`, `image-url`, `min-interval`):
  - **AniList** (GraphQL, sin clave): anime al tipo `ANIME` y manga a `MANGA` (`mangaType` del mapping; los ids son únicos entre ambos); sin contenido adulto; formato y estado con los códigos de AniList; géneros por mapping; cambios por `updatedAt`.
  - **Scryfall** (sin clave): cada carta es una impresión (id UUID de Scryfall), cartas de dos caras unidas; sin precios. Sin fechas de cambio: la sincronización incremental no refresca nada.
  - **Rebrickable** (clave gratuita `apiKey`): sets con tema y tema padre (lista de temas en memoria); el año va como atributo porque no hay fecha exacta.
  - **Open Library** (sin clave): obras `OL…W` con autores, páginas, ISBN-13 y editorial desde la búsqueda y sinopsis de la obra; populares = tendencias del mes; sin sincronización incremental.
  - **TMDB** (token de lectura v4 `accessToken`): ids `movie:N` / `tv:N` porque se solapan; series al tipo `SERIES` (`seriesType`); idioma de los textos en el mapping (`es-ES`); estado y géneros por mapping; como TMDB solo guarda 14 días de cambios, la incremental refresca todo lo importado y la huella evita reescrituras.
  - **Pokémon TCG API** (sin clave; ~30 peticiones/min, de ahí 2 s entre peticiones) y **YGOPRODeck** (Yu-Gi-Oh!, sin clave) importan al mismo tipo `CARD` con el atributo `game`. Pokémon: cada carta es una impresión, rareza por mapping (`rarities`, y «Rare…» → `RARE`), cambios por la fecha de actualización de la edición. Yu-Gi-Oh!: cada item es una carta (edición y rareza dependen de la impresión y no se importan), populares = «staples», sin incremental.
  - **Warhammer**: catálogo manual (propuestas de los usuarios y administración); no hay API pública fiable.
- **Títulos localizados**: `ExternalRecord` e `ItemImporter.ImportedItem` llevan `titleI18n` (es/en). TMDB los toma de sus traducciones en la misma petición (`append_to_response=translations`, prefiriendo España y Estados Unidos; si falta el inglés y la obra es inglesa, el título original); AniList da el inglés. Un título localizado ya guardado no se borra si el proveedor deja de darlo. La huella de importación incluye estos títulos, así que la primera sincronización tras el cambio reescribe una vez los items importados.
- **Credenciales opcionales**: una integración cuyo conector no pide claves se puede activar, probar y programar sin guardar credenciales (`credentialsReady`); en administración aparece «No necesita credenciales».
**Alternativas descartadas:** un conector genérico configurable por JSON (los proveedores difieren demasiado: GraphQL, lotes, ids compuestos); guardar precios de cartas (cambian a diario y no son del catálogo); hobbies en borrador hasta tener catálogo (los usuarios pueden proponer items desde el primer día).
**Consecuencias:** aceptación cumplida, sin deuda del modelo. Otro TCG (Lorcana, One Piece) sería otro conector sobre el mismo tipo `CARD` (atributo `game`). Las imágenes de todos los proveedores se copian a nuestro almacenamiento como en IGDB.

### ADR-051 · Una sola suscripción: Premium a 4,99 €/mes (resuelve P6b) <a id="adr-051"></a>
**Contexto:** la Fase 14 necesitaba definir PREMIUM y PREMIUM_PLUS (pendiente P6b). No hay aún datos de uso de la beta.
**Decisión (del responsable del proyecto, 2026-11-23):**
- **Una sola suscripción de pago**, `PREMIUM`: **4,99 €/mes o 49,99 €/año** (IVA incluido; unos dos meses gratis al año). `PREMIUM_PLUS` queda inactivo (se activaría con datos, sin código).
- **El plan gratuito no cambia** ([ADR-014](#adr-014)): se paga por uso intensivo, personalización y apoyo, nunca por lo básico.
- Premium: items en colección, listas e items por lista **sin límite**; 30 dashboards; 10 GB de imágenes; 25 comunidades propias; 100 propuestas al día; 200 anuncios en el mercado (Fase 15); y cuatro ventajas nuevas como features: `dashboard.premium_themes` (temas Aurora, Medianoche y Oro), `profile.supporter_badge` (insignia en el perfil), `stats.advanced` (gasto por mes y valor de la colección por hobby y moneda) y `early_access` (módulos de hobby o entradas de menú con `required_feature = 'early_access'`).
- **Prueba gratuita de 14 días** la primera vez; **fundadores de la beta**: quien tenga cuenta al desplegar la Fase 14 recibe 3 meses de las ventajas de Premium como concesiones `PROMOTION` (no es una suscripción: no hay que darla de baja).
**Consecuencias:** precios y límites son datos (`plans`, `plan_features`) y se pueden ajustar sin código; a quien ya paga se le respetará su precio (los precios de Stripe son inmutables: un precio nuevo es otro `price_…`).

### ADR-052 · Integración con Stripe: Checkout, Customer Portal y webhooks sin SDK <a id="adr-052"></a>
**Contexto:** cobrar Premium ([ADR-011](#adr-011)) sin guardar datos de tarjeta ni lógica de facturación propia, manteniendo Entitlements como única fuente de lo que tiene cada usuario ([ADR-006](#adr-006)).
**Decisión:**
- Módulo **`billing`**, que solo integra Stripe con su API HTTP (formularios y JSON; sin dependencia del SDK): **Checkout** en modo suscripción para el alta (precio mensual o anual, prueba de 14 días si nunca la usó, códigos promocionales, **Stripe Tax** con dirección de facturación obligatoria para el IVA de cada país), **Customer Portal** para cambiar tarjeta o periodo, ver facturas y cancelar, y **webhooks** firmados (`Stripe-Signature`, HMAC-SHA256, 5 minutos de tolerancia) como única vía de cambio de plan.
- Eventos tratados: `checkout.session.completed` (vincula el cliente de Stripe al usuario por `client_reference_id`) y `customer.subscription.*` (copia el estado en `billing_subscriptions`). Idempotencia con `billing_events` (id del evento). Estados `trialing`, `active` y `past_due` mantienen Premium (Stripe reintenta el cobro); `canceled`, `unpaid`, `incomplete_expired` y `paused` devuelven al gratuito. Una cancelación al final del periodo mantiene Premium hasta esa fecha.
- **Entitlements** expone `changePlan`: cierra la suscripción activa (`CANCELLED` si era la gratuita, `EXPIRED` si era de pago) y abre la nueva, con los ids de Stripe y el fin del periodo; siempre hay una sola activa. Billing nunca toca sus tablas.
- Configuración por variables de entorno (`STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_PRICE_MONTHLY`, `STRIPE_PRICE_YEARLY`); sin clave, los pagos aparecen como no disponibles y nada más cambia.
**Alternativas descartadas:** SDK de Stripe (una dependencia grande para cuatro llamadas); Stripe Elements con formulario propio (más PCI y más pantallas); activar Premium al volver de Checkout sin esperar al webhook (se podría falsificar la vuelta).
- **Avisos propios** (Notification escucha los eventos de `BillingEvents`): `PREMIUM_STARTED` (alta o vuelta a Premium), `PREMIUM_TRIAL_ENDING` (evento `customer.subscription.trial_will_end`, unos 3 días antes), `PREMIUM_PAYMENT_FAILED` (paso a `past_due`) y `PREMIUM_ENDED` (vuelta al gratuito); bandeja, email y push por defecto, textos editables y enlace a Ajustes › Suscripción.
- **Administración** (`/admin/billing`): editar qué da cada plan (features y límites, permiso `admin.billing.write`; efecto inmediato, [ADR-022](#adr-022)) y ver las suscripciones con su estado (`admin.billing.read`). Los precios no se editan en la web: van con los precios de Stripe.
**Consecuencias:** la web, al volver de Checkout, espera unos segundos a que llegue el webhook. El portal debe configurarse en el panel de Stripe (cancelación al final del periodo, cambio mensual/anual). Pruebas locales con un Stripe falso o con la CLI de Stripe (`stripe listen --forward-to`).

### ADR-053 · Marketplace v1: anuncios desde la colección, negociación y acuerdo sin pagos <a id="adr-053"></a>
**Contexto:** la Fase 15 abre la compraventa e intercambio entre usuarios sin cobrar en la plataforma ([ADR-011](#adr-011)): la plataforma registra el acuerdo y la reputación, y los usuarios pagan y envían por su cuenta.
**Decisión:**
- **Anuncio = item de mi colección**: solo se anuncia lo que está en la colección (`CollectionInsights.owned`) y no más unidades de las que se tienen; uno vivo por vendedor e item. Venta, intercambio o ambos; precio obligatorio si hay venta. Hasta 6 fotos (`LISTING_PHOTO`, propias). Caduca a los 60 días (tarea diaria a las 03:20 UTC); se puede editar mientras está activo. Gating por `marketplace.sell` y `marketplace.max_active_listings` (20 gratis, 200 Premium; [ADR-006](#adr-006)).
- **Negociación**: una oferta lleva importe y/o items de la colección del comprador (según el tipo). Quien la recibe acepta, rechaza o contraoferta; la contraoferta es otra oferta (`parent_offer_id`, `author_id` = quien responde) y la anterior queda `COUNTERED`. Una negociación abierta por comprador y anuncio; el autor puede retirarla.
- **Transacción**: aceptar crea la transacción `AGREED` y reserva el anuncio (las otras ofertas pendientes caducan). El vendedor marca `SHIPPED`; el comprador confirma la recepción (`COMPLETED`, también sin pasar por enviado si fue en mano) y el anuncio queda `SOLD`. Cualquiera cancela antes del envío (el anuncio vuelve a activo si no ha caducado) o abre una disputa después (`DISPUTED`: la ve moderación a través de los reportes; la plataforma no arbitra pagos).
- **Colección**: al completar, cada parte puede pulsar «Actualizar mi colección» (una vez, `seller_collection_at` / `buyer_collection_at`): el vendedor resta las unidades vendidas y suma los items recibidos en intercambio; el comprador suma las unidades (con el precio por unidad y la fecha) y resta lo que entregó. Lo hace Collection con su API pública `CollectionTransfers` y sus reglas (módulos, límite de items); si algo falla, no se aplica nada.
- **Mensajes** solo dentro de una transacción (para acordar pago y envío); no hay mensajería privada general. Aviso visible en el mercado, anuncio y transacción: la plataforma no interviene en el pago ni en el envío.
- **Reputación**: cada parte valora a la otra una vez (1-5 y comentario) cuando está completada; media, ventas y compras públicas en `/u/:username/feedback`.
- **Seguridad y privacidad**: los usuarios bloqueados no se ven ni negocian; anuncios reportables (`LISTING`) y retirables desde moderación; los datos del mercado entran en la exportación y la anonimización.
- **Avisos**: `MARKETPLACE_OFFER` (oferta o contraoferta recibida), `MARKETPLACE_OFFER_ACCEPTED`, `MARKETPLACE_OFFER_REJECTED`, `MARKETPLACE_TRANSACTION` (cambio de estado) y `MARKETPLACE_MESSAGE`; textos editables.
**Alternativas descartadas:** anuncios de items que no están en la colección (no se puede comprobar nada y llena el mercado de catálogo); chat general entre usuarios (más moderación; basta el de la transacción); cambiar la colección automáticamente al completar (no siempre refleja la realidad —un envío perdido, una unidad que no estaba registrada— y debe decidirlo cada parte).
**Consecuencias:** sin protección de pagos: la reputación y los reportes son la única garantía en v1. Stripe Connect (pago retenido hasta la entrega y comisión) será una v2 sobre las columnas ya reservadas (`fee_cents`, `payment_provider`, `payment_reference`).

### ADR-054 · Varias instancias del backend: candados, límites y avisos en PostgreSQL <a id="adr-054"></a>
**Contexto:** tareas programadas, límites de peticiones, streams SSE y cachés vivían en memoria: con dos instancias se ejecutaban tareas dos veces, los límites se multiplicaban y los avisos en tiempo real solo llegaban a quien estuviera conectado a la misma instancia.
**Decisión:** sin Redis ni otra pieza: lo que ya hay en PostgreSQL basta para el tamaño previsto.
- **Candado de tareas** (`shared.cluster.ClusterLock`, tabla `cluster_locks`): cada tarea programada (anonimización, purgas, caducidad del mercado, resumen por email, noticias, integraciones, mantenimiento de ficheros) se ejecuta en la instancia que toma el candado; las demás se saltan esa vuelta. Tiene caducidad (`lease`) por si la instancia cae a mitad; las operaciones del candado van en su propia transacción. Las entregas de notificaciones ya se repartían con `FOR UPDATE SKIP LOCKED`.
- **Límites de peticiones** (`shared.cluster.RateLimiter`, tabla `UNLOGGED rate_limits`): ventana fija por clave (IP y endpoint en login/registro; usuario en búsquedas de integraciones). Sustituye a Bucket4j en memoria (se quita la dependencia). Las subidas de ficheros cuentan sobre la tabla `files`.
- **Avisos entre instancias** (`shared.cluster.ClusterEvents`): `LISTEN/NOTIFY` de PostgreSQL. El contador de notificaciones sin leer se publica y cada instancia lo envía a sus streams SSE; las cachés locales (configuración, textos de avisos y de emails de cuenta) se vacían en todas al editar.
- **Integraciones**: el programador cuenta desde la última sincronización guardada (no desde un mapa en memoria) y un job sin terminar en 2 horas se da por interrumpido (antes, al reiniciar una instancia se marcaban como fallidos los de todas).
- **Feed de actividad**: el filtro de privacidad sigue aplicándose en Java con lotes adicionales hasta llenar la página: depende de la visibilidad de items, listas y perfiles, que son de otros módulos (ADR-032); no es un problema de varias instancias.
**Consecuencias:** se puede escalar a varias instancias detrás de Caddy sin cambios. Los `NOTIFY` salen al confirmar la transacción (los avisos SSE llegan tras el commit, como antes). Cada instancia mantiene una conexión de base de datos escuchando.

### ADR-055 · Moderación: avisar, suspender y ocultar desde un reporte <a id="adr-055"></a>
**Contexto:** desde un reporte solo se podía borrar el contenido; faltaba actuar sobre su autor y sobre items y listas.
**Decisión:**
- Al **resolver** un reporte: `removeContent` también **oculta** items (pasan a `REJECTED` con la nota; quien lo propuso recibe el aviso de propuesta rechazada) y **listas** (pasan a privadas); `warnAuthor` envía al autor un aviso `MODERATION_WARNING` con la nota; `suspendAuthor` (requiere `admin.user.write`) suspende la cuenta y cierra sus sesiones (`identity.UserModeration`), con el aviso `ACCOUNT_SUSPENDED` también por email aunque la cuenta ya no esté activa (`UserContacts.accountContact`). Nunca a uno mismo ni a administradores.
- El autor se calcula a partir del contenido con las APIs públicas de cada módulo (actividad, comentario, post, reseña, anuncio, lista, item propuesto) y se muestra en la cola de reportes.
- Los dos avisos de moderación son **obligatorios**: no aparecen en las preferencias ni se pueden desactivar.
- Los perfiles se pueden **reportar** desde su menú.
- Todo queda en `moderation_actions` (`HIDE`, `WARN`, `SUSPEND`, `RESOLVE`/`DISMISS`).
**Consecuencias:** la reactivación de una cuenta suspendida se hace en `/admin/users`. No hay suspensiones temporales (se pueden añadir con una fecha de fin).

### ADR-056 · Files: cuota, ritmo de subidas, miniaturas y ficheros huérfanos <a id="adr-056"></a>
**Decisión:**
- **Cuota**: el total de bytes de un usuario no puede superar `files.max_storage_mb` de su plan (500 MB gratis, 10 GB Premium); además, **60 subidas por hora**. Los ficheros del sistema (importaciones) no cuentan.
- **Miniaturas**: de JPEG, PNG y GIF de más de 480 px se guarda una miniatura (`thumb_key`); listados, tarjetas y avatares piden `?size=thumb` (`FileCatalog.thumbUrl`) y, si no hay, se sirve el original. La tarea nocturna genera las que faltan de ficheros anteriores (200 por noche). WebP no se redimensiona (ImageIO no lo lee).
- **Huérfanos**: cada módulo que guarda ids de ficheros implementa `files.FileReferences` (Identity: avatares y cabeceras; Content: portadas e imágenes; Community: imagen y cabecera; Marketplace: fotos). Cada noche, los ficheros con más de 24 h que ningún módulo reclama se marcan como borrados y se eliminan del almacenamiento (con su miniatura).
**Consecuencias:** un módulo nuevo que guarde ids de ficheros **debe** implementar `FileReferences` o sus ficheros se borrarán; está en la guía de desarrollo.

### ADR-057 · Catálogo: nota media en Content, facetas, URL y reindexado <a id="adr-057"></a>
**Contexto:** ordenar el catálogo por nota exige la nota en `items`, pero las reseñas son de Engagement, que depende de Content (Content no puede leer Engagement sin crear un ciclo).
**Decisión:**
- Content publica la API `ItemRatings` y guarda `rating_avg` y `rating_count`; Engagement la llama al crear, editar o borrar reseñas (y al anonimizar). Orden `sort=rating[,desc]`.
- **Facetas**: `GET /items/facets` cuenta, para los atributos filtrables de opciones (ENUM, MULTI_ENUM, BOOLEAN), los items de cada valor con los mismos filtros que la búsqueda salvo el del propio atributo.
- Búsqueda, categoría, orden y filtros del catálogo van en la URL.
- **Reindexado**: Configuration publica `SchemaPublished` y Content recalcula el índice de búsqueda de los items de ese tipo (por lotes de 200).
- **Descripción por idioma** (`description_i18n`), como el título: la rellenan los proveedores que la traen (TMDB) y se edita en el formulario; la UI muestra la del idioma del usuario.
**Consecuencias:** la nota copiada puede tardar lo que tarde la transacción de la reseña; es una copia derivada (se puede recalcular con la migración V28).

### ADR-058 · App móvil: Capacitor con la web desplegada, FCM, App Links y login con Google fuera del WebView <a id="adr-058"></a>
**Contexto:** la Fase 16 lleva HobbyCenter a Android (iOS después) con avisos push, enlaces que abren la app, cámara y publicación en Google Play, sin duplicar la aplicación web.
**Decisión:**
- **Capacitor 8** (9 desde el [ADR-117](#adr-117)) en `frontend/android` (`appId` `app.hobbycenter`). La app **carga la web desplegada** (`server.url`, `HOBBYCENTER_APP_URL`) en lugar de llevar la SPA dentro: cada despliegue de la web llega a la app sin pasar por Google Play, cookies y API son del mismo origen y no hace falta CORS. Sin conexión se muestra `mobile/www/offline.html` (`server.errorPath`). En el navegador el código nativo no se carga: `isNativeApp()` mira `window.Capacitor` y `NativeApp` se importa de forma diferida solo dentro de la app.
- **Push con FCM HTTP v1** sin SDK de Google en el backend: `FcmSender` firma un JWT RS256 con la cuenta de servicio (`FCM_SERVICE_ACCOUNT`, JSON o Base64), lo cambia por un token OAuth (en caché) y envía a `messages:send` con `data.path` (ruta a abrir al pulsar). Canal `MOBILE_PUSH` (V37 lo activa; «configurado» solo con cuenta de servicio); la preferencia de push de cada tipo vale para web y móvil. Los tokens de los móviles van en `device_tokens` (`ANDROID`/`IOS`) y se borran cuando FCM responde que ya no valen. La app registra el token al iniciar sesión y lo da de baja al cerrarla.
- **App Links**: los enlaces `https://<dominio>/...` abren la app y navegan a esa ruta. El backend sirve `/.well-known/assetlinks.json` con el paquete (`ANDROID_PACKAGE`) y las huellas SHA-256 (`ANDROID_CERT_SHA256`, separadas por comas: la de la clave de subida y la de firma de Google Play).
- **Login con Google**: Google no permite OAuth dentro de un WebView. En la app el botón abre el navegador del sistema (Custom Tab) con `client=app`; al volver, el backend no pone la cookie (sería del navegador, no de la app) sino que redirige a `/auth/app-callback?code=` con un **código de un solo uso** (2 min, guardado como SHA-256 en `app_login_codes`). Ese enlace abre la app (App Link), que canjea el código con `POST /auth/oauth/app-exchange` y recibe su cookie de refresh. Los errores también vuelven a la app (`?error=`) y se muestran en su pantalla de login.
- **Cámara**: los `<input type="file">` de fotos (items, anuncios, comunidades) llevan la directiva `hcNativePhoto`: en la app abren cámara o galería (plugin Camera) y entregan la foto al mismo `(change)`; en el navegador no cambian.
- **Compilación en CI**: no hace falta el SDK de Android en local. El job `android` sincroniza Capacitor y genera el APK de depuración en cada PR y, en `main`, el AAB de release firmado con el almacén de claves de los secretos; `google-services.json` también viene de un secreto (sin él la app funciona sin push).
**Consecuencias:** la app necesita conexión (no hay modo sin conexión más allá del aviso); los cambios nativos (plugins, permisos, icono) sí exigen una versión nueva en Google Play. El dominio y su `assetlinks.json` deben estar desplegados antes de publicar para que los enlaces se verifiquen. iOS queda para más adelante (mismo enfoque: `npx cap add ios`, APNs a través de FCM y Universal Links).

### ADR-059 · Escanear para añadir: lectura en el dispositivo, candidatos del catálogo y códigos aprendidos <a id="adr-059"></a>
**Contexto:** la Fase 17 añade items a la colección escaneando el código de barras (juegos, LEGO, libros) o el nombre de una carta. Ninguna API gratuita traduce EAN/UPC de juegos o LEGO a productos, y el OCR en el servidor exigiría instalar Tesseract en la imagen y procesar fotos de los usuarios.
**Decisión:**
- **Todo se lee en el dispositivo.** Códigos: `BarcodeDetector` del navegador si lo hay y, si no, ZXing (`@zxing/library`, JavaScript). Texto: Tesseract.js (WASM, inglés `best_int`), con el motor y el idioma **servidos desde nuestro dominio** (`/ocr`, copiados de `node_modules` al compilar; ~7 MB que se descargan la primera vez y quedan en caché del service worker). La foto nunca sale del dispositivo: solo se envían el código o el texto reconocido. Ambas librerías se cargan de forma diferida (no entran en el bundle inicial).
- **Candidatos, nunca automático.** `GET /items/scan/code` busca el código (y sus equivalentes UPC-A ↔ EAN-13 e ISBN-10 ↔ ISBN-13) en los códigos aprendidos y en los atributos de texto de los tipos del hobby (`attributes @> {clave: código}`, con el índice GIN). `POST /items/scan/text` compara cada línea leída con los títulos del hobby por trigramas (`pg_trgm`, índice existente) o por contención (el título completo aparece en la línea). El usuario elige el item y lo añade a su colección.
- **Códigos aprendidos** (`item_codes`): si un código no está en el catálogo, el usuario busca el item y confirma «Es este»; el código queda asociado y el siguiente que lo escanee lo encuentra. Límite de 60 por usuario y hora; quien edita el catálogo (`content.item.write`) los ve y quita en la ficha del item. Para ISBN sin resultado se ofrece la búsqueda en Open Library (`isbn:…`) con la importación existente.
- El reconocimiento de texto exige sesión (30 búsquedas por minuto); la búsqueda por código es pública.
- **Cámara**: `Permissions-Policy: camera=(self)` en Caddy (antes estaba bloqueada); en la app Android, el permiso de cámara ya existe (ADR-058).
**Consecuencias:** sin conexión con el catálogo no hay escaneo; la precisión del OCR depende de la luz y del encuadre (el texto reconocido se puede corregir antes de buscar). Los códigos aprendidos pueden ser erróneos: siempre se muestran como candidatos y se moderan desde la ficha.

### ADR-060 · Versión de la plataforma y novedades por versión <a id="adr-060"></a>
**Contexto:** se quiere una página con los últimos cambios, que permita elegir la versión y muestre siempre la última por defecto.
**Decisión:**
- **Versión semántica por fase**: la Fase N es la `0.N.0` (la versión del `pom.xml`, que expone `/api/v1/system/info`); las correcciones entre fases son `0.N.x`. La `1.0.0` será la release pública (Fase 20).
- **Novedades** en la tabla `releases` (módulo System): versión, fecha, título y cambios por tipo (`NEW`, `IMPROVED`, `FIXED`, `SECURITY`) en español e inglés; un borrador no se ve hasta publicarlo. La **última** es la publicada con la versión más alta (orden semántico, no alfabético).
- Página pública `/changelog` («Novedades» en el menú principal): sin `?v=` muestra la última; un selector permite ver cualquier otra y la deja en la URL. Se editan en `/admin/releases` (permiso `system.release.manage`).
- Cada fase añade su versión en la migración de la fase y sube la versión del `pom.xml` (regla en la guía de desarrollo y en CLAUDE.md). V38 siembra el historial de 0.1.0 a 0.17.0 (más 0.15.1, la deuda técnica).
**Consecuencias:** las novedades se escriben para usuarios (no son el registro técnico, que sigue siendo la bitácora).

### ADR-061 · IA: Claude Haiku 5.5 por defecto, proveedor intercambiable sin código y solo para Premium <a id="adr-061"></a>
**Contexto:** la Fase 18 añade ayudas de IA. Se quiere empezar con Claude Haiku (barato y suficiente para extraer y resumir), poder cambiar de IA sin tocar código y que las ayudas sean una ventaja de Premium.
**Decisión:**
- **Módulo `ai`** con la API `AiAssistant.completeJson(usuario, función, instrucciones, datos, JSON Schema)`: los demás módulos piden un objeto JSON que cumple un schema y no saben qué proveedor hay detrás.
- **Proveedor configurable en `/admin/ai`** (tabla `ai_settings`): proveedor, URL, modelo, clave (cifrada con `INTEGRATION_ENCRYPTION_KEY`, nunca se devuelve), precios por millón de tokens, presupuesto mensual y funciones activas. Dos protocolos: `ANTHROPIC` (SDK oficial de Java, salida estructurada con `output_config.format` y esfuerzo `low`) y `OPENAI_COMPATIBLE` (`/chat/completions` con `response_format: json_schema`), que cubre OpenAI, Mistral, Gemini, OpenRouter, Ollama o un servidor propio. Por defecto: Claude, `claude-haiku-5-5`, 0,10 $ / 0,50 $ por millón, 20 $ al mes, sin clave (desactivado hasta introducirla).
- **Solo Premium**: permiso del plan `ai.assist` (solo en PREMIUM) y límite `ai.daily_requests` (100 al día en PREMIUM); se cambian en `/admin/billing` sin código (ADR-006: nunca se comprueba el plan).
- **Control de gasto**: cada petición queda en `ai_usage` con tokens y coste estimado; al llegar al presupuesto del mes las ayudas se apagan hasta el mes siguiente. `GET /ai/status` dice qué funciones están disponibles para mostrar u ocultar los botones.
- **Seguridad**: el texto del usuario va marcado como datos en el mensaje y la salida está limitada por el schema; lo que devuelve la IA se valida antes de usarlo y el usuario siempre lo revisa. Las respuestas rechazadas por el proveedor dan 422 `ai-refused`; los fallos, 502 `ai-failed`.
- **Datos personales**: la exportación RGPD incluye cuántas peticiones hizo el usuario; al anonimizar, su uso queda sin usuario (se conserva el gasto).
**Consecuencias:** se envían al proveedor títulos, descripciones y noticias (no datos personales); la política de privacidad debe nombrar al proveedor antes de activarlo en producción. Cambiar de proveedor o de modelo no exige desplegar.

### ADR-062 · IA: autocompletar la ficha al proponer un item <a id="adr-062"></a>
**Decisión:** «Rellenar con IA» en el formulario de propuesta (Premium). Con el título y la descripción, la IA devuelve los atributos del schema del tipo (cada uno de su tipo o null, opciones cerradas como `enum`) y una descripción breve en el idioma del usuario. Content valida cada valor con `AttributeValidator` y descarta los que no cumplen; el formulario solo rellena los campos vacíos y avisa de que hay que revisarlos. Las referencias a otros items no se proponen.
**Consecuencias:** la propuesta sigue pasando por revisión; la IA puede equivocarse (se pide null antes que inventar).

### ADR-063 · IA: resumen de noticias en el idioma del usuario <a id="adr-063"></a>
**Decisión:** «Resumir con IA» en cada noticia (Premium): 2-3 puntos en el idioma del usuario (traduce si la noticia está en otro) a partir del titular y la entradilla. Se genera la primera vez que alguien lo pide en ese idioma y se guarda (`news.ai_summary_i18n`): los siguientes lo reciben sin gastar peticiones (pero también necesitan Premium).
**Consecuencias:** el coste depende de las noticias que se resumen, no de cuántos las leen.

### ADR-064 · Recomendaciones y duplicados sin modelos de lenguaje <a id="adr-064"></a>
**Contexto:** de los cuatro candidatos de la fase, dos se resuelven bien sin IA generativa, sin coste por petición y sin enviar datos personales fuera.
**Decisión:**
- **«Te puede interesar»** (`GET /me/recommendations`, portada de cada hobby): items de los usuarios cuyas colecciones del hobby más coinciden con la tuya que tú no tienes; un item solo se propone si lo tienen al menos dos de esos usuarios (no se puede deducir la colección de nadie); sin coincidencias, los más coleccionados. Permiso del plan `recommendations`, activo en FREE y PREMIUM (se puede limitar a Premium en `/admin/billing` sin código).
- **Duplicados**: al escribir el título de una propuesta se muestran los items parecidos (autocompletado existente); en la revisión de propuestas, cada una muestra sus posibles duplicados (`GET /admin/items/{id}/similar`, trigramas ≥ 0,4 en el mismo tipo) con «Fusionar aquí».
**Consecuencias:** las recomendaciones mejoran con más usuarios; con pocos, se parecen a «lo más popular».

### ADR-065 · Fuentes externas configurables sin código y elección de fuente <a id="adr-065"></a>
**Contexto:** se quiere añadir fuentes nuevas (p. ej. una API de cartas de One Piece) desde la app, y en los hobbies con varias fuentes (TCG) no tiene sentido ver todas a la vez.
**Decisión:**
- Conector **`GENERIC_REST`**: una integración nueva se crea en `/admin/integrations` («Añadir una fuente desde una API») con su configuración en `mapping.rest`: URL base, ruta de búsqueda con `{query}`, ruta de detalle con `{id}`, dónde están la lista de resultados y el item en el JSON, y en qué campo va cada dato (rutas con puntos: `data.0.name`, `images.large`), atributos incluidos; clave opcional (cifrada) en una cabecera configurable. Se crea inactiva; se prueba y se activa como las demás. Las fuentes propias se pueden borrar (los items importados se quedan); las del código no.
- `integrations.connector` indica qué conector atiende cada integración (las existentes, el de su código).
- **Seguridad**: solo `https` y hosts públicos (no direcciones internas ni de la máquina), salvo en local y en los tests (`hobbycenter.integration.allow-private-addresses`).
- **Elegir fuente**: si un hobby tiene varias fuentes activas, la búsqueda externa pide primero elegir una y solo muestra esa.
- **Imágenes de importación**: se guardan como ficheros del sistema (no cuentan en la cuota ni en el límite de 60 subidas por hora de quien importa, ADR-056), y una reimportación recupera la portada que faltara. Pokémon TCG admite también su CDN nuevo (`images.scrydex.com`).
**Consecuencias:** los valores de atributos que no encajen en el schema se descartan al importar (como con el resto de conectores).

### ADR-066 · Menú propio de cada hobby, menús plegables y filtros orgánicos <a id="adr-066"></a>
**Decisión:**
- **Menú por hobby** (`hobby_menu_overrides`): en la ficha del hobby (`/admin/hobbies/:id`, pestaña «Menú») cada entrada se puede ocultar, renombrar y reordenar solo en ese hobby; las entradas comunes siguen siendo la plantilla de los hobbies nuevos. Navigation aplica estos ajustes al componer el menú.
- El **anime** se sigue pero no se colecciona ni se vende (`ANIME.is_collectible = false`); el manga sí.
- **Menús plegables**: secciones «Principal» y «Hobbies», cada hobby (se despliega solo al entrar en él) y la barra entera en escritorio; se recuerda en el navegador.
- **Filtros orgánicos**: el catálogo solo ofrece las opciones con items en la búsqueda actual (y las ya elegidas) y oculta los tipos sin items (`GET /items/type-counts`); la colección solo ofrece los estados de seguimiento que tienes.

### ADR-067 · Apariencia personal e inicio con dashboards fijos o rotando <a id="adr-067"></a>
**Decisión:**
- **Apariencia** (`user_settings.preferences.appearance`, `PUT /me/preferences`): color principal (9 paletas de Material 3), esquinas (suaves, redondeadas por defecto, muy redondeadas) y densidad (cómoda o compacta). Se aplica con clases en `<html>` que redefinen las variables `--mat-sys-*`; se recuerda también en el navegador para no parpadear al cargar.
- **Inicio** (`preferences.home`): pestañas con los dashboards del usuario; «Fijar» deja uno siempre (`PINNED`) y «Ir cambiando cada N s» los rota solos (`ROTATE`, 10 s-1 h), con pausa mientras el ratón está encima o la pestaña no se ve. Se quita del inicio el estado técnico de la API.
- Acabado general más redondeado y suave (esquinas mayores, fondo con degradado leve, tarjetas que se elevan al pasar el ratón, widgets con borde fino y un punto de color).

### ADR-068 · Disputas que se cierran y suscripción editable por administración <a id="adr-068"></a>
**Decisión:**
- **Disputas**: el comprador puede cerrarla confirmando la recepción (`COMPLETED`) y el vendedor aceptando la devolución (`CANCELLED`). Si no se ponen de acuerdo, moderación (`marketplace.dispute.resolve`: MODERATOR, ADMIN y SUPER_ADMIN) las ve en `/admin/disputes` con la conversación y las resuelve a favor de una parte, con nota; se avisa a las dos. Queda registrado cómo y quién la cerró (`resolution`, `resolved_by`).
- **Suscripción a mano**: en el diálogo de usuario, administración da Premium hasta una fecha, la alarga (+30 días, +1 año o fecha) o la quita (`PUT /admin/users/{id}/subscription`, permiso `admin.entitlement.grant`). Es una suscripción `MANUAL` que termina sola en su fecha (tarea cada 10 minutos con `ClusterLock`). A quien paga con Stripe, su siguiente webhook puede volver a cambiar el plan.

### ADR-069 · Qué se puede vender y filtros orgánicos del mercado <a id="adr-069"></a>
**Decisión:**
- **Interruptor por tipo de contenido** `content_types.is_sellable` («Se puede vender» en la ficha del hobby, junto a «Coleccionable» y «Con seguimiento»): solo se anuncian items de tipos vendibles (422 `not-sellable`); un tipo que no se colecciona tampoco se vende. La ficha del item solo ofrece «Vender el tuyo» en esos tipos. V41 deja sin vender lo que no se colecciona (el anime).
- Cada anuncio guarda su tipo de contenido (`marketplace_listings.content_type_id`, copia del item) para filtrar y contar por tipo (`?contentType=`).
- **Filtros orgánicos del mercado** (`GET /marketplace/listings/facets`, mismos parámetros que la búsqueda): anuncios por hobby, categoría (tipo de contenido), estado, modalidad (venta/intercambio) y entrega; cada dimensión se cuenta sin su propio filtro. La página muestra chips de hobby y de categoría solo con las opciones que tienen anuncios y sus números, y los desplegables solo ofrecen las opciones con anuncios.

### ADR-070 · Sistema visual: campos, tipografía, tarjetas y estados <a id="adr-070"></a>
**Decisión:**
- **Campos**: todos los `mat-form-field` son contorneados por defecto (`MAT_FORM_FIELD_DEFAULT_OPTIONS`), de 48 px de alto, con fondo suave y el radio de la apariencia elegida (`--hc-field-radius`); los buscadores (`class="hc-search"`) son píldoras. Así encajan con botones y conmutadores redondeados.
- **Tipografía**: títulos con Plus Jakarta Sans (`brand-family` del tema) y texto con Roboto. Transiciones suaves entre páginas con View Transitions.
- **Color del hobby**: dentro de `/h/:hobby…` la página lleva una banda difuminada y los títulos con el color del hobby. Para texto el color se ajusta al tema (`--hc-hobby-text`: mezclado con negro en claro y con blanco en oscuro) para mantener un contraste de al menos 4,5:1 con cualquier color de hobby (el amarillo de LEGO o el índigo de Videojuegos no lo cumplían tal cual).
- **Tarjetas de item** (`hc-item-card`): portada 3:4 uniforme, nota media (`ItemCardView.ratingAvg/ratingCount`) y marca «En tu colección» / «En tu wishlist» (`GET /me/items/ids`, servicio `MyItems`); `layout="list"` para la vista de lista.
- **Estados** (`shared/states.ts`): esqueletos de carga (`hc-skeleton-grid`), estados vacíos con icono y acción (`hc-empty-state`) y conmutador cuadrícula/lista que se recuerda (`hc-view-toggle`).
- **Ficha de item** con la portada difuminada de fondo; **perfil público** con portada (imagen del usuario o degradado), avatar grande y cifras en pastillas (`PublicProfileView.avatarUrl/bannerUrl`).
- **Toda la app**: búsqueda, explorar, listas, propuestas, notificaciones, tablero de seguimiento y listados de administración usan esqueletos y estados vacíos; los anuncios del mercado y las recomendaciones llevan la misma marca de colección/wishlist (clase global `.hc-mark`).
**Consecuencias:** las pantallas nuevas usan estos componentes en lugar de barras de progreso y avisos sueltos (la barra queda solo para acciones en curso: enviar un formulario, escanear).

### ADR-071 · Navegación: scroll, título de la pestaña, sin conexión y atajo de búsqueda <a id="adr-071"></a>
**Contexto:** el contenido se desplaza dentro del panel del menú lateral (`mat-sidenav-content`), no en la ventana, así que el router no gestionaba el scroll: una página nueva se abría a la altura de la anterior y al volver atrás se perdía la posición. Además todas las pestañas se llamaban «HobbyCenter».
**Decisión:**
- `layout/shell/page-chrome.ts` (`PageChrome`): cada página nueva empieza arriba; al volver o avanzar en el historial se recupera la posición guardada para esa entrada, manteniéndola un momento mientras llegan los datos (salvo que la persona se mueva antes). Cambiar solo la query (filtros) no mueve la página. Si la página redirige al cargar (el catálogo escribe sus filtros en la URL), la posición sigue pendiente hasta que termina la navegación que la sustituyó.
- El título de la pestaña es el `<h1>` de la página más «· HobbyCenter», observado con un `MutationObserver`: sirve para todas las rutas sin declararlo en cada una y sigue a los datos que llegan tarde y al cambio de idioma.
- Aviso fijo «Sin conexión» con los eventos `online`/`offline` (PWA y app móvil).
- `/` o Ctrl/Cmd+K enfocan el buscador global (salvo escribiendo en un campo); el placeholder lo indica.
**Consecuencias:** las páginas deben tener un único `<h1>` con su nombre (ya es la norma con `.page-title`).

### ADR-072 · Resumen del panel de administración y consulta de la auditoría <a id="adr-072"></a>
**Contexto:** la portada de administración era una rejilla de enlaces que no decía qué había pendiente, y `audit_logs` se escribía desde la Fase 2 sin que nadie pudiera consultarlo.
**Decisión:**
- **Contrato `shared.admin.AdminMetrics`**: cada módulo aporta sus cifras con sus propias tablas (como `FileReferences`, ADR-056); `system` las junta en `GET /admin/overview` y deja solo las que quien mira puede atender (`permission` de cada cifra). Así ningún módulo lee tablas de otro. Grupos: *Por atender* (propuestas, reportes, disputas), *Seguridad* (accesos fallidos en 24 h, refresh tokens reutilizados en 7 días, cuentas suspendidas) y *Actividad* (usuarios activos, altas en 7 días, suscripciones de pago, items publicados, anuncios activos).
- La portada (`/admin`) muestra esos grupos con cada cifra enlazada a su pantalla (las de seguridad, a la auditoría ya filtrada), las que no son cero de *Por atender* y *Seguridad* destacadas, y «Todo al día» cuando no hay nada; debajo, las secciones de siempre.
- **Auditoría** (`/admin/audit`, permiso nuevo `audit.read`, solo ADMIN y SUPER_ADMIN): lista paginada con filtros en la URL por acción (exacta o prefijo `auth.`), persona (@usuario o id), objeto (id) y fechas; cada fila se despliega con navegador, ids y detalles. La ficha de un usuario enlaza a «Ver su actividad». Solo lectura: la tabla sigue siendo de solo inserción.
- **Vista de la auditoría**:
  - `GET /admin/audit/stats` devuelve, con los mismos filtros, las entradas por día y familia (`auth`, `user`, `admin`, `item`; sin fechas, los últimos 30 días) y lo más repetido: acciones, personas e IPs.
  - La página muestra una gráfica de barras apiladas por día (un clic filtra ese día) y tarjetas «más repetidas» que filtran con un clic.
  - Atajos de búsqueda (accesos fallidos, sesiones reutilizadas, accesos, cuentas, administración, catálogo) y periodos (hoy, 7 y 30 días).
  - Los filtros activos son chips que se quitan uno a uno; hay filtro por IP.
  - Línea de tiempo agrupada por días, con nombres legibles de cada acción, icono y color por familia (en rojo las que conviene revisar); persona, objeto e IP filtran al pulsarlos.
  - Exportación a CSV de lo cargado.
**Consecuencias:** un módulo nuevo con trabajo pendiente para administración implementa `AdminMetrics` en lugar de tocar la portada.

### ADR-073 · Encontrar personas, acciones rápidas y deshacer <a id="adr-073"></a>
**Contexto:** solo se llegaba a otra persona por un enlace: la única búsqueda de usuarios era la de administración y no había sugerencias.
**Decisión:**
- `GET /people?q=` (con sesión, 60 por minuto con `RateLimiter`): cuentas activas cuyo usuario empieza por el texto o cuyo nombre lo contiene (comodines escapados). No salen los perfiles **privados**, uno mismo ni nadie con un bloqueo en cualquier sentido; los de visibilidad «amigos» sí, para que puedan encontrarlos.
- `GET /me/people/suggestions`: amigos de tus amigos, ordenados por amigos en común, y después cuentas con más seguidores; sin quien ya es amigo, ya se sigue, tiene una solicitud pendiente, es privado o está bloqueado.
- Cada persona viene con la relación (`following`, `friend`, `requested`, `mutualFriends`) para ofrecer «Añadir amigo» y «Seguir» sin otra consulta. En `/friends`: buscador, «Personas que quizá conozcas», «Seguir también» en seguidores, recuentos en todas las pestañas y estados vacíos compactos (`hc-empty-state compact`).
- **Deshacer**: quitar un item de la colección o la wishlist borra su estado, notas y nota; el aviso ofrece «Deshacer» durante 8 s y lo restaura tal cual estaba.
**Consecuencias:** índices de búsqueda en `users.username` y `profiles.display_name` (V45).

### ADR-074 · Menú lateral con tus hobbies <a id="adr-074"></a>
**Contexto:** el menú lateral listaba todos los hobbies activos aunque cada persona solo use unos pocos. Seguir un hobby ya existía (`user_hobbies`, onboarding y portada del hobby) pero no se usaba para nada visible.
**Decisión:**
- Con sesión y al menos un hobby seguido, la sección «Hobbies» del menú muestra solo esos, en el orden del usuario, más el hobby que se está visitando. Al final, «Ver todos los hobbies (N más)» despliega el resto y se recuerda en el navegador. Sin sesión o sin hobbies seguidos, se ven todos, como antes.
- En Explorar cada hobby lleva una estrella para seguirlo o dejar de seguirlo al momento.
- El estado se comparte con el servicio `FollowedHobbies` (frontend): la portada del hobby, Explorar, el onboarding y el menú se actualizan a la vez. Sin cambios de API.

**Consecuencias:** los hobbies no seguidos siguen accesibles (Explorar, «Ver todos», enlaces); solo se acorta el menú.

### ADR-075 · Tiendas: alta, suscripción freemium, compra y alcance de la Fase 19 <a id="adr-075"></a>
**Contexto:** la Fase 19 incorpora tiendas pequeñas (juegos, cartas, LEGO, libros…). Antes de implementarla había que decidir verificación, cuota, pagos y alcance.
**Decisión** (tomada con el propietario del producto el 2026-11-26):
- **Alta libre con insignia**:
  - cualquier usuario puede crear una tienda al momento y publicar;
  - moderación concede después la insignia «verificada», tras revisar los datos (nombre, dirección, web o CIF);
  - las tiendas se pueden reportar y suspender como el resto del contenido.
- **Suscripción freemium para tiendas** (se descarta por ahora la comisión por venta):
  - **Gratis**: página de tienda, reservas y mensajes, y un número limitado de productos (configurable; 20 al empezar).
  - **Tienda Pro**, plan mensual con Stripe Billing, reutilizando los planes y la facturación de la Fase 14:
    - productos ilimitados;
    - importar inventario por CSV;
    - eventos y torneos;
    - aparecer destacada en «tiendas cerca de mí» y en la ficha de cada item;
    - estadísticas de visitas y reservas.
  - Todo va por entitlements, nunca comprobando el plan ([ADR-006](#adr-006)): `shop.manage` (de serie), `shop.products.unlimited` (o un límite como valor del entitlement), `shop.inventory.import`, `shop.events`, `shop.featured` y `shop.stats`. Precio y límites son configuración del plan, no código.
  - HobbyCenter solo factura a la tienda su suscripción, con IVA; no interviene en las ventas.
  - Se descarta por ahora la **comisión con pagos en plataforma** (Stripe Connect, [ADR-011](#adr-011)). Convertiría a HobbyCenter en intermediario de pagos:
    - obligaciones DAC7 y de la Ley de Servicios Digitales;
    - devoluciones y retrocargos;
    - más rechazo de tiendas con márgenes pequeños.
    Se registran las ventas que la tienda marca como hechas (reserva vendida, con importe) para decidirlo más adelante con datos.
- **Compra por contacto y reserva**:
  - el usuario reserva un producto o escribe a la tienda, con mensajes como en el mercado;
  - paga en la tienda o por sus medios, y HobbyCenter no maneja dinero;
  - una reserva caduca si la tienda no la confirma.
- **Entra en la fase**:
  - productos enlazados a items del catálogo: precio, estado y existencias, solo en tipos vendibles ([ADR-069](#adr-069));
  - visibles en el mercado y en la ficha del item junto a los anuncios de particulares;
  - **importar inventario por CSV**: código o EAN, precio y existencias, emparejado con el catálogo y con un informe de lo que no casa;
  - **eventos y torneos**: con fecha, plazas e inscripción;
  - **tiendas cerca de mí**: por ubicación aproximada, sin guardar la del usuario;
  - **reseñas de tiendas**: solo tras una reserva completada.
**Consecuencias:**
- nuevo módulo `shops` (no lee tablas de otros módulos); plan «Tienda Pro» y sus funcionalidades en la migración de la fase;
- implementa `FileReferences` (logo, fotos), `AdminMetrics` (tiendas por verificar, reservas…) y `PersonalDataContributor`.

### ADR-076 · Cuenta de tienda: miembros y cambio de cuenta desde el menú <a id="adr-076"></a>
**Contexto:** las tiendas necesitan un «tipo de usuario» propio para gestionarse con comodidad. Puede que lleven la tienda varias personas, y que una persona lleve varias tiendas.
**Decisión:**
- Una tienda **no es una cuenta con contraseña propia**: la gestionan cuentas de usuario que son sus **miembros** (`shop_members`).
  - Papeles: `OWNER` (todo, incluido el equipo), `MANAGER` (datos y productos) y `STAFF` (reservas y mensajes).
  - Así no se comparten contraseñas, cada empleado deja rastro en la auditoría y una persona puede llevar varias tiendas.
  - Siempre queda al menos un propietario. Cualquiera puede salir de una tienda, y como mucho se es propietario de 5.
- **Cambiar de cuenta**: el menú del avatar tiene «Actuar como»: «Mi cuenta», cada una de tus tiendas y «Crear una tienda».
  - En modo tienda, el avatar muestra el logo y el menú lateral empieza por el bloque de la tienda (con «Volver a mi cuenta»).
  - La tienda activa se recuerda en el navegador (`ShopContext`).
  - El servidor no tiene «modo tienda»: cada endpoint `/shops/{id}/…` comprueba la membresía y el papel. Si no eres miembro, responde 404 para no revelar nada.
- El menú de tienda se configura como el resto: `menu_items` con el nuevo scope `SHOP` y `:shop` en la ruta, que el cliente sustituye por la tienda activa.
- Crear tiendas exige el entitlement `shop.manage` (de serie en todos los planes, [ADR-075](#adr-075)). La página pública `/s/:slug` es visible para todos salvo si la tienda está suspendida.
- El logo es una imagen pública subida por quien edita (propósito `AVATAR`).

**Consecuencias:**
- módulo `shops` con `FileReferences` (logos) y `PersonalDataContributor` (membresías; al darse de baja se sale de las tiendas);
- la verificación por moderación, los productos, las reservas y el resto de la Fase 19 se construyen sobre estas tiendas.

### ADR-077 · Productos de tienda, plan «Tienda Pro» y verificación <a id="adr-077"></a>
**Decisión:**
- **Productos** (`shop_products`): un item publicado del catálogo de un tipo vendible ([ADR-069](#adr-069)), con precio, moneda, estado, existencias, nota y visibilidad.
  - Los visibles y con existencias aparecen en la página pública de la tienda y en la ficha del item («En tiendas»). Las tiendas destacadas van primero, luego las verificadas, y después por precio.
  - Los editan propietarios y encargados.
- **Plan de la tienda**: lo da la suscripción de sus **propietarios**.
  - Una ventaja vale si algún propietario la tiene; el límite es el mayor entre ellos.
  - Gratis y Premium: `shop.max_products` = 20.
  - **Tienda Pro** (`SHOP_PRO`) incluye todo Premium más `shop.max_products` ilimitado, `shop.inventory.import`, `shop.events`, `shop.featured` y `shop.stats`.
  - Precio inicial: 14,99 €/mes o 149,90 €/año, editable en administración.
  - Como un usuario solo tiene una suscripción, Tienda Pro sustituye a Premium en vez de sumarse.
- **Cobro**: Stripe Checkout admite ya varios planes.
  - `POST /me/subscription/checkout` recibe `plan` (`PREMIUM` por defecto o `SHOP_PRO`) y lo guarda en los metadatos de la suscripción; el webhook asigna ese plan.
  - Precios de Stripe en `STRIPE_SHOP_PRICE_MONTHLY` y `STRIPE_SHOP_PRICE_YEARLY`.
  - La página Premium muestra solo Gratis y Premium; Tienda Pro tiene su página (`/shops/pro`).
- **Verificación** (`/admin/shops`, permiso `shop.moderate` para moderadores y administradores): dar o quitar la insignia y suspender o reactivar. Una tienda suspendida desaparece de su página pública y de las fichas.
  - El resumen de administración muestra las tiendas por verificar (`AdminMetrics`).

### ADR-078 · Reservas en tiendas y tiendas en el mercado <a id="adr-078"></a>
**Decisión:**
- **Reserva** (`shop_reservations`): el usuario reserva una cantidad de un producto desde la ficha del item, con un mensaje opcional. No paga nada en HobbyCenter ([ADR-075](#adr-075)).
  - Estados: `PENDING` → `CONFIRMED` (la tienda lo aparta: descuenta existencias) → `COMPLETED` (vendida, con el importe real en `sold_amount_cents`), o `CANCELLED` (cualquiera de las dos partes; si estaba apartada, devuelve las existencias) y `EXPIRED`.
  - Plazos: una pendiente caduca a las 48 h sin respuesta y una apartada a los 7 días sin recoger. Lo hace una tarea cada 15 min con `ClusterLock`.
  - Precio y título se copian al reservar.
  - Límites: no se reserva en la tienda propia, como mucho 10 reservas abiertas por tienda, y 20 reservas y 60 mensajes por hora (`RateLimiter`).
  - Cualquier miembro del equipo atiende las reservas.
- **Conversación** por reserva (`shop_reservation_messages`): el usuario y el equipo; los mensajes del equipo se marcan como de la tienda.
- **Avisos** `SHOP_RESERVATION` (también por email por defecto) y `SHOP_MESSAGE`:
  - reserva nueva → a todo el equipo;
  - cambios y mensajes → a la otra parte;
  - caducidad → al usuario.
- **Mercado**: los productos de tiendas salen en un bloque «En tiendas» encima de los anuncios, con los mismos filtros de hobby y texto (`GET /shop-offers`). Para filtrar sin leer tablas de Content, `shop_products` guarda `hobby_id` e `item_title` al crearse.

### ADR-079 · Foros con votos, solución y una interfaz más sencilla <a id="adr-079"></a>
**Decisión:**
- **Votos** (`post_votes`): cada miembro activo de la comunidad vota un mensaje a favor (+1) o en contra (−1). Pulsar otra vez su voto lo quita.
  - No se votan los mensajes propios.
  - La puntuación se guarda en `posts.score`, y la del primer mensaje es la del tema (`topics.score`).
  - Al darse de baja se retiran sus votos y se recalculan las puntuaciones.
- **Solución**: el autor del tema o la moderación marcan la respuesta que lo resuelve (`topics.solution_post_id`, nunca el primer mensaje).
  - Se resalta en el hilo y aparece resumida bajo la pregunta, con un enlace a ella.
  - La lista de temas la marca como «Resuelto».
- **Orden de temas**: activos (fijados primero; por defecto), más votados, nuevos y sin respuesta.
- **Interfaz**:
  - Lista de temas en tarjetas con la puntuación, un extracto del primer mensaje, avatar del autor, hora relativa («hace 5 min»), respuestas e insignias (fijado, cerrado, resuelto).
  - Hilo con mensajes en tarjetas: avatar, nombre, hora relativa, voto en píldora, «Responder» y menú de más acciones. La pregunta va destacada.
  - Cuadro de respuesta fijo al pie, sin marcos de formulario.
  - Componentes reutilizables en `shared/forum-bits.ts`: `hc-vote`, `hc-avatar` y el pipe `ago`.
**Consecuencias:** no hay avisos por votos (serían ruido).

### ADR-080 · Inventario por CSV, eventos, «cerca de mí», reseñas y estadísticas de tiendas <a id="adr-080"></a>
**Decisión:**
- **Importar inventario** (`POST /shops/{id}/products/import`, Tienda Pro, `shop.inventory.import`):
  - un CSV (separador `,` o `;`, con o sin cabecera en español o inglés) con código (EAN/ISBN) o id del item, precio («19,99» o «19.99»), existencias y estado opcional;
  - los códigos se emparejan con los guardados al escanear (`item_codes`), mediante `ItemCatalog.publishedByCodes`, la API pública de Content;
  - si el item ya está en la tienda, actualiza precio y existencias; si no, crea el producto;
  - devuelve cuántos ha creado y actualizado y las filas que no se pudieron emparejar, con el motivo;
  - como mucho 2000 filas.
- **Eventos y torneos** (`shop_events`, Tienda Pro, `shop.events`):
  - fecha, fin opcional, plazas y precio opcionales;
  - inscripción con un clic; la última plaza se protege con un bloqueo de fila;
  - el equipo ve quién se ha apuntado; al cancelar se avisa a los apuntados (`SHOP_EVENT_CANCELLED`);
  - salen en la página de la tienda y en el directorio («Próximos eventos»).
- **Tiendas cerca de mí** (`GET /shops?lat=&lng=` o `?q=`):
  - la tienda guarda su ubicación aproximada (`shops.latitude/longitude`, redondeada a unos 100 m), fijada desde su dispositivo con «Usar mi ubicación actual»;
  - quien busca manda su posición redondeada (~1 km), que no se guarda;
  - devuelve las tiendas a menos de 50 km por distancia, con las destacadas (Tienda Pro) primero;
  - sin posición, busca por nombre o ciudad.
  - Nueva entrada «Tiendas» en el menú principal (`/shops`).
- **Reseñas** (`shop_reviews`): una por compra completada (reserva vendida), con 1–5 estrellas y un texto opcional. La media y el número de reseñas salen en la tienda y en el directorio.
- **Estadísticas** (`GET /shops/{id}/stats`, Tienda Pro, `shop.stats`) de los últimos 30 días:
  - visitas a la página pública (`shop_daily_views`; no cuentan las de su equipo);
  - reservas por estado, ventas e ingresos, lo más vendido y apuntados a próximos eventos.
- **Iconos**: la fuente Material Symbols se carga con el eje `FILL`, para que los iconos rellenos (estrellas de valoración) se vean rellenos.

### ADR-081 · Búsqueda global, primeros pasos con populares y controles de calidad en el CI <a id="adr-081"></a>
**Contexto:** Fase 20. Cada cosa se buscaba en su pantalla (catálogo, personas, tiendas, foro), y una cuenta nueva acababa el onboarding con la colección vacía.
**Decisión:**
- **Búsqueda global** (`GET /search?q=&types=&limit=`, pública):
  - contrato `shared.search.SearchProvider` (`type()`, `search(query, viewer, limit)` → `SearchHit(id, title, subtitle, imageUrl, icon, route)`); cada módulo implementa el suyo y busca en sus propias tablas, igual que `AdminMetrics`;
  - proveedores: items publicados (Content), personas con perfil público, o visible para quien busca, y sin bloqueos (Identity), tiendas activas (Shops), y comunidades y temas legibles por quien busca, públicos o de las que es miembro (Community);
  - grupos siempre en el mismo orden (ITEM, PERSON, SHOP, COMMUNITY, TOPIC); los vacíos no salen;
  - mínimo 2 caracteres; 120 peticiones/min por usuario o IP (`RateLimiter`);
  - en la barra superior, sugerencias agrupadas (3 por tipo) y «Ver todos los resultados»;
  - en `/search`, la pestaña «Todo» muestra 6 por tipo, cada tipo 30, y los items salen en tarjetas con paginación (la búsqueda del catálogo).
- **Primeros pasos** («Tu colección», último paso del onboarding):
  - `GET /items/popular?hobby=&limit=` devuelve los items más coleccionados o deseados del hobby, sin los que ya tiene quien mira;
  - si hay menos de 6, se completa con los mejor valorados del catálogo;
  - «Lo tengo» y «Lo quiero» los guardan al momento, y el botón final cuenta los añadidos;
  - se mantienen los accesos a escanear y a buscar.
- **Hobbies de solo lectura:** `HobbyRepository.findPublished` usa el hint `org.hibernate.readOnly`, para que leer el catálogo de hobbies dentro de una transacción de escritura de otro módulo no provoque un `UPDATE hobbies` (fallaba por bloqueo optimista en `EngagementListeners`).
- **Controles de calidad en el CI** (job frontend):
  - `npm run format:check`: Prettier, con `endOfLine: auto` porque en Windows el checkout es CRLF; el cliente generado se ignora (`.prettierignore`);
  - `npm run check:imports`: prohíbe importar el barrel `api/functions`. Cada función generada asigna `.PATH`, un efecto secundario que impide descartar las demás, así que el barrel metía todo el cliente (109 kB) en el bundle inicial. Se importa cada una desde `api/fn/...`;
  - presupuesto del bundle inicial ajustado a 920 kB (aviso) y 980 kB (error), ahora en 891 kB;
  - `ApiSchemaNamesTests` falla si dos DTO (`*View`, `*Request`, `*Response`) comparten nombre simple, porque el esquema OpenAPI los mezclaría.
- La gráfica del registro de auditoría pasa a su propio componente (`AuditChart`), y los colores por familia van a los estilos globales (`.hc-audit`), para respetar el presupuesto de estilos por componente.
**Consecuencias:** un módulo nuevo con contenido buscable solo implementa `SearchProvider`. Los nuevos imports del cliente API van siempre al fichero de la función.

### ADR-082 · Calidad del catálogo e importación guiada <a id="adr-082"></a>
**Contexto:** Fase 21. Los duplicados solo se veían al revisar una propuesta, no había forma de encontrar lo que estaba a medias e importar desde un proveedor era de uno en uno.
**Decisión:**
- **Items incompletos** (`GET /admin/items/incomplete?hobby=&type=&missing=`):
  - items publicados sin portada, sin descripción o con algún atributo obligatorio del schema publicado vacío (ausente, `""`, `[]` o `{}`);
  - cada uno dice qué le falta (los atributos, con su etiqueta en el idioma de quien mira);
  - el resumen de administración cuenta los incompletos (`incompleteItems`, «Por atender»).
- **Posibles duplicados en bloque** (`GET /admin/items/duplicates?hobby=&type=`):
  - parejas de items publicados del mismo tipo con similitud de trigramas del título ≥ 0,6, las más parecidas primero;
  - se busca hobby a hobby (el índice de trigramas del título hace la comparación);
  - «Quedarme con este» fusiona el otro en él (la fusión de siempre);
  - «No son el mismo» guarda la pareja en `item_duplicate_dismissals` y deja de proponerse.
- **Importación guiada** (`/admin/import`):
  - hobby → fuente → búsqueda → marcar varios → `POST /admin/integrations/{code}/imports` (máx. 50);
  - cada item se importa por separado y un fallo no para el resto: `CREATED`, `EXISTING` o `FAILED` con el motivo;
  - la búsqueda en un proveedor (también la de quien propone items) avisa si ya hay un item publicado del tipo con un título muy parecido (`similarItemId`, `similarItemTitle`, con `ItemCatalog.similarTitles`).
- Pantalla `/admin/catalog-quality` con pestañas «Incompletos» y «Posibles duplicados»; menú de administración con «Calidad del catálogo» e «Importar al catálogo».

### ADR-083 · Resumen por email con lo que sigues <a id="adr-083"></a>
**Contexto:** Fase 21. El resumen solo recogía los avisos sin leer, y los avisos que van por email llegaban siempre de uno en uno.
**Decisión:**
- **Contrato `shared.digest.DigestSource`** (`order()`, `section(userId, since, language, limit)` → `DigestSection(key, title, entries, total)`): cada módulo aporta sus novedades con sus tablas, igual que `SearchProvider`. Fuentes:
  - Community: temas nuevos en las comunidades de las que eres miembro (no los tuyos);
  - Social: actividad de las personas que sigues, agrupada por persona. Sale del mismo feed que la app, así que respeta la privacidad y los bloqueos;
  - Shops: eventos anunciados que aún no han empezado y productos nuevos de las tiendas que sigues.
- **Seguir tiendas:** `shop_followers`, con `GET/PUT/DELETE /shops/{id}/follow` → `{following, followers}`; botón «Seguir» en la página de la tienda. Se exporta con los datos personales y se borra al darse de baja.
- **El resumen** junta los avisos sin leer y las secciones, y solo se envía si hay algo:
  - si solo hay novedades, el asunto es «Tu resumen de HobbyCenter»;
  - una fuente que falla no impide el resto.
- **Agrupar los avisos** (`notification_settings.group_emails`): con resumen diario o semanal, los avisos no se envían por email uno a uno (la entrega queda `SKIPPED`, «Grouped in digest») y llegan en el resumen. Los avisos de la cuenta (suspensión) se envían siempre.
- **Vista previa** (`GET /me/digest/preview`): lo que llevaría el próximo resumen, en los ajustes de notificaciones.

### ADR-084 · Antispam y revisión preventiva <a id="adr-084"></a>
**Contexto:** Fase 22. Antes de abrir más la comunidad hacía falta frenar el spam sin estorbar a quien participa de buena fe ni montar una cola de aprobación previa en cada módulo.
**Decisión:**
- **Contrato `shared.safety.ContentGuard`**, implementado por Moderation (`ContentGuardService`). Lo llaman los módulos al publicar texto:
  - temas y respuestas del foro;
  - comentarios de actividades;
  - reseñas y sus respuestas;
  - anuncios del mercado;
  - mensajes del mercado y de las reservas.
- `check(...)`, antes de guardar:
  - rechaza enlaces a dominios bloqueados (y sus subdominios) para todos: 422 `content-blocked`;
  - a una cuenta nueva le limita los enlaces a 3 por texto (422 `too-many-links`) y le aplica límites por hora por tipo (429 `new-account-limit`, con `RateLimiter`).
- `published(...)`, después de publicar contenido público: crea un **reporte automático** (`reports.automatic`, reportado por el usuario sistema) en estos casos:
  - un enlace sospechoso (acortadores y otros dominios de la lista, IPs en lugar de nombre, punycode);
  - cualquier enlace de una cuenta nueva;
  - las primeras aportaciones de una cuenta nueva (`moderation_contributions`).
- **Post-moderación, no aprobación previa:** el contenido se ve desde el principio y moderación lo resuelve en `/admin/reports` con las acciones de siempre (retirar, avisar, suspender). La cola tiene un filtro «Revisión preventiva» (`GET /admin/reports?automatic=`). Así no hay que añadir un estado «pendiente» en cada módulo.
- **Cuenta nueva:** la creada hace menos de `moderation.new_account_days` días (`UserDirectory.memberSince`). Quien modera (`moderation.report.manage`) queda fuera de las reglas.
- **Ajustes** en `system_settings`, editables en `/admin/settings`:
  - `moderation.guard_enabled`;
  - `moderation.new_account_days` (7);
  - `moderation.first_contributions_review` (3);
  - `moderation.new_account_hourly_limits`;
  - `moderation.blocked_domains`;
  - `moderation.suspicious_domains`.

### ADR-085 · Accesibilidad comprobada en el CI y E2E de flujos completos <a id="adr-085"></a>
**Contexto:** Fase 22. La accesibilidad se revisaba a mano y faltaban E2E de los flujos con varias personas.
**Decisión:**
- **Accesibilidad:** `e2e/a11y.spec.ts` (con `@axe-core/playwright`, reglas WCAG 2.1 A y AA):
  - analiza las pantallas principales con y sin sesión y falla con cualquier problema grave o crítico;
  - comprueba el teclado: el enlace «Saltar al contenido» es lo primero, lleva el foco al `main` y `/` abre el buscador.
- **Arreglos que sacó:**
  - nombres accesibles en los grupos de chips y en los botones de vista;
  - insignia del contador de avisos oculta al lector (el enlace ya dice cuántos hay);
  - estado vacío dentro de un `<li>`.
- **E2E de flujos** (`e2e/flows.spec.ts`):
  - compra en el mercado (oferta, acuerdo, envío y recepción, con dos personas);
  - Premium dado a mano desde administración y visto en la suscripción;
  - un enlace sospechoso de una cuenta nueva que llega a la revisión preventiva y se retira.
- El pago con Stripe en modo test sigue en `BillingFlowTests` (servidor de Stripe falso): en el CI no hay claves de Stripe.
- La suscripción muestra el Premium dado por administración y su fecha de fin (`grantedByAdmin`, `grantedUntil`).

### ADR-086 · Panel de administración por áreas y buscador del panel <a id="adr-086"></a>
**Contexto:** Fase 23. Las 24 pantallas del panel eran pestañas en una sola barra horizontal.
**Decisión:**
- **Áreas en el menú ADMIN**: entradas padre en `menu_items` con ruta `#…`, que no navegan:
  - Catálogo, Comunidad, Personas, Contenido editorial, Configuración y Sistema;
  - las pantallas cuelgan de ellas con `parent_id`;
  - el Resumen sigue arriba, fuera de las áreas.
- La API de navegación quita las áreas que se quedan sin pantallas para quien mira: una moderadora ve Catálogo y Comunidad, pero no Configuración. Las áreas se editan en `/admin/navigation` como el resto del menú.
- **Esqueleto del panel:**
  - menú lateral fijo con las áreas;
  - migas de pan («Administración › Área › Pantalla»);
  - en el móvil, el menú se pliega detrás del botón «Secciones».
- **Buscador del panel** (`Ctrl+K` o el botón «Buscar en el panel»):
  - pantallas del panel por nombre o área;
  - a partir de 2 letras, también personas por usuario o email (si se tiene `admin.user.read`), items (con permisos de catálogo), tiendas y comunidades;
  - se usa con el teclado (flechas, Enter, Esc);
  - una persona lleva a `/admin/users?q=` (luego, a su ficha).
- El resumen agrupa los accesos por área.

### ADR-087 · Resumen del panel como centro de trabajo <a id="adr-087"></a>
**Contexto:** Fase 23. El resumen mostraba cifras sueltas; no decía qué urgía ni cómo iba la plataforma.
**Decisión:**
- **«Por hacer»:**
  - las cifras del grupo ATTENTION (`AdminMetrics`) con algo pendiente, en una lista;
  - la más antigua primero, gracias al nuevo campo `AdminMetric.oldest`;
  - cada una con «Atender», que lleva a su cola ya filtrada.
- Los reportes se separan en dos cifras:
  - de personas (`openReports`, `/admin/reports?origin=people`);
  - revisión preventiva (`preventiveReviews`, `?origin=automatic`).
- **Estado del sistema:** grupo nuevo `SYSTEM` en `AdminMetrics`:
  - avisos fallidos en 24 h y avisos atascados en la cola (Notification);
  - importaciones fallidas en 7 días (Integration);
  - porcentaje del presupuesto de IA gastado este mes (AI, solo si hay presupuesto).
- **Tendencias:** contrato nuevo `shared.admin.AdminTrends`, en el que cada módulo da series diarias con sus tablas (`DailyCounts` rellena los días vacíos):
  - cuentas nuevas;
  - items publicados;
  - mensajes en foros;
  - actividad;
  - anuncios;
  - suscripciones de pago (solo con `admin.billing.read`).
- `GET /admin/overview/trends?days=` las devuelve filtradas por permisos. El resumen pide 60 días y enseña los últimos 30 con una minigráfica y la variación frente a los 30 anteriores.
- **Consecuencia:** un módulo con algo que medir en el tiempo implementa `AdminTrends`, igual que `AdminMetrics` para las cifras.

### ADR-088 · Tabla común del panel y acciones en bloque <a id="adr-088"></a>
**Contexto:** Fase 23. Las tablas del panel no se podían ordenar, exportar ni trabajar con varias filas a la vez.
**Decisión:**
- **`hc-admin-table`**:
  - ordena por columna, con el campo que entiende la API;
  - deja elegir las columnas y las recuerda en el navegador;
  - tiene selección múltiple con barra de acciones y paginación;
  - exporta a CSV (con BOM, para Excel) las columnas visibles de todas las filas filtradas, como mucho 5000 (`allPages`).
- Filtros, orden y página viven en la URL de cada pantalla (`?q=&status=&sort=&page=`), así se pueden compartir y se vuelve atrás sin perderlos. Las usan Personas y Catálogo.
- **Acciones en bloque** (como mucho 100 por petición, `shared.web.Bulk`):
  - `POST /admin/items/bulk` (publicar, rechazar o retirar);
  - `POST /admin/users/bulk` (suspender o reactivar);
  - `POST /admin/reports/bulk` (resolver, resolver retirando el contenido o descartar).
- Cada elemento se procesa por separado, con su transacción, con las reglas de la acción individual y con su registro en la auditoría. Un fallo no detiene el resto, y la respuesta dice qué salió bien y el código de cada fallo. La pantalla lo resume («4 hechos · 1 no se pudo (…)»).
- `GET /admin/users` admite `sort` (usuario, email, estado, alta, último acceso).
- La cola de reportes tiene casillas por reporte y una barra de acciones en bloque.

### ADR-089 · Ficha de persona, roles personalizados y «ver como esta persona» <a id="adr-089"></a>
**Contexto:** Fase 23. La gestión de personas era un diálogo, los roles eran fijos y para dar soporte no había forma de ver lo que ve alguien.
**Decisión:**
- **Ficha** (`/admin/users/:id`), que sustituye al diálogo como destino de la tabla y del buscador. El diálogo se mantiene para editar cuenta y funciones. La ficha tiene:
  - **cifras** que aporta cada módulo con el contrato nuevo `shared.admin.AdminUserFacts` (colección, propuestas, temas y mensajes, reseñas, anuncios y compraventas, tiendas, reportes hechos y recibidos);
  - **sesiones abiertas**: una por familia de refresh tokens, con dispositivo, IP y último uso. Se cierran una o todas, y queda en la auditoría (`admin.user.sessions_revoked`);
  - **notas internas** (`admin_user_notes`), que solo ve el equipo; las borra su autor o quien gestiona roles;
  - su historial reciente en la auditoría.
- **Roles personalizados** (`/admin/roles`):
  - `roles.system` marca los cuatro del sistema, que no se editan ni se borran;
  - con `admin.role.manage` se crean, editan y borran roles con su conjunto de permisos; al borrar uno, quien lo tenía lo pierde;
  - los cambios llegan en la siguiente renovación del token (≤ 15 min), porque los permisos van en el JWT;
  - **sin escalada:** asignar o quitar un rol con algún permiso que quien asigna no tiene exige `admin.role.manage`, igual que ADMIN y SUPER_ADMIN.
- **Ver como esta persona** (permiso nuevo `admin.impersonate`, solo SUPER_ADMIN):
  - `POST /admin/users/{id}/impersonation {reason}` (5-500 caracteres) emite un JWT aparte con los permisos de la persona y la marca `imp_by`, válido 30 minutos y sin refresh;
  - nunca sobre una misma, sobre cuentas con `admin.access` ni sobre cuentas que no estén activas;
  - `ImpersonationReadOnlyFilter` rechaza con ese token todo lo que no sea GET/HEAD/OPTIONS (403 `impersonation-read-only`), salvo `POST /impersonation/end`;
  - la web lo guarda en `sessionStorage` (sigue al recargar hasta que caduca) y muestra una franja fija con «Salir». Al salir o caducar, vuelve a la sesión propia con la cookie de refresh, que no se tocó;
  - queda en la auditoría (`admin.user.impersonated` con el motivo, `admin.user.impersonation_ended`) y la persona recibe un aviso obligatorio (`ACCOUNT_VIEWED_BY_SUPPORT`) con el motivo.

### ADR-090 · Ajustes del sistema tipados, validados y con historial <a id="adr-090"></a>
**Contexto:** Fase 23. Los ajustes se editaban como JSON libre: un error tecleando rompía una regla sin avisar.
**Decisión:**
- **Contrato `shared.admin.SettingDefinitions`**: cada módulo declara sus ajustes con tipo, grupo, límites y orden. Tipos:
  - `BOOLEAN`;
  - `INTEGER` con mínimo y máximo;
  - `DOMAIN_LIST`, que se guarda en minúsculas, sin `https://` ni `www.` y sin repetidos;
  - `INTEGER_MAP`, con un entero por clave permitida.
  - Configuration declara `registration.open`; Moderation, los `moderation.*`.
- Al guardar, el backend valida y normaliza el valor (400 `invalid-setting`). Solo se cambian ajustes que existen (404 si no).
- **Historial** (`system_setting_changes`): valor anterior y nuevo, quién y cuándo (el usuario se guarda con el cambio, sin depender de Identity). `POST /admin/system-settings/{key}/revert {changeId}` vuelve al valor anterior a un cambio.
- Cada cambio va a la auditoría (`config.setting_changed`, `config.setting_reverted`).
- La pantalla `/admin/settings` agrupa los ajustes y usa un control por tipo (interruptor, número, chips, una cifra por clave), con «último cambio» e historial.
- El aviso global `platform.announcement` desaparece: pasa a ser un anuncio (ADR-091).

### ADR-091 · Anuncios y comunicaciones a grupos de personas <a id="adr-091"></a>
**Contexto:** Fase 23. El aviso de la cabecera no tenía fechas ni público, y no había forma de escribir a un grupo de personas.
**Decisión:**
- **Segmentos** con el contrato `shared.audience.AudienceSegments`; cada módulo resuelve los suyos:
  - todas las cuentas activas, cuentas nuevas (30 días), sin actividad en 30 días e idioma (Identity);
  - seguidores de un hobby (Collection);
  - Premium, es decir, suscripción de pago activa (Entitlements). Sirve para elegir a quién va un mensaje, no para dar acceso a nada (ADR-006);
  - equipos de tienda (Shops).
  Varios segmentos se combinan como «y».
- **Anuncios** (`announcements`):
  - texto en dos idiomas, nivel (información o aviso importante), público (todas las personas, con sesión, Premium o equipos de tienda) e inicio y fin;
  - `GET /announcements/active` devuelve los vigentes para quien mira;
  - la cabecera los muestra y cada persona puede cerrarlos (se recuerda en su navegador).
- **Comunicaciones a grupos** (`broadcasts`, permiso `notification.broadcast`, ADMIN y SUPER_ADMIN):
  - borrador con asunto y mensaje en dos idiomas, enlace a la app, canales y segmentos;
  - recuento de destinatarios en vivo (cuántos por email);
  - «Enviarme una prueba»;
  - enviar ahora o programar, con confirmación del número de personas; un envío programado se puede cancelar.
  - `BroadcastService.sendDue` (cada minuto, con `ClusterLock`) crea un aviso `ANNOUNCEMENT` para cada persona en lotes de 500. Las entregas de push y email salen por la cola de siempre, con sus reintentos y su ritmo.
  - **Consentimiento:** el tipo `ANNOUNCEMENT` («Novedades y anuncios de HobbyCenter») tiene el email desactivado por defecto. Solo llega por email a quien lo activa en sus preferencias, y cada correo lleva la baja en un clic de su tipo. La bandeja va siempre (salvo que la persona desactive el tipo); el push, según sus preferencias.
  - La lista muestra el estado y, una vez enviado, a cuántas personas llegó y las entregas hechas, fallidas y pendientes. Programar, enviar, crear o editar un anuncio va a la auditoría con el evento genérico nuevo `shared.admin.AdminActionRecorded`.
- Nueva área «Comunicación» en el panel: Anuncios, Envíos a grupos y Notificaciones (plantillas y canales).

### ADR-092 · Un módulo apagado desaparece de su hobby <a id="adr-092"></a>
**Contexto:** Fase 24.
- Cada hobby enciende o apaga sus módulos desde Administración → Hobbies → (hobby) → Módulos. Por ejemplo, un hobby de cartas puede no tener reseñas.
- Apagar un módulo ya impedía crear contenido nuevo de ese módulo y lo quitaba de la ficha del item, del menú y de los widgets, pero quedaban restos.

**Decisión:** todo lo del módulo desaparece en ese hobby.
- **Reseñas apagadas:**
  - las tarjetas de items no enseñan la nota media (`ItemViews.card` devuelve `ratingAvg` nulo y `ratingCount` 0);
  - el catálogo no ofrece «ordenar por valoración»;
  - si se pide por la API, se ordena por título.
- **Colección, lista de deseos o seguimiento apagados:** su parte de cada fila deja de contar y de verse (`HobbyRules.Visibility`) en:
  - los listados propios;
  - las cifras de la colección;
  - las estanterías públicas del perfil.
- **Los datos no se borran.**
  - Vuelven a verse al encender el módulo.
  - La exportación de la colección y la descarga de datos personales siempre los incluyen (son de la persona).
- Estadísticas, logros, widgets, menú, noticias y mercado ya filtraban por el módulo y siguen igual.
- **Comunidades:** el módulo solo decide si se pueden crear comunidades de ese hobby y si salen en su menú. Las que ya existen siguen abiertas a sus miembros: no se cierra un grupo por un ajuste.
- Las lecturas usan la lista de hobbies activos, que está en la caché de configuración y se vacía con cada cambio (ADR-054). Así no hay una consulta por cada tarjeta y el cambio se ve al momento.

### ADR-093 · Verificación en dos pasos y seguridad de la cuenta <a id="adr-093"></a>
**Contexto:** Fase 24. Las cuentas del equipo y de las tiendas pueden hacer mucho daño si alguien se hace con su contraseña. Además, nadie podía ver sus propias sesiones ni lo que pasaba en su cuenta.

**Decisión:**
- **Verificación en dos pasos con app de códigos** (TOTP, RFC 6238: HMAC-SHA1, 6 dígitos, 30 s, ±1 paso de margen; un código no vale dos veces).
  - El secreto va cifrado con `INTEGRATION_ENCRYPTION_KEY` (`SecretCipher`).
  - Al activarla se dan **10 códigos de recuperación** de un solo uso (se guarda su hash) que solo se ven esa vez. Se pueden regenerar con un código de la app.
  - Desactivarla pide la contraseña (si la cuenta tiene) y un código.
  - Sin SMS: un SMS se puede interceptar y cuesta dinero.
- **Inicio de sesión en dos pasos:**
  - La contraseña correcta, o Google, de quien la tiene activada no abre sesión: devuelve 401 `mfa-step` con un `mfaToken`.
  - El reto (`mfa_challenges`) vale 5 minutos y 5 intentos y se completa en `POST /auth/login/mfa` con un código de la app o de recuperación.
  - Con Google, la vuelta lleva a `/login?mfa=` (o a `/auth/app-callback?mfa=` en la app) para escribir el código.
- **La sesión recuerda el segundo paso:**
  - `refresh_tokens.mfa` se hereda al rotar.
  - El access token lleva `sid` (la sesión), `mfa` (pasó el segundo paso) y `mfa_on` (la tiene activada).
  - Al activarla, la sesión actual pasa a contar como verificada.
- **Obligatoria para el equipo y las tiendas** (`shared.security.MfaGuard`):
  - `/api/v1/admin/**` (filtro `AdminMfaFilter`) y la gestión de una tienda (`ShopService.requireRole`) responden 403 `mfa-required` si la sesión no pasó el segundo paso.
  - Con `enrolled`, el frontend sabe si llevar a activarla (`/settings/security?required=1`) o a volver a entrar.
  - Quién la necesita lo dice cada módulo con el contrato `shared.security.MfaRequirement`: Shops dice quién es del equipo de una tienda; Identity añade a quien tiene `admin.access`.
  - Siendo obligatoria, no se puede desactivar.
  - `hobbycenter.security.mfa-required` (`MFA_REQUIRED`) solo se apaga en desarrollo, tests y E2E.
- **Administración** puede quitarla a una persona que perdió el móvil y los códigos (`DELETE /admin/users/{id}/mfa`, `admin.user.write`).
  - Queda en su historial y en la auditoría.
  - El resumen del panel cuenta el «Equipo sin verificación en dos pasos».
- **Ajustes → Seguridad:** verificación, sesiones abiertas (cerrar una o todas las demás; se marca «Este dispositivo») e historial del último año (`security_events`, 20 por página):
  - inicios de sesión correctos y con contraseña incorrecta (solo de cuentas que existen);
  - dispositivo nuevo;
  - contraseña cambiada o restablecida;
  - verificación activada, desactivada o quitada por el equipo;
  - código de recuperación usado;
  - sesiones cerradas por el equipo;
  - el equipo vio la ficha (como mucho una vez por hora y persona del equipo; no se dice quién).
  - el equipo vio la app como la persona (con el motivo).
- **Aviso de dispositivo nuevo:**
  - Cada navegador o app lleva una cookie `hc_device` (HttpOnly, 2 años) y `user_devices` recuerda los de cada persona.
  - Al entrar desde uno nuevo, si ya había entrado antes desde otro, se avisa por email (plantilla editable `NEW_SIGN_IN`, marcador `{device}`).
- El historial y los dispositivos sin usar se borran al año (tarea diaria con `ClusterLock`). Al anonimizar la cuenta se borra todo lo de seguridad.

### ADR-094 · Mensajes directos y bandeja única <a id="adr-094"></a>
**Contexto:** Fase 24. Solo se podía hablar dentro de una compra del mercado o de una reserva. Para proponer un intercambio o preguntar por una colección había que salir de HobbyCenter.

**Decisión:**
- **Módulo nuevo `messaging`** con conversaciones de dos personas: una por pareja (`dm_conversations`, `user_low < user_high`) y sus mensajes (`dm_messages`, hasta 2000 caracteres).
- **Quién puede empezar una conversación** lo decide cada persona en su privacidad (`messages`: `EVERYONE` por defecto, `FOLLOWING` = a quien sigue, `FRIENDS` o `NOBODY`).
  - Una vez empezada, las dos pueden responder.
  - Un **bloqueo** en cualquier sentido la corta y la quita de la bandeja de quien bloquea.
- **Antispam:**
  - Todo mensaje pasa por `ContentGuard.check` (tipo `MESSAGE`: límites por hora de las cuentas nuevas, dominios bloqueados y enlaces) y `published`.
  - Nadie empieza más de 20 conversaciones al día (`RateLimiter`).
- **Moderación:**
  - Solo quien está en la conversación puede reportar un mensaje (tipo de reporte `MESSAGE`), y no uno propio.
  - Moderación ve el mensaje reportado (no la conversación entera) y lo puede retirar, como cualquier contenido.
  - Cada persona puede borrar los suyos: queda «Mensaje eliminado».
- **Avisos:** `DIRECT_MESSAGE` en la bandeja y por push (email desactivado por defecto), uno por tanda: solo cuando quien recibe ya había leído todo lo anterior.
- **Bandeja única (`/messages`):**
  - El contrato `shared.inbox.InboxSource` lo implementan Messaging (conversaciones), Marketplace (compras con mensajes) y Shops (reservas: las propias y, para su equipo, las de sus tiendas).
  - Messaging junta los hilos, los ordena por el último mensaje y lleva hasta dónde ha leído cada persona cada hilo (`inbox_reads`).
  - Abrir una compra o una reserva la marca como leída (`PUT /me/inbox/read`).
  - Un icono en la cabecera muestra cuántos hilos tienen mensajes sin leer.
- La conversación se actualiza cada 10 segundos con la pestaña visible (sin otra conexión en tiempo real: el aviso del SSE de notificaciones refresca el contador).
- **Datos personales:**
  - La descarga incluye los mensajes que escribió la persona.
  - Al anonimizar la cuenta, sus mensajes quedan como eliminados.

### ADR-095 · Alertas de la lista de deseos <a id="adr-095"></a>
**Contexto:** Fase 24. La lista de deseos solo era una lista: nadie se enteraba si lo que buscaba aparecía en el mercado o en una tienda.

**Decisión:**
- **API pública `collection.WishlistAlerts.itemAvailable(itemId, kind, price, currency, where, route, exclude)`.** La llaman los módulos que ponen algo a la venta (ya dependían de Collection, así no hay ciclos):
  - **Marketplace**, al publicar un anuncio (`MARKETPLACE_LISTING`);
  - **Shops**, cuando un producto pasa a estar disponible (`SHOP_PRODUCT`: visible y con existencias, al crearlo, editarlo o importar el inventario);
  - **Shops**, cuando un producto disponible baja de precio (`SHOP_PRICE_DROP`). Solo en tiendas activas.
- **Collection decide a quién avisar:**
  - a quien lo tiene en su lista de deseos con las alertas activadas y el módulo de lista de deseos encendido en el hobby;
  - nunca a quien lo vende;
  - si puso un **precio máximo**, solo si hay precio, en la misma moneda y sin pasarlo (un intercambio sin precio solo avisa a quien no puso máximo);
  - como mucho **una vez al día por persona, item y tipo** (`wishlist_alerts_sent`).
  - Publica `CollectionEvents.WishlistItemAvailable` y Notification crea el aviso `WISHLIST_AVAILABLE` (bandeja, push y email por defecto: lo pidió la persona y está limitado). El aviso dice dónde y a qué precio y enlaza al anuncio o a la tienda.
- **Ajustes por item** (`wishlist_alert_settings`; sin fila, avisa siempre):
  - en la ficha del item, con el item en la lista de deseos: «Avisarme cuando esté a la venta» y «Precio máximo» (`GET/PUT /me/items/{itemId}/wishlist-alert`).
  - Entran en la descarga de datos.

### ADR-096 · Traer la colección desde un CSV <a id="adr-096"></a>
**Contexto:** Fase 24. Quien llega con su colección en una hoja de cálculo (o en otra web) tenía que añadirla item a item.

**Decisión:**
- **Importación en dos pasos**, sin guardar nada hasta confirmar:
  1. `POST /me/items/import/preview` lee el CSV y empareja cada fila con el catálogo del hobby;
  2. `POST /me/items/import` guarda solo las filas marcadas.
- **Cómo se empareja cada fila**, en este orden:
  - por **id del item** (el CSV que exporta HobbyCenter lo lleva desde ahora en la columna `item_id`);
  - por **código de barras o ISBN** (`item_codes`);
  - por **título**: si coincide (sin mayúsculas ni acentos), «encontrado»; si solo se parece (trigramas ≥ 0,6, `ItemCatalog.similarTitles`), **«por confirmar»**: la persona decide; sin candidato, «sin encontrar», con un enlace para proponerlo con el título ya escrito.
- **Lectura del CSV** (`CsvReader`): separador `,` o `;`, comillas y saltos de línea dentro de un campo. Acepta:
  - cabeceras en español o en inglés (título, código, cantidad, estado, precio, moneda, fechas, nota, notas, colección, deseos, prioridad, seguimiento);
  - decimales con coma (`12,50`) y fechas `dd/mm/aaaa` o ISO;
  - estados en palabras («bueno», «como nuevo»…).
  - Sin columnas de colección ni de deseos, todo va a la colección.
  - Una fila que no se puede leer dice por qué y no se importa.
  - Como mucho 2000 filas y 2 MB.
- **Al guardar no se borra nada:** cada fila se mezcla con lo que ya hubiera del item (como un PATCH). Se aplican las mismas reglas que al añadir a mano (límites del plan, módulos del hobby); los errores vuelven por fila.
- **Pantalla** `/h/:hobby/collection/import` (botón «Importar» en Mi colección): elegir el archivo o descargar una plantilla, revisar (las encontradas van marcadas; las dudosas hay que marcarlas) e importar.

### ADR-097 · Solidez antes de la release: caché, colección sin conexión y tests <a id="adr-097"></a>
**Contexto:** Fase 24. Revisión técnica antes de la release:
- había pocos tests unitarios en el frontend;
- varios ficheros tenían más de mil líneas;
- nadie había medido qué consultas se repetían;
- la PWA no servía nada sin conexión.

**Decisión:**
- **Rendimiento:** se midió con `pg_stat_statements` (activado en el Postgres de desarrollo, `infra/docker-compose.yml`) durante la batería E2E.
  - **Ninguna consulta es lenta.** El problema eran repeticiones: los métodos por defecto de `HobbyCatalog` (`activeHobby`, `contentType`, `publicContentTypes`), `WidgetCatalog` (`widget`, `theme`) y `SystemSettings` (`getBoolean`) llamaban a la lista desde el propio servicio y se saltaban su caché.
  - Ahora pasan por el proxy del servicio (`@Lazy` a sí mismo): `hobbies` pasó de 3042 lecturas completas a 41 en la misma batería, las definiciones de widgets de 828 a 2 y la lista de tipos de 237 a 3.
  - **Regla:** un método que busca en una lista en caché no la llama directamente, sino a través del proxy.
- **Último inicio de sesión:** se apunta con una actualización directa (`UserRepository.recordLogin`), sin la versión de la fila. Dos inicios de sesión a la vez de la misma cuenta (la app y la web, dos pestañas) chocaban con `version-conflict`.
- **Ficheros grandes partidos:**
  - la búsqueda del mercado (`MarketSearch`) sale de `MarketplaceService`;
  - la búsqueda de una comunidad (`CommunitySearch`) sale de `CommunityService`;
  - `shop-more.ts` se divide en un fichero por pantalla (`shop-bits`, `shops-directory`, `shop-community`, `shop-events-admin`, `shop-stats`).
  - Lo demás se queda junto: las vistas del mercado comparten filas y utilidades con todo el servicio.
- **Tests:**
  - **Backend:** unitarios de TOTP (vectores del RFC 6238), lector CSV, nombres de dispositivo y precio máximo.
  - **Frontend:** de 7 a 14 ficheros de tests unitarios: interceptor, verificación en dos pasos, conversación, importación, alertas, seguridad, tabla del panel y contador de mensajes. Los dobles comunes (`FakeApi`, `commonProviders`) están en `src/testing/fakes.ts`, y los componentes se prueban sin plantilla (`overrideComponent`).
- **Colección sin conexión:**
  - el service worker guarda con estrategia *freshness* (red primero, copia si no hay red; 30 días, 300 respuestas) las respuestas de la cuenta y la colección: `/me`, `/me/items`, listas, hobbies, navegación y ficheros;
  - sin conexión, la app arranca con esa copia y se ve la colección en solo lectura (con el aviso «Sin conexión» de siempre);
  - al **cerrar sesión se borra la copia** (`clearOfflineCopy`).

### ADR-098 · Apariencia a elegir por cada persona y más color <a id="adr-098"></a>
**Contexto:** Fase 25. El propietario del producto quiere una app con más color y en la que cada persona decida cómo la ve, empezando por botones sin texto. También quiere un foro donde se note a qué mensaje contesta cada respuesta.

**Decisión:**
- **Una sola apariencia por cuenta** (`user_settings.preferences.appearance`, sin tablas nuevas). Amplía la de la Fase 18:
  - `theme`: VIVID (por defecto), CALM («Sobrio», el aspecto anterior), PASTEL, RETRO, DEEP;
  - `buttons`: ICON_TEXT, ICON, TEXT;
  - `fontSize`: SMALL, NORMAL, LARGE, XLARGE; `font`: DEFAULT, READABLE;
  - `background`: GRADIENT, PLAIN, PATTERN;
  - `listView`: GRID, LIST, COMPACT; `cardFields`: RATING, PRICE, OWNED, TYPE, DATE;
  - `contrast`: NORMAL, HIGH; `colorVision`: NONE, DEUTAN, TRITAN; `motion`: SYSTEM, REDUCED, FULL;
  - `hobbyColors`: slug → `#rrggbb`, hasta 50.
  - Un valor ausente toma el de por defecto (la apariencia guardada antes sigue valiendo); uno desconocido es un 400 que dice qué campo falla.
- **Cómo se aplica:**
  - `AppearanceService` pone una clase por opción en `<html>` (`theme-*`, `buttons-*`, `font-size-*`, `bg-*`, `list-*`, `cards-no-*`, `contrast-*`, `cv-*`, `motion-*`).
  - Los estilos globales (`src/styles/appearance.scss`) cambian las variables de Material 3 y unas pocas propias: `--hc-toolbar-bg`, `--hc-body-tint`, `--hc-band`, `--hc-cover-tint`, `--hc-card-min` (`--hc-card-stripe` se quitó con el [ADR-113](#adr-113)).
  - Las pantallas no saben nada de la apariencia: con marcar los datos de las tarjetas con `card-rating`, `card-price`, `card-owned`, `card-type` o `card-date`, se ocultan o se muestran solos.
- **Botones solo con icono:** se hace con CSS en los botones de Material que tienen icono y texto. El texto queda oculto a la vista, pero sigue siendo el nombre accesible, y sale como etiqueta (`title`) al pasar el ratón o llegar con el teclado. No se toca ninguna pantalla.
- **Más color por defecto:** el tema Vivo usa el menú teñido, una banda de hobby más intensa y la portada vacía del color del hobby. El tema Sobrio conserva el aspecto anterior. (La barra en degradado y la franja de las tarjetas se quitaron con el [ADR-113](#adr-113).)
- **Color de cada hobby:** el del hobby salvo que la persona elija otro (`AppearanceService.hobbyColor`). Se aplica al menú, a la banda de sus pantallas y a sus tarjetas.
- **Letra legible:** Atkinson Hyperlegible, que se descarga solo si alguien la elige.
- **Accesibilidad:**
  - el contraste alto refuerza los textos, los bordes, el foco y subraya los enlaces;
  - las paletas para daltonismo cambian el error, el color terciario y los colores de familias según Okabe-Ito;
  - «Animaciones: como mi dispositivo» respeta `prefers-reduced-motion`.
  - La prueba axe se pasa con los cinco temas, con contraste normal y alto.
- **Ajustes → Apariencia:** cada cambio se aplica al momento (la propia página es la vista previa) y se guarda solo en la cuenta, así que el móvil y la web se ven igual. «Lo de siempre» vuelve a los valores por defecto.
- **Foro en cascada** (`pages/community/thread.ts`): cada respuesta va justo debajo del mensaje al que contesta, sangrada hasta 3 niveles y unida con una línea en «L».
  - Las respuestas al mensaje inicial no se sangran (son la conversación normal).
  - Si el mensaje respondido está en otra página o ya no se puede sangrar más, se muestra «en respuesta a @persona».

### ADR-099 · Ediciones y variantes de un item <a id="adr-099"></a>
**Contexto:** Fase 26. Un mismo juego, libro o carta tiene ediciones distintas (año, idioma, formato, impresión, foil) que para quien colecciona son cosas diferentes, con precio distinto. Hasta ahora todas eran el mismo item.

**Decisión:**
- **Ediciones dentro del item** (`item_editions`, módulo Content), no items nuevos: la ficha, las reseñas y las estadísticas siguen siendo del item.
  - Cada edición tiene un nombre (único por item), año, idioma, formato, acabado o variante, y código de barras o ISBN.
  - Los campos son fijos para todos los hobbies (en vez de configurables por hobby, como se planeó): bastan para juegos, libros, cartas, discos y figuras, y no complican la configuración.
- **Quién las crea:** cualquiera con sesión, con el antispam (`ContentGuard`, tipo nuevo `EDITION`). Las cambia o borra quien la creó o el equipo del catálogo. Hasta 200 por item.
- **Dónde se elige:** la copia de la colección (`user_items.edition_id`), el anuncio del mercado (`marketplace_listings.edition_id`) y el producto de una tienda (`shop_products.edition_id`).
  - Sin FK entre módulos: se comprueba con `ItemCatalog.editionsById` que la edición es del item.
  - Al vender desde la colección se propone la edición de la copia.
- En la API, `editionId` y `editionLabel` acompañan a la copia, el anuncio y el producto.
- **Edición de la copia:**
  - El PATCH sin `editionId` la conserva y `clearEdition: true` la quita.
  - El PUT la sustituye: el frontend envía siempre la que hay.

### ADR-100 · Valor estimado de la colección <a id="adr-100"></a>
**Contexto:** Fase 26. Quien colecciona quiere saber cuánto vale lo que tiene y cómo cambia. Teníamos lo que pagó, pero no un valor de mercado.

**Decisión:**
- **Precios propios, sin servicios externos.** El contrato `shared.pricing.PriceSource` lo implementan:
  - Marketplace: compras terminadas como venta (`SALE`) y anuncios activos como precio pedido (`ASKING`);
  - Shops: reservas vendidas, por unidad, como venta, y productos disponibles como precio pedido.
- **Valor de un item** (`collection.ValuationService`):
  - mediana de las ventas de los últimos 90 días;
  - si no hay ventas, mediana de lo que se pide ahora;
  - si la copia es de una edición con al menos 2 precios propios, se usa la de esa edición.
  - Se usa la moneda con más precios (por defecto el euro); no se convierten monedas.
- **Valor de la colección:** suma del valor de cada copia por sus unidades, de un hobby o de todos, con lo que se pagó al lado.
  - Cada día que se consulta el total se guarda una foto (`collection_value_snapshots`) para ver la evolución del último año. No hay tarea programada que recalcule a todo el mundo.
- **En pantalla:**
  - en la ficha del item, «Valor estimado», con su base y la gráfica del precio de venta por semana;
  - en Mi colección, el valor estimado junto al de compra.
  - Se avisa de que es una orientación, no una tasación.

### ADR-101 · Series y sets por completar <a id="adr-101"></a>
**Contexto:** Fase 26. Quien colecciona quiere ver cuánto le falta de una saga, una colección o un juego con sus expansiones. Las relaciones entre items ya existían (`item_relations`), pero nadie las usaba para eso.

**Decisión:**
- **Una serie es un item del catálogo** con otros que «forman parte de» él o son «expansión de» él, o que él «contiene». No hay tabla nueva.
  - Un juego base con expansiones es su propio set: cuenta como uno más (el primero).
- **Content** las expone en `ItemCatalog.seriesOf(items)` y `seriesMembers(series)`, solo con items publicados. Collection no toca `item_relations`.
- **Mis series** (`/h/:hobby/series`): las series de las que la persona tiene al menos un item en la colección, de la más cerca de completarse a la más lejos.
  - Cada una muestra cuántos tiene, el total y lo que falta (hasta 60), marcando lo que ya está en la wishlist.
  - «Añadir lo que falta a la wishlist» pasa de una vez a la wishlist lo que no está ni en la colección ni en la wishlist.
  - Una serie completa se celebra.
- Entrada de menú de cada hobby en la migración V69.

### ADR-102 · Diario de actividad y retos anuales <a id="adr-102"></a>
**Contexto:** Fase 26. Las apps de referencia dejan apuntar cada partida, lectura o visionado y ponerse metas para el año. Nosotros solo teníamos el estado de seguimiento, que no cuenta repeticiones.

**Decisión:**
- **Diario (Collection, `activity_logs`).**
  - Cada entrada es de un item: qué fue (partida, lectura, visionado o sesión; por defecto, lo habitual en el hobby), fecha (no futura), duración, con quién y quién ganó (hasta 20 personas) y notas.
  - Es privada salvo que la persona pida que salga en su actividad.
  - Los nombres y las notas pasan por `ContentGuard` (tipo `JOURNAL`, no reportable); si es pública, también `published`.
  - Publica `CollectionEvents.ActivityLogged`:
    - Social la convierte en «anotó una partida de…» (verbo `LOGGED`, con la misma privacidad que la colección);
    - Engagement recalcula los retos.
  - Al fusionar items, las entradas pasan al item que queda. Se exporta con los datos personales y se borra al anonimizar.
- **Retos (Engagement, `user_goals`).**
  - Un reto es «terminar N», «añadir N a la colección» o «anotar N veces en el diario» en un año (el pasado, el actual o el siguiente), de un hobby o de todos.
  - Hasta 20 por año, sin repetir.
  - El progreso se calcula al leer con `CollectionInsights.yearCounts`:
    - añadidos, por fecha de compra o de alta;
    - terminados, por fecha de fin o de última modificación;
    - entradas del diario.
  - Al llegar un evento (alta en la colección, cambio de seguimiento, entrada del diario) se marcan los cumplidos:
    - aviso `GOAL_REACHED`, que enlaza a Mis retos;
    - métrica de logros `GOALS_REACHED`, con los logros «Reto cumplido» (1) e «Imparable» (5).
  - Un reto cumplido sigue cumplido aunque la cifra baje. Si se sube la meta por encima, vuelve a estar en curso.
- **En pantalla:**
  - «Mi diario» y «Anotar» en la ficha del item;
  - `/h/:hobby/journal` con las entradas del año por meses;
  - `/goals` para ponerse retos;
  - los retos en las estadísticas del perfil (misma privacidad);
  - widget «Mis retos del año» para el inicio.
- Los textos evitan plurales («Veces que lo has jugado: 3»), porque Transloco no los resuelve sin un complemento.

### ADR-103 · Calendario de lanzamientos y «Tu año en HobbyCenter» <a id="adr-103"></a>
**Contexto:** Fase 26. Faltaba ver qué sale cada mes y un resumen del año para compartir, como hacen Goodreads, Letterboxd o Backloggd.

**Decisión:**
- **Calendario (Content).**
  - `GET /hobbies/{slug}/releases?month=yyyy-MM` devuelve los items publicados de tipos públicos con fecha de lanzamiento en ese mes (hasta 300), por fecha.
  - `/h/:hobby/releases` los muestra en calendario (de lunes a domingo) o en lista. En móvil, la lista por defecto.
  - Lo que la persona tiene o quiere se marca con los colores de la tarjeta.
- **Aviso del día de lanzamiento (Collection).**
  - Cada mañana (07:00 UTC, con `ClusterLock`), `ReleaseDayAlerts` pide a Content los items que salen hoy (`ItemCatalog.releasedOn`).
  - Avisa con las alertas de la lista de deseos ([ADR-095](#adr-095)), de un tipo nuevo `RELEASED`: un aviso al día por persona e item, y se puede desactivar por item.
  - El precio máximo no se aplica, porque no hay precio.
- **Tu año (Engagement).**
  - `GET /users/{username}/year/{year}` (público, con la privacidad del perfil) junta:
    - de Collection (`CollectionInsights.yearReview`), y solo si la persona muestra su colección: lo añadido, terminado y anotado por hobby, lo terminado (hasta 12) y lo más anotado (hasta 5). Nunca los items ni las entradas del diario privados;
    - las reseñas del año, con su nota media y las tres mejor valoradas;
    - los logros desbloqueados ese año;
    - los retos cumplidos.
  - `/u/:username/year/:year` lo pinta para compartir (`navigator.share` o copiar el enlace), con acceso desde las estadísticas y el menú «Mi año».
  - Se puede ver todo el año, no solo en diciembre, y los años anteriores desde 2024.
  - No hay tarea programada: se calcula al pedirlo.

### ADR-104 · Intercambios sugeridos y préstamos <a id="adr-104"></a>
**Contexto:** Fase 26. Quien colecciona intercambia y presta. El mercado ya admite anuncios de intercambio, pero nadie te decía con quién te conviene intercambiar ni llevaba la cuenta de lo prestado.

**Decisión:**
- **Para intercambiar.**
  - Cada copia de la colección puede marcarse «Para intercambiar» (`user_items.for_trade`, en «Detalles de mi ejemplar»).
  - Se desmarca sola si el item sale de la colección. Al fusionar items se conserva.
- **Sugerencias** (`GET /me/trades/suggestions`). Solo hay sugerencia si el interés es mutuo: la otra persona ofrece algo de mi lista de deseos y quiere algo que yo ofrezco.
  - Solo cuentan:
    - los items no privados;
    - de quien muestra su colección y su lista de deseos;
    - y cuyo perfil puedo ver (los bloqueos lo impiden).
  - Se ordenan por el intercambio más equilibrado; hasta 50.
  - Desde la sugerencia se escribe a la persona (mensajes directos, [ADR-094](#adr-094)) o se publica el intercambio en el mercado (`/marketplace/sell?item=…&as=TRADE`).
  - **Cercanía o envío:** los perfiles no guardan ubicación, así que no se filtra por distancia. La ubicación y el envío se acuerdan en el anuncio del mercado, que ya los tiene.
- **Préstamos** (`item_loans`, Collection):
  - qué copia (tiene que estar en la colección), a quién (una persona de HobbyCenter por su nombre de usuario, o un nombre), desde cuándo, hasta cuándo, notas y si avisar;
  - la persona prestataria, si está en la app, lo ve en «Me han prestado», puede marcarlo como devuelto u ocultarlo si no le corresponde;
  - el día del plazo, un aviso `LOAN_DUE` (una sola vez) a quien lo prestó, con una tarea diaria a las 08:00 UTC con `ClusterLock`;
  - los nombres y las notas pasan por `ContentGuard`;
  - al anonimizar una cuenta se borran sus préstamos y, donde era prestataria, queda «—».
- **En pantalla:**
  - `/trades`;
  - `/loans`, con las pestañas «Lo que he prestado» y «Me han prestado»;
  - en la ficha del item, la sección «Préstamo»: a quién se lo dejaste y «Me lo han devuelto», o el botón «Prestar».

### ADR-105 · Importar desde otras apps y edición en bloque <a id="adr-105"></a>
**Contexto:** Fase 26. Quien llega de Goodreads, Letterboxd, BoardGameGeek o MyAnimeList trae años de datos. Y con una colección grande, cambiar los items uno a uno es lento.

**Decisión:**
- **Importar.** El importador de la colección ([ADR-096](#adr-096)) acepta las exportaciones de esas apps.
  - `ForeignFormats` reconoce el formato por la cabecera, o lo elige la persona.
  - Lo traduce a las columnas propias, así que emparejar con el catálogo, la vista previa y guardar son lo mismo que con un CSV:
    - **Goodreads** (CSV): ISBN13 o ISBN como código; nota de 0-5 a 1-10; estantes `read`, `currently-reading` y `to-read` a terminado, en curso y lista de deseos; «Owned Copies» a la colección.
    - **Letterboxd** (CSV de vistas o diario, o lista para ver): nota de 0,5-5 a 1-10 y fecha de visionado. La lista para ver no se distingue sola de las vistas, así que se elige.
    - **BoardGameGeek** (CSV de la colección): `own`, `wishlist`/`wanttobuy` con su prioridad, `fortrade`, nota 1-10 y comentario. Lo que ni se tiene ni se quiere se salta.
    - **MyAnimeList** (XML de anime o manga): estado, nota, fechas y comentarios. El XML se lee sin DTD ni entidades externas (XXE).
  - Los estados genéricos se adaptan al código de cada hobby: «en curso» es `PLAYING`, `READING`, `WATCHING`… y «pendiente» es `PLANNED` o `BACKLOG`. Si el hobby no tiene uno equivalente, la fila va sin estado. Esto también vale para los CSV propios.
  - Nueva columna `for_trade`.
  - La vista previa dice qué formato se ha reconocido (`source`).
- **Edición en bloque** (`POST /me/items/bulk`, hasta 500 items). Acciones:
  - estado de seguimiento;
  - añadir a una lista;
  - visibilidad;
  - «Para intercambiar»;
  - un dato propio (la ubicación es un dato propio con el nombre que la persona quiera; no hay campo fijo de ubicación);
  - quitar de la colección, de la wishlist o del todo.
  - Cada item se guarda con las mismas reglas que uno a uno; los fallos vuelven con su item, sin deshacer el resto.
  - En Mi colección y en la wishlist, «Seleccionar» muestra casillas en las tarjetas y una barra con «Cambiar». Lo que borra pide confirmación.

### ADR-106 · Pago protegido en el mercado: preparado y desactivado <a id="adr-106"></a>
**Contexto:** Fase 26. El plan incluía el pago protegido: el comprador paga en HobbyCenter y el dinero se retiene hasta la entrega ([ADR-011](#adr-011) lo dejaba para una v2). El propietario del producto decide (2026-11-30) dejarlo **preparado pero sin aplicar**, porque de momento HobbyCenter no gestiona cobros entre personas.

**Decisión:**
- **Modelo** (Marketplace, V73), sin uso mientras esté desactivado:
  - `marketplace_payments`: un pago por transacción, con importe, comisión, moneda, estado, ids de la pasarela y `hold_until`;
  - `seller_payout_accounts`: cuenta de cobro del vendedor en la pasarela.
- **Estados:**
  - `REQUIRES_PAYMENT → HELD` al confirmar la pasarela el cobro;
  - `HELD → DISPUTED`, `RELEASED` o `REFUNDED`;
  - `DISPUTED → RELEASED` o `REFUNDED`;
  - `REQUIRES_PAYMENT → CANCELLED` o `FAILED`.
  - Cualquier otro paso es un error (`payment-state`).
- **Sigue a la transacción** (`ProtectedPaymentService.onTransactionStatus`; sin pago no hace nada):
  - enviada: empieza el plazo de retención (14 días);
  - recibida (también al cerrar una disputa a favor del vendedor): se entrega al vendedor menos la comisión (5 %);
  - en disputa: queda congelado;
  - cancelada (o la disputa se resuelve a favor del comprador): se devuelve.
  - Cada hora se entrega lo retenido cuyo plazo acabó sin disputa (`ClusterLock`).
- **Pasarela** como puerto (`PaymentGateway`). La única implementación es `UnavailablePaymentGateway`, que dice que no hay pago protegido.
- **Interruptor** `hobbycenter.marketplace.protected-payments.enabled` (`PROTECTED_PAYMENTS_ENABLED`, `false` por defecto). Es configuración del despliegue, no un ajuste de administración, para que nadie lo active desde la web sin pasarela.
  - `GET /marketplace/protected-payments` dice si se ofrece (ahora `enabled: false`).
  - `POST /marketplace/transactions/{id}/protected-payment` responde 409 `protected-payments-disabled`.
- **Web:** la sección «Pago protegido» de la transacción existe pero no se pinta mientras la configuración diga que no está activo.
- **Pruebas:**
  - `ProtectedPaymentsTests`: desactivado por defecto y estados;
  - `ProtectedPaymentsFlowTests`: activado solo en la prueba con una pasarela falsa (retener, entregar, devolver, plazo).

**Para activarlo (no hecho; lo decide el propietario del producto):**
1. Activar Stripe Connect en la cuenta de Stripe (cuentas Express, país, KYC).
2. Implementar `PaymentGateway` con Stripe:
   - PaymentIntent o Checkout con `transfer_group`;
   - Transfer a la cuenta del vendedor al entregar;
   - Refund al devolver.
3. Hacer las pantallas de alta de vendedores (Account Links de Connect, que rellenan `seller_payout_accounts`).
4. Añadir los webhooks: `payment_intent.succeeded` llama a `markPaid`; los fallos pasan el pago a `FAILED`; `account.updated` actualiza el estado de la cuenta.
5. Revisar los textos legales y fiscales del mercado.
6. Poner `PROTECTED_PAYMENTS_ENABLED=true`.

### ADR-107 · Compra directa en tiendas, con pago a la tienda <a id="adr-107"></a>
**Contexto:** revisión final de la Fase 26. En las tiendas solo se podía **reservar** ([ADR-078](#adr-078)) y, desde la página de la tienda, ni eso. El propietario del producto pide poder comprar directamente. HobbyCenter sigue sin cobrar entre personas ([ADR-106](#adr-106)), así que el pago va a la tienda.

**Decisión:**
- **El pedido es una reserva de tipo `ORDER`** (`shop_reservations.kind`). Reutiliza la conversación, los avisos, el límite de abiertas por tienda y la caducidad.
  - **Al comprar** se apartan las existencias al momento, sin esperar a que la tienda confirme. El pedido queda `CONFIRMED` («Pendiente de pago»).
  - La tienda marca **pagado**, y con eso deja de caducar. Si no consta el pago, caduca a los 7 días y devuelve las existencias.
  - Si se envía, la tienda marca **enviado**, con número de seguimiento opcional.
  - Se cierra cuando el comprador pulsa **«Lo he recibido»** o cuando la tienda lo marca como vendido. El importe es el de los productos más el envío.
  - Un pedido enviado solo lo puede cancelar la tienda.
- **Entrega y pago:**
  - Recoger en la tienda o envío a casa (si la tienda envía), con nombre, dirección y teléfono.
  - Formas de pago, siempre a la tienda: en la tienda al recoger, contra reembolso (solo con envío), Bizum o transferencia.
- **Configuración de cada tienda:** «Venta directa» en Datos de la tienda.
  - Formas de pago que acepta (por defecto, solo en la tienda), si envía y cuánto cuesta.
  - Instrucciones de pago (número de Bizum, IBAN…), que solo ve quien compra.
  - Se guarda en columnas de `shops` y la gestiona `ShopSalesService`. Solo quien puede editar la tienda la cambia.
- **Datos personales:** la dirección se exporta con los datos de la persona y se borra al anonimizar la cuenta.
- **En pantalla:**
  - botón «Comprar» en la ficha del item («En tiendas», junto a «Reservar») y en cada producto de la página de la tienda;
  - diálogo con cantidad, entrega, pago, dirección y total;
  - en «Mis pedidos y reservas» (antes «Mis reservas»), y en «Pedidos y reservas» del equipo de la tienda, cada pedido muestra su etapa, la entrega, el pago, la dirección, el seguimiento y las acciones.

**Además, formularios con aire:** los campos no reservaban hueco debajo (`subscriptSizing: 'dynamic'` global), así que en los formularios quedaban pegados.
- Ahora cada campo deja 12 px debajo.
- No llevan ese margen los que van en barras: los marcados con `subscriptSizing="dynamic"` y los que comparten contenedor con un botón.
- Se corrigieron además el aviso de Tienda Pro (aplastado por una clase `.small` duplicada), los detalles de mi ejemplar y los botones de subir fichero (ahora botones de verdad).

### ADR-108 · Revisión general tras la Fase 26 <a id="adr-108"></a>
**Contexto:** el propietario del producto pide revisar la aplicación entera en busca de errores antes de seguir. Se compiló todo con los avisos activados, se recorrieron más de 110 pantallas (persona, sin sesión y administración) anotando errores de consola, excepciones y peticiones fallidas, y se revisó a mano el código de la Fase 26.

**Decisión (lo corregido):**
- **Sesión sin peticiones inútiles.**
  - Cada visita sin sesión pedía `/auth/refresh` y recibía un 401.
  - Ahora el navegador guarda una marca (`hc-session` en `localStorage`): `1` al iniciar sesión, `0` al cerrarla o si la renovación falla. Con `0` no se pide.
  - Sin marca (sesiones de antes de este cambio) se intenta igual, para no cerrar la sesión a nadie.
  - La vuelta del login con Google fuerza el intento (`init(true)`), porque es el backend quien deja la cookie.
- **Estadísticas de tienda:** sin la función `shop.stats` ya no se piden (antes daban un 403); se muestra directamente la invitación a Tienda Pro.
- **Fusión de items:** las ediciones del item fusionado pasan al que queda, salvo las que ya tenga con el mismo nombre.
- **Diario:** una entrada que pasa a pública al editarla, o que cambia sus notas siéndolo, pasa por la revisión preventiva, como al crearla.
- **Avisos de pedidos:**
  - en la bandeja, un texto propio para un pedido nuevo, pagado o enviado;
  - la plantilla de email y push pasa a un texto neutro («Novedades de «…» en …»), solo si no se había editado.
- **Compilación sin avisos:**
  - Sass: claves de color entre comillas y `list.nth`;
  - Angular: dependencias CommonJS conocidas declaradas;
  - Java: `asString()` de Jackson 3 en lugar del obsoleto `asText()`.
  - `npm audit` sin vulnerabilidades.
- **Textos y espacios:** el buscador de Mi colección dice «Buscar en mi colección» (decía «en el catálogo»), y hay separación entre el número de resultados y el selector de vista del catálogo.

**Consecuencias:** la primera visita de un navegador nuevo sigue haciendo un intento de renovar, y las siguientes ya no.

### ADR-109 · Mejoras técnicas tras la revisión general <a id="adr-109"></a>
**Contexto:** tras la revisión general ([ADR-108](#adr-108)) el propietario del producto aprueba cinco mejoras técnicas.

**Decisión:**
1. **Recálculo de logros y retos agrupado.**
   - Los eventos de la colección (alta, wishlist, seguimiento, diario) ya no recalculan en el momento: apuntan en `EvaluationQueue` qué falta por persona.
   - Una tarea cada segundo (`hobbycenter.engagement.evaluation-delay`) lo hace una vez por persona. Al apagar se vacía la cola.
   - Importar 2.000 filas pasa de 2.000 recálculos sobre toda la colección a uno.
   - Las reseñas y los mensajes de comunidad, que no llegan en ráfagas, siguen calculando en el momento.
2. **Limpieza de datos de prueba locales.**
   - `bash infra/scripts/clean-e2e-data.sh` retira lo que acumulan los E2E en la base local, sin borrar filas:
     - suspende tiendas;
     - cancela anuncios;
     - marca como borrados items, comunidades, listas y las cuentas `@example.com`;
     - descarta revisiones automáticas.
   - Solo toca lo que tiene más de una hora y solo el Postgres del `docker-compose` local.
3. **Plurales en los textos.**
   - `PluralTranspiler` entiende `{count, plural, one {…} other {…}}` (también `=n`), con `#` como número formateado y la regla de plural del idioma (`Intl.PluralRules`).
   - Solo toca los textos con «, plural,»; los demás no cambian, porque compilar todas las cadenas con ICU trataría los apóstrofos del inglés como escapes.
   - Se pasan a plural los textos de cifras visibles (seguidores, items, reseñas, veces en el diario…) y se deshace el «Etiqueta: N» que se usó para esquivarlo.
4. **Paquete inicial.**
   - El buscador de la cabecera (con su autocompletado) se carga con `@defer (on idle)`, con un hueco del mismo tamaño mientras tanto: de 192 a 188 kB comprimidos.
   - Se midió que quitar `MAT_FORM_FIELD_DEFAULT_OPTIONS` del arranque ahorraría otros 8 kB, pero sin él los campos pierden el estilo de contorno: se mantiene.
   - Lo que queda en el arranque es el menú lateral (lista, botones, menús) y el núcleo de Angular.
5. **Recorrido de humo permanente** (`e2e/smoke.spec.ts`, unos 50 accesos a pantallas).
   - Con sesión, sin sesión y como administración. Falla si una pantalla lanza una excepción, devuelve un 5xx o un 4xx inesperado (solo se admite el primer 401 de renovar la sesión).
   - Corre con el resto de E2E en el CI.

### ADR-110 · Puesta en marcha guiada por la administración <a id="adr-110"></a>
**Contexto:** tras desplegar, la primera carga del catálogo exigía ir fuente por fuente en `/admin/integrations` (activar, poner la clave, lanzar «Importar populares»), y no había un sitio que dijera qué le falta a la instalación (correo de verdad, verificación en dos pasos de la administración, avisos, pagos…).

**Decisión:**
1. **Pantalla `/admin/setup` («Puesta en marcha»)**, en el menú de administración justo después del resumen, para quien tenga `admin.access`.
   - Si falta algo imprescindible, el resumen del panel muestra un aviso con el número de pasos y un enlace.
2. **Lo que falta, por módulos.** Contrato `shared.admin.SetupChecks`: cada módulo dice qué comprueba sobre sí mismo, con nivel (`REQUIRED`, `RECOMMENDED`, `OPTIONAL`), si está hecho, la pantalla donde se arregla y el permiso para verlo. `System` los junta en `GET /admin/setup/checks` y quita los que la persona no puede ver.
   - Identidad: administración con cuenta, verificación en dos pasos de la administración, Google.
   - Notificaciones: correo real (no Mailpit/localhost), avisos web (VAPID), avisos móviles (FCM).
   - Integraciones: catálogo cargado, claves de las fuentes que las piden.
   - Pagos (Stripe) e IA (clave del proveedor), opcionales.
3. **Carga inicial con un botón.** `POST /admin/setup/catalog/load` (permiso `integration.manage`) recorre las fuentes de los hobbies activos:
   - activa las que no necesitan clave (o ya la tienen);
   - lanza en cada una una importación `FULL` de lo más popular (`perSource`, 200 por defecto, de 1 a 1000);
   - no relanza las que ya están importando;
   - las que piden clave quedan como «Pide clave», con un enlace a Integraciones.
   - La pantalla muestra cada fuente con su estado, lo importado y la última importación, y se actualiza cada 3 s mientras alguna importa.
4. La guía de despliegue (`guias/03-despliegue.md`, «Tras el primer arranque») pasa a apoyarse en esta pantalla.

**Consecuencias:** un módulo que necesite configuración para funcionar implementa `SetupChecks`. Los textos de cada comprobación van en `admin.setup.checks.<clave>` (es/en).

### ADR-111 · Cambios de estado concurrentes en reservas y ofertas <a id="adr-111"></a>
**Contexto:** la búsqueda de fallos tras la puesta en marcha encontró dos carreras que se reproducen con peticiones simultáneas (doble clic, la tienda y el comprador a la vez, la tarea de caducidad):
- en las reservas y pedidos de tienda se leía la reserva, se comprobaba el estado y luego se actualizaba sin bloquear: dos cancelaciones a la vez devolvían las existencias dos veces (la prueba nueva lo reproducía tres de tres veces);
- en el mercado, aceptar a la vez dos ofertas del mismo anuncio creaba dos ventas.

**Decisión:**
1. Los cambios de estado de una reserva (`confirm`, `complete`, `cancel`, `markPaid`, `ship`, `received`) leen la fila con `SELECT … FOR UPDATE`: el segundo cambio espera y ve el estado nuevo. La caducidad usa `FOR UPDATE SKIP LOCKED` y deja para la siguiente pasada las que alguien está cambiando.
2. Aceptar una oferta reserva el anuncio con una actualización condicional (`WHERE status = 'ACTIVE'`) antes de crear la transacción; si no cambia ninguna fila, el anuncio ya no está activo.
3. **Caché de configuración** (encontrado por el CI): `ConfigCache.evict()` vaciaba la caché dentro de la transacción. Otro hilo (la cola de recálculo, cada segundo) podía volver a llenarla con lo de antes del commit, y un hobby recién activado seguía contando como inactivo (sus items daban 404). Ahora se vacía también después del commit.
   - Aún quedaba un hueco: una lectura que empezaba antes del commit y terminaba después del último vaciado guardaba lo de antes. Ahora las lecturas pasan por `ConfigCache.get(caché, clave, carga)` en vez de `@Cacheable`. Cada vaciado sube un contador, y lo que se empezó a leer antes de un vaciado no se guarda (`ConfigCacheTests.aReadThatSpansAnEvictionIsNotKept`).
   - En la 0.34.2 se cierra otro: una transacción que ya había leído los hobbies y los volvía a pedir tras un cambio recibía los de antes de su sesión de Hibernate, y los guardaba para todos. Ahora, dentro de una transacción cuenta el vaciado desde su primera lectura (`aTransactionThatReadBeforeAnEvictionDoesNotKeepWhatItSaw`).
4. Regla para lo nuevo: un cambio de estado que mueve existencias, dinero o plazas se hace con bloqueo de la fila o con una actualización condicional, nunca con «leer, comprobar y escribir» sin más.

**Revisado sin cambios:**
- SQL dinámico: solo con constantes o listas cerradas; los valores siempre van como parámetros.
- Permisos de `/admin/**`: todo exige `admin.access` y cada endpoint su permiso.
- Redirecciones con `returnUrl`: solo rutas internas.
- Fuentes y noticias: solo se conectan a direcciones públicas.
- Cabeceras de seguridad en Caddy; el único HTML sin escapar es el QR que genera la propia app.
- Pedidos directos y eventos de tienda: ya descontaban existencias y plazas de forma atómica.

### ADR-112 · Seguridad del navegador, fuentes propias y dependencias vigiladas <a id="adr-112"></a>
**Contexto:** tras la búsqueda de fallos ([ADR-111](#adr-111)) se aprueban seis mejoras: tres de seguridad, el correo de prueba en la puesta en marcha, una prueba fija para la caché de configuración y servir las fuentes desde la propia app.

**Decisión:**
1. **Fuentes propias.** Roboto, Plus Jakarta Sans, los iconos Material Symbols (variante con relleno) y Atkinson Hyperlegible se sirven desde la app (`@fontsource`), no desde Google Fonts.
   - Google deja de recibir la IP de cada visita (RGPD) y la CSP no necesita su dominio.
   - Atkinson sigue cargándose solo si alguien elige la letra legible (`/fonts/atkinson.css`).
   - La clase `material-symbols-outlined`, que antes ponía la hoja de Google, está en `styles.scss`.
2. **Política de contenido (CSP) en Caddy.**
   - Scripts solo propios, con `wasm-unsafe-eval` para el OCR.
   - Estilos en línea, que Angular Material necesita.
   - Imágenes y conexiones por https: catálogos externos y R2, que el service worker descarga con `fetch`.
   - Nada de marcos, objetos ni formularios ajenos.
   - La build de producción ya no mete CSS crítico en línea (`inlineCritical: false`): lo hacía con un `<script>` en el HTML que la política bloquearía.
   - **El job E2E del CI prueba la build de producción con esa misma política** (`e2e/serve-prod.mjs` la lee del Caddyfile) y falla si el navegador informa de algún bloqueo. En local: `npm run e2e:serve-prod` y `E2E_BASE_URL=http://localhost:4300 npm run e2e`.
3. **Fallo encontrado así: el OCR no funcionaba en producción** (desde la Fase 17).
   - tesseract.js es CommonJS: en la build de producción, el `import()` diferido deja sus exportaciones dentro de `default`, y `OEM` llegaba vacío. En desarrollo Vite lo aplana, por eso no se veía.
   - `commonJs()` en `shared/scan/ocr.ts` lo resuelve. El nuevo `e2e/ocr.spec.ts` lee el texto de una imagen.
   - También apareció que el atajo «/» del buscador se perdía si se pulsaba antes de que el buscador diferido ([ADR-109](#adr-109)) se cargara. Ahora el shell reconoce el atajo (`search-shortcut.ts`), pide cargar el buscador en ese momento (`@defer (on idle; when searchWanted())`) y el buscador se enfoca al aparecer.
4. **URL del proveedor de IA solo pública.**
   - El proveedor compatible con OpenAI exige https y un host que resuelva a direcciones públicas, al guardar y al llamar.
   - Para un modelo propio en la red interna: `AI_ALLOW_PRIVATE_ADDRESSES=true`.
   - La definición de «dirección privada» pasa a `shared.web.PublicAddresses`, común a fuentes, noticias e IA. La de las fuentes no contaba las IPv6 locales `fc00::/7`.
5. **Dependencias vigiladas.**
   - Job `Dependencias del backend (OSV)` en el CI: OSV-Scanner sobre `pom.xml`, con las transitivas.
   - `npm audit --omit=dev --audit-level=high` en el job del frontend.
   - Dependabot (`.github/dependabot.yml`) con PR semanales agrupadas para Maven, npm y Actions.
6. **Correo de prueba** en la puesta en marcha.
   - `POST /admin/setup/test-email` (`config.read`, 5 por hora) envía un correo a la propia cuenta y devuelve si salió o el error del servidor de correo.
7. **Caché de configuración:** `ConfigCacheTests` comprueba en todas las ejecuciones que un valor guardado antes del commit no sobrevive al commit.

**Consecuencias:**
- Un recurso de otro dominio que no sea una imagen o una conexión https necesita cambiar la CSP del Caddyfile; el E2E del CI lo detecta.
- Un módulo CommonJS importado de forma diferida pasa por `commonJs()`.
- App Android: Capacitor reenvía el HTML con sus propias cabeceras (`buildDefaultResponseHeaders`), así que la CSP no se aplica a ese documento y su puente nativo en línea sigue funcionando. Los workers sí la reciben, igual que en la web.

---

## Pendientes de decidir <a id="pendientes"></a>

| # | Tema | Necesario antes de | Propuesta |
|---|---|---|---|

### Resueltas

| # | Tema | Resolución |
|---|---|---|
| P2 | Proveedor de pagos Premium | [ADR-011](#adr-011) · Stripe Billing |
| P6b | Features y límites de PREMIUM / PREMIUM_PLUS | [ADR-051](#adr-051) · una sola suscripción Premium a 4,99 €/mes o 49,99 €/año |
| P3 | Pagos del marketplace | [ADR-011](#adr-011) · v1 sin pagos en plataforma; Stripe Connect en v2 |
| P4 | Nombre final | [ADR-012](#adr-012) · HobbyCenter |
| P5 | Email transaccional | [ADR-013](#adr-013) · Resend |
| P6 | Límites de planes | [ADR-014](#adr-014) · solo FREE generoso hasta la beta |
| P7 | Librería de UI | [ADR-015](#adr-015) · Angular Material + CDK |
| P1 | Hosting de staging y producción | [ADR-041](#adr-041) · VPS Hetzner + Docker Compose + Caddy |
| P8 | S3 de producción | [ADR-042](#adr-042) · Cloudflare R2 |

### ADR-113 · Una sola escala de esquinas y una interfaz más sencilla <a id="adr-113"></a>

**Estado:** aceptada · 2026-12-13

**Contexto:** cada pantalla elegía sus esquinas: botones en píldora, campos de 14 px, chips de 8 px, tarjetas de 16 px, paneles de 24 px y etiquetas redondas del todo. Juntos no casaban. Además había piezas que no aportaban:
- tarjetas con una franja de color arriba que chocaba con sus esquinas;
- barra superior con degradado;
- un recuadro dentro de otro en la ficha del item;
- una columna de filtros vacía en el catálogo;
- los códigos internos de los módulos en la página del hobby;
- el nombre del tablero repitiendo el título en el inicio.

**Decisión:**
1. **Tres medidas de esquina** en `styles.scss`, que cambian juntas con la preferencia «Esquinas» ([ADR-098](#adr-098)):

   | Variable | Para | Suaves | Redondeadas (por defecto) | Muy redondeadas |
   |---|---|---|---|---|
   | `--hc-radius` | lo que contiene: tarjetas, paneles, diálogos, avisos, portadas | 8 px | 12 px | 20 px |
   | `--hc-radius-sm` | lo pequeño dentro de un contenedor: miniaturas, bloques, menús | 4 px | 8 px | 12 px |
   | `--hc-control-radius` | lo que se pulsa o etiqueta: botones, campos, buscadores, chips, conmutadores, etiquetas de estado | 6 px | 10 px | 20 px |

   - Los componentes de Material las reciben con sus `*-overrides` y las variables `--mat-sys-corner-*`.
   - Redondo del todo solo lo que es un círculo: avatares, botones de solo icono y puntos.
   - Ninguna pantalla pone una medida de esquina propia: usa una de las tres variables.
2. **Marco liso:** la barra superior es de un color liso, el mismo que el menú lateral, en todos los temas. Sin la franja de color en las tarjetas: el color del hobby sigue en el fondo de la portada. La banda de color del hobby en el tema Vivo baja del 38 % al 24 %.
3. **Pantallas más lógicas:**
   - Catálogo: buscador y orden en una barra a lo ancho; la columna de filtros solo aparece si el hobby tiene filtros; las acciones del título van juntas a la derecha.
   - Ficha del item: las acciones van sin recuadro propio dentro de la cabecera.
   - Página del hobby: «Qué puedes registrar» muestra solo el nombre y lleva a su catálogo (sin número de atributos ni chips desactivados); se quita la lista de módulos.
   - Inicio: con un solo tablero, su nombre ya no se repite en pantalla (queda para lectores de pantalla).
   - Apariencia: el tema dice «Sistema / Claro / Oscuro» bajo «Tema».
   - Las entradas del menú lateral llevan margen y la marca de la activa tiene las esquinas de los botones.

**Consecuencias:**
- Un estilo nuevo usa `--hc-radius`, `--hc-radius-sm` o `--hc-control-radius`, nunca un número.
- La preferencia «Esquinas» cambia toda la app de forma coherente.
- `--hc-card-stripe` desaparece.

---

### ADR-114 · Navegación por hobby en pestañas y pantallas que no enseñan huecos <a id="adr-114"></a>

**Estado:** aceptada · 2026-12-13

**Contexto:** tras el [ADR-113](#adr-113), al revisar la app quedaban cosas que no se entendían o sobraban:
- El menú lateral desplegaba cada hobby con todas sus secciones: con varios hobbies era muy largo y los nombres largos se cortaban.
- Idioma y tema ocupaban la barra superior aunque se cambian muy pocas veces.
- Ajustes tenía ocho pestañas al mismo nivel.
- El inicio dejaba un hueco por cada widget vacío y los botones del tablero ocupaban una fila para ellos solos.
- Los items sin imagen se veían como un bloque gris, y en la ficha el selector de «Seguimiento» quedaba pegado a los botones.
- «Escanear» salía en hobbies nuevos aunque sus productos no tuvieran código de barras.
- Nada impedía volver a poner esquinas con números sueltos.

**Decisión:**
1. **Navegación:**
   - En el menú lateral cada hobby es una sola entrada.
   - Sus secciones (las de `menu_items`, con lo que cambie la administración por hobby) salen como pestañas encima de cada pantalla del hobby (`hc-hobby-tabs`).
   - Con sesión iniciada, idioma y tema pasan al menú del avatar; sin sesión siguen en la barra.
   - Ajustes se agrupa en cuatro pestañas: Perfil · Cuenta y seguridad (Cuenta, Seguridad, Suscripción) · Preferencias (Apariencia, Notificaciones, Privacidad) · Mis datos. Un grupo con varias páginas muestra una segunda fila para elegir. Las rutas no cambian.
2. **Pantallas:**
   - Inicio: un widget sin nada que mostrar ocupa una sola fila. Las filas del tablero se ajustan al contenido y un widget con datos mantiene el alto que tenía.
   - Inicio con un solo tablero: los botones de editar y de ver los tableros van junto al saludo.
   - Un item sin imagen muestra sus iniciales y el icono del hobby sobre el color del hobby (`hc-cover-placeholder`). Se usa en las tarjetas, las recomendaciones y la ficha; en la ficha la portada es más estrecha.
   - El seguimiento de la ficha va en su propia fila, separado de los botones.
   - La cabecera del hobby se reparte en dos líneas en el móvil.
3. **Escanear al crear un hobby:** el formulario pregunta «Sus productos se pueden escanear» (desmarcado). Sin marcar, se oculta «Escanear» en el menú del hobby nuevo, que se puede volver a mostrar en su pestaña Menú.
4. **Esquinas vigiladas:**
   - `npm run check:radius` (también en el CI) falla si un estilo pone un `border-radius` que no sea una de las tres variables, `0` o `50%`.
   - `e2e/style.spec.ts` comprueba en varias pantallas que botones, campos, chips y tarjetas pintan las esquinas de la escala y que cambian juntas con la preferencia «Esquinas».
   - Los interruptores y casillas sin texto visible reciben su nombre con `[aria-label]` (la entrada del componente), no con `[attr.aria-label]`, que no llega al control real.

**Consecuencias:**
- Una sección nueva de un hobby solo necesita su entrada en `menu_items`: sale como pestaña sin tocar el frontend.
- Un estilo con una esquina suelta no pasa el CI.
- Los datos visibles en las tarjetas siguen marcándose con las clases del [ADR-098](#adr-098).

---

### ADR-115 · Las secciones del hobby se encuentran dentro del hobby y el menú del avatar va en bloques <a id="adr-115"></a>

**Estado:** aceptada · 2026-12-14

**Contexto:** con el [ADR-114](#adr-114), las secciones de un hobby pasaron a pestañas, pero eran más de diez y había que desplazar la barra (en el móvil solo se veían dos). Había más problemas:
- el menú del avatar tenía 17 entradas seguidas;
- «Buscar» del menú lateral repetía el buscador de la barra;
- «Ver catálogo» repetía la pestaña;
- en un móvil de 360 px el nombre de la app sacaba el avatar de la pantalla.

**Decisión:**
1. **Secciones dentro del hobby:**
   - La barra de pestañas muestra las cinco primeras secciones del menú del hobby (el orden lo decide la administración por hobby). El resto va en «Más», que toma el nombre de la sección abierta y se marca.
   - El inicio del hobby muestra todas sus secciones como accesos con icono, en lugar del botón «Ver catálogo».
2. **Menú del avatar en bloques** (migración V81): las entradas pueden tener hijas, igual que en el menú lateral ([ADR-086](#adr-086)), y se muestran como submenú.
   - «Mi colección»: estadísticas y logros, mi año, listas, retos, tableros, propuestas y préstamos.
   - «Compras y ventas»: compras y ventas, pedidos y reservas, e intercambios.
   - Los grupos (`#collection`, `#trading`) solo salen si tienen alguna entrada visible.
3. **Sin duplicados:** «Buscar» deja de salir en el menú lateral (V81). En el móvil sigue en la barra inferior y en escritorio está el buscador de la barra.
4. **Pantallas:**
   - «Resumen de colección» todo a cero no reserva alto.
   - La tarjeta de bienvenida va a todo el ancho.
   - El selector de tema ocupa solo sus tres opciones.
   - El texto de «sin ediciones» tiene la letra de los demás bloques.
   - Si una portada no carga, sale el marcador con las iniciales.
5. **Sesiones abiertas:** «Cerrar las demás sesiones» va arriba. Se ordenan con este dispositivo primero y luego las más recientes; solo se ven cinco y el resto sale con «Ver las N sesiones».
6. **Móvil:**
   - Catálogo con dos tarjetas por fila, y el orden y la vista en una sola fila.
   - Accesos del hobby más compactos y descripción del hobby en dos líneas como máximo.
   - Por debajo de 400 px la barra superior muestra solo el logo.
   - `e2e/mobile.spec.ts` recorre las pantallas principales a 320 px y falla si algo se sale por los lados.

**Consecuencias:**
- Para que una sección salga en la barra, la administración la sube entre las cinco primeras del menú del hobby. Ninguna sección queda escondida: todas están en «Más» y en el inicio del hobby.
- Una entrada nueva del menú del avatar se añade con `parent_id` a su grupo.

---

### ADR-116 · Coleccionar sets: sets de cartas, sets propios y objetivos <a id="adr-116"></a>

**Estado:** aceptada · 2026-12-14

**Contexto:** «Mis series» ([ADR-101](#adr-101)) solo enseña las series de las que ya tienes algo, y solo las que se montan relacionando items a mano. Quien colecciona cartas necesita más:
- trabaja por sets de cientos de cartas numeradas;
- quiere ver qué números le faltan y marcar muchas de golpe;
- quiere explorar sets que aún no ha empezado;
- quiere hacer sus propios sets («todas las cartas de Pikachu»);
- quiere ponerse un set como objetivo y enterarse cuando alguien vende lo que le falta.

**Decisión:**
1. **Tres clases de set, con una clave cada una** (la clave va en la URL):

   | Clave | Qué es | De dónde salen sus items |
   |---|---|---|
   | `series:<item>` | Serie del ADR-101 | Relaciones «forma parte de», «expansión de» y «contiene» |
   | `card:<tipo>:<valor>` | Set de cartas | Las cartas del tipo de contenido que comparten el valor del atributo de set (en base64url) |
   | `list:<lista>` | Set propio | Una lista de la persona marcada como set (`user_lists.is_set`) |

2. **Sets de cartas desde los atributos.** Cada tipo de contenido puede declarar en `content_types.set_grouping` qué atributos hacen de clave del set, de nombre, de número, de rareza y de grupo (el juego). Para las cartas:
   `{"key": "setCode", "name": "set", "number": "collectorNumber", "rarity": "rarity", "group": "game"}`.
   - La administración lo cambia en el tipo de contenido.
   - Las cartas del set se ordenan por número (natural: 2 antes que 10).
   - Content lo expone en `ItemCatalog`: `catalogSets`, `catalogSet`, `catalogSetMembers`, `catalogSetOf` y `seriesIn` (las series de un hobby). Collection no lee `items`.
   - El grupo y la rareza deben ser atributos de lista de opciones: se enseñan con sus etiquetas.
3. **Sets propios = listas marcadas como set.** Reutilizan todo lo de las listas: añadir desde la ficha, orden, público o privado, `ContentGuard`, reportes, exportación y fusión de items. Un set propio necesita hobby. Si es público, cualquiera puede verlo y seguirlo con su propia colección.
   - El nombre y la descripción de una lista pública pasan por `ContentGuard` (nuevo tipo `LIST`, [ADR-084](#adr-084)): un set público sale en «Explorar».
4. **Seguir un set** (`set_follows`: persona, clave, hobby, objetivo, fecha objetivo, aviso de venta, completado). Como mucho 200 sets seguidos por persona. Los sets propios se siguen solos (al crearlos o marcarlos como set) y dejan de seguirse al borrarlos o desmarcarlos.
5. **Lo que tienes sale de la colección.** No hay marcas aparte.
   - Marcar una carta la añade a la colección y desmarcarla la quita, conservando la wishlist y lo demás.
   - Las copias que tienes son la cantidad del item; las repetidas, las copias de más.
   - `POST /me/sets/{clave}/marks` marca o desmarca hasta 500 items de una vez. En la pantalla se toca cada carta o se escriben números («1-20, 35, 10a»: los rangos comparan los dígitos del principio).
6. **«Mis sets»** (`/h/:hobby/sets`) sustituye a «Mis series». Reúne los sets que sigues, tus sets propios y los que has empezado (tienes al menos uno), con los objetivos primero y luego los más cerca de completarse. Pestaña «Explorar»: todos los sets del hobby (de cartas, series y sets propios públicos), con buscador y filtro por juego. `/h/:hobby/series` redirige.
7. **Completar y avisar:**
   - Cuando un set seguido o propio se completa, se guarda la fecha y se publica `CollectionEvents.SetCompleted`. Notificaciones avisa (`SET_COMPLETED`) y Engagement lo cuenta en la métrica de logros `SETS_COMPLETED` (logros «Primer set completo» y «Completista»). Para los logros solo cuentan los sets del catálogo: uno propio se puede hacer a medida.
   - Seguir un set que ya está completo lo anota sin avisar.
   - `WishlistAlerts.itemAvailable` también avisa a quien sigue con aviso un set al que le falta ese item, con el mismo límite de una vez al día por item (aviso `SET_ITEM_AVAILABLE`; no para «sale hoy»).
8. Los endpoints de «Mis series» (`/me/series`) se retiran: los sustituye `/me/sets`.

**Consecuencias:**
- Un hobby nuevo con items numerados solo necesita configurar `set_grouping` en su tipo de contenido para tener sets.
- Los datos de seguimiento de sets se exportan con los datos personales y se borran al anonimizar.
- Una carta sin el atributo de set no pertenece a ningún set de cartas.

### ADR-117 · Capacitor 9 y sus piezas siempre juntas <a id="adr-117"></a>

**Estado:** aceptada · 2026-12-16

**Contexto:** Dependabot propuso subir a la versión 9 dos plugins de Capacitor, cada uno en su PR. No se pueden instalar por separado: todos los paquetes de Capacitor deben compartir versión mayor.

**Decisión:**
- **Todo Capacitor a la 9** en un solo cambio, siguiendo su guía de migración: Gradle 9.8.2, Android Gradle Plugin 9.4.1, `compileSdk` y `targetSdk` 37.
- **Android 8.0 (API 26) como mínimo**; antes, Android 7.0. Lo exige Capacitor 9 y la app aún no está publicada, así que nadie se queda sin ella.
- Fuera el módulo de plugins de Cordova: no se usa ninguno.
- La app dibuja de borde a borde (`EdgeToEdge`) y Capacitor reserva el hueco de las barras del sistema.
- La versión de release sigue **sin reducir el código** (`minifyEnabled false`), aunque la guía propone activarlo: un fallo de R8 solo se ve al usar la app y todavía no se prueba en un móvil real.
- Dependabot agrupa `@capacitor/*`, también en los cambios de versión mayor.

**Consecuencias:**
- Para compilar en local hace falta Android Studio 2026.1.4 o posterior.
- `Camera.getPhoto` funciona, pero está marcado como obsoleto: sus sustitutos no preguntan si cámara o galería, y habrá que añadir esa pregunta antes de que lo retiren.

### ADR-118 · Servidor personal para el uso diario <a id="adr-118"></a>

**Estado:** aceptada · 2026-12-16

**Contexto:** el propietario quiere usar HobbyCenter a diario desde su móvil antes de la release pública. El despliegue normal ([ADR-041](#adr-041)) pide dominio, Cloudflare R2 y Resend: demasiado para una sola persona.

**Decisión:**
- **El mismo despliegue en un VPS, con un añadido** (`infra/deploy/docker-compose.personal.yml`): SeaweedFS para los ficheros y Mailpit como buzón, dentro del servidor. Lo activa `COMPOSE_FILE` en el `.env`.
- **`personal-server.sh` lo monta entero** desde el ordenador: servidor, claves nuevas, variables y secreto de GitHub, despliegue y app.
- Para GitHub es el entorno `staging`: cada fusión en `main` lo actualiza. El servidor descarga las imágenes privadas con el token del propio trabajo, que caduca al acabar.
- **Sin dominio** se usa `hobbycenter.<ip>.sslip.io`, con certificado válido.
- `S3_PUBLIC_ENDPOINT` (opcional): dirección de las URLs firmadas cuando el almacén es interno. Caddy solo deja leer (`GET`/`HEAD`), y sin firma no se entrega nada.
- El buzón no se publica: contiene enlaces para cambiar la contraseña. Se lee con un túnel SSH.
- **Clave de depuración fija** en `frontend/android/app/debug.keystore` (contraseña pública, la estándar de Android): un APK nuevo se instala encima del anterior. Nunca firma la versión de Google Play.

**Alternativas descartadas:** el ordenador de casa con Tailscale o solo por wifi (depende de tenerlo encendido; sin HTTPS no funciona la cámara del escáner).

**Consecuencias:**
- No es la release pública: registro cerrado y una sola persona.
- Los ficheros viven en el VPS y `backup.sh` solo copia la base de datos: hay que activar las copias del proveedor.
- Los correos no salen del servidor. Para enviarlos de verdad, Resend, como en staging.

### ADR-119 · El ordenador propio como servidor, con Tailscale <a id="adr-119"></a>

**Estado:** aceptada · 2026-12-16 · revisa la alternativa descartada en el [ADR-118](#adr-118); el acceso desde internet, en el [ADR-144](#adr-144)

**Contexto:** el propietario prefiere probar sin pagar un VPS, y quiere que otra persona pueda probar también.

**Decisión:**
- `home-server.sh` monta el servidor personal en el propio ordenador, con Docker Desktop. Usa los mismos contenedores que el VPS más `docker-compose.home.yml`.
- **Tailscale** pone la red privada y el HTTPS (`tailscale serve`). Los puertos solo escuchan en `127.0.0.1`: nada queda abierto en la wifi ni en internet.
- **Invitar** es compartir solo ese equipo, con una regla que deja a los invitados únicamente el puerto 443. Cada persona tiene su cuenta normal de HobbyCenter.
- Las imágenes se construyen desde `main`, sin depender de la rama que haya en la carpeta. Los datos van en un proyecto de Docker distinto del de desarrollo.
- **Copias** en una carpeta elegida: base de datos diaria (los 3 últimos días con copia, la más reciente de cada uno; antes, 14 días) y ficheros cada hora. Se restaura todo o nada, con una copia previa.
- **Control** con accesos de doble clic (carpeta `Servidor`), que llaman a `home-server.sh`.
- **Correo** por el buzón interno o, con `home-server.sh mail`, por una cuenta propia (`SMTP_*` en el `.env`).
- Caddy recibe las opciones de cada despliegue en `CADDY_OPTIONS`. Aquí, confiar en la IP real que pasa Tailscale, para que los límites por IP distingan a cada persona.

**Alternativas descartadas:** Tailscale Funnel o un túnel de Cloudflare (dejan la web abierta a cualquiera).

**Consecuencias:**
- Solo funciona con el ordenador encendido y con Docker en marcha. Se actualiza a mano.
- El nombre del equipo en Tailscale se publica en el registro público de certificados.
- Android no puede verificar los App Links de una dirección privada: los enlaces se abren en el navegador.
- Para pasar a un VPS: copiar el `.env` (sus claves descifran los datos) y las copias.

---

### ADR-120 · La app móvil a pantalla completa y sin depender de Firebase <a id="adr-120"></a>
**Contexto:** primer uso real en un móvil. Al entrar, la app se cerraba: sin `google-services.json`, `PushNotifications.register()` lanza una excepción nativa que la web no puede capturar. Además quedaba una franja bajo la barra inferior y había iconos cortados.

**Decisión:**
- El complemento propio `PushSupport` dice si el APK lleva Firebase, y la web solo registra los avisos si responde que sí. Un APK anterior no lo tiene: tampoco se registra, así que el arreglo le llega con la web, sin reinstalar.
- La página ocupa toda la pantalla (`viewport-fit=cover`). `body` se aparta de las barras del sistema por arriba y a los lados; abajo lo hace cada barra inferior con `env(safe-area-inset-bottom)`.
- Los iconos no se encogen (`flex-shrink: 0`), esperan a su fuente (`icons-ready`) y caben aunque Android agrande la letra (`text-zoomed`).
- Los iconos de las barras del sistema siguen el tema elegido en HobbyCenter.

**Consecuencias:** `e2e/mobile.spec.ts` simula las barras del sistema y busca iconos cortados y campos aplastados, también en la administración. El cierre solo se puede comprobar en un Android real.

---

### ADR-121 · Progreso por unidades, votos por episodio y relevancia por popularidad <a id="adr-121"></a>
**Contexto:** en anime y manga solo se podía apuntar un porcentaje. Además, sin texto de búsqueda, «Relevancia» era el mismo orden que «Título»: no había ningún dato de popularidad guardado.

**Decisión:**
- **Unidades de progreso** por tipo de contenido, en `config.progress` del módulo `TRACKING`: código, atributo con el total y nombres. Anime: episodio. Manga: capítulo y tomo. Otro hobby las activa con configuración, sin código.
- La primera unidad es la principal: da el porcentaje, se vota y decide cuándo se termina. El servidor recorta cada valor al total en vez de rechazarlo, porque el total del catálogo puede cambiar.
- Apuntar el primer episodio empieza el seguimiento; llegar al último lo da por terminado; volver atrás lo reabre. Marcar «Completado» a mano rellena lo que se sabe.
- **Votos** de 1 a 10 en `item_part_ratings` (Engagement), con el módulo `REVIEWS`. Se publica la media, nunca quién votó. Sin total conocido (en emisión), la lista llega hasta donde va quien mira o hasta el último votado.
- **Relevancia:** `items.popularity_rank` es el puesto en la lista de populares de cada fuente. Se guarda en la carga inicial y se pone al día al sincronizar. Buscando, mandan el título igual, el que empieza así y el que lo contiene; después, la popularidad. Es también el orden por defecto del catálogo.

**Alternativas descartadas:**
- Ordenar por la nota de la fuente: no todas la dan y sube títulos poco conocidos.
- Guardar cada episodio visto: más datos y más toques para lo mismo.

**Consecuencias:**
- Lo importado antes de este cambio toma como puesto su orden de llegada, casi el de popularidad, hasta la siguiente sincronización.
- Sincronizar hace alguna petición más a cada fuente; si falla, se queda el puesto anterior.
- Las series de TV siguen con porcentaje: necesitan temporada y episodio.

---

### ADR-122 · Ayuda y sugerencias, dentro de HobbyCenter <a id="adr-122"></a>
**Contexto:** quien prueba HobbyCenter no tenía dónde proponer algo, avisar de un error o pedir ayuda.

**Decisión:**
- Módulo nuevo `support`, con cuatro tipos: función nueva y mejora (**ideas**), error y ayuda (**privados**).
- Una idea solo la ven los demás cuando el equipo cambia su estado «Nueva». Se publica sin el nombre de quien la propuso, y sin sus mensajes ni capturas. Se vota una vez por persona.
- Algo enviado en privado no se puede convertir en idea pública (422 `support-kind`).
- Responde «el equipo»: la persona nunca ve qué cuenta la atiende.
- Los errores y la ayuda pueden adjuntar desde qué pantalla, tamaño, idioma y navegador se escribe. Se enseña antes de enviarlo y se puede quitar.
- Permiso propio, `support.manage` (ADMIN y SUPER_ADMIN). `StaffDirectory` (Identity) dice a quién avisar.
- Límites: 10 solicitudes al día y las reglas de `ContentGuard` (`SUPPORT`).
- Al borrar una cuenta se borra lo privado; las ideas publicadas se quedan sin autor, porque otras personas las votaron.

**Alternativas descartadas:**
- Incidencias de GitHub o un servicio externo: piden otra cuenta y sacan datos fuera.
- Usar los mensajes directos: no tienen estado, cola ni votos.

**Consecuencias:** la cola sale en el resumen de administración; las respuestas, en la bandeja de Mensajes y como aviso.

---

### ADR-123 · Activar los avisos del móvil sin tocar ficheros, y permiso de ubicación <a id="adr-123"></a>
**Contexto:** los avisos de la app estaban programados, pero activarlos pedía codificar una clave, editar el `.env` y crear un secreto en GitHub; y nada decía si funcionaban. Además, «Tiendas cerca de mí» no funcionaba: el `Caddyfile` prohibía la ubicación a la propia web y la app Android no declaraba el permiso.

**Decisión:**
- `home-server.sh push` (acceso «Avisos del movil») pide los dos ficheros de Firebase, comprueba que son de `app.hobbycenter` y del mismo proyecto, los guarda donde toca y compila la app.
- `POST /me/devices/test` envía un aviso de prueba a los dispositivos propios y devuelve el motivo si no sale.
- Los ajustes de notificaciones, dentro de la app, dicen qué falta: permiso de Android, una versión de la app con avisos, conexión con Google o el servidor.
- `Permissions-Policy: geolocation=(self)`. La app declara la ubicación aproximada y la precisa: hasta Android 11 el navegador interno exige la precisa. Android lo pregunta solo al pulsar «Cerca de mí», se puede dar la aproximada, y la posición se redondea y no se guarda.

**Consecuencias:** los dos cambios nativos (Firebase y ubicación) necesitan instalar un APK nuevo, una sola vez para ambos. `e2e/serve-prod.mjs` aplica también la `Permissions-Policy` del `Caddyfile`, para que el E2E la compruebe.

---

### ADR-124 · Hobbies divididos en secciones: las cartas, por juego <a id="adr-124"></a>
**Contexto:** todos los juegos de cartas son un solo hobby (`tcg`) y el catálogo, la colección y los sets salían mezclados; separarlos con un filtro no bastaba.

**Decisión:**
- Un hobby se divide por el atributo de grupo de sus sets (`content_types.set_grouping.group`, en las cartas `game`). No hay tabla ni ajuste nuevos: el menú devuelve `sections` con las opciones que tienen algún item publicado, y solo si hay más de una.
- Antes de entrar se elige: sin sección, `sectionGuard` lleva a `/h/:hobby/choose` y después a la página que se quería abrir. Al entrar al hobby desde fuera se pregunta siempre. El menú lateral lleva también directo a cada juego.
- La elección (`?section=`) vale para la visita (`sessionStorage`, servicio `HobbySections`). La barra del hobby dice en qué juego se está y permite cambiar. No hay opción «todos».
- Va por sección **todo** el hobby (parámetro `section` en la API): inicio, catálogo, colección (también importar y exportar), wishlist, seguimiento, diario, sets, lanzamientos, mercado, comunidades, noticias, escanear y proponer un item (no pregunta el juego).
- Una comunidad o una fuente de noticias no tiene items de los que sacar la sección: la lleva en su columna `section`, obligatoria al crearla si el hobby se divide (`ItemCatalog.requireSection`). En las pantallas la pone el juego elegido. Las noticias son del juego de su fuente.
- Una fuente externa dice de qué sección es todo lo que trae (`CatalogConnector.section`): en Magic solo se ofrece Scryfall.
- Abrir una carta o un set de otro juego desde fuera (un enlace, el buscador general) cambia al juego de esa carta.

**Descartado:** un hobby por juego. Obligaba a migrar items, colecciones, sets, comunidades y seguidores, y a repetir la configuración en cada juego nuevo.

**Consecuencias:** un juego nuevo aparece solo al importar sus cartas. Un item, una comunidad o una fuente sin juego no sale en ninguna sección, aunque sí en lo general (buscador, `/communities`). Lo que es de la persona y no de un hobby (inicio, intercambios, préstamos, objetivos, listas) sigue siendo de todo.

---

### ADR-125 · Generar el APK con un doble clic <a id="adr-125"></a>
**Contexto:** para tener la app había que lanzar el CI entero, buscar el artefacto en GitHub y descomprimirlo.

**Decisión:**
- La compilación de Android tiene su propio flujo, `.github/workflows/android.yml`. El CI lo llama en cada PR y también se lanza solo.
- `home-server.sh app` (acceso «Generar app Android») lo lanza sobre `main`, espera y deja `HobbyCenter.apk` en Descargas. `push` acaba igual.
- El número de versión del APK son los minutos desde 1970, para que cualquier compilación nueva se instale encima de la anterior.

**Consecuencias:** sigue sin hacer falta el SDK de Android en el ordenador. Necesita `gh` con la sesión iniciada.

---

### ADR-126 · Permisos, ficheros y compartir en la app Android <a id="adr-126"></a>
**Contexto:** el WebView de Android no descarga lo que genera la web (exportar la colección, los datos o los códigos de recuperación no hacía nada) ni tiene menú de compartir, y un permiso denegado solo se arreglaba buscándolo en los ajustes del móvil.

**Decisión:**
- Un complemento propio, `AppToolsPlugin.java`, guarda ficheros con el selector de documentos de Android (sin permiso de almacenamiento), abre el menú de compartir, y consulta, pide y abre los ajustes de los permisos.
- La web guarda y comparte siempre con `shared/files.ts` (`saveFile`, `shareLink`): en el navegador se comporta como antes, y con un APK anterior no falla.
- `/settings/app`, solo dentro de la app, enseña cada permiso, para qué es y cómo está. Los permisos son los que se usan y ninguno más: avisos, cámara y ubicación. Cámara y ubicación se piden al usarlas; los avisos, al entrar.

**Descartado:** los complementos oficiales `filesystem` y `share`: dos dependencias para menos código del que sustituyen, y guardar en Descargas habría pedido permiso de almacenamiento en Android 9 o anterior.

**Consecuencias:** necesita un APK nuevo.

---

### ADR-127 · Leer una carta entera: nombre, colección, número y año <a id="adr-127"></a>
**Contexto:** solo se leía el nombre, que no distingue una edición de otra ni sirve con una carta en otro idioma. Además el recuadro de la pantalla no coincidía con la zona leída: la cámara se ve recortada (`object-fit: cover`) y el recorte se calculaba sobre el fotograma entero.

**Decisión:**
- Se encuadra la carta entera y se leen dos zonas, arriba el nombre y abajo el pie, ampliadas y con el contraste estirado (el pie suele ser claro sobre oscuro). Sigue leyéndose todo en el dispositivo (ADR-059). De una foto se leen tres franjas finas de la parte baja.
- El servidor interpreta el pie (`CardReading`): código de colección, número, total, año y, en Yu-Gi-Oh!, el código de 8 cifras. Guarda todos los candidatos y los confirma contra el catálogo, con los atributos que declara `set_grouping`.
- Colección y número pesan más que el nombre. Solo se marca «Es esta edición» si coinciden los dos, o el número y el nombre cuando la colección no se lee. El año desempata.
- Si esa edición no está, se busca sola en la fuente externa con `CatalogConnector.searchPrint`.
- La búsqueda va por índices (trigramas y `hc_title_words`, que de una carta de dos caras toma la primera): con 45 000 cartas pasó de 4,8 s a 0,09 s.

**Consecuencias:** las cartas de Yu-Gi-Oh! se reconocen por el nombre o las 8 cifras: su catálogo no guarda colección ni número.

### ADR-128 · Importar una fuente entera <a id="adr-128"></a>
**Contexto:** la carga admitía 1000 items por fuente (2000 en Integraciones) y cada conector cortaba antes por su cuenta. No había forma de tener, por ejemplo, todas las cartas de Pokémon.

**Decisión:**
- `{type: FULL, all: true}` importa todo lo que la fuente deja listar y falta en el catálogo. Al repetirla sigue donde estaba. Los topes normales suben a 5000 en la carga inicial y 50 000 en Integraciones.
- `popular()` da primero lo más popular y después el resto del catálogo, en los proveedores que dejan recorrerlo.
- Como dura horas: guarda el avance por lotes de 50, se puede detener (`CANCELLED`), aguanta hasta 4 lotes seguidos fallidos, y se da por interrumpida tras 30 minutos sin señales (`heartbeat_at`) en vez de a las 2 horas de empezar.
- Las imágenes de más de 300 kB se guardan como JPEG (`CatalogImages`).

**Consecuencias:** unos 2 GB por cada 10 000 items, y otro tanto en las copias.

### ADR-129 · Volver a la app desde Google con un servidor en casa <a id="adr-129"></a>
**Contexto:** Android solo abre un enlace `https` con la app si pudo verificar el dominio, y Google no ve un servidor que solo está en Tailscale. Además, vincular la cuenta desde la app se quedaba en el navegador.

**Decisión:** vincular usa también el navegador del sistema (`client=app`) y vuelve por `/auth/app-callback`. Esa página, en un navegador de Android, ofrece «Abrir la app» con una URL `intent:` dirigida al paquete `app.hobbycenter`, para que ninguna otra app reciba el código. `home-server.sh google` guarda el cliente de OAuth tras comprobar que es de tipo web y que lleva la URI correcta.

**Consecuencias:** no necesita un APK nuevo.

### ADR-130 · HobbyCenter solo se ve con cuenta <a id="adr-130"></a>
**Contexto:** el catálogo, los perfiles públicos, las listas, las comunidades, el mercado y las tiendas se podían ver sin registrarse. El propietario quiere que para ver la app haya que tener cuenta.

**Decisión:**
- La API responde 401 a todo lo que no sea entrar o registrarse (`/auth/**`), `/system/**`, la baja de emails, el webhook de pagos y las imágenes. `hobbycenter.security.login-required` vale `true` y no tiene variable de entorno: solo se apaga en los tests, que siguen probando las reglas de visibilidad sin sesión.
- En la web, `memberGuard` protege todas las rutas desde el `Shell`. Las abiertas se marcan con `data: OPEN`: entrar, registrarse, los enlaces de los correos y los textos legales. Una ruta nueva nace protegida.
- Un enlace compartido lleva a entrar y después a su sitio (`returnUrl`). Sin sesión no hay menú, buscador ni barra inferior.

**Consecuencias:**
- Las imágenes públicas (`/files/{id}`) siguen abiertas para quien tenga su dirección exacta: el navegador las pide sin el token. El identificador es aleatorio y solo se conoce con sesión.
- «Público» en la privacidad pasa a significar «cualquiera con cuenta».
- Los buscadores de internet no ven nada, algo a revisar si se prepara la release pública.
- No necesita un APK nuevo.

### ADR-131 · Las cartas de Pokémon vienen de TCGdex <a id="adr-131"></a>
**Contexto:** «Probar conexión» decía que iba bien, pero las importaciones de Pokémon fallaban. Pokémon TCG API responde 500 o 502 a cerca de la mitad de las peticiones, y recorrer el catálogo necesita decenas seguidas.

**Decisión:**
- `TcgdexConnector` sustituye a `PokemonTcgConnector` en la misma integración (V90). TCGdex es gratuita, no pide clave, responde en 0,1-0,2 s y trae los nombres en español.
- El catálogo va de la colección más reciente a la más antigua, con las cartas que aún no tienen imagen al final. Fuera quedan las de Pokémon TCG Pocket, que solo existen en el juego del móvil.
- El número se guarda sin ceros delante, como en el resto de cartas.
- La sincronización revisa solo las colecciones de los últimos 180 días: TCGdex no dice qué ha cambiado.
- «Probar conexión» pide ahora lo mismo que una importación. En todos los conectores de `ConnectorHttp`, una conexión cortada también se reintenta.

**Descartado:** seguir con la anterior y reintentar más: una importación entera tardaría horas y se podría quedar a medias igualmente.

**Consecuencias:** unas 21 000 cartas en hora y media o dos horas. Los ids cambian; las referencias anteriores se borran y sus items se quedan.

### ADR-132 · «En curso» es uno, aunque cada hobby lo llame a su manera <a id="adr-132"></a>
**Contexto:** cada hobby nombra sus estados (Jugando, Leyendo, Viendo, Montando…). En los tableros de todos los hobbies salían «En curso» y «Jugando» como si fueran distintos, y el widget «Jugando ahora» buscaba `IN_PROGRESS` y no encontraba los videojuegos, que usan `PLAYING`.

**Decisión:** `collection.TrackingStates` dice qué estados equivalen. Donde se mezclan hobbies salen una vez, con el nombre común, y al filtrar cuentan todos. Dentro de un hobby se sigue viendo su nombre. Los estados guardados no cambian; sí la configuración de los widgets de todos los hobbies (V90).

### ADR-133 · Traer los juegos, las horas y los logros de Steam <a id="adr-133"></a>
**Contexto:** quien juega en Steam ya tiene allí su biblioteca, sus horas y sus logros, y apuntarlos a mano no tiene sentido.

**Decisión:**
- Módulo nuevo `steam`. El servidor usa una clave gratuita de la API de Steam, cifrada, que se pega en Administración › Integraciones. Se comprueba con Steam antes de guardarla y no se devuelve nunca.
- La cuenta se vincula en la web de Steam (OpenID 2.0). HobbyCenter solo recibe su número de Steam, nunca la contraseña.
- Vincular tiene dos pasos: Steam confirma quién es y el navegador vuelve con un código cifrado de 10 minutos; la cuenta se vincula cuando la misma persona que lo pidió entrega ese código con su sesión. Así un enlace enviado a otra persona no vincula su Steam a una cuenta ajena, no hacen falta cookies y sirve desde la app.
- Una cuenta de Steam solo puede estar vinculada a una persona.
- La actualización va en segundo plano, de una cuenta en una, al vincular, cada 6 horas ([ADR-382](#adr-382)) o al pedirla (6 por hora). Los logros solo se piden de los juegos que han sumado minutos. Si Steam falla con los de un juego (pasa con algunos sin logros, como Lethal Company), ese juego se salta y se vuelve a pedir en la siguiente: no corta la actualización (0.27.12).
- Cada juego se relaciona con su ficha por el número de Steam, que conoce IGDB; si falta, se importa. Si IGDB no está o no responde, vale el que tenga exactamente el mismo nombre. Los que no aparecen se buscan otra vez cada semana.
- Nada entra en la colección sin que la persona lo pida: revisa la lista y marca. «Añadir los que compre a partir de ahora» es opcional, y un juego que se quita no vuelve a entrar.
- El estado que se propone: jugado en las dos últimas semanas, «Jugando»; sin estrenar, «Pendiente»; el resto, ninguno, porque Steam no dice si se ha terminado.
- Lo jugado cada día se calcula por diferencia entre actualizaciones: Steam solo da totales.
- Solo lo ve su dueño. Va en la exportación de datos y se borra al desvincular o al borrar la cuenta.

**Descartado:** importar un fichero (Steam no lo da), pedir solo el nombre del perfil (cualquiera podría poner el de otra persona) y las estadísticas internas de cada juego (bajas, partidas…), que son distintas en cada uno.

**Consecuencias:**
- Hace falta que «Detalles de los juegos» sea público en la privacidad de Steam; si no, la pantalla lo explica.
- `SteamCatalog` (Integration) y `CollectionTransfers.addOwned` (Collection) son las puertas que usa el módulo. Otra plataforma de juegos seguiría el mismo camino.
- No necesita un APK nuevo.

### ADR-134 · El menú se pone al día sin recargar <a id="adr-134"></a>
**Contexto:** tras importar 1 000 cartas de Pokémon, el juego no salía. Las cartas estaban publicadas, pero un juego solo se ofrece cuando tiene cartas y la web pedía el menú una vez, al abrirse. En el móvil, la app puede llevar días abierta.

**Decisión:** `NavigationService.refresh()` vuelve a pedir el menú al regresar a la app (si tiene más de un minuto), al abrir la pantalla de elegir sección y al terminar una importación en Integraciones. Si falla, se queda el que había; si no ha cambiado, no se toca, para no recargar la pantalla en la que se está.

### ADR-135 · Partir de la lista que ya tienes en otra web <a id="adr-135"></a>
**Contexto:** quien llega a HobbyCenter suele llevar años apuntando lo que ve o lee en otro sitio. El fichero (ADR-105) sirve, pero AniList no lo da y en las demás hay que saber pedirlo.

**Decisión:**
- Se escribe el nombre de usuario (o la dirección del perfil) y se lee la lista pública. Sin contraseñas ni vincular cuentas. No se guarda ni el nombre ni la lista.
- Webs: AniList y Letterboxd, sin clave; MyAnimeList y Trakt, con un *Client ID* gratuito que pone el administrador en Integraciones, cifrado y comprobado con la web antes de guardarlo.
- Es la misma pantalla de la importación: se revisa antes de guardar nada.
- Lo que no está en el catálogo se añade con su ficha, por el número de AniList o de TMDB, hasta 20 por petición. Hace falta que esa integración esté activa.
- Estas listas dicen qué se ha visto o leído, no qué se tiene: van al seguimiento, con estado, nota, fechas y episodios. «Ponerlos también en mi colección» es opcional y no afecta a lo pendiente ni a lo que solo se sigue (el anime).
- Es una puerta de Integration (`MemberLists`); Collection la usa. Otra web es otro `MemberListReader`.

**Descartado:** Goodreads en línea (no tiene API; queda su fichero), Backloggd (no tiene API) y pedir permiso de escritura para sincronizar en los dos sentidos. Quedan para más adelante Kitsu, Hardcover, BoardGameGeek en línea, Rebrickable y las apps de cartas.

**Consecuencias:**
- Letterboxd solo publica lo último (unas 50); para todo, su fichero.
- Cualquiera puede escribir el usuario de otra persona: solo copia a su cuenta lo que esa persona ya enseña en público.
- Un fichero con cosas pendientes ya no las quita de la colección, y el XML de MyAnimeList trae también el anime, que antes se quedaba fuera.

### ADR-136 · El límite de peticiones de una fuente no corta la importación <a id="adr-136"></a>
**Contexto:** AniList admite ahora 30 peticiones por minuto (antes 90). «Importar todo» hacía cuatro intentos en pocos segundos y acababa en «AniList responded 429».

**Decisión:**
- Un 429 no es un fallo: se espera lo que pide la fuente (`Retry-After`) y se sigue con la misma petición. En segundo plano, hasta media hora por petición; con alguien delante de la pantalla, algo más de un minuto.
- Con AniList se va al ritmo que anuncia en cada respuesta (`X-RateLimit-Limit`), así que lo normal es no llegar al límite.
- Mientras espera, la importación da señales de vida, dice hasta cuándo en su fila y se puede detener.
- Una importación que falla a medias (fuente caída, reinicio del servidor) se reanuda sola a partir de los 5 minutos, cada vez con más espera, sin repetir lo ya importado. Se deja tras cinco intentos seguidos sin traer nada o si la fuente rechaza las credenciales. La que un reinicio corta en la cola, sin empezar, no gasta intento.
- Al traer una lista personal, la pantalla espera y repite la tanda; si al final se corta, lo guardado no se repite y se puede seguir.

**Consecuencias:** importar todo AniList tarda más, pero termina. La reanudación vale para todas las fuentes.

### ADR-137 · Las portadas se ven enteras <a id="adr-137"></a>
**Contexto:** cada hobby tiene su proporción (pósteres, cajas, cartas, libros). Las tarjetas recortaban la imagen para llenar el hueco y se perdían el título o los bordes; en las recomendaciones de un hobby, se deformaba.

**Decisión:**
- La imagen de un item se muestra siempre entera (`object-fit: contain`) sobre un fondo neutro. Solo se recortan las caras, los logos y las fotos de las noticias.
- La portada de una ficha y las fotos de un anuncio se abren a pantalla completa con `ImageViewerService` (`shared/image-viewer.ts`): ampliar al tocar, pasar con las flechas, el teclado o el dedo.
- En la app, el botón atrás cierra primero el diálogo que haya abierto.

**Descartado:** rellenar el hueco con la misma imagen desenfocada en las tarjetas: son decenas por pantalla y en el móvil se nota.

### ADR-138 · Manga, manhwa y manhua se distinguen por su origen <a id="adr-138"></a>
**Contexto:** AniList da manhwa y manhua como manga. Salían mezclados y, como no deja pasar de 5 000 resultados por consulta, la mayoría no llegaba al importarlo todo.

**Decisión:**
- Atributo `origin` (`MANGA`, `MANHWA`, `MANHUA`) en el tipo `MANGA`, filtrable, según el país de la obra (Japón, Corea, China y Taiwán). Otros países, sin origen.
- «Importar todo» sigue, tras los 5 000 mangas más populares, con los de Corea, China y Taiwán que no entraron (hasta 5 000 por país y con 50 lectores o más: por debajo son fichas casi vacías).
- Para añadir un dato a lo ya importado, la migración borra su huella (`external_references.checksum`) y `last_sync_at` de la integración: se vuelve a pedir una vez, al sincronizar o al importar todo, sin descargar otra vez las imágenes.

**Descartado:** un tipo de contenido por origen, que obligaría a repetir series, progreso y listas de otras webs; y otra fuente (MangaUpdates), porque habría que emparejar las obras para no duplicarlas.

### ADR-139 · Filtros de las cartas según el juego <a id="adr-139"></a>
**Contexto:** el catálogo de cartas solo se podía filtrar por rareza y colores. Quien colecciona quiere buscar por año, edición, el Pokémon que sale o la categoría, y cada juego tiene lo suyo. Las ediciones, los ilustradores o los Pokémon son cientos de valores que no se pueden escribir como opciones.

**Decisión:**
- **Listas abiertas:** un atributo `ENUM` o `MULTI_ENUM` sin opciones acepta cualquier valor (con su longitud máxima) y el catálogo ofrece como filtro los valores que tienen los items, con su número. Con más de 12, el filtro es un campo donde se escribe para buscar (`hc-facet-select`) y lo elegido queda como fichas; con menos, botones como siempre. Los años van de mayor a menor y el resto por orden alfabético. Las facetas devuelven como mucho 2 000 valores.
- **Cartas:** todas tienen año (de la fecha de salida), edición, ilustrador y categoría (Pokémon, entrenador, energía; criatura, instantáneo…; monstruo, mágica, trampa). Pokémon añade el Pokémon (sacado del nombre de la carta, solo en las de categoría Pokémon: «Dark Charizard» → Charizard; TCGdex no da el número de la Pokédex en las colecciones nuevas) y el tipo de energía; Yu-Gi-Oh!, el atributo y la fecha de salida en el juego de cartas (`misc=yes`). Todo va en el schema común de `CARD`: lo que un juego no tiene no sale en su sección, porque las facetas sin items no se enseñan.
- El año de lo ya importado se rellena en la migración; lo demás se vuelve a pedir a la fuente (ADR-138): Pokémon, en su sincronización o al importar todo; Magic y Yu-Gi-Oh!, al pulsar «Sincronizar».
- En la ficha y el formulario, una lista abierta se escribe a mano (separada por comas si admite varios).
- En el móvil, los filtros del catálogo se despliegan con el botón «Filtros» (con cuántos hay puestos): con tantos, las cartas quedaban muy abajo.

**Descartado:** un schema por juego, que obligaría a repetir sets, valoración y lectura de cartas; y la rareza exacta de cada juego, que sigue agrupada en las de siempre para no romper los sets.

### ADR-140 · Productos propios en las tiendas <a id="adr-140"></a>
**Contexto:** un producto de tienda era siempre un item del catálogo. Las tiendas también venden packs, lotes, cajas sorpresa o mazos montados que no son ninguna ficha, y no tenían cómo ponerlos a la venta.

**Decisión:**
- Un producto sin `item_id` es **propio**: lleva su nombre (`item_title`), un hobby activo, la sección si el hobby se divide (ADR-124, con `ItemCatalog.requireSection`), una descripción de hasta 2 000 caracteres y hasta 6 fotos (`photo_file_ids`, imágenes públicas subidas por quien edita como `LISTING_PHOTO`, igual que en los anuncios). Al editar, un producto no cambia de tipo.
- Cuenta en el límite de productos del plan y se reserva o se compra igual que los demás; la reserva copia su nombre y no tiene item. No avisa a listas de deseos ni da precios para el valor de la colección (no hay item al que atribuirlos), y la importación por CSV sigue siendo solo de items.
- Su texto pasa por `ContentGuard` (tipo `PRODUCT`) al crearlo y cuando cambia el texto, no al tocar el precio o las existencias. No entra en la cola de reportes: las tiendas ya las verifica y suspende quien tiene `shop.moderate`.
- En la API, `item.id` es null y `custom` es `true`; el nombre, el hobby y la primera foto van en `item` para que las listas existentes los pinten sin cambios. En la página de la tienda, un producto propio abre su ficha (fotos con el visor, descripción y «Comprar»); en el mercado, el enlace lleva a la tienda con `?product=` y la ficha se abre sola.
- El mercado filtra los productos de tiendas también por sección (`/shop-offers?section=`): los de items por su sección y los propios por la suya. Antes salían los de todos los juegos.
- Las fotos cuentan como usadas para la limpieza de huérfanos (`ShopsFileReferences`); las ventas más vendidas de las estadísticas agrupan por producto cuando no hay item.

**Descartado:** crear un item del catálogo por cada pack (lo llenaría de fichas de una sola tienda y pasaría por la moderación del catálogo), y que un pack enlace las cartas que trae (la descripción basta por ahora).

### ADR-141 · Compartir listas con personas concretas <a id="adr-141"></a>
**Contexto:** una lista era pública o solo de su dueño. Para hacer una lista entre dos, o enseñar una privada a un amigo, había que publicarla para todo el mundo.

**Decisión:**
- `user_list_shares`: quién más entra en una lista y si puede editarla. Vale igual para los sets propios, que son listas.
- **Ver** deja abrirla aunque sea privada. **Editar** deja además añadir, quitar y ordenar items. El nombre, la visibilidad, el borrado y con quién se comparte son siempre de su dueño, y el límite de items por lista es el del plan del dueño.
- Se respeta la preferencia de mensajes de la otra persona: quien solo los acepta de amigos (o de nadie) solo recibe listas de sus amigos. Un bloqueo, en cualquiera de los dos sentidos, corta el acceso mientras dure, sin borrar lo compartido.
- Aviso `LIST_SHARED` (dentro de la app y push) la primera vez; cambiar el permiso no avisa otra vez. Máximo 50 personas por lista y 60 invitaciones por hora.
- **Copia:** cualquiera que vea una lista puede guardarse una copia propia y privada, dentro de los límites de su plan. La copia no sigue los cambios de la original.
- Una lista privada compartida no pasa por `ContentGuard`, como los mensajes directos: solo la ven las personas elegidas, que pueden reportarla, salir o bloquear.

**Descartado:** un enlace secreto que abra una lista privada (se reenvía sin control y HobbyCenter solo se ve con cuenta), y listas con varios dueños.

### ADR-142 · Inicio del hobby con contenido e importaciones juntas <a id="adr-142"></a>
**Contexto:** el inicio de un hobby era una rejilla de botones. Y las webs de las que se pueden traer datos estaban dentro de la importación de cada hobby: había que saber que existían.

**Decisión:**
- El inicio de un hobby enseña, por este orden: cabecera con las portadas más populares de fondo; secciones en una tira compacta; **lo mío** (cifras, «Continúa donde lo dejaste» con un botón para sumar un episodio o capítulo, «¿Qué toca ahora?», que elige al azar algo pendiente, y los sets a medias); y **lo que hay** (popular, sale pronto, recién añadido, noticias, comunidades y lo que se vende), más las recomendaciones de siempre.
- Todo sale de los endpoints que ya había, sin uno nuevo de resumen: cada bloque carga por su cuenta, solo si el hobby tiene ese módulo, respeta la sección elegida (ADR-124) y no aparece si está vacío o falla. Un hobby nuevo no necesita código.
- Sin nada apuntado, en lugar de las cifras invita a ir al catálogo o a traer los datos de otra web.
- `/import` («Traer de otras webs», en el menú del avatar) junta todas las fuentes: las que se leen con el usuario o la cuenta, las de fichero y la hoja propia. Cada una abre la importación de su hobby con todo elegido (`?source=` o `?format=`). Cada hobby tiene además «Importar mis datos» en su menú, y Mi colección, un botón.

**Descartado:** bloques configurables como los del inicio general: antes hay que ver cuáles se usan.

### ADR-143 · La pantalla «Sin conexión» de la app dice qué pasa <a id="adr-143"></a>
**Contexto:** la app carga la web del servidor. Cuando este no contestaba, la pantalla decía «comprueba la red» aunque hubiera internet, y «Reintentar» volvía atrás sin que se notara nada. Con el servidor en casa, lo normal es que Tailscale esté apagado en el móvil.

**Decisión:**
- La pantalla distingue tres casos: el móvil no tiene red, el servidor no contesta (y si su dirección es de Tailscale, recuerda abrir su app) y el servidor contesta pero aún está arrancando.
- «Reintentar» pregunta primero al servidor (8 segundos como mucho), con el botón en «Conectando…», y solo entra si contesta; si no, dice a qué hora lo intentó.
- Entra sola cuando vuelve la red, al volver a la app y, si no, lo prueba cada 15 segundos.
- La página va dentro de la app y no sabe a qué servidor pertenece: `scripts/offline-server.mjs` escribe la dirección en la copia de Android al sincronizar (`capacitor:copy:after`). Cambiar esta pantalla exige una APK nueva.

### ADR-144 · Entrar al servidor en casa sin Tailscale <a id="adr-144"></a>
**Contexto:** para probar la app, cada amigo tenía que crear una cuenta de Tailscale, instalarlo y tenerlo encendido. Y al propietario le pasaba que, con Tailscale apagado en el móvil, la app no conectaba. El [ADR-119](#adr-119) descartó Tailscale Funnel porque dejaba la web a la vista de cualquiera; desde el [ADR-130](#adr-130) no se ve nada sin cuenta.

**Decisión:**
- `home-server.sh public on|off` (y `Servidor\Acceso por internet`) cambia entre `tailscale serve` (solo la red propia) y **Tailscale Funnel** (internet). Viene **desactivado**: lo activa el propietario. Se guarda en `PUBLIC_ACCESS` y se respeta al arrancar.
- La dirección es la misma, así que sirven la misma APK, los enlaces y el acceso con Google. Solo se publica la web por HTTPS: ni el buzón, ni la base de datos, ni otros equipos.
- Si se abre, lo protegen la sesión obligatoria, la verificación en dos pasos del equipo, los límites por IP y poder cerrar el registro.

**Descartado:** un túnel de Cloudflare (la dirección gratuita cambia en cada arranque; una fija pide dominio) y abrir puertos en el router.

### ADR-145 · Hay conexión si el servidor contesta <a id="adr-145"></a>
*Cambiado en parte por [ADR-335](#adr-335): lo que se ve sin conexión.*

**Contexto:** el aviso «Sin conexión» salía de `navigator.onLine`. En Android, con una VPN como Tailscale, puede decir que no hay red aunque la haya: el aviso se quedaba puesto mientras todo funcionaba. Además, cualquier fallo al renovar la sesión la cerraba, también un corte o un reinicio del servidor, y había que volver a entrar.

**Decisión:**
- `ConnectionService` pregunta al servidor (`/actuator/health/liveness`, sin pasar por el service worker) y solo avisa si no contesta. `navigator.onLine`, sus eventos y las llamadas que fallan (sin respuesta, 502, 503 o 504) son solo motivos para preguntar. Sin conexión, repite cada 10 segundos con la app delante.
- La sesión se cierra únicamente si el servidor la rechaza (400, 401 o 403). Si no se llega a él, sigue, se ve la copia guardada y se renueva al volver.
- La pantalla sin conexión de la app ([ADR-143](#adr-143)) prueba siempre, diga lo que diga el móvil, y hace un primer intento nada más abrirse.

### ADR-146 · Listas a partir de otras listas <a id="adr-146"></a>
**Contexto:** solo se podía copiar entera la lista de otra persona. Para aprovechar una lista ya hecha había que añadir sus items uno a uno.

**Decisión:**
- `POST /me/lists?from=` crea una lista con lo de una o varias (hasta 20) que se puedan ver: propias, compartidas o públicas. `POST /me/lists/{id}/from/{sourceId}` vuelca una entera en otra que se pueda editar.
- Se añade al final, en su orden y sin repetir. Se salta lo que ya está, lo de otro hobby si la lista es de uno y lo que ya no se publica; la respuesta dice cuánto entra y cuánto no. Es una foto: los cambios posteriores del origen no pasan.
- Las notas viajan, salvo de una lista privada a una pública.
- Si no cabe en el límite del plan, no se añade nada.

### ADR-147 · «Añadir» solo donde hay algo que añadir <a id="adr-147"></a>
**Contexto:** el botón «Añadir» de la barra inferior del móvil salía en todas las pantallas y solo redirigía a «Explorar», que ya tiene su propio botón al lado: parecía no hacer nada.

**Decisión:** abre un menú según dónde se esté: buscar (en el catálogo del hobby o en todo), escanear si el hobby lo tiene, traer de otra web, crear una lista y proponer un item si el plan lo permite. Solo sale en inicio, buscar, explorar, las listas y las pantallas de un hobby. No sale en la ficha de un item (tiene sus propios botones), en formularios, escaneo, comunidad, noticias o mercado, ni en ajustes, mensajes, tiendas o administración. La regla es `canAddAt`.

### ADR-148 · El mismo título no basta para ser el mismo item <a id="adr-148"></a>
**Contexto:** los posibles duplicados ([ADR-064](#adr-064), [ADR-082](#adr-082)) y el emparejamiento al importar la colección ([ADR-096](#adr-096)) solo miraban el título. Un remake se confundía con el original y, en las cartas, todas las que comparten nombre salían como repetidas o se elegía una cualquiera.

**Decisión:**
- Dos items **no** son el mismo si cambia el año de salida (fecha, o atributo `year`) o, en un tipo con sets, el juego, la edición o el número. Un dato que falta en uno de los dos no los distingue.
- La edición coincide por código o por nombre: otra fuente puede llamar `BS` a lo que una llama `base1`. «058/102» y «58» son el mismo número.
- La regla vive en un solo sitio, la función `hc_item_conflict`, con los atributos de `content_types.set_grouping`. La usan los duplicados en bloque, los parecidos de una propuesta y `ItemCatalog.similarItems` (que sustituye a `similarTitles`).
- En los avisos de duplicado, lo que se contradice no sale. Al importar la colección sale como dudoso, para que lo decida la persona; también una carta de la que el fichero no dice la edición. El fichero admite las columnas año, edición y número, y se usa el año de Letterboxd, Goodreads y BoardGameGeek.
- Donde hay que decidir se enseña lo que distingue a cada uno: edición, número y año.

**Consecuencia:** si dos fuentes dan años distintos al mismo item, ya no se propone como duplicado; se puede fusionar a mano.

### ADR-149 · Volver atrás deja la pantalla como estaba, y guardar está siempre a la vista <a id="adr-149"></a>
**Contexto:** al completar items del catálogo uno tras otro, cada vuelta a la lista perdía los filtros: «Catálogo» abría la lista de cero y guardar añadía páginas al historial. En los formularios largos había que bajar hasta el final para guardar.

**Decisión:**
- `BackService` sigue el historial de la app en memoria. Una pantalla con filtros fuera de la URL los declara con `keepOnBack` o `keepSignals`, y un grupo de pestañas con `hcKeepTab`. Se recuperan solo al volver con atrás o adelante; por un enlace se empieza de cero.
- «Cargar más» recuerda cuántas páginas había (`pagesUpTo` las pide de nuevo juntas), para que la posición guardada por `PageChrome` exista.
- Un enlace de «volver a…» es `hcBack`, no `routerLink`: si esa página está en el historial, vuelve a ella tal como estaba.
- Guardar un item o un anuncio que se edita vuelve a la página anterior; crear uno sustituye el formulario por su ficha.
- Los botones de guardar de los formularios largos van en `.save-bar` (`styles.scss`), que flota al pie y, en el móvil, encima de la barra inferior.

**Consecuencia:** al recargar la web, ese estado se pierde; lo que se quiera compartir o conservar sigue yendo en la URL.

### ADR-150 · Prioridad de lo que falta en un item <a id="adr-150"></a>
**Contexto:** «Incompletos» ([ADR-082](#adr-082)) mezclaba todo en rojo. A casi todo lo importado le falta la descripción, así que lo importante no se distinguía. Además, los filtros no salían al abrir la pantalla desde el menú.

**Decisión:** la prioridad de un item es la de lo más importante que le falte:

| Prioridad | Qué falta |
|---|---|
| Alta | La portada o un dato obligatorio |
| Media | La fecha (ni fecha ni año), que distingue a dos con el mismo título |
| Baja | Solo la descripción |

Al entrar salen la alta y la media, primero la alta; la baja, solo si se pide. El aviso del resumen de administración cuenta lo mismo. Se filtra por prioridad y por lo que falta, con sus recuentos, y solo la prioridad alta va en rojo.

### ADR-151 · «Escanear» es el botón principal del móvil en las cartas <a id="adr-151"></a>
**Contexto:** para escanear desde el móvil había que abrir «Añadir» o bajar hasta un botón del catálogo, y después pulsar «Abrir cámara».

**Decisión:**
- En un hobby con `/scan` en su menú, la barra inferior lleva un botón grande, «Escanear», en el sitio de «Explorar» (caben cinco).
- En un dispositivo táctil, la pantalla de escanear abre la cámara al entrar. Sus botones flotan en un `.save-bar`.
- El vídeo nunca está en `display: none` y la pantalla no espera a `play()`. Al volver a ella (tras el aviso de permiso de Android, los ajustes u otra app) se reanuda el vídeo o se vuelve a abrir la cámara.
- Sin permiso sale un aviso con un botón que lo arregla (`camera-permission.ts`): pedirlo otra vez; abrir los ajustes de Android, si ya no se puede pedir; o cómo permitirlo en el navegador.

**Consecuencia:** si la administración oculta «Escanear» en un hobby, también desaparece de la barra.

### ADR-152 · La carta se busca en la imagen y se lee sola <a id="adr-152"></a>
**Contexto:** había que encajar el nombre y el pie de la carta en dos franjas finas de la pantalla y pulsar «Leer». Con la carta algo más pequeña, descentrada o torcida no se leía nada.

**Decisión:**
- `card-finder.ts` busca la carta cuatro veces por segundo en la imagen reducida a 120 px: el rectángulo de 63 × 88 con más borde en los cuatro lados. Se dibuja su contorno en la pantalla.
- Cuando está quieta se leen su nombre y su pie. Si no se encuentra, y una de cada tres veces por si el contorno es otra cosa, se leen zonas más altas alrededor del recuadro guía.
- Se para y enseña el resultado cuando es seguro: edición exacta con su nombre, edición exacta dos veces seguidas, o el mismo nombre tres veces. «Leer la carta» enseña la lectura en curso aunque no sea segura. Nunca añade nada sin confirmar.
- `POST /items/scan/text` devuelve `nameFound` (el primero se llama como lo leído) y admite 60 búsquedas por minuto.
- En un hobby dividido en juegos no se elige entre código y carta: siempre es carta.

**Consecuencias:** gasta más batería con la cámara abierta, así que se apaga al encontrar la carta («Escanear otra»). Con una inclinación de más de unos 3° o una funda con reflejos puede no encontrarse el contorno, y se lee por zonas.

### ADR-153 · El CI no repite trabajo <a id="adr-153"></a>
**Contexto:** el repositorio es privado y tiene 2000 minutos de GitHub Actions al mes. En diciembre de 2026 se agotaron el día 18: unos 1220 en los PR, 630 en repetir lo mismo al fusionar en `main` y 120 en construir imágenes para un staging que no existe.

**Decisión:**
- El CI se ejecuta en los PR, no al fusionar. Para probar `main`, a mano.
- Un PR que solo cambia documentación (`Documentacion/` y ficheros `.md`) no lo lanza.
- *Deploy* se lanza solo a mano. Al montar staging se puede recuperar el `push` a `main`.
- El AAB de release se pide a mano en *App Android*, con `release` marcado.

**Consecuencias:** un 38 % menos de minutos con el mismo ritmo. Dos PR que pasan por separado pueden fallar juntos: si se fusionan seguidos y tocan lo mismo, actualizar el segundo con `main` antes. Las cachés que GitHub comparte entre ramas son las de `main`, así que sin ejecuciones allí la primera de cada PR descarga las dependencias y tarda algo más.

### ADR-154 · Al volver, la lista está ya cargada <a id="adr-154"></a>
**Contexto:** con el [ADR-149](#adr-149) una lista recordaba cuántas páginas se habían cargado, pero las volvía a pedir al volver. Con una conexión lenta se quedaba arriba, como si empezara de cero. El escáner no guardaba nada, y «Catálogo», en la ficha, llevaba al catálogo aunque se viniera de otra pantalla.

**Decisión:**
- `keepList` guarda en memoria los items ya cargados. Al volver se enseñan al momento y se vuelven a pedir por detrás, por si algo ha cambiado. Si falla la red, se queda lo que había. La usan el catálogo, la colección y los deseos, la búsqueda, los sets y las propuestas.
- El escáner y la búsqueda en fuentes externas guardan sus resultados. Al volver al escáner con un resultado, la cámara no se enciende.
- La posición se recupera en cuanto la página tiene altura, hasta 8 segundos.
- El enlace de la ficha vuelve a la pantalla de la que se vino (`BackService.origin`): «Catálogo» si era el catálogo y «Volver» si era otra.

**Consecuencias:** como en el ADR-149, vive en memoria: al recargar la web o entrar de nuevo por el menú se empieza de cero.

### ADR-155 · Lo que se consigue deja de desearse <a id="adr-155"></a>
**Contexto:** al añadir a la colección un item de la lista de deseos, se quedaba en las dos y había que quitarlo a mano.

**Decisión:** `CollectionService.save` quita de la wishlist el item que estaba en ella en el momento en que entra en la colección. Vale para todos los caminos (ficha, escáner, sets, importación, compras) y todos los hobbies. Con el item ya en la colección se puede volver a desear, por ejemplo otra copia.

**Consecuencias:** lo que ya estaba en las dos listas no cambia. Si se quita de la colección algo que estaba en las dos y se deshace, vuelve solo a la colección.

### ADR-156 · Soltar imágenes en un item <a id="adr-156"></a>
**Contexto:** las imágenes de un item se elegían de una en una desde el formulario, lento cuando se está completando el catálogo.

**Decisión:** la directiva `hcDropImages` convierte un bloque en una zona donde soltar imágenes. En el formulario se quedan pendientes de guardar. En la ficha, a quien puede editarla, se suben y se guardan al momento. Sin portada, la primera lo es; las demás van a la galería (hasta 20). El botón de la galería también admite varias a la vez.

**Consecuencias:** soltar un fichero fuera de la zona ya no hace que el navegador lo abra y se pierda lo escrito. En el móvil no cambia nada: se usa la cámara o la galería.

### ADR-157 · El escáner termina siempre <a id="adr-157"></a>
**Contexto:** con cartas reales, el escáner leía el nombre y el número en uno o dos segundos y lo descartaba. Tomaba palabras del texto de ambiente por el código de la colección («…fires. It is…») y exigía tres veces la misma impresión. Si no estaba seguro, o el lector fallaba, seguía sin avisar.

**Decisión:**
- El código de la colección y sus candidatos solo valen en mayúsculas, como se imprimen. Nombre y número bastan si solo hay una carta así, o una sola de ese año. Con un nombre reconocido, el número suelto de otra carta no la pone por delante.
- Se lee primero el nombre y la franja del número; el resto, solo si hace falta. Cada lectura se busca junto con la anterior. El lector se carga al abrir la cámara. Hasta 120 búsquedas por minuto.
- El resultado sale en una ventana (`CardResult`): la carta, las otras que pueden ser, «Escanear otra» y «Buscar a mano» por nombre y número. Al añadirla se abre la cámara para la siguiente.
- Tras unos 15 segundos con una carta delante sin reconocerla (y al menos tres lecturas), o si el lector falla dos veces, se dice y se ofrece reintentar o buscar a mano.

**Consecuencias:** medido en un ordenador con 13 imágenes de cartas del catálogo simulando la cámara, 12 se encuentran en 2-7 segundos. Falta probarlo en un móvil.

### ADR-158 · El escáner lee una foto de la carta, no el vídeo <a id="adr-158"></a>
**Contexto:** en el móvil el escáner iba lento y leía texto sin sentido. Pasaba el lector de texto (Tesseract) por fotogramas del vídeo de la cámara una y otra vez. El vídeo va comprimido y movido: la letra del pie, de 1 mm, no se distingue en él, y cada lectura en un móvil cuesta segundos. Además, en las cartas con el dibujo hasta el borde (*full art*, EX, GX…) se tomaba el marco de dentro por la carta, y el nombre quedaba fuera del recorte.

**Decisión:**
- Con el vídeo solo se busca la carta, unas siete veces por segundo (`findCardIn`, 3 ms). Cuando está quieta, se le hace una foto (`shared/scan/card-photo.ts`, `takePhoto`). La primera es el fotograma a su tamaño completo, que está al momento. Si con él no basta, la siguiente es la foto de la cámara, con `ImageCapture.takePhoto()`, que enfoca y da toda su resolución pero en un móvil tarda hasta un segundo (como mucho se espera 1,2 s). Se recorta a lo que se ve en pantalla (`photoArea`: un vídeo 16:9 es la parte central de una foto 4:3; si una sale girada respecto a la otra, se usa el fotograma).
- En la foto se vuelve a buscar la carta, se recorta a un ancho fijo (`CARD_WIDTH`, 1300 px) y se leen sus zonas (`cutCard`). Una de cada tres fotos no se fía de lo encontrado y lee alrededor del recuadro guía, como antes.
- La foto y sus recortes se borran al terminar (`discard`): nunca se guardan ni se envían; solo sale el texto leído, como hasta ahora (ADR-059).
- Tras tres fotos en las que se ve la carta, sin saber cuál es, se enseña lo que se ha podido saber en la ventana del resultado (ADR-157). Las fotos con el móvil aún en el aire no cuentan.
- El nombre se lee según el color de su letra (`TextTone` en `ocr.ts`). Primero como letra oscura: de cada punto se toma su canal más claro, y un fondo de color se aclara. Si no basta, como letra blanca, con el canal más oscuro, que oscurece el dibujo; y como letra oscura en una franja más alta (`title`), para las cartas de entrenador antiguas, que lo tienen más abajo. Las cartas fáciles siguen con una sola lectura.
- `findCard`: de los rectángulos con el borde casi entero (`CLEAR`, 85 %), la carta es el mayor. Así el contorno gana al marco de dentro.
- Con la ventana del resultado abierta, la cámara se queda en pausa, no se cierra: «Escanear otra» sigue al momento. Volver a abrirla en un móvil cuesta casi un segundo. Se apaga al cerrar la ventana.
- Con 4 núcleos o más hay dos lectores de texto: el nombre y el pie se leen a la vez. El segundo se carga después del primero, sin hacerlo esperar.
- Una foto de la galería se lee igual: la carta recortada si se encuentra; si no, la foto entera y las franjas de abajo.

**Consecuencias:** con las 30 imágenes de cartas de Pokémon del propietario, puestas sobre una mesa simulada, la carta se encuentra bien en todas: el peor error del recorte baja del 9,6 % al 2,3 % de la foto. El nombre se lee en 22-25 de 30 según el tamaño, el giro y el desenfoque de la foto, frente a 14-18 con la lectura en gris de antes. Contado solo cuando sale el nombre exacto, aunque el servidor admite parecidos. Dos de las 30 (Darkrai y Cresselia LEGEND) son mitades de una carta doble con el nombre en vertical, así que el máximo son 28. Esas imágenes miden 320 px y el número no se puede medir con ellas. Con la cámara simulada de los E2E, en un ordenador, cada carta con la cámara ya abierta se reconoce en un segundo: 0,3 s en encontrarla quieta, unos 0,2 s en leerla y el resto en cerrar la ventana y abrir la cámara. Una carta que no se reconoce se avisa en 12 s en vez de 36. Falta probar la foto en un móvil real: que `takePhoto` responda rápido y no corte la vista previa.

### ADR-159 · Reconocer la carta por su dibujo <a id="adr-159"></a>
**Contexto:** después de la 0.27.17 el escáner seguía fallando con cartas reales: Tesseract leía palabras raras del dibujo, de los brillos y de los símbolos, y con ellas la búsqueda no encontraba la carta o se iba a otra. Se miraron otras formas de reconocerla. El OCR nativo de Android (ML Kit) lee mejor, pero exige un plugin nuevo y una APK nueva, y no sirve en la web. La detección de texto del navegador (`TextDetector`) no está disponible en Chrome sin activar opciones experimentales. Mandar la foto a una IA rompe la regla de que la foto no sale del móvil (ADR-059) y solo sería Premium. Las apps de cartas comerciales reconocen la carta por la imagen, no por el texto.

**Decisión:**
- **Huella del dibujo** (`content/internal/CardPicture.java` y `shared/scan/card-picture.ts`, que dan los mismos números: lo comprueban `CardPictureTests` y `card-picture.spec.ts`). De la zona del dibujo de la carta recortada (x 5-95 %, y 6-62 %, la misma para todos los juegos) se toma el color medio de una cuadrícula de 12 × 12 en rojo, verde y azul, centrado y normalizado por canal (da igual la luz y el tono de la foto), y otra de 6 × 6 para descartar rápido. Se comparan con el coseno.
- El servidor calcula la huella de la portada de cada carta (tipos con `set_grouping`) desde su miniatura, en segundo plano y en tandas (`CardPictureIndex`, cada 2 minutos, con `ClusterLock`), y la guarda en `item_pictures`. Si cambia la portada, se vuelve a calcular.
- El móvil calcula la huella de la foto recortada (`cutCard` → `picture`), en 27 variantes con la zona movida ±2 % y escalada ±3 %, porque el recorte nunca es exacto; manda solo eso (unos 15 kB en base64), nunca la foto. Va en `picture` de `POST /items/scan/text`.
- `CardPictureMatcher` tiene las huellas del hobby y la sección en memoria (5 minutos), compara la gruesa con todas, la fina con las 200 mejores y se queda con la mejor variante. Es **seguro** si el mejor pasa de 0,75 y nada con otro dibujo se le acerca a menos de 0,10. Las reimpresiones con el mismo dibujo (a menos de 0,03) salen juntas, y las separa el pie de la carta. La respuesta lleva `seen`: el dibujo es el de `exactItemId` con seguridad.
- En la cámara, antes de leer texto se busca por el dibujo: si es seguro, se acaba ahí. Si no, se lee como antes y cada búsqueda lleva la huella, que sube a los parecidos. El escáner da la carta por sabida con la edición y el nombre leído **o** el dibujo seguro.
- **OCR más limpio:** Tesseract devuelve cada palabra con su seguridad y se quitan las que bajan de 55 en el nombre o de 35 en el pie, y las que no tienen letras ni números (`confidentLines`).

**Consecuencias:** con 37 cartas reales (35 de una misma colección de Pokémon, con el mismo marco) y fotos simuladas con giro, perspectiva, recorte desplazado, luz, brillos, desenfoque y JPEG, la huella acierta la primera en todas (111 de 111) y da 92 % por seguras sin ningún error. Sin las variantes, fallaba el 1-10 %; con un *pHash* de 64 bits, el 10-50 %. Con todo el catálogo (decenas de miles de cartas) habrá más parecidas: por eso el margen con la segunda, y el texto sigue decidiendo cuando no es seguro. Las cartas recién importadas se reconocen por el dibujo cuando se calcula su huella (unos minutos). Falta medirlo con fotos reales en un móvil y ajustar los umbrales con ellas.

### ADR-160 · Lo que echó en falta la primera persona que probó la app <a id="adr-160"></a>
**Contexto:** una persona que no conocía HobbyCenter lo probó con sus datos. Encontró cinco cosas que tocan el diseño:
- No veía la lista que le pasaron con un enlace: la vista de una lista pública seguía los ajustes del perfil de quien la hizo, y su perfil era privado. Además, las listas de otras personas solo aparecían en su perfil, no en «Mis listas».
- El fichero de MyAnimeList solo encontraba lo que ya estaba en el catálogo, y casi todo su anime quedaba «sin encontrar». Con su lista en línea de MyAnimeList no pasaba: esa busca cada obra en AniList por su número y la trae si falta (ADR-135).
- Para marcar algo como «viendo», «completado» o «pendiente» había que entrar en su ficha.
- En videojuegos, «Mis sets» juntaba el juego con mods y extras que poca gente conoce (Terraria). Echaba en falta lo que sí da MyAnimeList: precuela, secuela, OVA y adaptación en la propia ficha.
- «Lo tengo» y «Lo quiero», al empezar, eran botones de texto.

**Decisión:**
- **El enlace de una lista pública basta.** Quien tiene cuenta la ve aunque el perfil de su dueño sea privado o solo de amigos, salvo que haya un bloqueo entre los dos. El ajuste «Mostrar mis listas» decide si salen en el perfil, no si se abre el enlace. Sin sesión, siguen mandando los ajustes del perfil.
- **Guardar una lista de otra persona** (`user_list_saves`, `PUT/DELETE /lists/{id}/save`): sale en «Mis listas», en «Guardadas», mientras sea pública (o te la compartan) y no haya un bloqueo. No da ningún permiso; para cambiarla está «Guardar una copia» (ADR-141). Cuenta en la exportación de datos y se borra con la cuenta.
- **«De gente que sigues»** en «Mis listas» (`GET /me/following-lists`): las 24 listas públicas con algo dentro que hayan cambiado hace menos, de quien sigues y enseña sus listas.
- **El fichero de MyAnimeList se trata como su lista en línea.** Se lee el número de cada obra (`series_animedb_id`, `manga_mangadb_id`) y se busca en AniList (`MemberLists.fromMyAnimeListExport`). Lo que falta llega como `NEW` y se trae al guardar, como las listas (la petición lleva `source: "MAL"`). No hace falta la clave de MyAnimeList. Si AniList no está activo para el hobby, queda el emparejado por título de antes.
- **Botones rápidos en las portadas** (`hc-quick-track`): en curso, completado y pendiente, con el nombre que tenga cada estado en el hobby («Viendo», «Jugando»…; equivalencias del ADR-132). Solo en hobbies con seguimiento y en tipos que se siguen. Pulsar el que ya está lo quita. Van fuera del enlace de la tarjeta (un botón dentro de un enlace no se puede usar bien con el teclado ni con un lector de pantalla). `GET /me/items/ids` devuelve también `tracking` (estado por item) y el cambio es un `PATCH` solo del estado.
- **Relaciones de AniList.** El conector pide `relations` y las pasa a `item_relations`: precuela y secuela (`SEQUEL_OF`), obra original y adaptación (`ADAPTATION_OF`), historia paralela, OVA, especial o spin-off (`SIDE_STORY_OF`, nueva) y versión alternativa (`VARIANT_OF`). `ExternalRecord.related` lleva cada obra con su relación; con «<» delante va al revés. Se enlazan cuando las dos están en el catálogo, desde cualquiera de las dos. En la ficha se nombra lo que es la otra obra: «Precuela», «Secuela», «Obra original», «Adaptación», «Historia paralela, OVA o especial». La migración vuelve a pedir todo AniList (ADR-138).
- **«Mis sets» se oculta en videojuegos** con un `hobby_menu_overrides` (se puede volver a enseñar en la administración del menú). Las rutas siguen funcionando.
- **«Lo tengo» y «Lo quiero»** del principio son botones con icono (caja y corazón), con el texto en la ayuda y en la etiqueta para lectores de pantalla.

**Consecuencias:** las relaciones de juegos (IGDB) y películas (TMDB) siguen sin llegar: IGDB no da precuelas como tal y las sagas de TMDB irían como `PART_OF`. La búsqueda global ya distingue el tipo en cada resultado, pero sin icono propio por tipo de contenido en la vista «Todo».

### ADR-161 · Textos que no dan por hecho el género <a id="adr-161"></a>
**Contexto:** en una comunidad, a quien la creó se le llamaba «Dueña». La persona que probó la app es un chico y no se le había preguntado. Pasaba lo mismo en otros textos («¡Bienvenido a Premium!», «Expulsado», «Propietario», «Encargado»).

**Decisión:** los textos en español que nombran a una persona usan formas que valen para cualquiera: el papel o la acción en lugar del adjetivo o el sustantivo con género. Así, «Responsable» en las comunidades, «Titular», «Gerencia» y «Dependiente» en las tiendas, «Sin acceso» y «Expulsiones», «Te damos la bienvenida». No se pregunta el género ni los pronombres: no hacen falta para usar la app.

**Consecuencias:** un texto nuevo sigue esta regla. Si algún día se quieren pronombres en el perfil, sería un dato opcional y público que la persona decide, no algo para adaptar los textos.

### ADR-162 · Precio de mercado de cada carta y lanzamientos por set <a id="adr-162"></a>
**Contexto:** quien probó la app echaba en falta saber por cuánto se vende una carta, y en «Lanzamientos» un set nuevo llenaba el mes con cientos de cartas, una a una. El precio que ya calculaba HobbyCenter (ADR-100) sale de las ventas y las tiendas de la propia app, que aún son pocas.

**Decisión:**
- Las tres fuentes de cartas dan el precio de Cardmarket y se guarda en dos atributos del esquema de la carta (tipo `MONEY`, en euros): `marketPrice` (la tendencia en TCGdex; el precio en Scryfall y YGOPRODeck) y `marketPriceLow` (el más bajo, solo TCGdex). Se rellenan en cada actualización del catálogo; la migración vuelve a pedirlas todas (ADR-138). Se ven en la ficha como cualquier atributo.
- No sustituye al valor de la colección (ADR-100): es una referencia externa, no lo que se ha pagado en HobbyCenter.
- «Lanzamientos» junta las cartas de un mismo set que salen el mismo día (desde tres): en el calendario, una entrada con el nombre del set y cuántas son; en la lista, las seis primeras y «Ver las N cartas».

**Consecuencias:** el precio es tan reciente como la última actualización del catálogo. Falta usarlo para ordenar: buscando «Charizard», las impresiones más conocidas (y caras) podrían subir.

### ADR-163 · Estados de seguimiento según el tipo de contenido <a id="adr-163"></a>
**Contexto:** los estados se configuran por hobby (ADR-036). En «Anime y manga» el anime y el manga comparten «En curso» y «Completado», y nada impedía guardar en un anime un estado de otro hobby: un anime no puede estar «Jugando».

**Decisión:** cada estado del módulo `TRACKING` admite `types` (los tipos de contenido a los que vale; sin ellos, a todos) y `labels` (su nombre para un tipo). `HobbyRules.trackingStates(hobby, type)` da los de un tipo con su nombre; `GET /hobbies/{slug}/tracking-states?type=` los devuelve, y al guardar se rechaza (`400 invalid-tracking-status`) un estado que no es de ese tipo. En «Anime y manga», «Viendo»/«Visto» para el anime y «Leyendo»/«Leído» para el manga. La ficha y los botones rápidos piden los estados del tipo del item.

**Consecuencias:** al mezclar hobbies se siguen usando las equivalencias del ADR-132. La configuración del hobby admite los dos campos nuevos; la pantalla de administración aún no los edita (se cambian en la configuración del módulo).

### ADR-164 · Secciones principales de cada hobby, elegidas por la administración <a id="adr-164"></a>
**Contexto:** la barra de un hobby enseñaba siempre sus cinco primeras secciones (ADR-115). Para cambiarlas había que reordenar el menú, y el inicio del hobby las enseñaba todas iguales.

**Decisión:** en la administración del menú de cada hobby, una estrella marca una sección como principal (`hobby_menu_overrides.is_primary`). La navegación devuelve `HobbyNav.primary` con las elegidas. La barra lleva el inicio y las principales, en el orden del menú, y el resto en «Más»; si no hay ninguna marcada, las cinco primeras, como antes. En el inicio del hobby, las principales van primero y destacadas, como botones.

**Consecuencias:** cada hobby puede tener una barra distinta sin tocar el orden de las demás entradas.

### ADR-165 · Buscador de cada hobby siempre a mano <a id="adr-165"></a>
**Contexto:** buscar algo dentro de un hobby obligaba a entrar en su catálogo; el buscador de arriba busca en todo (anime y videojuego con el mismo título).

**Decisión:** la cabecera de cada hobby (`hc-hobby-tabs`) lleva un buscador que busca solo en él (y en su sección, ADR-124): lleva al catálogo con `?q=`. En el catálogo no se repite, porque ya tiene el suyo. Desde el ADR-169, solo en el móvil: en el ordenador lo hace el buscador de arriba.

### ADR-166 · Los juegos traen sus DLC y expansiones <a id="adr-166"></a>
**Contexto:** un DLC se enlazaba con su juego solo si el juego ya estaba en el catálogo al importarlo. La importación de los más populares no trae DLC, y al importar un juego no llegaban los suyos.

**Decisión:** IGDB pide `dlcs` y `expansions` de cada juego. Al traer juegos, sus DLC y expansiones vienen detrás en la misma petición (hasta 200), si la integración tiene tipo de DLC. Cada juego lleva sus DLC en `ExternalRecord.related` («<EXPANSION_OF»), así que se enlazan también si el DLC llegó antes. La migración vuelve a pedir todo IGDB (ADR-138).

**Consecuencias:** las importaciones de juegos traen más fichas e imágenes. Lo que IGDB no tenga como DLC de un juego sigue sin llegar.

### ADR-167 · Importar, a la vista al entrar en un hobby <a id="adr-167"></a>
**Contexto:** traer los datos de otra web estaba en el menú del avatar y en «Traer de otras webs», y quien probó la app no lo encontró.

**Decisión:** el inicio de cada hobby con colección o seguimiento enseña arriba «¿Ya llevas tu … en otra web?» con un botón por cada web conocida de ese hobby (las listas que se leen con el usuario, Steam en videojuegos y los ficheros de `FILES`). «Ahora no» lo oculta en ese hobby (en el navegador). La cabecera del hobby lleva siempre un botón «Importar».

### ADR-168 · Donar a la lista de otra persona <a id="adr-168"></a>
**Contexto:** se pidió compartir listas (p. ej. las cartas que le faltan a alguien) y que otras personas den lo que tienen.

**Decisión:**
- Quien puede ver una lista (pública, compartida o por enlace) y tiene en su colección algo que está en ella puede donarlo (`POST /lists/{id}/donations`, tabla `list_donations`). Sale de su colección en ese momento (`CollectionTransfers.giveAway`) y queda pendiente. Solo una pendiente por persona, lista e item.
- Quien tiene la lista confirma que le ha llegado (`/donations/{id}/received`) y entra en su colección (`receive`), o la cancela.
- Si la cancela quien la da, dice ya si aún la tiene: vuelve a su colección o se queda fuera. Si la cancela quien la recibe, o se borra la lista, a quien la daba se le avisa y lo decide en la lista (`/donations/{id}/decision`); las que esperan están en `GET /me/donations/waiting`.
- Los cambios de estado son actualizaciones condicionales (ADR-111) y la fila de la colección se bloquea al ofrecer. Avisos `DONATION_OFFERED`, `DONATION_RECEIVED` y `DONATION_CANCELLED`. Hasta 60 ofertas por hora.
- No hay mensajes ni direcciones: cómo llega (en mano, por correo) lo acuerdan por los mensajes directos (ADR-094).

**Consecuencias:** cuenta en la exportación de datos y se borra con la cuenta. Falta una pantalla con todas mis donaciones; de momento están en cada lista y en los avisos.

### ADR-169 · Interfaz más sencilla: lo principal a mano, botones que responden y un solo buscador <a id="adr-169"></a>
**Contexto:** el propietario pidió simplificar: que lo de cada día sea fácil de encontrar y lo técnico quede aparte, botones con más respuesta y menos buscadores. Además, los estados de seguimiento por tipo (ADR-163) no se podían cambiar desde la administración.

**Decisión:**
- **Menús.** El menú principal suma «Mis listas». En el del avatar salen Mensajes y Notificaciones (ya están en la barra de arriba); Dashboards, Mis propuestas, Administración y Novedades pasan a un grupo «Más opciones»; idioma y tema, a «Idioma y aspecto»; «Crear una tienda», a «Compras y ventas». Cambiar de cuenta solo sale si tienes alguna tienda. En el móvil, «Perfil» abre tu perfil (los ajustes siguen en el avatar) y «Buscar», dentro de un hobby, busca en él. Todo son datos de `menu_items` (migración V104), menos lo fijo del avatar.
- **Un buscador.** En el ordenador, el buscador de arriba busca en el hobby en el que estás, con una etiqueta que se quita para buscar en todo; sus sugerencias son items de ese hobby y su sección, e Intro lleva a su catálogo. El buscador de la cabecera del hobby (ADR-165) queda solo para el móvil, donde arriba no hay sitio. El catálogo sigue con el suyo (es su filtro).
- **Botones.** Todos los de Material se hunden un poco al pulsarlos, el foco del teclado tiene un contorno claro y los desactivados no parecen rotos (`styles.scss`; sin animación si se pide menos movimiento). Mientras se guarda algo (POST, PUT, PATCH o DELETE) más de 250 ms, una barra fina arriba lo indica (`core/network/activity.ts`). Las lecturas no cuentan, para no tenerla siempre encendida.
- **Estados por hobby.** En la administración de cada hobby, con el seguimiento activo, se editan sus estados: código, nombre, a qué tipos valen y un nombre por tipo (`hc-tracking-states-editor`). El servidor comprueba lo que se guarda (`TrackingStatesConfig`: hasta 15, códigos únicos, nombre en español, tipos del hobby). En series y películas, «En pausa» pasa a ser solo de las series.

**Consecuencias:** la barra de guardado es la respuesta general; los botones que ya se desactivan o enseñan su propio progreso siguen igual. Lo que se mueve en el menú se puede volver a cambiar desde la administración de la navegación.

### ADR-170 · Identidad visual propia y un móvil con aire <a id="adr-170"></a>
**Contexto:** en el móvil seguía habiendo zonas cargadas: filtros pegados que saltaban de línea a trompicones, cabeceras con el título y dos o tres botones apretados en la misma fila, chips de tipo en dos o tres filas y cifras de la colección amontonadas. Las barras pegadas abajo (guardar, selección masiva, responder) quedaban tapadas por la barra inferior. Y el aspecto era el de Material sin más: nada que lo hiciera reconocible.

**Decisión:**
- `styles/brand.scss` da la identidad, encima del tema y de la apariencia personal (ADR-098), solo con `--mat-sys-*` y la escala de esquinas (ADR-113):
  - **Chispa** (`--hc-spark`): degradado del color principal a ese mismo color girado unos 45° de tono (o al terciario si el navegador no lo admite). Va en el botón principal, en la barrita bajo cada título (`.page-title::after`) y en «Escanear». Dentro de un hobby, la barrita toma su color; los botones no, porque con algunos colores (amarillo, lima) el texto no se leería.
  - Botones: el principal con chispa y sombra teñida (pesa dos clases: un fondo propio de una pantalla, como `.on`, manda); el de contorno, teñido y con borde del color; todos se hunden al pulsar. Chips en píldora sin borde, la elegida con el color. Anillo de foco propio.
  - Barras de cristal: la superior y la inferior, translúcidas y difuminadas (`--hc-glass`). La inferior flota separada de los bordes y marca la sección activa con una píldora.
  - Con alto contraste no hay degradados ni transparencias; con movimiento reducido, no se hunden.
- `styles/mobile.scss` ordena en el móvil (< 600 px) las piezas que se repiten: `.head` con más de un botón (título arriba, botones repartidos debajo), barras de filtros `.filters|.bar|.toolbar|.sortbar` (buscador a lo ancho, el resto de dos en dos, conmutadores a toda la fila), `.actions` y `.results-bar`. Los chips `.types`, `.cats` o `.hc-scroll-chips` van en una sola fila que se desliza.
- `--hc-bottom-dock` es lo que ocupa la barra inferior (0 sin ella). Lo usan el hueco final de la página, `.save-bar`, la barra de selección masiva, la respuesta de un tema, la importación y los avisos (snackbar).
- Pantallas retocadas: catálogo (filtros desplegados en un panel), estantería (cifras en fichas de tres columnas), ficha de un item («Añadir a la colección» a lo ancho y los demás repartidos debajo) y marketplace (filtros extra y anuncios de dos en dos).

**Consecuencias:** una pantalla nueva que use esas clases ya sale ordenada en el móvil; si necesita otra cosa, la pone en sus estilos con más peso. Una barra nueva pegada abajo suma `var(--hc-bottom-dock)` a su `bottom`. La barra inferior mide 66 px y queda 8 px por encima de la franja de los gestos (`e2e/mobile.spec.ts`). Los estilos globales de marca, móvil y movimiento suben el bundle inicial a 1,00 MB: su presupuesto pasa a 1000 kB (aviso) y 1050 kB (error).

### ADR-171 · Una app que se mueve y un hobby a mano <a id="adr-171"></a>
**Contexto:** tras el [ADR-170](#adr-170) el móvil tenía aire, pero la app seguía siendo estática: las pantallas y las tarjetas aparecían de golpe y nada respondía al tocarlo. Dentro de un hobby, lo único de su color era la banda de arriba; para cambiar de sección había que subir hasta las pestañas, y en el inicio del hobby las secciones iban en una tira que se deslizaba y escondía casi todas.

**Decisión:**
- `styles/motion.scss`:
  - Al cambiar de pantalla solo se mueve el contenido (`view-transition-name: hc-main`): la pantalla nueva sube un poco y aparece. Las barras y las pestañas del hobby se quedan quietas.
  - Las tarjetas (`hc-item-card`, o lo que lleve `.hc-rise`) entran en cascada, las doce primeras con 30 ms entre una y otra.
  - Las tarjetas que son enlaces se hunden al pulsarlas, las marcas de colección y wishlist saltan al aparecer, y la burbuja de los estados vacíos salta y su icono flota despacio.
  - Al pulsar, todo rebota: `PressFeedback` (`core/theme`) escucha los clics de toda la app y marca lo pulsado con `.hc-bump` mientras dura la animación (botones, chips, conmutadores, botones con `aria-pressed`, la barra inferior, los accesos del hobby, y lo que lleve `data-hc-press`). Solo responde a la persona, nunca al cargar.
  - Añadir y quitar: en la ficha, el icono nuevo entra girando (`animate.enter="hc-swap-in"`) y el corazón de la wishlist late al llenarse (`hc-heart-in`). En un set, el contador de copias se despliega al marcar una carta (`hc-unfold`). Lo que se quita de una lista sale deslizándose (`animate.leave="hc-leave-row"`).
  - Todo dura menos de 0,7 s y se apaga con «Movimiento reducido» (ADR-098).
- Cada hobby con su color (`brand.scss`, en `.shell__main.in-hobby`): pestañas, chips y conmutadores elegidos, el campo en el que se escribe y los progresos. Los fondos mezclan su color con la superficie (`--hc-hobby-soft`) y el texto es el normal, para que se lea con cualquier color. La píldora de la barra inferior y la burbuja de los estados vacíos, también.
- Móvil:
  - Las pestañas del hobby se quedan pegadas bajo la barra de arriba, de cristal y de borde a borde.
  - El inicio del hobby muestra sus secciones como un lanzador de cuatro en fila.
  - «Sigue con…» y los sets van en un carrusel que se desliza de lado, y el «+1» de cada uno es un botón teñido con el color del hobby.

**Consecuencias:** una rejilla nueva de tarjetas propias entra en cascada si sus elementos llevan `.hc-rise`. Una pantalla de hobby no tiene que hacer nada para llevar su color. Las pestañas pegadas ocupan unos 48 px más arriba en el móvil mientras se baja por la página.

### ADR-172 · Cada widget de estado enseña solo el suyo y un solo menú de secciones <a id="adr-172"></a>
**Contexto:** el widget «Jugando ahora» (`NOW_PLAYING`) enseñaba lo que estaba en curso de cualquier hobby, así que ahí salían animes y mangas. Agrupar los estados equivalentes ([ADR-132](#adr-132)) sirve para sumar, no para titular. Llamarlo «En curso» tampoco valía: quien pide lo que está jugando no quiere ver lo que está viendo. Y el inicio de un hobby enseñaba dos veces sus secciones: en las pestañas y en el lanzador ([ADR-171](#adr-171)).

**Decisión:**
- En el panel, un estado es su **nombre**, el que le da cada hobby a cada tipo ([ADR-163](#adr-163)): «Jugando», «Viendo», «Leyendo»… Un anime y una serie se ven los dos, aunque su código sea distinto; un juego, no.
- El widget enseña solo lo que está en su estado y se titula como él. El estado se elige entre los nombres que hay; su código es `CÓDIGO@hobby:TIPO` (`WATCHING@screen:SERIES`). Un código suelto, como los de antes o el de serie, es el primero con ese significado en los hobbies que sigue la persona.
- V105 deja en «Jugando» los que había en un panel de todos los hobbies, que es lo que decían. Para ver también los animes se añade otro widget.
- «Estadísticas de seguimiento» cuenta igual, por nombre. Sin hobby, solo los que tienen algo.
- En el inicio de un hobby hay un solo menú: el lanzador en el móvil y las pestañas desde 768 px. En las demás pantallas del hobby, las pestañas.

**Consecuencias:** `TrackingStates` (estados equivalentes) sigue valiendo para logros, retos e importaciones, donde se suman. Si un hobby cambia el nombre de un estado, pasa a ser otro en el panel.

### ADR-173 · La portada de una expansión es su carta más cara, o la que elija el equipo <a id="adr-173"></a>
**Contexto:** la portada de una expansión era su primera carta con imagen, casi siempre una común. Primero se pidió una SAR (*Special Illustration Rare*) y, al verlo (0.27.21), la más cara sin más: hay promos e hiper raras que valen más. `rarity` agrupa rarezas de todos los juegos y no las distingue, y no todas las expansiones tienen: las SAR existen desde Escarlata y Púrpura.

**Decisión:**
- La portada es, entre las cartas con imagen, la más cara (`price` en `set_grouping`, el atributo de precio). Si no hay precios, la primera.
- `cover` (atributo) y `coverValue` (valor preferido) quedan como opción: si se rellenan, gana la más cara con ese valor. De serie van vacíos (V106 quita la preferencia por las SAR).
- Atributo nuevo `rarityDetail` («Rareza exacta»), la rareza tal cual la da TCGdex. Es una lista abierta ([ADR-139](#adr-139)), así que también se puede filtrar por ella. V105 vuelve a pedir Pokémon para rellenarlo.
- Se edita en la administración, junto al resto de atributos de las expansiones.
- Quien tiene `content.item.write` puede elegir otra desde la página de la expansión («Elegir portada» y tocar una carta) o volver a la más cara. Se guarda en `set_covers` y queda en la auditoría. Si la carta elegida deja de estar publicada o cambia de expansión, vuelve la automática; si se une con otra, pasa a la que queda.

**Consecuencias:** otro juego puede elegir su rareza sin tocar código. La portada puede cambiar si cambian los precios. Mientras a una expansión le falten precios, su portada es la más cara de las que ya lo tienen.

### ADR-174 · Lo pendiente se pide ya y el precio, al abrir la carta <a id="adr-174"></a>
**Contexto:** el precio de Cardmarket ([ADR-162](#adr-162)) no salía en ninguna carta. La migración había dejado todas las fichas listas para volver a pedirse ([ADR-138](#adr-138)), pero eso esperaba a la siguiente sincronización: semanal en TCGdex y ninguna en Scryfall y YGOPRODeck. Además, un precio de hace una semana no sirve de mucho.

**Decisión:**
- `IntegrationScheduler` empieza en el minuto siguiente la sincronización de una fuente activa con fichas pendientes (`checksum` y `last_sync_at` a null), primero la que menos tiene. Si se corta, sigue por lo que falta, como mucho un intento por hora.
- Al abrir una carta, la ficha pide su precio en segundo plano (`POST /items/{id}/price-refresh`) si lleva más de un día sin mirarse. Como mucho una petición por carta cada 10 minutos y con el límite de búsquedas de cada persona. Solo en fuentes con precios (`CatalogConnector.livePrices()`).
- El precio va en grande en la cabecera de la ficha y en las tarjetas del catálogo.

**Consecuencias:** una migración que pida volver a traer algo no necesita nada más. Con un catálogo grande, rellenarlo todo lleva horas por el límite de cada fuente; lo que alguien abre se adelanta. Si la fuente falla, la ficha se queda como estaba.

### ADR-175 · La ficha usa el hueco junto a la portada <a id="adr-175"></a>
**Contexto:** en la ficha, los botones de «Lo tengo» y «Lo quiero» eran iconos sueltos en una fila casi vacía, y los datos del item empezaban debajo de la portada.

**Decisión:**
- Junto a la portada van el título, el precio, los botones y los datos en columnas.
- El seguimiento, la prioridad y el aviso de precio van en la misma fila mientras quepan.
- Debajo, dos columnas desde 1100 px: a la izquierda, relaciones, reseñas y noticias; a la derecha, dónde conseguirlo y lo mío (diario, préstamos, ediciones…). Cada bloque es una tarjeta (`.hc-blocks`, en `styles.scss`) y el que no tiene nada no ocupa sitio.
- Los botones principales llevan siempre su texto y se reparten el ancho (`hc-labelled`), también con la apariencia de «solo iconos» ([ADR-098](#adr-098)): son la acción de la pantalla. Los secundarios siguen esa preferencia.

**Consecuencias:** un botón que no deba quedarse en icono lleva `hc-labelled`.

### ADR-176 · Comunidades con vida <a id="adr-176"></a>
**Contexto:** `/communities` era un buscador y una lista de nombres. Con pocas comunidades se quedaba vacía y no decía si había movimiento.

**Decisión:**
- Una cabecera con color (el del hobby o los iconos de todos los míos) lleva el buscador y «Crear una comunidad».
- Una sola rejilla a todo lo ancho: primero las mías, luego las demás y, al final, lo que falta por abrir con la misma tarjeta en discontinuo (los hobbies sin comunidad o, dentro de un hobby con menos de cuatro, ideas para abrir una). Así no quedan huecos con pocas comunidades.
- Cada comunidad es una tarjeta con cabecera, avatar, miembros, temas y última actividad.
- Al lado, solo si hay conversaciones, «De qué se habla»: los últimos temas de las comunidades que esa persona puede leer (`GET /topics/recent`).
- De una privada, quien no es miembro no ve cuántos temas tiene ni cuándo fue el último.

**Consecuencias:** `CommunitySummaryView` gana `bannerUrl`, `topicCount` y `lastPostAt`.

### ADR-177 · «Listas» en lugar de «Mis sets» <a id="adr-177"></a>
**Contexto:** había dos sitios para lo mismo: «Mis listas» (en el menú general) y «Mis sets» (en cada hobby, [ADR-116](#adr-116)). Una lista normal no salía en el hobby, y una recién creada como set tampoco, porque los vacíos se escondían. «Set» tampoco decía nada a quien no colecciona cartas.

**Decisión:**
- La sección de cada hobby se llama «Listas» («Listas y series» en libros, anime y manga, y series y películas) y va en `/h/:hobby/lists`. Las rutas con `sets` y `series` redirigen.
- Enseña, en este orden, los objetivos, todas mis listas y las expansiones y series que sigo o he empezado. Entre mis listas están las vacías y las normales: las de ese hobby y las que no son de ninguno pero tienen algo de él, contando solo lo de ese hobby. Una normal (`plain`) se abre en `/lists/:id`.
- La palabra «set» desaparece de los textos: un set de cartas es una «expansión» y uno propio, una «lista». Se queda en LEGO, donde es el nombre del producto.
- En el código y en la API siguen llamándose `set`.

**Consecuencias:** «Mis listas» del menú general sigue siendo la vista de todas, de cualquier hobby. En videojuegos la sección sigue oculta de serie (0.27.19). Los enlaces de avisos antiguos siguen funcionando. Un texto nuevo no dice «set».

### ADR-178 · Lo que aún no ha salido: pendiente o «Avísame cuando salga» <a id="adr-178"></a>
**Contexto:** un juego que sale el mes que viene se podía marcar como jugando o completado desde su tarjeta. Y para enterarse de su salida había que ponerlo en la lista de deseos ([ADR-103](#adr-103)), aunque no se quisiera comprar.

**Decisión:**
- Un item con fecha de salida futura solo admite «pendiente» (o el equivalente de su hobby). Lo comprueba el servidor al guardar (422 `item-not-released`), también en las acciones en bloque y el tablero. Un estado de antes no impide guardar lo demás.
- Lo que viene de fuera (ficheros, listas de otras webs, Steam) no se rechaza: entra como pendiente, sin progreso ni fechas.
- Cuenta como salido en cuanto es su día en algún sitio (UTC+14), para que nadie espere por la hora del servidor. Sin fecha, cuenta como salido.
- «Avísame cuando salga» es un recordatorio aparte de la lista de deseos (`release_reminders`). `ReleaseDayAlerts` avisa el día que sale, o al siguiente si el servidor estaba apagado, y lo borra. Quien también lo desea recibe un solo aviso.
- En las tarjetas y en la ficha de lo que no ha salido salen el recordatorio y «pendiente» en lugar de los tres botones.
- El calendario de lanzamientos se dibuja siempre, aunque no salga nada ese mes.

**Consecuencias:** quien juega en acceso anticipado a algo con fecha futura no lo puede marcar hasta que salga o se corrija la fecha. Si la fecha se retrasa, el recordatorio sigue en pie.

### ADR-179 · El precio de Cardmarket cuenta en el valor de la colección <a id="adr-179"></a>
**Contexto:** el valor de la colección ([ADR-100](#adr-100)) solo conocía lo vendido y lo pedido en HobbyCenter. Una colección de cartas salía a cero aunque cada ficha enseñara su precio de Cardmarket ([ADR-162](#adr-162)).

**Decisión:**
- `PriceSource` tiene un tercer tipo, `MARKET`: un precio de referencia de fuera. Lo da `CardPriceSource` (módulo `content`) leyendo, en céntimos, el atributo que cada tipo declara en `set_grouping.price`.
- Manda lo vendido aquí; si no hay ventas, el mercado, y solo en último lugar lo que se pide ahora. `basis` pasa a ser `SALES`, `MARKET` o `ASKING`.
- La misma estimación orienta el precio al anunciar algo («Vale unos…», con «Usar este precio»).

**Consecuencias:** otro tipo de contenido con precio de referencia solo tiene que declararlo en `set_grouping.price`. El valor de una colección de cartas sube de golpe el día que se actualiza: el histórico no se rehace.

### ADR-180 · Repaso de la aplicación como usuario <a id="adr-180"></a>
**Contexto:** un recorrido completo con una cuenta nueva sacó fallos pequeños y pantallas que obligaban a dar rodeos o dejaban media pantalla vacía.

**Decisión:**
- **Reseñas:** lo que aún no ha salido no se puede valorar (422 `item-not-released-review`), con el mismo criterio de fecha de [ADR-178](#adr-178). Quien ya tenía la suya la puede editar y borrar.
- **En curso:** el widget «Jugando ahora» del inicio, sin hobby y con su opción de serie, enseña todo lo que se tiene en curso en cualquier hobby. Los que ya tenían un estado elegido siguen igual ([ADR-172](#adr-172)).
- **Vender:** `/marketplace/sell` sin item enseña la colección para elegir qué anunciar (solo lo que se puede vender). «Vender el tuyo» sale en una ficha solo si se tiene.
- **Listas:** quien puede editar una lista busca y añade desde ella (`hc-list-add`).
- **Comunidad:** cabecera con su imagen o el color de su hobby, «Nuevo tema» a mano (`?new=1` abre el formulario del foro), los últimos temas y los foros al lado.
- **Tu año:** cuenta lo público, como antes; al dueño le dice además cuántas entradas privadas del diario se quedan fuera (`privateSessions`).
- **Ancho:** perfil, actividad, avisos, mensajes, foros y listas usan todo el ancho; lo que se lee en tarjetas va en rejilla.
- **Escáner:** en un hobby con cartas se abre en «Carta».
- **Color:** el terciario de Material salía azul puro en oscuro; ahora es un tono suave del propio tema, salvo en las paletas para daltonismo.

**Consecuencias:** una pantalla nueva no limita su ancho salvo en texto largo y formularios.

### ADR-181 · Precios de las colecciones, cada noche <a id="adr-181"></a>
**Contexto:** el valor de la colección cuenta el precio de Cardmarket ([ADR-179](#adr-179)), pero ese precio solo cambiaba en la sincronización de cada fuente (semanal en TCGdex, ninguna en Scryfall y YGOPRODeck) o al abrir la carta ([ADR-174](#adr-174)). Y la gráfica solo apuntaba los días en que se entraba.

**Decisión:**
- `DailyValues` (Collection) pide cada noche los precios de lo que alguien tiene en su colección y después apunta el valor del día de cada persona. Los precios los trae Integration por su API pública, `LivePrices`, en tandas de 50 y respetando el límite de cada fuente.
- Se mira cada hora y se hace lo que falte desde las últimas 3:00 UTC. Un servidor que estaba apagado a esa hora lo hace al encenderse, y lo que falló se repite a la hora siguiente.
- Va en su propio hilo, con `ClusterLock`: con miles de cartas tarda, y no puede parar las demás tareas programadas.
- Una fuente con una importación en marcha se salta esa hora.

**Consecuencias:** una fuente nueva con precios (`CatalogConnector.livePrices()`) entra sola. El catálogo entero no se actualiza cada noche: solo lo que alguien tiene.

### ADR-182 · La tarjeta de una lista, en horizontal <a id="adr-182"></a>
**Contexto:** la tarjeta de una expansión o lista ponía la portada, vertical y entera ([ADR-137](#adr-137)), en una caja apaisada: dos tercios eran franjas vacías.

**Decisión:** la portada va a la izquierda y el nombre, el progreso y la etiqueta «Objetivo», a su derecha. Su ilustración, difuminada y muy suave, tiñe la tarjeta. En el móvil, una por fila.

**Consecuencias:** la etiqueta ya no tapa la portada.

### ADR-183 · Dashboard por hobby, copias y buscador del catálogo <a id="adr-183"></a>
**Decisión:**
- **Dashboards:** en el inicio de cada hobby se elige uno de los propios (los de ese hobby o los de todos) o se crea. Se guarda en las preferencias (`hobbyDashboards`, hobby → id). En el inicio, con dashboards de varios hobbies, un desplegable deja solo los de uno.
- **Copias:** «Mi colección» filtra por repetidos, más de N o menos de N (`minQuantity` y `maxQuantity` en `GET /me/items`) y ordena por número de copias.
- **Buscador:** con el catálogo ya abierto, el buscador de arriba cambiaba la URL y la lista no se enteraba. El catálogo atiende ahora a los cambios de `q` que no ha hecho él.

**Consecuencias:** un dashboard borrado deja el hobby sin ninguno, sin dar error.

### ADR-184 · Pantallas y textos de una versión anterior <a id="adr-184"></a>
**Contexto:** las pantallas se descargan al abrirlas, en ficheros cuyo nombre cambia con cada versión. Con la web abierta mientras se actualizaba el servidor, abrir una pantalla que aún no se había visitado pedía un fichero que ya no existe. El servidor contestaba con la página de inicio y la web no hacía nada: al pulsar «Listas» no pasaba nada.

**Decisión:**
- `openWithNewVersion` (`core/updates`), en el manejador de errores de navegación: si falta el fichero de una pantalla, se carga entera su dirección, que ya trae la versión nueva. Como mucho una vez cada 20 segundos, para no entrar en bucle.
- **Textos:** los ficheros de `/i18n` no llevan la versión en el nombre, y el navegador seguía con los guardados: un texto nuevo, como los del precio de las cartas, salía sin traducir. Ahora van con `no-cache`, se piden comprobando si han cambiado y el service worker los guarda con la versión de la web.
- El `Caddyfile` contesta 404 a un `.js`, `.css`, `.map` o `.woff2` que no existe, en vez de la página de inicio.

**Consecuencias:** lo que se estuviera escribiendo no se pierde hasta cambiar de pantalla, como siempre.

### ADR-185 · Una expansión es su juego, su código y su nombre <a id="adr-185"></a>
**Contexto:** una expansión se reconocía por su código. «30th Celebration» y «30th Classic Collection» comparten `30C`, y Magic y Pokémon, `LTR` y `SUM`: salían como una sola, con las cartas mezcladas.

**Decisión:** la clave pasa a ser `juego~código~nombre`, que calcula la función `hc_card_set`. La migración V108 pasa a la clave nueva lo que se seguía y las portadas elegidas, a la más grande de las que compartían código. Un enlace o un objetivo con la clave antigua sigue abriendo la suya.

**Consecuencias:** quien siguiera la expansión mezclada sigue ahora solo la grande. Todo lo que agrupe cartas por expansión usa `hc_card_set`, nunca el código a secas.

### ADR-186 · Un buscador que entiende otros nombres <a id="adr-186"></a>
**Contexto:** «gta v», «ataque a los titanes» o «charizard ex 199» no encontraban nada, y un error al teclear tampoco.

**Decisión:**
- **Otros nombres:** atributo `aliases`, que se puede buscar, en juegos, DLC, anime y manga. Sale de los nombres alternativos de IGDB y de los sinónimos de AniList.
- **Cartas:** el número también se busca. El título, la expansión y el número valen juntos, en el catálogo y en «Mi colección».
- **Errores al teclear:** si nada coincide, el autocompletado busca por parecido (`pg_trgm`) y el catálogo lo enseña como «¿Buscabas…?».
- **Orden:** `sort=price`, en el catálogo y en «Mi colección». Sin orden ni texto, un tipo con precio enseña primero lo de los últimos 180 días, de más a menos caro, y después el resto por precio.

**Consecuencias:** los otros nombres llegan al volver a pedir cada fuente, que empieza sola tras actualizar.

### ADR-187 · Las cartas de poco valor enlazan a Cardmarket <a id="adr-187"></a>
**Contexto:** más de la mitad de las cartas valen menos de un euro. Enseñar y pedir cada noche ese precio no aporta nada. Petición del propietario.

**Decisión:**
- Cada carta lleva `market`: su enlace a Cardmarket y, si llega al mínimo, su precio. Por debajo, o si no se sabe, solo el enlace.
- El mínimo es un ajuste, `catalog.market-price-min-cents` (100 de serie; 0 enseña todos).
- Se enlaza por el número de producto de Cardmarket (`cardmarketId`), que dan TCGdex y Scryfall; sin él, a su búsqueda.
- Las de poco valor se actualizan una vez por semana en lugar de cada noche ([ADR-181](#adr-181)), por si suben.

**Consecuencias:** el valor de la colección las sigue contando, con un precio de hasta una semana.

### ADR-188 · Imágenes de cartas que TCGdex no tiene <a id="adr-188"></a>
**Contexto:** 1.187 cartas de Pokémon, casi todas antiguas o promocionales, no tienen imagen en TCGdex.

**Decisión:** `PokemonImages` busca la de `images.pokemontcg.io` en las expansiones en las que se ha comprobado que es la misma carta. Las demás enseñan su nombre, expansión y número en lugar de las iniciales.

**Consecuencias:** unas 600 cartas recuperan su imagen. Una expansión nueva en el mapa exige comprobar antes nombres y direcciones.

### ADR-189 · En qué idioma está cada copia de una carta <a id="adr-189"></a>
**Contexto:** petición del propietario: guardar las cartas por idioma y filtrar por él. La misma carta se puede tener en varios.

**Decisión:**
- `user_items.languages` guarda cuántas copias hay de cada idioma (`{"ES": 2, "JA": 1}`). No pueden ser más que las copias: si lo son, sube la cantidad, y al bajar la cantidad se quitan del idioma con más copias.
- Los idiomas son los nueve en que se imprimen las cartas; solo las cartas los tienen.
- Se apunta en la ficha, en bloque desde «Mi colección» y por CSV (columna `languages`). El filtro ofrece solo los idiomas que se tienen y «Sin indicar».

**Consecuencias:** el precio es el de Cardmarket para la carta, sin distinguir idioma: las fuentes no lo dan.

### ADR-190 · Fecha de fin y limpieza de eventos <a id="adr-190"></a>
**Decisión:**
- Marcar algo como terminado a mano guarda la fecha de hoy si no había, y volver a empezarlo la quita. Al importar una lista no se inventa ninguna. Lo que ya estaba terminado sin fecha se queda igual.
- Los eventos entregados se borran (`spring.modulith.events.completion-mode: DELETE`). Antes se quedaban para siempre en `event_publication`.

### ADR-191 · Descripciones en otro idioma <a id="adr-191"></a>
*Cambiado en parte por [ADR-334](#adr-334): del inglés al español traduce la propia ficha.*

**Contexto:** las fuentes dan las descripciones en inglés. Guardarlas traducidas pide un servicio de pago para decenas de miles de textos.

**Decisión:** si la descripción no está en el idioma de la web, la ficha ofrece «Traducir». Lo hace el propio navegador si sabe (Chrome y Edge de escritorio); si no, se abre el traductor de Google con el texto puesto.

**Consecuencias:** no se guarda nada ni tiene coste. El texto solo sale de HobbyCenter si la persona lo pide.

### ADR-192 · Todo filtrado por hobby, también la administración <a id="adr-192"></a>
**Contexto:** «Posibles duplicados» comparaba todo el catálogo (78.600 items) cada vez que se abría, y tardaba más de medio minuto. Varias pantallas mezclaban hobbies. Petición del propietario: «todo debe estar siempre filtrado por hobbies, hasta para la administración».

**Decisión:**
- **Un filtro común**, `hobbyFilter` con `hc-hobby-chips`: siempre hay un hobby elegido, sin opción «todos» ([ADR-124](#adr-124)). Va en la dirección (`?hobby=&section=`), se recuerda entre pantallas y enseña cuántos hay de cada uno. En las cartas se elige además el juego, en el catálogo, la revisión y la calidad.
- **Lo que no es de ningún hobby** (perfiles, mensajes, listas de varios) va aparte, en `general`. En la administración, las cartas sin juego salen en «Sin juego» (`section=none`).
- **Pantallas:** en la administración, catálogo, revisión, calidad, importar, integraciones, noticias, logros, reportes y disputas. Para todos, listas, intercambios, préstamos, mercado, compras y ventas, propuestas, actividad, buscador y perfiles.
- **Duplicados en segundo plano:** `DuplicateIndex` guarda las parejas en `item_duplicates` y solo vuelve a comparar lo que cambia.
- **Volver atrás:** una flecha fija en la barra de arriba, en todas las pantallas menos el inicio. Va a la pantalla anterior; si se entró directo, a la que está por encima. Los enlaces con nombre («Volver al catálogo») se mantienen, porque llevan a un sitio concreto.
- **Subir arriba:** un botón que aparece al bajar más de dos pantallas.

**Consecuencias:** la primera comparación tarda unos 6 minutos en segundo plano, una sola vez; mientras, la pantalla dice cuántos items faltan. `/communities` se queda como está: es donde se descubren, y cada una enseña su hobby.

### ADR-193 · Lo que sale al usarla entre varios <a id="adr-193"></a>
**Contexto:** cuatro personas simuladas, con hobbies distintos, usaron a la vez una copia de la aplicación: se hicieron amigas, comerciaron, hablaron y moderaron. Salieron fallos que no se ven con una sola cuenta.

**Decisión:**
- **Mercado por unidades.** Oferta y acuerdo guardan cuántas unidades son, y el anuncio sigue activo con las que quedan. Pedir más de las que hay da `not-enough-units`. El precio del anuncio es por unidad; el de la oferta, el total. En un intercambio, quien compra también marca su envío.
- **Valor:** una sola venta ya no sustituye al precio de Cardmarket; hacen falta tres. Un intercambio no cuenta como venta.
- **Actividad agrupada.** Lo que alguien añade en una hora (mismo hobby, misma acción) es una novedad con varios items (`activities.group_id`). Se elige entre «Amigos» y «Lo mío».
- **Avisos:** quien reporta sabe cómo acabó, quien recibe un préstamo se entera y el equipo recibe aviso de lo que espera. Una respuesta que además te menciona es un aviso, no dos. Los de tiendas dicen la tienda y el estado.
- **Equipo de una tienda, por invitación:** nadie entra sin aceptarla.
- **Mensajes y foro:** enlaces que se pulsan, `@` con sugerencias y `||destripe||` tapado, también en los extractos (`Spoilers`).
- **Reportes** con copia de lo reportado y su autor, para saber de qué iban aunque se borre. En los de la revisión automática se elige entre «Está bien» y «Borrar».
- **Administración:** los recuentos de calidad son por hobby y sección; quién propuso cada item lo dice Moderación, no Contenido.
- **Listas compartidas:** cada item recuerda quién lo puso (`added_by`); solo lo ven quienes participan en la lista.

**Consecuencias:** lo añadido antes a una lista no tiene autor. Los idiomas de una copia no viajan con ella en un intercambio: quien la recibe los apunta.

### ADR-194 · Gastos y valor por semanas, meses y años <a id="adr-194"></a>
**Contexto:** petición del propietario: «mejores dashboards para tema de precios/gasto, semanas, mensuales, anuales, diferencia».

**Decisión:**
- **El gasto sale del precio de compra** de cada item por sus unidades, en su fecha de compra (o el día que se añadió). No hay un apunte de gastos aparte: lo que se borra de la colección deja de contar.
- **Se compara lo comparable.** El periodo en curso, con los mismos días del anterior; uno acabado, entero. También con las mismas fechas de hace un año y con la media de los periodos acabados.
- **Una moneda:** la más usada. Lo comprado en otra no se suma y la pantalla lo avisa, porque no hay cambio de divisas.
- **Se apunta cada noche** el valor por hobby (`collection_value_by_hobby`) y el precio de cada item que alguien tiene (`item_price_days`). Con eso se sabe qué ha subido y qué ha bajado, y el historial de precios de una ficha tiene línea.
- **Para verlo:** la página `/money` y dos widgets, `SPENDING` y `COLLECTION_VALUE`, con su periodo. Pide `stats.advanced`. En un panel público salen como privados.

**Consecuencias:** los precios empiezan a apuntarse al instalar esta versión: las subidas y bajadas aparecen a partir del segundo día, y no se pueden reconstruir las de antes.

### ADR-195 · Anime, manga, manhwa, manhua y novelas por separado <a id="adr-195"></a>
**Contexto:** petición del propietario: separar anime y manga como las cartas se separan por juego. Las secciones ([ADR-124](#adr-124)) solo valían para un hobby con un único tipo de contenido.

**Decisión:**
- El atributo que hace de sección lo dice cada tipo de contenido, en `content_types.section_attribute`. Dos tipos de un hobby pueden compartirlo: en anime y manga es `origin`, con «Anime» en uno y «Manga», «Manhwa», «Manhua» y «Novelas ligeras» en el otro.
- Se elige al entrar y vale para todo el hobby, igual que en las cartas. El tipo de contenido sale de la sección.
- Un manga sin origen conocido, o de un país sin nombre propio, es «Manga».
- Las comunidades, las fuentes de noticias y los productos propios de tienda que había sin sección pasan a «Anime».

**Consecuencias:** «Manhwa» sigue siendo del tipo de contenido Manga: sus estados y su progreso no cambian.

### ADR-196 · Paneles con tamaño fijo y sin límite de items <a id="adr-196"></a>

> El tamaño fijo lo sustituye el [ADR-370](#adr-370); sigue lo de «Sin límite».
**Contexto:** petición del propietario: un bloque sin contenido encogía y descuadraba el panel (así lo pedía el [ADR-114](#adr-114)), y no se podían ver más de 12 items.

**Decisión:**
- Cada bloque ocupa siempre lo que se eligió en el editor, tenga o no contenido. Lo que no cabe se desplaza dentro. En el móvil, a una columna, crece con lo que tiene, sin bajar de su alto.
- El número de items se puede quitar («Sin límite», que se guarda como 0) en los bloques de items, logros y comunidades. Noticias y actividad llegan a 50.

**Consecuencias:** «Sin límite» enseña como mucho 1.000, para que el panel no se quede parado con una colección muy grande.

### ADR-197 · Compras y ventas, para personas y tiendas <a id="adr-197"></a>
**Contexto:** petición del propietario: seguir de forma sencilla lo que se compra y se vende, y saber cuánto se ha ganado o perdido. «Gastos y valor» ([ADR-194](#adr-194)) sale de la colección, así que lo vendido desaparece de sus cuentas.

**Decisión:**
- **Módulo propio, `ledger`**, con una tabla de lotes: qué, cuántos, por cuánto se compró y, si se vendió, por cuánto y con qué gastos. Los importes son del lote entero. Vender parte de un lote lo divide.
- **Vale para una persona o para una tienda**, con las mismas reglas y la misma pantalla. En una tienda lo ve todo el equipo y lo cambian el dueño y los encargados.
- **Ganancia** = cobrado − gastos − lo que costó. Sin precio de compra no se cuenta como ganancia: se avisa aparte. Las monedas no se mezclan.
- **Lo que ya sabe la aplicación se apunta solo:** un acuerdo del mercado completado (venta para uno, compra para el otro) y un pedido de tienda entregado. Los intercambios sin dinero, no.
- **Desde la colección:** «Traer de mi colección» apunta lo que tiene precio de compra, sin repetir. «Lo he vendido», en el menú de una tarjeta, abre la venta ya rellena. Tocar además la colección se elige en cada apunte.
- **Fecha de compra:** al añadir algo a mano sin fecha, es la de hoy. Al importar no se inventa.

**Consecuencias:** es gratis para todos. Borrar algo de la colección no borra su apunte, y borrar un apunte no toca la colección.

### ADR-198 · Añadir y cambiar de estado sin entrar en la ficha <a id="adr-198"></a>
**Contexto:** petición del propietario: añadir cartas desde el catálogo obligaba a abrir cada una.

**Decisión:**
- `hc-quick-add` va en todas las tarjetas de item: añadir, sumar o quitar copias, lista de deseos y un menú con todos los estados. En filas estrechas (paneles, inicio del hobby), solo el menú.
- Cada botón sale si el tipo de contenido lo admite, y un item que aún no ha salido no se puede añadir ni completar ([ADR-178](#adr-178)).
- Responde al momento y, si el servidor falla, vuelve atrás. Varias pulsaciones seguidas de «+» se guardan juntas.
- Quitar la última copia se puede deshacer, con su precio, notas e idiomas.
- `/me/items/ids` dice también las copias de cada item, y `MyItems` las tiene al día en todas las pantallas.

### ADR-199 · Balance de los días, producto precintado y avisar a quien se queda sin <a id="adr-199"></a>
**Contexto:** se probó la web como varias personas y una tienda: una tienda no podía sacar las cuentas del día ni decir que un producto está precintado, y quien había hecho una oferta no se enteraba de que se lo llevaba otra persona.

**Decisión:**
- **Balance** en «Compras y ventas», para personas y tiendas: hoy, ayer, esta semana, este mes o los días que se elijan. El balance es lo vendido menos los gastos de venta y lo comprado esos días; la ganancia de lo vendido va aparte, porque lo vendido hoy se pudo comprar hace meses. Se descarga en CSV, que se hace en el navegador; una celda que parece una fórmula lleva un apóstrofo delante.
- **`SEALED` (precintado)** es un estado más, solo de los productos de tienda.
- **`MARKETPLACE_OFFER_CLOSED`** avisa a quien tenía una oferta sin contestar cuando el anuncio se cierra o ya no quedan bastantes unidades. No dice quién se lo llevó.

### ADR-200 · Paneles públicos para que los usen otras personas <a id="adr-200"></a>
**Contexto:** un panel público solo se veía con su enlace, y la única forma de usar el de otra persona era que la administración aprobara una plantilla.

**Decisión:**
- «Mis dashboards» enseña los públicos de otras personas (los que cada una puede ver según la privacidad y los bloqueos), y «Usar este panel» crea una copia privada con los datos de quien la usa.
- Se copia el diseño, nunca el texto de las notas, igual que en las plantillas. Los bloques que la persona no puede tener se quedan fuera.
- Las plantillas siguen como estaban: son las que recomienda la administración y salen al crear uno.

### ADR-201 · Más personalización: tarjetas, ancho, bloques y pestañas <a id="adr-201"></a>
**Decisión:** amplía el [ADR-098](#adr-098), en el mismo sitio (`appearance`), así que va con la cuenta a todos los dispositivos:
- **Tamaño de las tarjetas** (`cardSize`) con `--hc-card-min`, y **ancho** (`width`): todo o centrada, solo en pantallas anchas.
- **Bloques del inicio** (`hiddenBlocks`): vale para todos los hobbies. Se guardan los que se quitan, para que uno nuevo salga solo.
- **Pestañas de cada hobby** (`hobbyTabs`): las elige cada persona con «Personalizar», y el resto queda en «Más». Si son las de siempre no se guardan, para que sigan a las que pone la administración ([ADR-164](#adr-164)).

### ADR-202 · Qué se audita, y cuánto tarda cada petición <a id="adr-202"></a>
**Contexto:** en el servidor real, la auditoría tenía 78.626 publicaciones de items hechas por importaciones y una docena de acciones de personas; la mayoría de los cambios de administración no se apuntaban, y las métricas dejaban de medir a partir de 100 direcciones.

**Decisión:**
- **Todo cambio desde `/admin/**`** que sale bien queda en la auditoría como `admin.request`, con quién, desde dónde, la operación y la dirección. No se guarda lo enviado, que puede llevar claves. Las acciones con evento propio siguen teniendo además el suyo, con más detalle.
- **También** la verificación en dos pasos (activar, desactivar, código de recuperación) y la entrada desde un dispositivo nuevo.
- **Lo que publica sola una importación no se audita.** Las filas que ya había no se borran.
- **Tiempos:** se miden todas las direcciones (`max-uri-tags`), una petición de más de un segundo deja un aviso en el registro (`hobbycenter.slow-request-ms`) sin sus parámetros, y `/admin/performance` enseña tiempos, fallos, conexiones y avisos internos sin entregar. Son los de esa instancia desde que arrancó: sin guardar nada ni otro servicio.

### ADR-203 · Intercambios con el precio del día y su evolución <a id="adr-203"></a>
**Contexto:** petición del propietario: en los eventos se cambian cartas y no había dónde apuntarlo ni cómo saber si el cambio salió a cuenta.

**Decisión:**
- «Compras y ventas» tiene la pestaña **Intercambios** (personas y tiendas): lo que doy, lo que recibo, dinero por cualquiera de los dos lados, día, sitio y persona. Todo es opcional menos las cartas.
- Cada línea guarda **lo que valía ese día** (`unit_cents`, que se puede corregir) y el precio de mercado de entonces (`market_cents`). No se vuelven a tocar solos.
- Se enseñan dos diferencias: la del momento y la de hoy, y una gráfica con cómo han ido los dos lados. Lo que vale hoy sale de lo apuntado y de cuánto ha subido o bajado el mercado desde entonces, así que un precio corregido a mano o de otro idioma también evoluciona. Lo que no tiene precio de mercado se queda como estaba, y se dice.
- Si la persona quiere, el intercambio entra también en las cuentas: lo dado, como vendido, y lo recibido, como comprado, a ese precio.
- Un intercambio cerrado en el mercado se apunta solo en las dos partes, una vez.

### ADR-204 · Compras conjuntas <a id="adr-204"></a>
**Contexto:** se compran varias cartas o productos de una vez y se paga un solo importe.

**Decisión:** «Compra conjunta» crea un lote por cosa, todos con el mismo `purchase_id`, para verlos juntos. El reparto lo hace el navegador (`split.ts`) mientras se escribe:
- El precio que se sabe se pone y no se toca. Lo que falta hasta el total se reparte entre el resto **según lo que vale cada cosa hoy**, o a partes iguales si se prefiere o no hay precios. Lo que no tiene precio cuenta como la media de lo demás.
- Los céntimos sueltos se reparten para que la suma sea siempre exacta. Si lo puesto a mano pasa del total, se avisa y no se guarda.

### ADR-205 · Precio por idioma, sin pedir nada más fuera <a id="adr-205"></a>
**Contexto:** el propietario quería ver el precio según el idioma de la carta, sin gastar mucho. Ninguna de las fuentes que se usan da el precio por idioma, y Cardmarket no deja consultarlo a programas.

**Decisión:** en la ficha de una carta, cada idioma lleva su enlace a Cardmarket ya filtrado y un precio que apunta cada persona. Desde ese día se mueve con el mercado de la carta: se guarda lo que valía entonces y se aplica la misma subida o bajada. Se usa en el valor de la colección, en los intercambios y en las compras conjuntas. Coste: ninguna petición más.

**Consecuencias:** es una aproximación, y la web lo dice con la fecha del apunte. Si una fuente llega a dar precios por idioma, sustituye a esto.

### ADR-206 · Lo que sale ya puesto al apuntar, y el cambio de moneda <a id="adr-206"></a>
**Decisión:** Ajustes → «Al apuntar» guarda en la cuenta la moneda, el idioma de las cartas, si se toca también la colección, si los intercambios cuentan en las cuentas y cómo se reparte una compra conjunta. Lo usan todas las ventanas donde se apunta algo, que siempre dejan cambiarlo.
- El cambio de moneda es el oficial del Banco Central Europeo, una petición al día para toda la web (`ExchangeRates`). Si falla, se sigue con el último guardado, y sin ninguno no se convierte: nunca se suman monedas distintas.
- El valor de la colección sigue en la moneda del mercado.

### ADR-207 · Repaso de seguridad <a id="adr-207"></a>
**Contexto:** petición del propietario. Se leyó el código de acceso, ficheros y conexiones salientes, y se probaron con una cuenta ajena las direcciones que llevan un identificador. No se encontró ninguna que enseñara o cambiara datos de otra persona. Sí esto, ya corregido:
- **Direcciones escritas de otra forma.** El límite de intentos, la verificación en dos pasos del panel y el «solo lectura» de «Ver como esta persona» comparaban la dirección tal como llega: `/auth/%6Cogin` no contaba para el límite y `/%61dmin/…` no pedía el segundo paso (los permisos sí se comprobaban). Ahora comparan la descodificada (`RequestPath`).
- **Intentos por cuenta.** Además del límite por IP, 20 contraseñas falladas en 15 minutos paran esa cuenta un rato (429 `login-locked`), y 20 códigos fallados en una hora, la verificación en dos pasos. Acertar no gasta. Entrar con una cuenta que no existe tarda lo mismo que con una que sí.
- **Imágenes.** Se miran las medidas antes de abrirla: más de 50 millones de puntos, 413 `image-too-large`.
- **Red interna.** `PublicAddresses` rechaza también la red de Tailscale (100.64.0.0/10), 0.0.0.0/8 y las IPv4 metidas en una IPv6; y una API configurada por la administración ya no puede redirigir a otra dirección.
- **Tope general:** 1.200 peticiones por minuto y persona (`REQUESTS_PER_MINUTE`), en memoria de cada instancia. Las imágenes no cuentan.

**Consecuencias:** quien conozca el correo de otra persona puede pararle la entrada con contraseña unos minutos; no afecta a las sesiones abiertas ni a Google.

### ADR-208 · Preparada para más gente <a id="adr-208"></a>
**Contexto:** se midió una copia con 38.000 items, 5.000 personas, 300.000 actividades y una colección de 10.000 cosas.

**Decisión:** se arregló lo que crecía mal:

| Qué | Antes | Ahora |
|---|---|---|
| Logros de una persona | 1.150 ms | 22 ms |
| Resumen semanal | 272 ms, 437 consultas | 76 ms |
| Menú | 24 consultas | 4 |
| 60 peticiones a la vez | 341 por segundo | 607 por segundo |

- Las cifras de la colección (`CollectionInsights.summary` y `statusCounts`) se suman en la base de datos, y los logros no las piden dos veces.
- El feed ya sabe a quién bloquea quien mira: no lo pregunta por cada persona.
- `ShortMemory` recuerda un minuto lo que es igual para todos y caro: las secciones y las expansiones de cada hobby. Al caducar lo pide uno solo y el resto sigue con lo anterior, sin esperar.
- 20 conexiones con la base de datos (`DB_POOL_SIZE`), en vez de 10.

**Pendiente si hace falta:** las pantallas de una colección cargan todas sus filas para ordenarlas (170 ms con 10.000 cosas). Con las de hoy no se nota.

### ADR-209 · Los hobbies de ver, leer y jugar enseñan portadas <a id="adr-209"></a>
**Contexto:** con anime, manga, series y videojuegos de verdad, el inicio del hobby abría con invitaciones (importar, poner un panel) y lo que uno sigue eran filas con miniaturas.

**Decisión:** primero lo de cada uno, y con sus portadas.
- **«Continúa donde lo dejaste»:** tarjeta con la portada grande y de fondo la misma difuminada, por dónde va, cuánto queda y un botón con el nombre de la unidad («Episodio», «Capítulo»). Sin unidades (juegos, películas), el botón lo da por terminado y se puede deshacer.
- **«Tu cola»:** lo pendiente. **«Explora por género»:** los géneros más llenos del catálogo. Sale en cualquier hobby cuyo tipo tenga el atributo `genres`. Los dos se pueden quitar (`QUEUE`, `GENRES`).
- **Tarjetas del catálogo:** cuántos episodios, tomos, temporadas o páginas (`item-facts.ts`, por el nombre del atributo) y la nota de la fuente sobre 100, solo mientras nadie la haya votado aquí.
- **Ficha:** géneros y plataformas como etiquetas que llevan al catálogo filtrado, y la nota en un anillo.
- **Tablero de seguimiento:** portadas más grandes, barra de progreso y color por estado.

### ADR-210 · Episodios en las series <a id="adr-210"></a>
**Contexto:** las series solo tenían un porcentaje a mano; el anime, episodios.

**Decisión:** `SERIES` lleva la unidad `EPISODE`, contando todos los de la serie. Con eso también se votan. `ongoing`, en la misma configuración, dice con qué valores de `status` van a salir más: ahí, llegar al último es ir al día y no la da por vista. Los porcentajes ya apuntados siguen valiendo.

### ADR-211 · Un valor fijo en las fuentes configurables <a id="adr-211"></a>
**Contexto:** se probó a añadir hobbies solo desde la administración ([guía](guias/08-hobbies-nuevos.md)). Todo funcionó menos una fuente de un solo juego de cartas: no había forma de decir de qué juego son, y sin eso sus cartas no salen en ninguna sección.

**Decisión:** en los atributos de una fuente, lo que empieza por `=` es un valor fijo (`=ONE_PIECE`). Si es el atributo que separa las secciones, la fuente solo se ofrece en la suya.

### ADR-212 · Las pestañas renuevan la sesión por turnos <a id="adr-212"></a>
**Contexto:** al abrir ocho pestañas a la vez, tres acabaron en «Iniciar sesión». Cada renovación cambia la cookie; si dos pestañas usan la misma, la segunda parece un robo y el servidor cierra la sesión entera, como debe.

**Decisión:** la renovación pide un turno común a todas las pestañas (`navigator.locks`). El servidor no afloja: una cookie usada dos veces sigue cerrando la sesión.

También: dos peticiones a la vez que crean lo mismo (un doble toque) acababan en error 500; ahora la segunda recibe un 409.

### ADR-213 · La cámara guía, la foto se endereza y la hace quien escanea <a id="adr-213"></a>
**Contexto:** el escáner leía solo desde el vídeo, con hasta tres fotos y seis lecturas de texto por carta: lento y con errores. Se midió con 120 cartas del catálogo real en nueve situaciones (torcida, con brillo, movida, sobre un mantel…) contra 20.969 dibujos. El fallo principal era el recorte: con la carta girada 10° solo acertaba el 43 %.

**Decisión:** sustituye, en las cartas, la lectura del vídeo de [ADR-152](#adr-152), los tres intentos y la ventana de [ADR-157](#adr-157) y la foto de alta resolución de [ADR-158](#adr-158).
- **El vídeo solo guía.** `findQuads` busca los cuatro lados de la carta y se dibuja su contorno: verde cuando está entera, cerca y clara.
- **Una foto por carta**, con el botón, que funciona siempre, o sola si se activa «Automático» (`AutoShot`: medio segundo quieta y que no sea la de antes). Va apagado de serie y se recuerda.
- **Se endereza** con esas cuatro esquinas antes de sacar la huella del dibujo ([ADR-159](#adr-159)). Se prueban hasta tres sitios.
- **Cuándo se da por segura:** parecido ≥ 0,80 y 0,06 más que otro dibujo. Entre 0,62 y 0,80 hace falta además haber leído el nombre. El texto solo se lee si el dibujo no basta o si lo llevan varias ediciones (`sameArt`).

| | Antes | Ahora |
|---|---|---|
| Dibujo reconocido | 87 % | 94 % con el primer sitio, 96 % con tres |
| Girada 10° | 43 % | 100 % |
| Segura sin leer texto | 60 % | 84 % |
| Segura y equivocada | 0 | 0 |

Con cartas que **no** están en el catálogo, 3 de 1.080 fotos dieron otra de nombre distinto. Son fotos simuladas: falta medirlo con un móvil de verdad.

En los hobbies que no son de cartas siguen el código de barras y leer el nombre de una foto.

### ADR-214 · Lo escaneado entra solo y queda por revisar <a id="adr-214"></a>
**Contexto:** confirmar cada carta en una ventana hacía pesado escanear muchas.

**Decisión:**
- La carta reconocida se añade sola: una copia más, con la fecha de hoy, su idioma y el estado elegido para todas.
- Cada copia escaneada es una fila de `card_scans` mientras falte revisarla. Así se puede deshacer, corregir el idioma o decir que era otra carta sin tocar las demás copias. Al revisarla, la fila se borra.
- Si hay varias ediciones con el mismo dibujo y no se lee el número, entra la más probable, señalada. Si no se sabe cuál es, no entra: se guarda con sus alternativas hasta que alguien elija.
- El id lo pone el móvil: repetir un envío no añade otra copia. Los envíos de una persona van de uno en uno (`pg_advisory_xact_lock`).
- La marca sale en la tarjeta, en la ficha y en la colección, y todo se revisa junto en `/h/:hobby/scan/review`.

### ADR-215 · Escanear en cola, sin esperar <a id="adr-215"></a>
**Contexto:** quien pasa una caja de cartas no puede esperar a cada una.

**Decisión:** `CardScans` es una cola fuera de la pantalla. La cámara deja la foto y sigue; en segundo plano se reconoce, se añade y, al final, se lee el idioma.
- **Idioma:** se lee la mitad de abajo de la carta y se decide por las palabras propias de cada idioma o por el código impreso («SVI ES»). El lector solo sabe letras latinas: japonés, coreano y chino no se reconocen. Ante la duda se deja el habitual de la persona. Si se elige un idioma para todas, no se lee nada.
- **La misma carta seguida:** en automático no se suma sola; se ofrece «+1». Con el botón, sí.
- **Límites:** seis fotos esperando, porque ocupan memoria; 300 búsquedas por minuto. Las fotos se borran en cuanto se reconoce la carta y nunca salen del dispositivo ([ADR-059](#adr-059)).
- **De la galería** se pueden elegir varias fotos a la vez, por la misma cola.

En la prueba, con la cámara simulada en un ordenador, 16 cartas distintas en 13,5 segundos.

### ADR-216 · Cada carta se confirma en medio de la pantalla <a id="adr-216"></a>
**Contexto:** con [ADR-214](#adr-214) la carta entraba sola y quedaba en una lista debajo de la cámara. En el móvil no se veía qué había detectado.

**Decisión:** al detectarla sale una ventana en el centro (`CardConfirm`) con la carta, las otras posibles, su idioma, su estado y «Confirmar».
- La carta ya está guardada cuando sale la ventana: cerrarla la deja por revisar, confirmarla la da por revisada y «Quitar» la deshace. Nada se pierde si se cierra la app.
- Si se tarda en reconocerla, la ventana sale antes con las más parecidas para elegir mientras se lee el texto.
- «Confirmar cada carta» va activado de serie y se recuerda. Quitarlo deja el escaneo seguido de [ADR-215](#adr-215).

### ADR-217 · Con la cámara abierta, solo el escáner; y la barra de abajo, siempre igual <a id="adr-217"></a>
**Contexto:** en el móvil, la cámara compartía pantalla con las barras y los textos. La barra de abajo tenía cuatro o cinco botones según la pantalla.

**Decisión:**
- En un móvil, con la cámara abierta, `.hc-scan-stage` ocupa toda la pantalla: imagen, «Hacer foto» y sus opciones. Vale para las cartas y para el código de barras.
- La barra de abajo tiene siempre cinco botones en el mismo sitio: Inicio, Buscar, Explorar (o Escanear, en las cartas), Añadir y Perfil. Sustituye la parte de [ADR-147](#adr-147) que escondía «Añadir» en algunas pantallas.

### ADR-218 · La carta se reconoce en directo <a id="adr-218"></a>
**Contexto:** en el móvil del propietario, la 0.28.7 tardaba de 5 a 10 segundos por carta y «Automático» solo saltó una vez. Causas encontradas:
- Con un brillo, el dibujo no bastaba y se leían hasta cinco trozos de texto, uno detrás de otro.
- El lector de texto no se preparaba antes: se descargaba con la primera carta dudosa, y el segundo lector no arrancaba nunca (`warmUpOcr` no lo llamaba nadie).
- La lectura del idioma de una carta hacía esperar a la siguiente.
- «Automático» pedía 0,45 segundos casi sin pulso y volvía a empezar al perder un borde un instante.

**Decisión:** sustituye a `AutoShot` y los umbrales de [ADR-213](#adr-213).
- **En directo:** `LiveCard` pregunta por el dibujo varias veces por segundo (`CardScans.see`; solo sale la huella, como en [ADR-159](#adr-159)). Es esa carta cuando **dos imágenes coinciden**. No hace falta que esté quieta: al moverse, el brillo cambia de sitio. Si no se ven los bordes, prueba con el marco.
- **Automático:** hace la foto en cuanto sabe cuál es. Si a los 1,5 segundos no lo sabe (2,5 si no para de moverse), la hace igual y lee el texto. La misma carta no se repite aunque cambie la luz.
- **Con el botón**, lo ya reconocido se aprovecha, y el nombre sale encima de la imagen.
- **Brillos:** la comparación deja fuera el 25 % de celdas que peor casan (`similarityWithoutGlare`). Se da por segura desde 0,85 (con 0,06 de diferencia), y con el nombre leído, desde 0,72.
- **Texto:** los dos lectores se preparan al abrir la cámara, y el idioma espera a que no haya cartas por reconocer.

Medido con 60 cartas en cinco situaciones, contra unas 21.000: reconocidas con seguridad por el dibujo en una sola imagen, del 34 % al 48 % (con brillo, del 20 % al 38 %), y ninguna equivocada. Con cartas que **no** están en el catálogo, 7 de 900 dieron otra (antes 8), y además ahora tienen que coincidir dos imágenes.

Con una cámara simulada que tiembla y un procesador cuatro veces más lento, desde poner la carta (con los 0,45 segundos de colocarla):

| | Antes | Ahora |
|---|---|---|
| Luz normal | 1,7 a 2,2 s | 1,3 a 1,8 s |
| Con brillo fuerte | 3,4 a 6,4 s | 1,3 a 1,7 s casi todas; 4 a 7 s las que necesitan el texto |

Falta medirlo en un móvil de verdad.

### ADR-219 · En una expansión, tocar la carta abre su ficha <a id="adr-219"></a>
**Contexto:** desde [ADR-116](#adr-116), tocar una carta de una expansión, serie o lista la añadía a la colección o la quitaba. La ficha se abría con un icono pequeño que en el móvil ni siquiera salía: no había forma de verla.

**Decisión:** tocar la carta abre su ficha, como en el resto de la aplicación. Debajo hay un botón: «Añadir» si no se tiene, o las copias con − y +. Con una sola copia, el primero la quita. Marcar sigue siendo un toque, y «Marcar por números» no cambia.

### ADR-220 · El menú del móvil, en cuadrícula <a id="adr-220"></a>
**Contexto:** el menú lateral en el móvil era el del ordenador: una fila por entrada, 16 filas que llenaban la pantalla, y al desplegar los juegos de cartas se añadía una por juego.

**Decisión:** en el móvil, `hc-menu-tiles` pinta cada grupo (lo principal, los hobbies y, si se actúa como tienda, su panel) en iconos de tres columnas. No se pliega ni se despliega nada: un hobby con juegos lleva a elegir el juego. «Inicio» no sale, porque está siempre en la barra de abajo. Las entradas siguen viniendo de `menu_items`. En el ordenador no cambia.

### ADR-221 · Dentro de un hobby, en el móvil, una sola fila <a id="adr-221"></a>
**Contexto:** en el móvil quedaban pegados arriba el buscador del hobby, el juego y las pestañas: unos 146 px además de la barra. Las pestañas había que desplazarlas y «Más» abría una lista larga.

**Decisión:** en el móvil `hc-hobby-tabs` es una fila de 57 px: un botón con la sección en la que se está y, en las cartas, el juego para cambiarlo. El botón abre todas las secciones en una cuadrícula (clase `hc-grid-menu` de `mobile.scss`). En el inicio del hobby, donde las secciones ya están en el lanzador ([ADR-172](#adr-172)), ese sitio es del buscador; en el resto se busca con «Buscar» de la barra de abajo. En el ordenador siguen las pestañas. Las pestañas principales que elige cada uno ([ADR-201](#adr-201)) o la administración ([ADR-164](#adr-164)) solo cuentan ahí: en el móvil salen todas.

### ADR-222 · En el móvil, lo tuyo arriba <a id="adr-222"></a>
**Contexto:** en el móvil, «Mi colección» enseñaba la primera carta a unos 720 px de 844: antes iban los botones, las cifras en fichas y los filtros. En las expansiones y listas pasaba algo parecido. En el inicio de un hobby los tres botones ocupaban hasta tres filas, y los iconos de color oscuro casi no se veían en el menú.

**Decisión:** en pantallas de menos de 600 px (`onPhone()` de `shared/screen.ts`), lo que se usa poco va recogido:
- **Colección y wishlist:** cifras en una línea, filtros y orden tras un botón al lado del buscador (`.filters-toggle`, con el número de filtros puestos), e importar y exportar en un menú. La primera carta sale a 365 px.
- **Expansiones, series y listas:** a la vista, el progreso, las cifras y «Todas / Me faltan / Las tengo / Repetidas»; el resto, tras «Opciones» (`.tucked`). En una lista propia, añadir cartas sigue a la vista, y si está vacía no se recoge nada.
- **Inicio del hobby:** los botones en una fila; importar y personalizar, solo con su icono y su nombre para el lector de pantalla.
- **Iconos de los hobbies en los menús** (`.hc-hobby-icon`): su mismo color con una claridad mínima en tema oscuro y máxima en claro. Los que ya se veían no cambian.

### ADR-223 · El precio por idioma sale solo <a id="adr-223"></a>
**Contexto:** el precio por idioma ([ADR-205](#adr-205)) había que apuntarlo carta a carta. Ninguna de las fuentes gratuitas que se usan lo da. Poketrace dice tenerlo en parte y solo para Pokémon, desde 19,99 $ al mes; el propietario prefiere una estimación gratis (2026-12-22).

**Decisión:** `LanguagePriceBook` lo busca en este orden:
1. **Lo que apuntó la persona** (`MINE`).
2. **Lo que apuntaron otros en esa carta** (`SHARED`): la mediana de lo que valía frente al precio de la carta, aplicada al de hoy. No se dice quién.
3. **Estimado** (`ESTIMATED`): la mediana de las cartas de su expansión en ese idioma, con 3 apuntadas o más; si no, la de su juego, con 5 o más.

Un apunte por debajo del 5 % o por encima de diez veces el precio de la carta se toma por errata y no cuenta para los demás. Lo que suelen valer se guarda 10 minutos en memoria. Se usa igual en la ficha, el valor de la colección, los intercambios y las compras conjuntas, y la ficha dice siempre de dónde sale.

**Consecuencias:** es una aproximación y necesita unos pocos apuntes para arrancar; mientras, vale el precio de la carta. Si una fuente llega a dar precios por idioma, sustituye a los puntos 2 y 3.

### ADR-224 · «Compras y ventas», en el menú principal <a id="adr-224"></a>
**Contexto:** el propietario no encontraba dónde ver sus compras y ventas de cartas. `/ledger` estaba en el menú del avatar, dentro de «Mi colección», y al lado había otro grupo llamado «Compras y ventas» que era del mercado.

**Decisión:** `/ledger` pasa al menú principal. El grupo del avatar se llama «Mercado y pedidos», y `/marketplace/me`, «Mis anuncios y ofertas». Cada nombre sale una sola vez.

### ADR-225 · Tickets que se cierran de verdad y burbuja de mensajes siempre <a id="adr-225"></a>
**Contexto:** pide el propietario (2026-12-22) que abrir, responder y cerrar una solicitud avise según los ajustes de cada persona, que la burbuja de mensajes salga siempre, que en lo cerrado no se pueda escribir y que los mensajes seguidos de alguien se agrupen. Al probarlo salió un fallo antiguo: con el service worker activo, la conexión en directo de los avisos (`/me/notifications/stream`) no llegaba nunca a la página, porque el service worker espera a que la respuesta termine. Los avisos solo aparecían al recargar o con el sondeo.

**Decisión:**
- **En directo:** esa conexión se pide con `ngsw-bypass`. Al abrirse, y cada vez que se recupera, se vuelven a contar los chats sin leer.
- **Burbuja:** el stream lleva un evento `chat`, aparte del contador de avisos. Se manda con cada mensaje (directo, mercado, reserva o ayuda) aunque la persona tenga ese aviso desactivado.
- **Ayuda en la bandeja:** el hilo cuenta lo último que pasó: un mensaje, un cambio de estado o de la respuesta visible (`moved_at`, `moved_by`) o, para el equipo, la apertura. El equipo ve en sus mensajes lo que espera y lo que ha atendido; lo que ya lleva otra persona del equipo no cuenta como sin leer.
- **Avisos:** `SUPPORT_CLOSED`, nuevo, para el equipo cuando su autor la da por solucionada. Cambiar la respuesta visible avisa como cualquier respuesta. `SUPPORT_STATUS` dice el estado.
- **Cerrada (`DONE` o `DECLINED`), no se escribe:** 422 `support-closed` para su autor y para el equipo. Su autor tiene «Abrir otra»; el equipo puede reabrirla cambiando el estado. Sustituye a «responder la reabre» de [ADR-122](#adr-122).
- **Chats:** en todos (directos, mercado, reservas y ayuda), los mensajes seguidos de una persona con menos de una hora entre ellos forman un bloque, con la hora solo en el último. Los propios no llevan «Tú»: ya se ve por el lado y el color, y el lector de pantalla lo dice.

**Consecuencias:** una respuesta larga del servidor que no termina (SSE) lleva siempre `ngsw-bypass`.

### ADR-226 · Escaneando, solo el escáner; y la versión nueva, sin cerrar la app <a id="adr-226"></a>
**Contexto:** el propietario seguía viendo la cabecera, el menú y la descripción al escanear, y preguntó si le faltaba instalar una APK. No: la app carga la web. Se encontraron dos causas:
- La pantalla completa de [ADR-217](#adr-217) solo empezaba con la cámara ya encendida. Mientras arrancaba, o sin permiso, se veía la página entera. Además dependía del ancho y de `:has()`, que los navegadores de hace unos años no conocen.
- El service worker abre la versión guardada y descarga la nueva por detrás. Sin avisar, la nueva no entraba hasta cerrar la app y volver a abrirla.

**Decisión:**
- `ScanCamera.full` dice si ocupa la pantalla: en un móvil o tableta, desde que se entra hasta que se cierra. Pone la clase `hc-scanning` en `<html>` y la pantalla marca su `.hc-scan-stage` con `full`. Sin cámara, el aviso del permiso y un botón de cerrar salen ahí mismo. Al cerrarla no queda un hueco vacío.
- `NewVersion` escucha al service worker: avisa con «Actualizar» y, si no se pulsa, recarga al ir a **otra** pantalla. No lo hace al cambiar un filtro, mientras se guarda algo ni con trabajo en segundo plano (`waitFor`, que usan las cartas por reconocer). Al volver a la app mira si hay versión nueva, como mucho cada 5 minutos.

**Consecuencias:** el aviso vale desde esta versión: para llegar a ella hay que cerrar la app y abrirla una última vez.

### ADR-227 · Modo feria <a id="adr-227"></a>
**Contexto:** en un evento se cambian cartas con prisa y de pie. «Apuntar intercambio» ([ADR-203](#adr-203)) obliga a buscarlas una a una por su nombre.

**Decisión:** `/h/:hobby/fair`, para los hobbies divididos en juegos de cartas.
- Se elige el lado («Doy» o «Recibo») y se escanea con la misma cámara que la colección (`hc-card-camera`). Las cartas van por la cola de `CardScans` con `side`: se reconocen igual, pero **no entran en la colección** (estado `found`).
- Cada carta sale con su precio en su idioma y un aviso: la busco, ya la tengo, no me quedarán más o no está en mi colección. La diferencia se ve siempre.
- Lo dudoso queda «por aclarar». Si se guarda sin aclararlo, se pregunta.
- Se guarda como un intercambio normal, con sus mismas opciones de colección y cuentas. No hay tablas ni endpoints nuevos.
- Lo que hay en la mesa se guarda en el dispositivo, por persona, hobby y juego. El sitio se mantiene de un intercambio a otro durante ese día.

**Consecuencias:** reconocer una carta y ver su precio necesita conexión. Sin ella, la foto se puede reintentar mientras no se cierre la app, y lo ya puesto en la mesa no se pierde.

### ADR-228 · La barra de abajo, siempre igual <a id="adr-228"></a>
**Contexto:** pide el propietario (2026-12-22) que la barra del móvil no varíe entre cuatro y cinco botones, que el del centro sea siempre de cosas del hobby y que, fuera de los hobbies, abra un menú rápido. Desde [ADR-217](#adr-217) ya eran cinco, pero el del centro cambiaba de tamaño, y fuera de las cartas era «Explorar».

**Decisión:** Inicio, Buscar, **el del centro**, Añadir y Perfil. El del centro es siempre el grande:
- en un hobby que se escanea, «Escanear»;
- en los demás, «Secciones», con todas las del hobby en cuadrícula;
- fuera de un hobby, y mientras se elige el juego, «Rápido»: hasta seis hobbies de la persona, sus listas, Explorar y Compras y ventas. Las entradas salen de `menu_items`: lo que la administración quite, no sale.

La barra es `hc-bottom-bar`, que solo se descarga en el móvil. `e2e/mobile.spec.ts` comprueba en todas sus pantallas que los cinco están en el mismo sitio, miden lo mismo y no cortan su texto.

### ADR-229 · La vuelta de Google a la app no se pierde <a id="adr-229"></a>
**Contexto:** el propietario entraba con Google desde la app y volvía al login sin ningún aviso. Tiene la verificación en dos pasos. En su servidor se vio que Google le había reconocido y que el reto del código estaba creado, y que la app tenía como página de vuelta `/api/v1/auth/oauth/google/callback`. Esa dirección es de nuestro dominio: Android abre la app con ella (App Links) antes de que el navegador siga hasta `/auth/app-callback`. La app la tomaba por una pantalla, y como todas exigen sesión, mandaba al login.

**Decisión:**
- El servidor guarda cómo acabó cada intento hecho desde la app (`app_returns`, 2 minutos, cifrado y de un solo uso), con el `state` como llave. La app lo pide en `POST /auth/app-return`. Vale para Google (entrar y vincular) y para Steam.
- `NativeApp.pathOf` nunca lleva a una dirección de `/api/`: va a `/auth/app-callback?state=`, que espera la respuesta hasta unos 12 segundos.
- `AppCallback` no sigue sin sesión: si no se pudo abrir, lo dice.

**Alternativas:** quitar `/api/` de los App Links exige otra APK, y Android solo permite excluir direcciones desde la versión 15.

**Consecuencias:** quien conozca el `state` puede recoger el resultado durante 2 minutos. Es el mismo riesgo que ya tenía el código de la dirección final: es aleatorio, de un solo uso, y el intento tiene que terminarse en el navegador que lo empezó.

### ADR-230 · Cartas de One Piece, con OPTCG API <a id="adr-230"></a>
**Contexto:** una persona va a probar el servidor del propietario con One Piece, y él preguntó si el escáner sirve para cualquier juego de cartas. Por el dibujo, sí: basta con que sus cartas estén en el catálogo. Leer el pie dependía de cada juego (Magic, Pokémon y Yu-Gi-Oh!).

**Decisión:**
- Conector `OPTCG` (sin clave). La fuente no busca ni da varias cartas a la vez, pero entrega su catálogo entero en tres respuestas: se guarda 6 horas en memoria y de ahí salen la búsqueda, la importación y los precios.
- Cada impresión es un item: normal, arte alternativo, reimpresión, promo. El id junta su imagen, su colección y su nombre, porque la fuente repite ids. El número lleva el sufijo de la versión (`OP01-077_p1`).
- El precio es el de TCGplayer en dólares, pasado a euros con el cambio del BCE. La ficha lo dice (`MarketPrice.source`).
- La migración deja una importación completa «cortada», y la tarea que las reanuda la lanza a los pocos minutos de arrancar. No hay que hacer nada a mano.
- El pie de One Piece trae el código entero («OP01-077»): dice colección y número. Lo comparten todas las versiones, así que entre ellas decide el dibujo. Si llevan el mismo, se propone una y queda por revisar.

**Consecuencias:** la fuente no da fechas de salida: estas cartas no llevan año ni salen en Lanzamientos. Unas 140 no tienen imagen y solo se encuentran por su código. Otro juego nuevo necesita su conector; si imprime un código entero, se añade a `CardReading.FULL_CODE`.

### ADR-231 · Filtros completos en todos los hobbies <a id="adr-231"></a>
**Contexto:** pide el propietario que los demás hobbies se filtren tan bien como Pokémon. Muchos datos eran texto libre o ni se pedían a la fuente, y en «Todos» no había filtros.

**Decisión:**
- Lo que era texto y se repite (estudio, autor, desarrolladora, editorial, tema, director…) pasa a lista abierta ([ADR-139](#adr-139)). El año es texto en todos los tipos y sale de la fecha de salida (`ItemService.releaseYear`).
- Se piden datos nuevos a cada fuente: temática, perspectiva, saga y motor en los juegos; temporada, demografía, origen y etiquetas en anime y manga; géneros, saga e idiomas en los libros; reparto, país e idioma en películas y series; y tratamiento, subtipos, coste, poder, nivel, arquetipo o banda en las cartas. Lo ya importado se vuelve a pedir solo ([ADR-138](#adr-138)).
- `/items/facets` da también el menor y el mayor de cada cifra, y admite `keys`. Cuenta todos los atributos sin filtro en una consulta: unos 0,2 s con 26.000 juegos.
- La pantalla no enseña un filtro sin valores. Con más de nueve, los últimos se despliegan. En «Todos» salen los del tipo con más items, y usar uno lleva a ese tipo.

**Consecuencias:** hasta que cada fuente se vuelva a consultar, los filtros nuevos no aparecen. Un `attr` con comas ya no se parte: hay estudios y editoriales que las llevan.

### ADR-232 · Vender en modo feria, con lo que llevo de mi colección <a id="adr-232"></a>
**Contexto:** el modo feria ([ADR-227](#adr-227)) sirve para intercambiar escaneando. El propietario también vende en las ferias y pide poder elegir cartas de su colección y tenerlas delante en Compras y ventas, para apuntar rápido.

**Decisión:**
- `user_items.for_sale` dice lo que se lleva a vender. Es privado (no aparece en el perfil ni en los intercambios, al contrario que `for_trade`) y se guarda en el servidor: se elige en el ordenador y se vende con el móvil. Se marca con la acción en bloque `FOR_SALE` y se quita al salir de la colección.
- El modo se activa en `/ledger` y sigue puesto en ese dispositivo hasta que se quita. Con él, las cartas van lo primero y se esconde lo demás de la cabecera.
- `POST /me/ledger/sales` apunta toda la venta o nada. Exige tener esas copias, usa lo ya apuntado en el cuaderno para saber lo que costaron (o el precio de compra de la colección) y las saca de ella.
- Se puede cobrar un precio por todo: se reparte según lo que vale cada carta, como en una compra conjunta ([ADR-204](#adr-204)).

**Alternativas:** usar una lista de la persona; obligaba a crearla y a recordar cuál es. Reutilizar `for_trade`; es público y significa otra cosa.

**Consecuencias:** necesita conexión. «No se ha vendido» devuelve la venta al cuaderno, pero no a la colección, como con cualquier otra venta.

### ADR-233 · Muchos más libros, con su título en español <a id="adr-233"></a>
**Contexto:** el catálogo de libros se quedaba en mil, los más vistos de la semana, casi todos en inglés.

**Decisión:** Open Library se recorre por lo que la gente ha apuntado para leer: todo lo que tienen al menos 50 personas y, si está publicado en español, al menos 20. Son unos 26.000. De cada libro se guarda su título en español (sale con la web en español) y hasta 40 ISBN, los de España y Latinoamérica primero, para que el escáner encuentre su edición. Cada mes entra lo que se ha puesto de moda.

**Consecuencias:** la primera importación tarda varias horas en segundo plano y se reanuda sola. `JobRunner` tiene tres hilos para que una fuente larga no pare a las demás. Las tareas programadas pasan de uno a cuatro: una larga (comparar duplicados) paraba el resto.

### ADR-234 · Música, con MusicBrainz y ListenBrainz <a id="adr-234"></a>
**Contexto:** el propietario pidió un hobby de música. Una fuente configurable ([ADR-212](#adr-212)) no distingue la edición, que es justo lo que se colecciona: el vinilo, el CD, la reedición.

**Decisión:**
- Hobby `music` con el tipo `ALBUM` y el conector `MUSICBRAINZ`, sin clave. Una petición por disco trae géneros, estilos, sello, país, canciones y sus ediciones. Las ediciones van a `item_editions` (hasta 30, vinilos y casetes primero) y sus códigos de barras a `item_codes`.
- Qué discos traer lo dicen las escuchas de ListenBrainz: los mil más escuchados, los de los artistas más escuchados y los de los artistas de España y Latinoamérica más escuchados.
- MusicBrainz solo enseña los primeros 500 resultados de una búsqueda: los artistas de cada país se piden por la época en que empezaron.
- Solo álbumes y EP. Sin singles, directos sueltos no oficiales ni recopilaciones piratas.

**Consecuencias:** a una petición por segundo, la primera importación dura varias horas. El servidor de MusicBrainz contesta a menudo «ocupado» (503): se espera igual que con un límite. `ImportedItem` acepta `codes` y `editions`, y cualquier conector puede darlos.

### ADR-235 · Posibles duplicados: se compara todo <a id="adr-235"></a>
**Contexto:** los duplicados se buscaban por parecido del título. Salían miles de parejas falsas («Pack 14» y «Pack 10», temporadas, un manga y su novela) y el propietario pidió comparar todo lo posible.

**Decisión:**
- Candidatos: los que se llaman parecido, también en español, o comparten código de barras. `DuplicateEvidence` les pone nota con lo que se sabe de los dos: nombres (título, original, alias), códigos, fecha, cada atributo del tipo, ediciones y etiquetas.
- El mismo nombre admite signos, artículos y una errata. Una palabra o un número de más es otra cosa.
- Vale para cualquier hobby, porque mira de qué clase es cada atributo. Uno de lista abierta (autor, estudio, editorial) distingue más que uno de opciones fijas (géneros). Con consolas que no se cruzan son juegos aparte.
- La portada es el último recurso: solo se comparan las dos imágenes cuando lo demás deja la duda.
- La pantalla dice en qué coinciden y en qué no.

**Consecuencias:** en la copia con 84.000 items, los juegos y DLC pasan de miles de parejas a unas decenas, casi todas reales. Al actualizar se vuelve a comparar todo, menos de media hora en segundo plano. Cambiar el precio o la nota de un item no obliga a compararlo otra vez.

### ADR-236 · El botón central, solo con lo del hobby <a id="adr-236"></a>
**Contexto:** el botón del centro ([ADR-228](#adr-228)) hacía tres cosas según dónde se estuviera, y al elegir juego llevaba a los demás hobbies.

**Decisión:** dentro de un hobby abre siempre su menú rápido: escanear y modo feria si los tiene, luego mi colección, seguimiento, deseos, listas y lanzamientos, y después el resto de sus secciones. Mientras se elige el juego ofrece esos juegos. Los demás hobbies solo salen fuera de los hobbies.

**Consecuencias:** en las cartas, escanear pasa a estar a dos toques; a cambio el botón hace siempre lo mismo.

### ADR-237 · Hobbies que no se ofrecen <a id="adr-237"></a>
**Contexto:** Warhammer, o cualquiera sin importar, salía en el menú y llevaba a pantallas vacías.

**Decisión:** `hobbies.visibility`: `AUTO` (de serie; se ofrece solo si tiene algo publicado), `VISIBLE` y `HIDDEN`. Se elige en Administración → Hobbies → General. Un hobby que no se ofrece sigue en `/me/navigation` con `hidden: true`: no sale en menús, filtros, Explorar ni primeros pasos, pero sus enlaces y lo que alguien ya tuviera siguen funcionando. En la administración salen todos: hay que poder importar lo primero de uno vacío. Archivar es otra cosa: lo apaga.

**Consecuencias:** una lista de hobbies para elegir usa `NavigationService.hobbies`; para buscar el nombre o el color de uno, `nav().hobbies`.

### ADR-238 · Aviso: revisar las fuentes antes de abrir <a id="adr-238"></a>
**Contexto:** varias fuentes son gratis solo sin ánimo de lucro o piden citarlas. Con el servidor en casa no es problema; al abrir la web al público sí.

**Decisión:** la puesta en marcha (`/admin/setup`) lleva un paso imprescindible, «Revisar las fuentes de datos antes de abrir». Queda pendiente hasta que se activa el ajuste `integration.sources-reviewed`. Qué mirar de cada una está en la [guía 09](guias/09-fuentes-de-datos.md).

**Consecuencias:** un conector nuevo se añade a esa guía.

### ADR-239 · Móvil: sin menú de secciones arriba <a id="adr-239"></a>
**Contexto:** dentro de un hobby había dos menús en el móvil: las secciones arriba y el botón central ([ADR-236](#adr-236)) abajo, con lo mismo.

**Decisión:** en el móvil las secciones del hobby solo están en el botón central. Arriba quedan el nombre del hobby y, si lo tiene, el juego con «Cambiar». En el ordenador siguen las pestañas.

**Consecuencias:** una sección nueva del hobby (`menu_items`) sale sola en los dos sitios.

### ADR-240 · El tema claro, siempre que se pida <a id="adr-240"></a>
**Contexto:** con la apariencia «Oscuro intenso», elegir el modo claro no hacía nada.

**Decisión:** `ThemeService` pone la clase `mode-light` al elegir el claro, y «Oscuro intenso» no se aplica con ella.

**Consecuencias:** la apariencia intensa vale para el oscuro y para «Como el sistema».

### ADR-241 · Solo desplazamiento vertical <a id="adr-241"></a>
**Contexto:** varias filas (chips, bloques, tablas) se movían de lado, con una barra a la vista.

**Decisión:** las filas pasan de línea en lugar de desplazarse. Las barras son finas, sin fondo y del color del texto de su tarjeta. Los campos de números no llevan flechas.

**Consecuencias:** una pantalla nueva no lleva desplazamiento horizontal. La excepción son las tablas anchas de administración (`.hc-table-scroll`).

### ADR-242 · Catálogo por fecha de salida <a id="adr-242"></a>
**Contexto:** ordenar por popularidad o valoración enseñaba siempre lo mismo; se quería ver lo mejor de un año o de un mes.

**Decisión:** `GET /items` admite `releasedFrom` y `releasedTo`. En pantalla, `hc-release-when`: siempre, este mes, este año, un año o un mes concretos.

**Consecuencias:** se combina con cualquier orden y filtro.

### ADR-243 · Steam solo cambia el estado <a id="adr-243"></a>
> Cuándo cambia el estado que ya se tenía lo decide el [ADR-382](#adr-382).

**Contexto:** los juegos de Steam entraban en la colección, que es para lo físico.

**Decisión:** un juego de Steam se apunta con `CollectionTransfers.track`: estado, horas y logros, nunca colección. Sustituye en eso a [ADR-133](#adr-133).

**Consecuencias:** lo que ya estaba en la colección no se toca. Al traerlo, sale de la wishlist.

### ADR-244 · Apuntes en el calendario de cada hobby <a id="adr-244"></a>
**Contexto:** el calendario solo enseñaba lanzamientos.

**Decisión:** `calendar_notes`: título, día, hora, notas y aviso (el mismo día, el anterior o una semana antes). Son de un hobby y, si se está en uno, de su juego. Solo los ve su dueño.

**Consecuencias:** «Lanzamientos» pasa a llamarse «Calendario». Entran en la exportación y el borrado de los datos de la persona.

### ADR-245 · Paneles por categoría y secciones dentro de secciones <a id="adr-245"></a>
**Contexto:** en cartas y en anime y manga, un panel del hobby mezclaba todo.

**Decisión:** 
- `dashboards.part`: un panel puede ser de una categoría del hobby (un juego, solo manga). Las categorías las da `ItemCatalog.parts`, y el filtro de los datos, `WidgetScopes`.
- El widget `SECTION` abre una sección; los que van detrás son suyos hasta la siguiente de su nivel o superior. Hay dos niveles. Una sección con hobby o categoría se los da a los widgets que lleva dentro.
- En un panel global se pueden reservar así secciones para cada hobby.

**Consecuencias:** un widget nuevo que lee datos pide su alcance a `WidgetScopes`, no solo el hobby.

### ADR-246 · Ocho juegos de cartas más, con TCGCSV <a id="adr-246"></a>
**Contexto:** faltaban juegos muy jugados, y cada uno tiene su propia web de datos o ninguna.

**Decisión:** 
- Lorcana, Digimon, Star Wars: Unlimited, Riftbound, Dragon Ball Super, Flesh and Blood, Gundam y Union Arena salen de TCGCSV, que publica cada día el catálogo y los precios de TCGplayer, sin clave.
- Un solo conector, `TcgCsvConnector`, y una integración por juego. Lo que cambia de uno a otro está en `TcgCsvGames`.
- Lo que no lleva número (sobres, cajas) no es una carta y no entra.

**Consecuencias:** los precios son de Estados Unidos, en dólares, y se convierten. Con las imágenes copiadas al servidor, unas 43.000 cartas ocupan cerca de 2 GB. El escáner no se ha probado con cartas reales de estos juegos.

### ADR-247 · Cómics y juegos de mesa <a id="adr-247"></a>
**Contexto:** el propietario pidió los dos hobbies.

**Decisión:** 
- Cómics (`OPENLIBRARY_COMICS`): los de Open Library publicados por editoriales de cómics, sin clave.
- Juegos de mesa (`BOARDGAMEGEEK`): BoardGameGeek exige registrar la aplicación y una clave. El orden de los más conocidos sale de Wikidata.

**Consecuencias:** Juegos de mesa no se ofrece ([ADR-237](#adr-237)) hasta que se pegue la clave en Integraciones. La conexión real está sin probar. Obliga a enseñar «Powered by BGG».

### ADR-248 · Ficha de cada copia <a id="adr-248"></a>
**Contexto:** dos copias de la misma carta pueden valer cosas muy distintas: una graduada, otra suelta.

**Decisión:** 
- `item_copies`: empresa, nota, certificado, valor, sitio, notas y hasta seis fotos (`COPY_PHOTO`). Solo la ve su dueño. Es opcional, y no puede haber más fichas que copias.
- El valor de una copia sustituye al precio de mercado en el valor de la colección (`ValuationService.copyValues`).

**Consecuencias:** al quitar el item, o al bajar la cantidad, las fichas que sobran se borran en la tarea diaria (`CopyService.forgetGone`). Al fusionar items, las fichas pasan al que queda.

### ADR-249 · Dónde se guarda <a id="adr-249"></a>
**Contexto:** se apuntaba como dato propio «Ubicación», que no se podía filtrar.

**Decisión:** `user_items.location`, texto libre de hasta 60 caracteres, con sugerencias de los sitios ya usados. Se filtra, se cambia en bloque, se renombra un sitio entero y va en el CSV.

**Consecuencias:** la migración pasa la «Ubicación» que hubiera a la columna nueva.

### ADR-250 · Mazos <a id="adr-250"></a>
**Contexto:** los juegos de cartas no tenían dónde montar un mazo ni ver qué falta.

**Decisión:** 
- `decks` y `deck_cards`, con zonas: mazo, aparte (líder, comandante, Extra Deck…) y banquillo. Es privado.
- Se monta carta a carta o pegando una lista. Las cartas se buscan por número y, si no, por nombre.
- Se tiene una carta si se tiene cualquier impresión suya. De lo que falta se da el coste y se pasa a la wishlist.
- Las reglas de cada juego (mínimo, máximo, copias) avisan, no impiden: `DeckService.RULES`.

**Consecuencias:** un juego nuevo añade su línea en `RULES`. No se comprueba la legalidad de cada formato.

### ADR-251 · Cambios sin conexión <a id="adr-251"></a>
*Cambiado en parte por [ADR-335](#adr-335): ya no hay barra de aviso.*

**Contexto:** en una feria sin cobertura, lo que se apuntaba se perdía con un error.

**Decisión:** 
- Un interceptor guarda en el dispositivo los cambios de colección, progreso y listas que no llegan al servidor (sin red, 502, 503 o 504), y `Outbox` los envía en orden al volver.
- Solo lo que da igual repetir. Sobre lo mismo manda el último cambio.
- Cada persona tiene su cola. Con «ver como» no se guarda nada.
- Lo que el servidor rechace se descarta y se dice.

**Consecuencias:** el error que llega a la pantalla es `saved-for-later`: quien cambia algo al momento no lo deshace si `isSavedForLater`. Si dos dispositivos cambian lo mismo, gana el último que se envía. Crear fichas de copias, mazos o subir fotos sigue necesitando conexión.

### ADR-252 · Copias que arrancan siempre y avisan si faltan <a id="adr-252"></a>
**Contexto:** en el servidor de casa, la copia diaria de la base de datos se quedó parada tras un cierre de Docker y nadie lo supo. Además, con la base de datos caída se guardaba una copia vacía que contaba como la del día y borraba una buena.

**Decisión:**
- Los dos contenedores de copias llevan `restart: always`.
- Si `pg_dump` falla, no se guarda nada y se reintenta al minuto.
- Cada copia buena se apunta en `backup_runs`. `BackupWatch` la mira cada 30 minutos: si pasan más de 26 horas en dos revisiones seguidas, avisa a administración y sale en su resumen.

**Consecuencias:** un servidor sin filas en `backup_runs` (otro tipo de instalación) no avisa. Tras «Detener», si Docker se reinicia, las copias arrancan solas y reintentan sin hacer daño hasta que se inicie el resto.

### ADR-253 · Paneles compactos <a id="adr-253"></a>

> El alto elegido y su versión de una fila los sustituye el [ADR-370](#adr-370).
**Contexto:** petición del propietario: los bloques se veían muy grandes, con mucho espacio en blanco, y casi ninguno dejaba elegir 1 de alto.

**Decisión:**
- Todos los bloques pueden medir una fila (`min_h` 1). Con ese alto, `hc-widget-body` enseña su versión compacta: números en vez de barras, items en línea y la gráfica al lado de la cifra.
- La fila baja de 150 a 124 px. Con dos o más, los items van con la portada grande.
- El contenido llena el bloque; si está vacío, el texto va en el centro.
- Cada bloque lleva su icono y un velo del color de su hobby o del tema.
- En el móvil el bloque mide lo que tiene, sin un mínimo. Cambia en esto el [ADR-196](#adr-196).
- En el editor, el ancho se elige como parte de la fila (¼, ⅓, ½, ⅔, 1).

**Consecuencias:** un bloque nuevo tiene que verse bien con `rows` = 1. Los tamaños ya guardados no cambian.

### ADR-254 · Buscar en Cardmarket por el número <a id="adr-254"></a>
**Contexto:** las fuentes de One Piece no dan el producto de Cardmarket, y se buscaba por el título. «Monkey.D.Luffy (Red Super Alternate Art)» no encuentra nada: allí se llama «Monkey.D.Luffy (OP13-118)».

**Decisión:** en One Piece y Digimon, que imprimen el código entero, se busca por ese código sin el sufijo de la variante (`OP13-118_p3` → `OP13-118`). Si la carta trae `cardmarketId`, manda la ficha.

**Consecuencias:** salen todas las versiones de la carta y la persona elige la suya. Otro juego así se añade a `MarketPrices.BY_NUMBER`.

### ADR-255 · Pulsar un día añade un recordatorio <a id="adr-255"></a>
**Contexto:** petición del propietario. En el calendario había un botón «Apuntar», y pulsar el día solo valía justo en el número.

**Decisión:**
- Se quita el botón. Todo el hueco del día abre el recordatorio con su fecha; lo que hay dentro (lanzamientos y recordatorios) se sigue abriendo al pulsarlo.
- La vista de lista, la del móvil al entrar, lleva encima el mes en pequeño, con una raya en los días con algo.
- La lista del mes en curso empieza por hoy, y lo anterior sale al pedirlo. Antes la pantalla bajaba sola hasta hoy, y el mes habría quedado fuera de la vista.
- En los textos, «apunte» pasa a «recordatorio».

**Consecuencias:** para el teclado y los lectores de pantalla, cada día sigue siendo un botón con su nombre.

### ADR-256 · Un dashboard sigue el juego o la categoría en que se mira <a id="adr-256"></a>
**Contexto:** con un dashboard de todas las cartas puesto en el inicio del hobby, dentro de Pokémon salía el valor de todas. Solo filtraba el creado para un juego ([ADR-245](#adr-245)).

**Decisión:**
- Los datos de un widget admiten `hobby` y `part`: desde dónde se mira. Lo que no dice de qué es se queda en ese sitio (`WidgetScopes.within`). Una sección o un panel que ya es de una categoría, o de otro hobby, no cambia.
- Dentro de un juego se aplica solo, y el título lo dice. En un hobby con categorías que no se eligen al entrar (anime y manga), y fuera del hobby, salen las categorías para elegir (`hc-part-chips`).
- «Gastos y valor» (`/money`) lleva el mismo filtro, y se llega con el del bloque pulsado.

**Consecuencias:** un panel de todos los hobbies puesto en el inicio de uno enseña solo ese. Los logros no se dividen por hobby.

### ADR-257 · Menos cosas a la vista en el móvil y nada vacío sin salida <a id="adr-257"></a>
**Contexto:** repaso de toda la web en móvil y ordenador. Los hobbies ocupaban tres filas cortadas, algunas acciones quedaban bajo la barra y varias pantallas vacías no llevaban a nada.

**Decisión:**
- **Elegir uno de varios** (hobby, juego, tipo) es `hc-pick-one`: chips y, en el móvil, si no caben en una fila, un botón con su lista. Sustituye al tope de tres filas de [ADR-241](#adr-241) en esos casos.
- **Ficha en el móvil:** portada al lado del nombre; las acciones van antes que las etiquetas, de las que salen seis y «+N».
- **Compras y ventas en el móvil:** apuntar compra y venta; lo demás, en un menú.
- **Tarjetas:** la marca de «En tu colección» no sale con los botones rápidos, con los que chocaba: ya lo dicen las copias y la etiqueta.
- **Vacíos:** el mercado sin anuncios propone cosas propias; un juego sin nada enseña sus expansiones y «Escanear»; Noticias lleva al calendario.
- **Vender** filtra por hobby. **Actividad** cuenta por hobby lo mismo que enseña (amistades o lo mío).
- **Estadísticas** ya no repite la gráfica de gasto, que está en `/money`. **Buscar** enseña los items con portada. **Ajustes** en el ordenador lleva un menú lateral con todas sus páginas.

**Consecuencias:** `/marketplace?hobby=` es el filtro, no estar dentro del hobby; dentro solo se está con `/h/:hobby/marketplace`.

### ADR-258 · Recordar el dispositivo 30 días en la verificación en dos pasos <a id="adr-258"></a>
**Contexto:** el equipo y las tiendas tienen la verificación obligatoria ([ADR-093](#adr-093)) y cada inicio de sesión pedía el código, aunque fuera siempre en el mismo ordenador o móvil.

**Decisión:**
- Al escribir el código se puede marcar «Recordar este dispositivo 30 días». En ese navegador o app, los siguientes inicios piden solo la contraseña (o Google); en uno nuevo, siempre el código. La casilla sale marcada en la app y sin marcar en el navegador, que puede ser de otra persona.
- El secreto va en la cookie `hc_trust` (HttpOnly, `Strict`, solo para `/api/v1/auth`) y en la base de datos solo está su hash (`mfa_trusted_devices`). No se usa `hc_device`, que no es un secreto.
- Son 30 días desde que se escribió el código: usarlo no los alarga.
- Varias cuentas pueden recordarse en el mismo navegador. Cada vez que se recuerda una, el secreto cambia para todas y el anterior deja de valer.
- Se olvida al cambiar o restablecer la contraseña, quitar la verificación, suspender o borrar la cuenta y cerrar sus sesiones (una, las demás o todas). Cerrar sesión en el propio dispositivo no lo olvida.
- La sesión abierta así cuenta como verificada: entra en el panel. Desactivar la verificación o generar códigos nuevos sigue pidiendo un código.
- Al volver de Google, la web pregunta con `POST /auth/login/mfa/trusted`: en la app, Google se abre en el navegador del sistema, que no tiene la cookie de la app.

**Consecuencias:** quien tenga el dispositivo y la contraseña entra sin el código durante ese tiempo. Queda apuntado en el historial y se puede olvidar en Ajustes → Seguridad.

### ADR-259 · Barra de desplazamiento propia <a id="adr-259"></a>
**Contexto:** la barra fina de [ADR-241](#adr-241) no se veía en los bloques de los dashboards: pedían `scrollbar-width: thin`, que en Chrome y Edge anula el diseño propio y devuelve la barra del sistema, con flechas.

**Decisión:** una píldora con la chispa de la marca ([ADR-170](#adr-170)), sin carril ni flechas: suave en reposo, y encendida y más gruesa al cogerla. Dentro de un hobby lleva su color. Está en `brand.scss` y vale para toda la app.

**Consecuencias:** ningún componente pone `scrollbar-width` (salvo `none`) ni `scrollbar-color`; lo vigila `e2e/style.spec.ts`. Firefox solo deja cambiar el color, y en el móvil sigue la del sistema, que solo sale al desplazar.

### ADR-260 · Fuentes de noticias recomendadas <a id="adr-260"></a>
**Contexto:** no había fuentes con las que empezar, y dar con la dirección de un feed no es fácil: se probó con la portada de una web, que no lo es.

**Decisión:** `/admin/news-sources` propone fuentes comprobadas de anime, videojuegos y Pokémon, con su sección, y se añaden e importan con un toque. La lista está en `suggested-news.ts`, no en la base de datos: nada se importa hasta que la administración lo pide. Solo entran webs que publican su propio RSS; se descartó una cuyas condiciones prohíben reproducirla sin permiso.

**Consecuencias:** antes de abrir al público hay que revisar las condiciones de uso de cada una.

### ADR-261 · Página de contacto <a id="adr-261"></a>
**Contexto:** quien no consigue entrar no puede usar `/support`, que pide cuenta, y no había un correo al que escribir.

**Decisión:** `/contact`, sin sesión, enseña un correo y un texto que se cambian en `/admin/settings` (`contact.email`, `contact.text`). Nace vacío: el correo de nadie está en el código, y «Puesta en marcha» avisa mientras falte. Se abre en el programa de correo de cada cual (`mailto:`), sin formulario: así no hace falta proteger un envío anónimo. Ajustes gana dos tipos: `EMAIL` y `TEXT_I18N`.

**Consecuencias:** la dirección es pública y puede recibir correo no deseado; conviene una que no sea la personal.

### ADR-262 · Valorar los paneles públicos <a id="adr-262"></a>
**Contexto:** los paneles de otras personas salían por fecha, sin saber cuáles gustan ni poder ver los de alguien en concreto.

**Decisión:**
- Cualquiera con cuenta valora de 1 a 5 un panel público ajeno desde `/d/:id`; un voto por persona, que se puede cambiar o quitar (`dashboard_ratings`).
- `/dashboards` los ordena por valoración (de serie) o por fecha, y los filtra por persona y por hobby.
- El orden acerca la media a 3,5 cuando hay pocos votos, como si hubiera tres más: un único 5 no gana a muchos 4,8. Lo que se enseña es la media real. Sin votos, al final.

**Consecuencias:** un panel que deja de ser público conserva sus votos por si vuelve. Los votos se exportan con los datos de la persona y se borran con su cuenta.

### ADR-263 · Una sola copia de cada panel <a id="adr-263"></a>
**Contexto:** cada pulsación de «Usar este panel» ([ADR-200](#adr-200)) creaba otra copia igual.

**Decisión:** la copia recuerda de cuál viene (`dashboards.copied_from`), con una como mucho por persona, también si se pulsa dos veces a la vez. Pedirla otra vez devuelve la que ya hay, sin contar para el límite de paneles, y la web enseña «Abrir mi copia». Al borrarla se puede volver a usar.

**Consecuencias:** las copias anteriores se reconocen por nombre, hobby y widgets, y se enlaza la última cambiada; las repetidas no se borran solas, porque pueden estar retocadas.

### ADR-264 · Los paneles ajenos, con mis datos <a id="adr-264"></a>
**Contexto:** al abrir el panel de otra persona, lo que su dueño tiene en privado salía bloqueado, y no se veía para qué sirve el panel.

**Decisión:** `/d/:id` se rellena con los datos de quien mira (`mine=true` al pedir cada bloque) y se puede cambiar a los de su dueño, que siguen respetando su privacidad ([ADR-038](#adr-038)). «Guardar en mis dashboards» lo copia sin salir de la pantalla ([ADR-263](#adr-263)).

**Consecuencias:** sin sesión se siguen enseñando los del dueño.

### ADR-265 · Icono de versión nueva <a id="adr-265"></a>
**Contexto:** el aviso de [ADR-226](#adr-226) duraba diez segundos y, si no se pulsaba, la app se recargaba sola al cambiar de pantalla, sin explicar qué pasaba.

**Decisión:** con la versión nueva ya descargada sale un icono parpadeando en la barra de arriba, y ahí sigue hasta que se pulsa (sin parpadeo con el movimiento reducido). Al pulsarlo se ve «Actualizando» a pantalla completa y la app se recarga en la misma página. Si se está guardando algo o hay cartas por reconocer, espera hasta 20 segundos; si no acaba, no recarga y lo dice. Se busca al abrir la app, al volver a ella y cada 5 minutos con ella a la vista. Sustituye al aviso y a la recarga automática de ADR-226.

**Consecuencias:** quien no lo pulse sigue con la versión anterior hasta que vuelva a abrir la app.

### ADR-266 · Avisar de lo que el equipo cambia en una cuenta <a id="adr-266"></a>
**Contexto:** quien recibía Premium, un papel o una función no se enteraba; tampoco los dueños de una tienda verificada o suspendida.

**Decisión:** un solo tipo de aviso, `ACCOUNT_CHANGED`, obligatorio y con correo y push. Lleva la frase entera en los dos idiomas (`change`) y adónde ir (`route`); la escribe `AccountChangeListeners`. Cubre plan dado, alargado, quitado o terminado (`PlanGiven`), funciones, papeles, cuenta suspendida o reactivada desde administración, verificación en dos pasos quitada, sesiones cerradas y tienda revisada (`ShopReviewed`). Lo que se paga lo sigue contando Billing, y una suspensión por un reporte, Moderación: así nadie recibe dos avisos de lo mismo. Las funciones tienen nombre en los dos idiomas (`features.name_i18n`).

**Consecuencias:** a quien ya tenía un plan dado a mano, la V130 se lo cuenta en la bandeja, sin correo. Un cambio nuevo hecho por el equipo en una cuenta tiene que avisar por aquí.

### ADR-267 · «Importar», en el menú principal <a id="adr-267"></a>
**Contexto:** «Traer de otras webs» ([ADR-142](#adr-142)) estaba dentro del menú del avatar y era una lista larga de webs de todos los hobbies, sin explicar qué se trae.

**Decisión:** se llama «Importar» y está en el menú principal. Se elige el hobby, después de dónde vienen los datos (web o app, fichero, hoja de cálculo o cámara), y se cuenta qué se trae y qué hace falta antes de seguir. Lo elegido va en la dirección (`?hobby=`, `?from=`).

**Consecuencias:** una fuente nueva sigue saliendo sola si es un `MemberListReader`; un formato de fichero nuevo necesita además sus textos en `importHub.about`.

### ADR-268 · Noticias en bloques <a id="adr-268"></a>
**Contexto:** la lista de noticias ocupaba media pantalla en ordenador, repetía la etiqueta de cada carta con el mismo nombre, y en los dashboards los títulos se cortaban.

**Decisión:** cada noticia es un bloque con la imagen arriba y se ponen tantas columnas como quepan. El título no se corta nunca. Hay una etiqueta por nombre: si son varios items, lleva a buscarlos en el catálogo, y quitarla los quita todos.

**Consecuencias:** en un widget bajo caben menos noticias y se desplaza dentro.

### ADR-269 · El tema manda sobre el color principal <a id="adr-269"></a>
**Contexto:** Retro, Pastel y Oscuro intenso ([ADR-098](#adr-098)) cambian los fondos, pero el color principal elegido se cargaba después con la misma prioridad y los volvía a poner: solo se veían con el azul. Lo mismo pasaba con el contraste alto y el daltonismo.

**Decisión:** los colores principales van con `:where()`, así que pesan como el tema base y cualquier otra preferencia manda sobre ellos.

**Consecuencias:** las pruebas de accesibilidad repasan esos temas también con naranja y violeta.

### ADR-270 · El mercado se filtra con submenús <a id="adr-270"></a>
**Contexto:** fuera de un hobby, el mercado dejaba elegir «Juegos de cartas» pero no el juego: salían mezcladas las cartas de todos.

**Decisión:** un botón dice qué se mira («Juegos de cartas › Pokémon») y abre los hobbies; los que se dividen llevan un submenú con sus secciones ([ADR-124](#adr-124)) o, si no las tienen, con los tipos que tengan anuncios. Cada opción lleva su número. Las facetas del mercado traen `parts` para contarlas, sin los filtros de hobby, sección ni tipo.

**Consecuencias:** en las cartas siempre hay un juego elegido, también desde el mercado general.

### ADR-271 · Comunidades, sin una tarjeta por hobby vacío <a id="adr-271"></a>
**Contexto:** `/communities` enseñaba una tarjeta por cada hobby y juego sin comunidad ([ADR-176](#adr-176)). Con tantos hobbies, dos docenas de tarjetas vacías tapaban las que había.

**Decisión:** salen las que existen y una sola tarjeta para abrir otra, en la que se elige de qué va. Dentro de un hobby siguen las ideas para empezar.

**Consecuencias:** cambia esa parte de ADR-176.

### ADR-272 · Menos trabajo de fondo para el servidor <a id="adr-272"></a>
**Contexto:** revisados los registros del servidor en marcha. Lo que escriben los contenedores es poco (menos de 0,5 MB al día entre todos) y Docker ya lo recorta solo. Lo que sobraba era otra cosa: dos trabajos (duplicados y huellas de cartas) recorrían las 144.000 fichas cada 2 minutos aunque nada hubiera cambiado; una importación lanzada por una persona dejaba una línea de auditoría por ficha (68.000 de 78.700) y dos eventos guardados, y cada pestaña abierta preguntaba por mensajes nuevos cada minuto, además de recibirlos en directo.

**Decisión:** `CatalogPulse` mira el contador de cambios de la tabla y, si es el mismo, esos trabajos no hacen nada. Importar una ficha ya no publica `ItemPublished`: solo lo escuchaban la auditoría y los avisos de propuestas. El recuento de mensajes se repite cada 5 minutos, como el de avisos.

**Consecuencias:** la auditoría guarda lo que hacen las personas (quién lanza la importación, no cada ficha); amplía [ADR-202](#adr-202). Las líneas antiguas no se borran. Un trabajo nuevo que recorra el catálogo entero usa `CatalogPulse`.

### ADR-273 · La burbuja de avisos, siempre al día <a id="adr-273"></a>
**Contexto:** revisados todos los tipos de aviso. Todos pasan por `NotificationListeners.notify`, que mueve la burbuja, pero fallaba en tres casos: con dos avisos a la vez cada uno contaba sin ver el otro; en un móvil que se suspende la conexión queda muerta sin decirlo, y la burbuja se congelaba; y al leer un chat su aviso seguía contando en la campana.

**Decisión:** el número se cuenta al entregarlo, ya confirmado, y solo si la persona está conectada. La web da por muerta una conexión que lleva 60 segundos callada (el servidor da señales cada 25) y abre otra, también al volver a la app. Abrir un hilo publica `InboxThreadRead`, que marca leídos sus avisos y lo dice a las demás pestañas.

**Consecuencias:** `BellTests` recorre todos los tipos: uno nuevo queda probado solo. Una fuente nueva de la bandeja añade su clave a `NotificationStore.markThreadRead`.

### ADR-274 · Las noticias del dashboard, como una portada <a id="adr-274"></a>
**Contexto:** en los dashboards todas las noticias eran bloques pequeños iguales ([ADR-268](#adr-268)): nada destacaba y no se distinguía de las demás rejillas.

**Decisión:** la última va a lo grande, con el titular sobre su imagen, y las demás son titulares con miniatura, fuente y hace cuánto. Con sitio (520 px del propio bloque) van en dos columnas; si no, una debajo de otra. Los titulares siguen saliendo enteros. Sin imagen, o si la fuente ya no la da, un fondo con el color del tema.

**Consecuencias:** cambia el dibujo del widget de ADR-268; la página de noticias sigue en bloques.

### ADR-275 · La página de noticias, también como una portada <a id="adr-275"></a>
**Contexto:** la página de noticias seguía en bloques iguales ([ADR-268](#adr-268)) mientras los dashboards ya enseñaban una portada ([ADR-274](#adr-274)).

**Decisión:** `hc-news-card` tiene dos formas: `lead`, a lo grande con el titular sobre su imagen, y la normal, un titular con miniatura, resumen y etiquetas. En la página, la primera es la portada: ocupa dos de tres columnas (una de dos si hay menos sitio) y los titulares van a su lado y debajo. En el móvil, todo en una columna.

**Consecuencias:** sustituye el dibujo en bloques de ADR-268. Resumir, relacionar y ocultar siguen en las dos formas; la forma `compact` de la ficha no cambia.

### ADR-276 · Un lado del intercambio puede ser solo dinero <a id="adr-276"></a>
**Contexto:** un intercambio exigía cartas en los dos lados ([ADR-203](#adr-203)) y las ventas se registraban de una en una. Fuera del modo feria de la colección ([ADR-232](#adr-232)) no se podían vender varias cosas por un importe.

**Decisión:** cada lado necesita cosas o dinero. Con un lado solo de dinero es una venta o una compra, y así se muestra en la lista. En las cuentas, el dinero se reparte según lo que vale cada cosa, y lo que no tiene precio cuenta como la media de lo demás; por eso aquí no hacen falta todos los precios. Una compra guarda lo pagado, no lo que vale, también en la colección. Ventas y compras cuentan en las cuentas salvo que se desmarque. «Venta conjunta» en Compras y ventas abre la misma ventana sin el lado que se recibe; sin poner lo cobrado, es la suma de los precios.

**Consecuencias:** no hay tablas ni endpoints nuevos. 400 `ledger-trade-sides` solo si a un lado le falta todo o el dinero va en el lado equivocado.

### ADR-277 · Primero el hobby y el juego, y el modo feria sin abrir la cámara <a id="adr-277"></a>
**Contexto:** al registrar un intercambio o una compra el buscador miraba en todo el catálogo y mezclaba cartas, juegos y series. Y en el móvil, entrar en el modo feria encendía la cámara a pantalla completa ([ADR-226](#adr-226)) sin haber visto la mesa.

**Decisión:**
- Las ventanas de registrar llevan `hc-ledger-scope`: el hobby y, si se divide, el juego. Hasta elegirlos no se busca. Sale puesto el de la pantalla de la que se viene o el último usado en ese dispositivo. Se puede cambiar entre una cosa y la siguiente, y cada una guarda su hobby. En el registro de una sola cosa se puede escribir sin elegir, pero no salen sugerencias.
- El modo feria busca solo en su juego, y entra siempre en la mesa: la cámara se enciende con «Escanear cartas».

**Consecuencias:** `hc-card-camera` tiene `autoOpen`; la pantalla de escanear la sigue abriendo sola.

### ADR-278 · El menú del botón central, en semicírculo <a id="adr-278"></a>
**Contexto:** el botón del centro de la barra del móvil ([ADR-236](#adr-236)) se llamaba «Rápido», que no decía nada, y su menú era una cuadrícula que lo tapaba.

**Decisión:** el botón no lleva nombre a la vista (sí para los lectores de pantalla: «Menú de Videojuegos»). Sus entradas salen de él en semicírculos, con lo primero en el arco más cercano al dedo. Mientras está abierto se apaga lo de detrás, y el botón sigue a la vista convertido en una cruz para cerrar. Vale igual dentro y fuera de un hobby. El reparto lo calcula `fanLayout` con el ancho de la pantalla: ninguna entrada se pisa, se sale ni toca la barra.

**Consecuencias:** es un `cdkMenu`, no un `mat-menu`, que no se puede centrar en su botón; conserva las flechas y Escape. Se quita `hc-grid-menu`. Las entradas no cambian.

### ADR-279 · Sincronizar los items a mano, todo otra vez si hace falta <a id="adr-279"></a>
**Contexto:** cada fuente sincroniza a su hora ([ADR-043](#adr-043)) y se podía adelantar, pero de una en una y solo lo que la fuente decía que había cambiado. Volver a traer lo ya importado solo lo hacía una migración ([ADR-138](#adr-138)).

**Decisión:** «Sincronizar items», en `/admin/integrations`, lo lanza en todas las fuentes activas del hobby que se está viendo, y ofrece traer lo que ha cambiado o volver a traer todo. Cada fuente tiene también «Volver a traer todo». Es una sincronización incremental con `all: true`: borra las huellas y la fecha, como haría una migración, y por eso un reinicio no la pierde ([ADR-174](#adr-174)). Al detenerla a mano se le devuelve la fecha de antes, para que el programador no la relance.

**Consecuencias:** las fuentes que ya estaban importando siguen con lo suyo. Volver a traer todo pide confirmación con el número de items.

### ADR-280 · Fuentes recomendadas para todos los hobbies <a id="adr-280"></a>
**Contexto:** las recomendadas ([ADR-260](#adr-260)) eran ocho, de anime, videojuegos y Pokémon.

**Decisión:** son 54, de todos los hobbies menos música. Solo entran las que contestan a un lector normal y han publicado en las últimas semanas; se prefieren las que están en español. Fuera las que rechazan lectores automáticos, como Warhammer Community. La lista enseña ocho y el resto al pedirlas.

**Consecuencias:** siguen siendo sugerencias: no se importa nada hasta añadirlas. Sus condiciones de uso se revisan antes de abrir al público ([ADR-238](#adr-238)).

### ADR-281 · Los cambios se ven al momento y se guardan por detrás <a id="adr-281"></a>
**Contexto:** con mala red, cambiar las copias de algo de la colección apagaba todos los botones de su ficha, o de su set entero, hasta que contestaba el servidor.

**Decisión:** la ficha, los sets y los botones rápidos enseñan el cambio al pulsar y no apagan nada. En la ficha, lo que se cambia mientras se está enviando otra cosa se junta y sale en un solo envío detrás. En lo demás, `inOrder` manda los cambios de un mismo item de uno en uno y en orden. Si uno falla, vuelve a lo último que confirmó el servidor y se avisa. Marcar muchas cartas de golpe sí espera.

**Consecuencias:** la ficha guarda lo confirmado aparte de lo que se ve. Tras guardar ya no se vuelven a pedir las marcas de toda la colección: se ponen con `MyItems.apply`. Sin conexión sigue valiendo [ADR-251](#adr-251).

### ADR-282 · Primero lo guardado, y descargar menos <a id="adr-282"></a>
**Contexto:** cada pantalla esperaba a la sesión, a la cuenta, al menú y a sus datos, uno detrás de otro. La fuente de iconos pesaba más de 1 MB para usar unos 500. Y Caddy no guardaba el código en el navegador: su regla esperaba un punto delante de la huella del fichero, y Angular pone un guion.

**Decisión:**
- `SavedCopies` guarda en el dispositivo la última respuesta de lo que se ve al abrir: la cuenta, el menú, los dashboards, el inicio del hobby, la colección, los sets y la ficha. Si el servidor tarda más de 400 ms, o la red ya iba lenta, se enseña esa y se cambia al llegar la nueva si es distinta. Se borra al cerrar sesión. Si el servidor niega algo, no se enseña.
- `NetworkQuality` sabe si la red va lenta por lo que tardan las propias lecturas. Entonces esperan los avisos, los anuncios y lo de otras personas.
- Los datos de un hobby que se piden varias veces seguidas se piden una (`shareReadsInterceptor`).
- La fuente de iconos lleva solo los que usa la web (`npm run icons`; el CI lo comprueba). Si en administración se elige otro, se descarga la completa.
- El service worker ya no baja por adelantado el panel de administración, guarda las portadas 30 días y con mala red espera dos minutos para empezar.
- La regla de Caddy reconoce los nombres de Angular: el código se guarda un año.

**Consecuencias:** con mala red se puede ver un momento un dato anterior. Un icono nuevo en el código exige `npm run icons`.

### ADR-283 · Ahorro de datos <a id="adr-283"></a>
**Contexto:** las fotos de las noticias vienen de otras webs, a tamaño original, y las animaciones cuestan en móviles modestos.

**Decisión:** Ajustes → Apariencia tiene «Ahorro de datos»: automático, siempre o nunca. En automático se enciende con la red lenta o si el navegador ya pide ahorrar. Quita las fotos de las noticias y las animaciones. Es de cada dispositivo, no de la cuenta, porque depende de la red que use.

**Consecuencias:** se guarda en el navegador. Las portadas siguen saliendo: ya van en miniatura.

### ADR-284 · Los sets envían el total, y cerrar la web no pierde cambios <a id="adr-284"></a>
**Contexto:** con [ADR-281](#adr-281) cada pulsación en las copias de un set era una petición, y con mala red hacían cola. Esa cola solo estaba en memoria: al cerrar la web se perdía lo que no hubiera salido.

**Decisión:** en los sets se espera medio segundo a que se deje de pulsar y se envía solo el total, como en los botones rápidos. Lo que se pulse mientras viaja un envío sale junto en el siguiente. Cada cambio se apunta en el dispositivo (`keepUnsent`) hasta que se sabe qué ha pasado con él. Al volver a abrir, la cola de [ADR-251](#adr-251) recoge lo que dejaron las pestañas que ya no están y lo envía; lo que se esté viendo se vuelve a pedir. Cada pestaña abierta tiene un cerrojo del navegador, y así ninguna toca lo de otra.

**Consecuencias:** se envía como quedó, aunque mientras tanto se haya cambiado desde otro dispositivo, igual que lo hecho sin conexión. No se apunta nada viendo la web como otra persona. Marcar muchas cartas de golpe no se apunta: es una sola petición que sale al momento.

### ADR-285 · Imágenes pequeñas y en JPEG <a id="adr-285"></a>
**Contexto:** la miniatura de una imagen PNG se guardaba en PNG y pesaba unos 435 KB; las de JPEG, unos 44. Casi todas las PNG son cartas con las esquinas redondeadas: solo un 0,2 % es transparente. Además, para un avatar de 40 px o la portada de una fila se descargaba la misma miniatura de 480 px que en una rejilla. La pantalla de elegir juego pesaba 2,9 MB.

**Decisión:**
- Las copias reducidas salen en JPEG, y las esquinas transparentes toman el color del borde. Solo sigue en PNG lo que tiene más de un 2 % transparente, como un logotipo.
- Hay una imagen más, la pequeña (320 px, `?size=small`), para lo que se pinta a menos de unos 110 px de ancho. En el frontend, `smallImage`.
- Las de una imagen nueva se hacen al subirla. Las de las que ya había, la primera vez que alguien la ve, por detrás; mientras, se sirve la miniatura. Las PNG se rehacen además por la noche, 1.000 cada vez.

**Consecuencias:** la miniatura rehecha se guarda con el mismo nombre, aunque acabe en `.png`, para que las direcciones que ya tiene el navegador sigan valiendo; el tipo lo dice el almacén. WebP sigue sin copias: Java no lo abre.

### ADR-286 · Recordar los filtros y los totales grandes <a id="adr-286"></a>
**Contexto:** el catálogo cuenta en cada visita todo lo que cumple la búsqueda y cuántos hay con cada valor: en Pokémon recorre 21.000 cartas y tarda 0,4 s. Y la pantalla lo pedía dos veces: al saber el tipo y otra al llegar los recuentos por tipo.

**Decisión:** la pantalla busca en cuanto sabe el tipo, una vez. En el servidor, `ItemSearch` recuerda 10 minutos (`CATALOG_SEARCH_MEMORY`) los totales, los filtros y los límites de las búsquedas públicas sin texto con 1.000 resultados o más, con la `ShortMemory` de [ADR-208](#adr-208). Lo pequeño se cuenta siempre: es barato y una ficha más se nota. La lista de items nunca se recuerda.

**Consecuencias:** en una búsqueda grande, el número entre paréntesis puede tardar 10 minutos en contar una ficha nueva, aunque la ficha sale al momento. En desarrollo y en los E2E no se recuerda nada.

### ADR-287 · Memoria de PostgreSQL en el despliegue <a id="adr-287"></a>
**Contexto:** con 20 personas pidiendo filtros a la vez, 32 de 80 peticiones daban error 500: «could not resize shared memory segment». PostgreSQL reparte una consulta grande entre varios procesos, que se pasan los datos por `/dev/shm`, y Docker solo le da 64 MB. Además usaba los 128 MB de caché que trae de fábrica para una base de 1 GB.

**Decisión:** `shm_size: 512mb` y `shared_buffers=512MB` (`POSTGRES_SHARED_BUFFERS`), también en el entorno de desarrollo para que se parezca.

**Consecuencias:** comprobado con dos PostgreSQL iguales salvo en esto: con 20 consultas a la vez, el de antes falla y el nuevo no. Al actualizar, la base de datos se reinicia una vez. En un servidor con menos de 2 GB hay que bajar `POSTGRES_SHARED_BUFFERS`.

### ADR-288 · En el inicio solo se ve el dashboard <a id="adr-288"></a>

- **Contexto:** con varios dashboards, el inicio empezaba con un selector de hobby, una fila de pestañas, tres iconos y la categoría: en el móvil, media pantalla de controles antes del contenido.
- **Decisión:** al lado del saludo va solo el nombre del dashboard, que abre un menú: los demás (agrupados por hobby), la categoría, qué ver en el inicio (fijar o rotar), editar y «Mis dashboards». Sustituye al filtro por hobby de ADR-183 y a las pestañas de ADR-067. En la página de un hobby, elegir y editar su dashboard van también en un solo botón.
- **Consecuencias:** `hc-dashboard-view` acepta `[chips]="false"` y `[(picked)]` para que la categoría la lleve quien lo contiene. Rotar pasa por todos los dashboards, no solo por los de un hobby. Dentro de un hobby, el resumen de colección no cuenta hobbies, ni un seguimiento que esté a cero.

### ADR-289 · Noticias en el móvil y un solo botón de opciones <a id="adr-289"></a>

- **Contexto:** en el móvil el titular tapaba la foto de portada, el botón de ocultar tapaba las miniaturas y «Relacionar con un item» se repetía en cada noticia.
- **Decisión:** en el móvil, foto entera (16:9) y debajo el titular; las demás, titular y foto cuadrada, sin resumen, y una de cada cinco vuelve a salir a lo grande. En cualquier tamaño, lo que se puede hacer con una noticia (compartir, resumir con IA, relacionar, quitar relación, ocultar) va en un menú; las etiquetas son solo enlaces. La fecha es relativa y la completa sale al pasar por encima.
- **Consecuencias:** cambia lo decidido en ADR-275 para el móvil; en ordenador la portada sigue igual.

### ADR-290 · Web comprimida al construir la imagen <a id="adr-290"></a>

- **Decisión:** `scripts/compress.mjs` deja un `.br` al lado de cada fichero de texto al construir la imagen, y Caddy lo entrega con `precompressed br`. El fichero principal pasa de 259 a 204 KB. Lo demás sigue con `encode`.
- **Además:** qué items nombra una noticia se busca por frases con el índice `items_title_words_idx`, no recorriendo el catálogo (de 49 a 6 ms por noticia, con el mismo resultado). Un título de más de 15 palabras ya no se encuentra así.

### ADR-291 · Campos y botones propios, que no se aplastan <a id="adr-291"></a>

- **Contexto:** en una fila apretada, Material encoge un botón hasta 64 px y el icono y el texto se salían del borde (Steam, en un Pixel 8 Pro). Además, los campos con el nombre cortando el contorno y los botones de contorno son los de cualquier web con Material.
- **Decisión:**
  - Un botón con texto nunca mide menos que su texto: si no cabe en la fila, baja a la siguiente, y si no cabe en una fila entera, crece de alto.
  - Campos (`appearance: 'fill'` por defecto) y botones secundarios comparten material, `--hc-piece`: una pieza maciza y opaca. El campo lleva su nombre dentro y, al escribir, la barrita de los títulos lo recorre por abajo. En el botón, el color lo lleva el icono.
  - En la ficha, en el móvil, el seguimiento va a lo ancho y las fechas de dos en dos.
- **Consecuencias:** los campos miden 52 px de alto (antes 48). `e2e/mobile.spec.ts` falla si el icono o el texto de un botón se salen de él.

### ADR-292 · Ver la web como un usuario <a id="adr-292"></a>

- **Contexto:** quien administra ve siempre botones y avisos que los demás no tienen, y no sabe cómo queda su web para ellos.
- **Decisión:** «Ver como usuario» en el menú del avatar, solo para el equipo. La web envía `X-View-As: user` y el servidor quita los permisos del equipo a esa petición (`ViewAsUserFilter`), así que menús, botones y respuestas son los de cualquiera. Se vuelve desde el mismo sitio. Es de cada dispositivo.
- **Consecuencias:** la cabecera solo quita permisos: no sirve para tener más. Sigue siendo la cuenta de uno, con su plan; para ver la de otra persona está [ADR-089](#adr-089).

### ADR-293 · Cuándo se empezó un juego de Steam <a id="adr-293"></a>

- **Contexto:** Steam solo dice cuándo se jugó por última vez, no la primera.
- **Decisión:** el inicio es la fecha más antigua entre el primer logro y la primera sesión apuntada aquí. La sesión solo vale si se ha visto todo lo jugado: en un juego que ya traía horas, no es la primera. El fin es el último logro, si los tiene todos. Se ponen en cada sincronización y al poner estados (`CollectionTransfers.fillDates`), solo donde no hay fecha y nunca en lo pendiente.
- **Consecuencias:** un juego antiguo sin logros se queda sin fecha de inicio, en vez de con una inventada.

### ADR-294 · Qué número de versión sube <a id="adr-294"></a>

- **Decisión** del propietario: un cambio grande sube el número del medio (`0.29.0`, `0.30.0`) y uno pequeño, el último (`0.29.1`). La `1.0.0` queda para el lanzamiento público. Sustituye a «la Fase N es la 0.N.0» de [ADR-060](#adr-060).

### ADR-295 · Vender, comprar y tradear con porcentaje <a id="adr-295"></a>

- **Contexto:** quien vende piensa en «al 80 %», no en euros, y para apuntar una venta había que salir de donde estaba y rellenar un formulario largo.
- **Decisión:**
  - Al comprar, vender o cambiar se guarda lo que valía ese día (`buy_value_cents`, `sell_value_cents`), en el idioma de la carta. No cambia aunque cambie el precio. Sin precio en el catálogo, vale lo que escriba la persona.
  - El porcentaje es lo pagado entre lo que valía. En un intercambio, lo que se pone (cosas y dinero, menos el dinero de vuelta) entre lo que se recibe. En los totales solo cuenta lo que tiene valor conocido.
  - `hc-deal-price` es el precio con su porcentaje: se escribe cualquiera de los dos o se toca 100, 90, 80 o 70, y se recuerda el último. `hc-deal-balance` pone el dinero que falta para que un intercambio salga a ese porcentaje.
  - «Vender» abre la misma ventana corta (`openSellDialog`) en la tarjeta, en la ficha y con varias elegidas en la colección. Fecha, gastos y nota quedan en «Más datos».
  - Vender algo de la colección sin decir lo que costó gasta la compra que ya estaba apuntada, en vez de apuntar otra.
- **Consecuencias:** lo apuntado antes no tiene porcentaje, salvo las compras y ventas conjuntas, que ya guardaban el valor de cada cosa.

### ADR-296 · Idioma y edición, a la vista <a id="adr-296"></a>

- **Contexto:** elegir idioma o edición pedía abrir una lista, buscar y guardar, y en las cartas la edición sobraba: cada impresión ya es otra ficha.
- **Decisión:** los idiomas (`hc-language-chips`) y las ediciones son botones a la vista, que se guardan al tocarlos. Las copias se cambian con − y + en la ficha. Añadir una edición pide el nombre y deja lo demás opcional. En las cartas, la edición solo sale si ya hay alguna.

### ADR-297 · Siempre un hobby elegido; «todos», solo en Inicio <a id="adr-297"></a>

- **Contexto:** ADR-192 quitó «todos» de casi todas las pantallas, pero seguía en compras y ventas, intercambios, gastos, retos, comunidades, dashboards, estadísticas y «Tu año».
- **Decisión** del propietario: ninguna pantalla mezcla hobbies salvo Inicio. Todas usan `hobbyFilter`. Se empieza por el último que se miró y, si no lo hay, por el que tiene algo.
  - Lo que no es de ningún hobby (una funda, un reto antiguo) está en «General», que solo sale si lo hay.
  - En `/dashboards` se elige entre Inicio y un hobby, y vale para los propios, los compartidos y el que se cree.
  - Al apuntar algo de otro hobby se pasa a ese, para que se vea.
- **Consecuencias:** los retos nuevos son siempre de un hobby. Los logros siguen siendo de toda la cuenta. En la administración, una regla puede valer para todos los hobbies: es una configuración, no una lista.

### ADR-298 · Los campos, un hueco donde se escribe <a id="adr-298"></a>

- **Contexto:** los campos llevaban el mismo material que los botones secundarios (ADR-291): no se distinguían, y en el móvil la barrita de abajo se quedaba puesta en el último tocado. Además, con un botón en la misma caja perdían su margen y quedaban pegados.
- **Decisión:** un campo es un hueco más hondo que su tarjeta (`--hc-well`, `--hc-well-edge`), con el nombre dentro, y al escribir se enciende un marco de 2 px con la chispa. El «pasar por encima» solo existe con ratón. Los textos largos crecen solos. Entre campos hay 16 px; solo un `<button>` en la misma caja la convierte en barra, no un enlace de «volver».
- **Consecuencias:** los botones sobresalen y los campos se hunden. Una pieza nueva que se escribe usa `--hc-well`; una que se pulsa, `--hc-piece`. Una barra que se arrastra es `.hc-range`.

### ADR-299 · Reseñar y seguir, de un toque <a id="adr-299"></a>

- **Contexto:** la reseña abría siempre un formulario entero, aunque la mayoría solo pone nota. El seguimiento pedía abrir una lista, y las fechas eran casillas con «dd/mm/aaaa».
- **Decisión:** primero la nota ([ADR-302](#adr-302)); al elegirla salen el texto (opcional) y «Poner un título». Sin reseñas no se enseña una media vacía,. El seguimiento son botones a la vista (tocar el puesto lo quita), el progreso se arrastra y las fechas son `hc-date-pill`.

### ADR-300 · Un solo modo feria <a id="adr-300"></a>

- **Contexto:** había dos: el de cambiar ([ADR-227](#adr-227)) y el de vender ([ADR-232](#adr-232)). En una feria se hacen las dos cosas y no se sabe de antemano cuál.
- **Decisión** del propietario: una sola mesa, `/h/:hobby/fair`. Se pone lo que se da, lo que se recibe o ambas cosas; con un lado vacío, lo que falta es dinero, y así se registra una venta, una compra o un intercambio. «De mi colección» (`fair-mine.ts`) suma copias tocándolas, con lo puesto a la venta primero. En el móvil se ve un lado cada vez. Vale para cualquier hobby; escanear, solo donde hay cartas. Sustituye a ADR-232.
- **Consecuencias:** desaparece `?fair=1` de compras y ventas; el botón de allí lleva a la feria del hobby que se mira. El dinero escrito en un lado que ya no se ve no cuenta.

### ADR-301 · La campanita, también en el calendario <a id="adr-301"></a>

- **Contexto:** «Avísame cuando salga» solo servía el día del aviso: hasta entonces no se veía en ningún sitio qué se estaba esperando.
- **Decisión:** el calendario del hobby enseña arriba «Pendientes de salir», de cualquier mes, con los días que faltan y cómo quitarlo; y en su día sale marcado y el primero. Se pide aparte (`GET /me/hobbies/{hobby}/calendar/reminders`), así que no depende del límite del mes. Al poner la campanita, el aviso ofrece ir a verlo.
- **Consecuencias:** es el calendario de HobbyCenter, no el del teléfono.

### ADR-302 · Las notas, con estrellas <a id="adr-302"></a>

- **Contexto:** las notas se ponían y se enseñaban con números del 1 al 10, y elegir una entre diez casillas resultaba raro.
- **Decisión** del propietario: cinco estrellas con medias en toda la web, con `hc-rating` (`shared/star-rating.ts`): se tocan, se desliza el dedo o se usa el teclado. Vale para la reseña, la puntuación propia, los episodios, las tarjetas, el perfil, «Tu año» y la actividad (`shared.text.Stars` en el servidor).
- **Consecuencias:** la API, la base de datos, las importaciones y las exportaciones siguen de 1 a 10 (4 estrellas = 8), así que no se pierde ninguna nota. En pantalla, un número de nota pasa siempre por `outOf5`. La nota de la fuente sigue sobre 100, para no confundirla.

### ADR-303 · El progreso sale de lo que se puede contar <a id="adr-303"></a>

- **Contexto:** en los juegos, las películas o los sets el progreso era un porcentaje puesto a ojo.
- **Decisión** del propietario: en los juegos, los logros; en series y anime, los episodios; en el manga, capítulos y tomos; en libros y cómics, la página. Donde no hay nada que contar, no sale.
  - Los logros los pone Steam con `CollectionTransfers.achieved` en `user_items.progress` (`achievements`, `achievementsTotal` y su `percent`): al actualizar la cuenta, al añadir y al empezar a seguir un juego. La persona no puede cambiarlos (`ProgressRules.keepAchievements`).
  - Las páginas son una unidad de `config.progress` con `"parts": false`: no se votan ni se suman de una en una, y solo salen si se sabe cuántas tiene el libro.
- **Consecuencias:** los porcentajes puestos a mano se conservan en la base de datos, pero no se enseñan. Un juego que no está en Steam no tiene progreso; otra plataforma con logros solo tiene que llamar a `achieved`. Desaparece la barra que se arrastraba.

### ADR-304 · Reseñas como en Amazon <a id="adr-304"></a>

- **Contexto:** en el móvil, el reparto de estrellas salía roto (un texto para lectores de pantalla usaba una clase que no existe y se veía) y el campo de responder se cortaba.
- **Decisión** del propietario: el estilo de Amazon. La media con sus estrellas («4,3 de 5»), una fila por estrella con su barra y su porcentaje, y cada reseña con quién la escribe, la nota, el título, la fecha y sus acciones en una línea. Tocar una fila deja solo esas reseñas (`GET /items/{id}/reviews?stars=`; las medias cuentan en la de arriba).
- **Consecuencias:** las respuestas van con la cara de cada persona y el campo ocupa todo el ancho, con el botón de enviar dentro. Lo que solo es para lectores de pantalla lleva `cdk-visually-hidden`.

### ADR-305 · Miles de personas a la vez <a id="adr-305"></a>

- **Contexto:** se probó con 10.000 cuentas, 120.000 items y 1,8 millones de cosas guardadas. Con 1.000 personas a la vez, abrir una pantalla tardaba de media 1,5 s y a veces más de 20. La causa no eran consultas lentas, sino hacer cola: cada menú, tipo o ajuste ya recordado cogía igualmente una conexión con la base de datos, y una colección grande hacía más de 2.000 consultas para sus expansiones.
- **Decisión:**
  - La conexión se coge al hacer la primera consulta (`spring.datasource.connection-fetch: lazy`, `DB_CONNECTION_FETCH`): lo que sale de una caché no gasta ninguna.
  - Nada se consulta de una en una: las expansiones, los dashboards públicos y los tipos se piden juntos.
  - Lo que es igual para todos se recuerda un momento con `shared.cache.ShortMemory` (antes, solo de `content`): la primera página del catálogo, el calendario del mes, lo más coleccionado y las webs de las que importar.
- **Consecuencias:** resultados en la [bitácora](09-bitacora-fases.md). Un item recién publicado puede tardar hasta un minuto en salir en la primera página del catálogo o en el calendario. Lo de cada persona nunca se recuerda. Buscar una palabra que aparece en miles de títulos sigue siendo lo más caro.

### ADR-306 · Menos cosas en cada pantalla <a id="adr-306"></a>

- **Contexto:** a quien llegaba nuevo se le enseñaban cajas vacías, filtros sin nada que filtrar y el mismo botón en varios sitios.
- **Decisión** del propietario: pulir lo que hay, sin funciones nuevas.
  - Lo que se usa de tarde en tarde va en un menú «⋮» con su nombre, no en un botón de la cabecera ni en un dibujo suelto: «Proponer algo que falta» en el catálogo; «Importar» y «Personalizar» en el inicio del hobby.
  - Una pantalla vacía enseña solo qué hacer: ni cifras a cero, ni buscador, ni filtros. El Inicio sin hobbies es solo «Empieza por tus hobbies».
  - La barra de guardar sale cuando hay algo que guardar. Las preferencias se guardan solas.
  - Una palabra para cada cosa: «lista de deseos» (no «wishlist») y «dashboard» (no «panel», que es el de administración).
- **Consecuencias:** en el catálogo, desde el móvil, las cartas empiezan bastante más arriba; escanear está en el botón grande de abajo.

### ADR-307 · Cada cosa se dice una vez <a id="adr-307"></a>

- **Contexto:** muchas pantallas decían lo mismo en el título, en la frase de debajo y en el estado vacío; las cuatro ideas de Comunidades repetían «Abrir la primera». En Ajustes, unas páginas se guardaban solas y otras no, y en el móvil «Mis datos» no cabía en las pestañas.
- **Decisión** del propietario: nada de textos que se repiten.
  - Una frase bajo el título solo si dice algo que el título no dice. El estado vacío dice qué hacer, y no se repite en otra parte.
  - Una idea por frase y la más corta que se entienda. En una tarjeta que se pulsa entera no hace falta otro texto que diga que se pulsa.
  - Todas las preferencias se guardan solas (`shared/auto-save.ts`): espera a que se deje de tocar, guarda de uno en uno y, si se sale antes, guarda lo pendiente. El perfil y la contraseña siguen con su botón, que sale al escribir.
  - Lo que se toca de tarde en tarde en Apariencia va plegado. En Avisos, primero este dispositivo y el resumen, y después la tabla.
  - Ni frases que explican lo que ya se ve («Elige primero de qué hobby es: solo se busca en él»): un selector sin elegir ya dice qué hacer. Se quedan las que cuentan algo que no se ve: qué pasará después, quién lo verá, un límite o un formato.
- **Consecuencias:** los textos legales no se tocan. Ajustes tiene tres grupos: Perfil, Cuenta y seguridad (con «Mis datos») y Preferencias.

### ADR-308 · Casillas, campos y listas propios <a id="adr-308"></a>

- **Contexto:** casillas, interruptores y conmutadores eran los de Material con otro color, y los campos y listas ocupaban mucho en el móvil.
- **Decisión:** todo el aspecto está en `src/styles/controls.scss`, sobre las piezas de Material (el teclado y los lectores de pantalla siguen igual).
  - Casilla: hueco redondeado que se llena con la chispa de la marca. Interruptor: una pieza cuadrada con la estrella de cuatro puntas. Conmutador: un hueco con la opción elegida como pieza, sin rayas.
  - Campos sin borde: una pieza teñida (`--hc-field`) con una sola marca de color que dice qué se hace. Donde se escribe, una barrita a la izquierda; donde se busca, el icono en su cuadradito; donde se elige, la flecha en el suyo. Al usarlo, la marca se llena con la chispa o con el color del hobby. La moneda o la unidad va en una etiqueta. Sustituye al hueco oscuro con filo de [ADR-298](#adr-298), que queda para interruptores y conmutadores (`--hc-well`).
  - Miden 48 px (44 en compacto), con 12 px entre ellos. Las filas de un desplegable, 42 px (36 con ratón), y la elegida lleva la misma barrita.
  - El nombre de un grupo de filtros (`.hc-filter-title`) lleva la misma barrita y una línea hasta el final; con algo elegido, se enciende.
  - Una lista de cosas que se abren va en `.hc-rows`, con una fila `.hc-row` por cosa, no con una tarjeta para cada una.
- **Consecuencias:** una pantalla no cambia el aspecto de una casilla ni de un interruptor. El límite del paquete inicial sube a 1,08 MB (216 kB al descargar).

### ADR-309 · El botón central, ordenado <a id="adr-309"></a>

- **Contexto:** con muchas opciones, el semicírculo del botón central tenía varias filas y costaba encontrar algo.
- **Decisión:** en el semicírculo, como mucho cuatro; si hay más, las tres principales (`main`), y el resto en una tarjeta de cuatro columnas encima. Fuera de un hobby, el semicírculo es Explorar, Listas y Compras, y la tarjeta enseña todos los hobbies.
- **Consecuencias:** lo principal queda siempre en el mismo sitio, junto al dedo.

### ADR-310 · Lo que es igual para todos no se vuelve a preguntar <a id="adr-310"></a>

- **Contexto:** en un recorrido normal de 12 pantallas, muchas consultas pedían lo mismo para todo el mundo: hobbies visibles, tipos, anuncios, imágenes, funciones del plan.
- **Decisión:**
  - En el servidor: qué hobbies tienen items (`ShortMemory`), hobbies ocultos y tipos de un hobby (`ConfigCache`, se olvidan al cambiarlos en administración), anuncios (30 s, y al editarlos) y la dirección firmada de las imágenes públicas (`hobbycenter.files.link-memory`, 4 min).
  - Lo que puede hacer cada persona según su plan sale en una consulta, no en cuatro, y **no** se recuerda: un cambio de plan vale al momento.
  - En la web: cómo es un hobby (tipos, estados, categorías, webs conectadas) se pide una vez cada 5 minutos, no en cada pantalla. Se olvida al cambiar algo en administración o al entrar con otra cuenta.
  - Contar lo que se tiene de cada hobby es una petición (`GET /me/items/by-hobby`), no una por hobby.
- **Consecuencias:** cifras en la [bitácora](09-bitacora-fases.md). Un fichero privado nunca se recuerda, ni la dirección de una imagen que se está rehaciendo. Un hobby que recibe su primer item puede tardar un minuto en salir en los menús, y un cambio de administración, 5 minutos en verse en una web ya abierta.

### ADR-311 · Una animación al pasar a la versión nueva <a id="adr-311"></a>

- **Contexto:** al pulsar el icono de versión nueva ([ADR-265](#adr-265)) salía un icono con una barra de carga, y al volver nada decía que ya estaba.
- **Decisión:** dos actos con el mismo dibujo (`hc-update-scene`). Al irse, una pieza de cada hobby gira y entra en el logo mientras acaba lo que esté a medias. Al volver, el logo salta, suelta estrellas y la app se abre en círculo desde él (`hc-update-arrival`, algo más de un segundo).
  - Lo recuerda una marca en `sessionStorage` que caduca a los 30 segundos y se usa una vez. Sin ella no se descarga nada de la llegada.
  - La app carga por debajo: la animación no la retrasa, deja pulsar a través y, si falla, se entra sin ella. Con movimiento reducido se ve el logo quieto.
- **Consecuencias:** «Actualizando» se ve 1,6 segundos como poco (antes 0,9). En el móvil, el nombre de la barra se esconde mientras está el icono: se pisaban.

### ADR-312 · Cada sección del menú, con su módulo <a id="adr-312"></a>

- **Contexto:** «Listas» de un hobby dependía del módulo Colección. En un hobby de solo seguimiento (anime) desaparecía aunque Listas estuviera encendido, y con ella «Diario» e «Importar mis datos», que también sirven para seguir.
- **Decisión:**
  - «Listas» depende de `LISTS`. Una entrada puede salir con cualquiera de dos módulos (`menu_items.alternative_module`): «Diario» e «Importar mis datos», con Colección o con Seguimiento.
  - Sin Colección no se cuenta lo que se tiene: en series y listas no hay progreso, objetivo ni marcas (`owned` va a null). Lo importado va al seguimiento.
  - En administración, «Módulos» dice qué trae cada uno, y «Menú» se pone al día al encender o apagar un módulo. Una entrada sin su módulo sale apagada y dice cuál necesita.
- **Consecuencias:** una entrada nueva se ata a su propio módulo, no al más parecido. Los datos guardados no cambian: vuelven al encender Colección.

### ADR-313 · Mensajes: escribir desde la bandeja y chat nuevo <a id="adr-313"></a>

- **Contexto:** para escribir a alguien había que ir a su perfil: «Nuevo mensaje» llevaba a Amistades. El chat era una caja pequeña dentro de la página y tardaba hasta 10 s en enseñar una respuesta. Pide el propietario (2026-12-25) un diseño mejor y no pasar por el perfil.
- **Decisión:**
  - «Nuevo mensaje» abre un selector con las amistades y a quien se sigue, y busca a cualquiera. Al elegir se abre el chat (`/messages/to/:username`), vacío si aún no han hablado. La conversación se crea al enviar el primer mensaje, con las mismas reglas de privacidad y límites ([ADR-094](#adr-094)). El botón del perfil hace lo mismo y desaparece su diálogo.
  - En el ordenador (desde 1100 px), la lista y el chat a la vez. En el móvil, el chat a pantalla completa y sin la barra de abajo (`html.hc-chatting`).
  - Se puede responder a un mensaje concreto (`reply_to`, de la misma conversación) y enviar un item (`item_id`), elegido siempre dentro de un hobby y de su juego. El item va como dato y no como enlace: la tarjeta se pinta con lo que hay ahora en el catálogo y no cuenta como enlace para el antispam. «Recomendar» lo usa también.
  - Los mensajes llegan con el aviso en directo (`chat`, [ADR-225](#adr-225)). La consulta periódica pasa de 10 s a 60 s, por si se corta. Con la pestaña oculta no se piden, para no darlos por leídos.
- **Descartado:** «Visto». Diría a la otra persona cuándo se ha leído algo sin que nadie lo haya elegido.
- **Consecuencias:** borrar un mensaje quita también su item; quien lo citaba ve «Mensaje eliminado». Un item retirado sale como «ya no está en el catálogo» y uno fusionado, como el que lo sustituye. Messaging depende ahora de Content y Configuration.

### ADR-314 · Perfil personalizable: foto, banner y marcos por logros <a id="adr-314"></a>

- **Contexto:** el perfil guardaba foto y banner desde la fase 2, pero no había pantalla para ponerlos: todos salían con su inicial y un degradado alto y vacío. Pide el propietario (2026-12-25) personalizarlo y marcos que se desbloqueen con logros.
- **Decisión:**
  - Se cambia en el propio perfil, tocando la foto o el banner, y también en Ajustes (`hc-profile-cover`). Antes de subir se encuadra (`hc-crop-dialog`): sale un JPEG de 512×512 o de 1600×400, y una foto del móvil no choca con el límite de tamaño. Un GIF se sube entero para que siga moviéndose.
  - `PUT /me/profile/look` recibe las tres cosas y lo que falte se quita. Las imágenes tienen que ser de quien las pone y subidas para eso.
  - El marco que da un logro es un dato (`achievements.frame`); su dibujo está en el código (`avatar-frames.ts`) y solo se descarga si alguien lleva uno. Hay 18, unos generales y otros de cada hobby.
  - Identity guarda el marco elegido y pregunta si está conseguido con `shared.profile.AvatarFrames`, que contesta Engagement: así Identity no depende de los logros.
  - El marco sale donde está la persona: cabecera, mensajes, amistades, actividad, foros y reseñas. Todas las caras pasan por `hc-avatar`.
- **Descartado:** marcos de pago o por plan. Se consiguen usando la app.
- **Consecuencias:** un logro creado en administración no da marco hasta que se le ponga uno en una migración. Los logros no se pierden, así que un marco conseguido se conserva.

### ADR-315 · Enlaces: con su título en los mensajes y vuelta al sitio tras registrarse <a id="adr-315"></a>

- **Contexto:** en un mensaje solo se podía enviar un item, y un enlace era texto que no llevaba a ninguna parte. Quien abría uno sin cuenta se registraba, confirmaba el email y acababa en el inicio. Pide el propietario (2026-12-25) poder pasar cualquier cosa por el chat, con su título si es de la app.
- **Decisión:**
  - «Enviar algo de la app» ofrece items, anuncios, comunidades, temas, listas, dashboards, tiendas y personas, siempre dentro de un hobby. El item sigue yendo como dato ([ADR-313](#adr-313)); lo demás, como enlace.
  - Un enlace de la app sale como tarjeta con su título y su imagen. Las piden de una vez `POST /links/cards` y las contesta cada módulo con `shared.links.LinkTarget`, que recibe quién mira: lo que no puede ver no sale, y el enlace se queda en texto.
  - Un enlace de fuera se abre en otra pestaña y no se consulta: el servidor no visita direcciones que pone la gente.
  - `hc-share-button` está en la página de cada cosa: por mensaje, o con el enlace.
  - El destino viaja en `returnUrl` por toda la entrada: registro, email de confirmación, contraseña olvidada y Google. Va dentro del enlace del email, así que sirve en otro dispositivo. Solo se aceptan rutas internas, en el servidor y en la web.
- **Descartado:** vista previa de páginas externas. Obligaría al servidor a visitarlas y diría a esa web quién lee el mensaje.
- **Consecuencias:** una página nueva que se pueda compartir necesita su `LinkTarget` y su botón. Los enlaces de la propia app no cuentan para el antispam; los de fuera, como hasta ahora.

### ADR-316 · Retos de cada hobby y propios; terminar no es completar <a id="adr-316"></a>

- **Contexto:** los retos eran tres para todos los hobbies: terminar, añadir y anotar. Pide el propietario (2026-12-25) que sean de cada categoría: en videojuegos no es lo mismo completar que terminar.
- **Decisión:**
  - Lo que ofrece cada hobby se declara en `config.goals` del módulo `ACHIEVEMENTS`: código, métrica, tipos de contenido que cuentan y sus textos («Leer {n} mangas»). Sin módulo Colección no se ofrece añadir, ni sin Seguimiento terminar.
  - Métricas: `FINISHED` (acabado), `COMPLETED` (del todo), `ADDED`, `SESSIONS`, `HOURS` (del diario) y `CUSTOM`.
  - Videojuegos gana el estado «Terminado» (`FINISHED`), antes de «Completado». Los demás hobbies no lo tienen: allí acabar es una sola cosa. Un completado también cuenta como terminado, al revés no (`TrackingStates.done`): vale para retos, logros, estadísticas y Tu año.
  - El botón rápido de las tarjetas marca «Terminado», que es lo habitual. Steam marca «Completado» con todos los logros, y sube a ese estado un juego terminado.
  - Un reto propio lleva el nombre que se quiera y se cuenta a mano. Su nombre pasa por `ContentGuard`, porque los retos se ven en el perfil.
- **Descartado:** otra marca aparte de «100 %» junto al estado: dos sitios para decir lo mismo.
- **Consecuencias:** los juegos ya marcados siguen en «Completado», porque no se puede saber cuáles eran solo terminados. Los retos que había pasan a `FINISHED` y cuentan lo mismo.

### ADR-317 · La app se actualiza sola, y el menú del móvil sigue el orden del equipo <a id="adr-317"></a>

- **Contexto:** pide el propietario (2026-12-25) que la app se ponga al día sola: el icono parpadeando ([ADR-265](#adr-265)) obligaba a pulsar. Además, cambiaba el orden de las secciones de un hobby en administración y en el móvil no se movían: el botón del centro ponía primero una lista fija (escanear, feria, colección…).
- **Decisión:**
  - Con la versión nueva descargada, `hc-update-button` recarga solo cuando no se está a mitad de nada: sin tocar la pantalla 10 s (60 s en segundo plano, donde se puede estar eligiendo una foto), o en cuanto está lista si la app se acaba de abrir. La animación es la misma ([ADR-311](#adr-311)).
  - Espera si hay algo que se perdería (`nothingInHand`): un texto escrito, un formulario tocado, un diálogo o menú abierto, la cámara, un guardado en curso, el editor de dashboards o «Ver como». También si se está leyendo más abajo de la página.
  - Una vez cada diez minutos como mucho: si tras recargar siguiera saliendo una versión nueva, no entra en un bucle. El icono sigue ahí para no esperar.
  - El botón del centro usa el orden del menú del hobby. En el arco van las tres principales: las pestañas que eligió esa persona, las marcadas con la estrella en administración o, si no hay, las primeras. «Modo feria» va detrás de «Escanear».
  - Se quita «Qué puedes registrar» del inicio del hobby: repetía el catálogo.
- **Descartado:** recargar en cuanto hay versión: borraría lo que se está escribiendo.
- **Consecuencias:** una pantalla con algo a medias que no sea un campo, un diálogo o un `.save-bar` tiene que declararlo con `NewVersion.waitFor` o sumarse a `calm.ts`. Sustituye en parte a [ADR-236](#adr-236) (qué va primero en el botón del centro).

### ADR-318 · Acciones rápidas en administración <a id="adr-318"></a>

- **Contexto:** actualizar las fuentes, importar noticias o traer items exigía ir pantalla por pantalla y fuente por fuente.
- **Decisión:** en la portada del panel, un botón para cada cosa, con lo que ha pasado debajo. Cada uno sale solo con su permiso.
  - «Actualizar fuentes»: lo nuevo de todas las fuentes en uso con algo importado.
  - «Importar noticias»: lee ya todas las activas, cuatro a la vez, y dice cuáles no responden.
  - «Traer más items»: los 200 más populares de cada fuente encendida. Las apagadas se quedan apagadas (`onlyActive`).
  - «Reanudar lo atascado»: vuelve a lanzar las importaciones que fallaron o se cortaron, también las que ya se habían dejado tras cinco intentos o un día ([ADR-136](#adr-136)). Lo ya importado no se repite.
- **Descartado:** dar por muertas antes de los 30 minutos las que siguen en marcha: una fuente lenta podría acabar con dos a la vez.

### ADR-319 · Desbloquear todo a una persona <a id="adr-319"></a>

- **Contexto:** para dar a alguien todo lo que la app tiene bloqueado había que conceder las features una a una, y los marcos del avatar solo se podían ganar.
- **Decisión:** «Desbloquear todo» concede todas las features sin límites, y se quita igual, de un toque: son concesiones normales con el motivo `unlock-all`. Está en la portada del panel para la propia cuenta y en la ficha de cada persona, en «Funciones». Deja un solo aviso y una sola línea de auditoría.
  - Los marcos entran con una feature nueva, `profile.all_frames`, que no da ningún plan.
- **Descartado:** que el papel de administrador se salte los límites: el acceso solo depende de los entitlements ([ADR-006](#adr-006)).
- **Consecuencias:** una feature nueva no se da sola a quien ya lo tenía todo: hay que volver a pulsarlo. No quita ninguna medida de seguridad: papeles, verificación en dos pasos y tope de gasto de la IA siguen igual.

### ADR-320 · Lo de abajo, al llegar; y una búsqueda sin nada, fuera <a id="adr-320"></a>

- **Contexto:** abrir el inicio de Anime hacía 45 peticiones, casi todas para bloques que en el móvil quedan varias pantallas más abajo. Y una búsqueda sin resultados acababa en «Prueba con otras palabras».
- **Decisión:**
  - El inicio de un hobby pide «Lo más popular»; los géneros y lo que sale, al acercarse a ellos, y noticias, comunidades, gente, mercado y recomendaciones, al llegar más abajo. Lo hace `hcNear` (`shared/near.ts`), que avisa una vez, 400 px antes. En el móvil quedan 34 peticiones en Anime y 19 en Videojuegos (antes 31).
  - Buscar sin nada pregunta de qué hobby es y busca solo en su fuente (`hc-external-import` con `auto`; con varias fuentes, se elige), o lo propone con el título ya puesto. Exige `content.propose`, como el catálogo.
  - Explorar pasa a filas con el color de cada hobby.
  - Un reto propio con el mismo nombre en el mismo hobby y año da `goal-exists`, sin mirar mayúsculas.
- **Descartado:** buscar en todas las fuentes de todos los hobbies a la vez: gastaría sus límites por cada errata.
- **Consecuencias:** un bloque nuevo en `hobby-discover` va en su tramo de `more()`. Una prueba que mire algo de abajo tiene que bajar antes.

### ADR-321 · Un menú, una sesión por dispositivo y el día de cada actividad <a id="adr-321"></a>

- **Contexto:** «A tu manera» tenía dos listas con los mismos nombres (pestañas e inicio): quitar «Noticias» en una la dejaba en la otra. Un móvil salía varias veces en «Sesiones abiertas», porque volver a entrar abría otra sesión sin cerrar la anterior. «Gastos y valor» solo ofrecía los hobbies con colección, y Steam estaba en un menú común siendo solo de Videojuegos. Una actividad que junta varias cosas no enseñaba cuáles.
- **Decisión:**
  - El menú de un hobby es siempre el que pone la administración, y cada persona decide solo qué sale en el inicio. Desaparece `hobbyTabs` del [ADR-201](#adr-201).
  - Una sesión por persona y dispositivo (`hc_device`): al entrar se cierran las que esa persona tuviera en él. La V150 cierra las que ya estaban repetidas.
  - `/money` deja mirar cualquier hobby; se abre en uno con algo.
  - Steam pasa al menú de Videojuegos, en `/h/gaming/steam`; `/steam` redirige.
  - Pulsar una actividad abre su detalle con todo lo que hizo esa persona ese día en el mismo hobby, por tipo de actividad o de elemento (`GET /activities/{id}/day`), con los mismos permisos que el feed.
- **Descartado:** juntar en el resumen todos los hobbies ([ADR-297](#adr-297)).
- **Consecuencias:** sin cookie de dispositivo (un script), cada entrada sigue abriendo su sesión.

### ADR-322 · En el móvil, buscar en un solo sitio <a id="adr-322"></a>

- **Contexto:** dentro de un hobby se llegaba al catálogo por cuatro sitios a la vez: «Buscar» en la barra, «Catálogo» en el botón del centro, la caja del inicio del hobby y «Buscar en el catálogo» en «Añadir».
- **Decisión:** en el móvil queda «Buscar» en la barra, que dentro de un hobby abre su catálogo. El botón del centro, «Añadir» y el inicio del hobby ya no lo repiten; arriba del inicio solo queda el juego elegido, en las cartas. En el ordenador, sin cambios: la caja de arriba y la pestaña «Catálogo».
- **Consecuencias:** lo que ya está en la barra se quita del botón del centro en `ELSEWHERE` (`bottom-bar.ts`). Cambia el [ADR-239](#adr-239).

### ADR-323 · Sorteos <a id="adr-323"></a>

- **Contexto:** se quiere sortear cosas de vez en cuando, eligiendo quién participa, sin que se note el resto del tiempo.
- **Decisión:**
  - Módulo `raffle`, con sus tablas. Un sorteo tiene título, texto, imagen, bases, enlace, fechas, premios y a quién va, y todo se prepara en `/admin/raffles` con `notification.broadcast`.
  - Sale en una ventana la primera vez que entra cada persona a la que va, y en el menú, que solo enseña «Sorteos» mientras hay algo que ver. Un módulo decide eso con `shared.menu.MenuCondition`.
  - A quién va se elige con los mismos segmentos que los envíos (`shared.audience.Audience`, `hc-audience-editor`), más dos nuevos: `ACTIVE` (ha entrado en los últimos días) y `PARTICIPANTS` (ha hecho algo en los últimos días).
  - Los ganadores salen al azar entre las cuentas activas, una sola vez, a mano o solos al terminar, y reciben un aviso. Sus nombres se ven en el sorteo.
- **Descartado:** cobrar por participar o dar más papeletas por gastar: sería un juego de azar con dinero, que en España necesita licencia.
- **Consecuencias:** quien organiza pone las bases y entrega el premio; la app no pide direcciones. Al borrar una cuenta se van sus participaciones.

### ADR-324 · Anuncios, actividades, compras y administración, más cómodos <a id="adr-324"></a>

- **Contexto:** ocho cosas vistas al usar la app a diario.
- **Decisión:**
  - **Anuncios:** principales (una sola barra arriba, «1 de 3») y secundarios (tarjetas en Inicio). Lo elige quien lo escribe; las advertencias van primero. «No se puede cerrar» lo deja fijo.
  - **Actividades:** todas las tarjetas miden lo mismo y en las listas llevan a su detalle ([ADR-321](#adr-321)).
  - **Intercambios:** si me dan dinero es una venta y el porcentaje es (lo que recibo + el dinero) entre lo que doy; si lo pongo yo, lo que doy cuenta con el dinero. Una carta de 244,25 € por 185 € y otra de 0,10 € sale al 76 %, no al 0 %. Un porcentaje de más de 1.000 no se enseña: sale de cosas que valen céntimos.
  - **Traer de la colección:** pregunta si solo lo que tiene precio de compra o también el resto, con lo que vale hoy.
  - **Rendimiento:** la web y la administración, por separado.
  - **Auditoría:** una alerta de sesión enseña las sesiones que esa persona tiene abiertas y deja cerrarlas.
  - **Fechas:** pulsar en cualquier parte del campo abre el calendario del dispositivo (`DateFields`).
- **Descartado:** separar los anuncios por palabras clave: «mantenimiento» sale igual en uno urgente que en uno que cuenta que ya acabó.

### ADR-325 · Campo de pruebas con 20 personas <a id="adr-325"></a>

- **Contexto:** los E2E prueban una pantalla cada vez y con una o dos personas. Lo que falla cuando muchas usan lo mismo a la vez no salía.
- **Decisión:** `npm run campo` (`frontend/scripts/campo-de-pruebas.mjs`) registra 20 personas y las pone a usar la app a la vez: colección, listas, reseñas, préstamos, mensajes, comunidades, mercado, disputas, tiendas, pedidos, eventos, reportes con una moderadora, ayuda, sorteos y compras y ventas. Comprueba lo que ve cada una y que nadie pueda tocar lo de otra. Con `-- --web`, además, recorre sus pantallas en ordenador y móvil. Solo admite `localhost:8080`.
- **Lo que encontró:** los miembros de una comunidad, los votos de un mensaje y la nota media de un item se contaban mal si varias personas lo cambiaban a la vez (12 personas entraban juntas y salían 2). Contar dentro de un `UPDATE` no basta: la consulta mira los datos de antes de esperar su turno. Ahora se bloquea la fila antes de contar, y la V151 corrige lo ya guardado.
- **Y también:** al retirar algo que habían reportado varias personas, los demás reportes seguían en la cola. Ahora se cierran con él y todas reciben el aviso.
- **Consecuencias:** una cifra guardada que se calcula contando otras filas se bloquea primero (`FOR NO KEY UPDATE`, que no choca con las claves ajenas) y se cuenta después, en otra sentencia. Una función nueva entre personas añade su paso al campo.

### ADR-326 · Sorteos de tiendas y de personas con permiso <a id="adr-326"></a>

- **Contexto:** los sorteos solo los hacía la administración ([ADR-323](#adr-323)). Se quiere que también los hagan las tiendas y las personas a las que se les permita.
- **Decisión:**
  - Un sorteo es del equipo de HobbyCenter, de una tienda (`shop_id`) o de una persona (`owner_id`). Se ve quién lo organiza en la página, en la ventana y en el aviso a quien gana.
  - **Tiendas:** las verificadas, con la función `shop.raffles`, que va en todos los planes: para cobrar por ella basta con quitarla de los que no la lleven. Los preparan el propietario y los encargados en `/shop/:slug/raffles`.
  - **Personas:** la función `raffles.create` no está en ningún plan. La da la administración a cada una, con un interruptor en su ficha, y salen en `/raffles/mine`.
  - Van a todo el mundo, sin ventana de entrada, y los ganadores salen solos al terminar. La ventana y los segmentos solo los pone la administración, que ve todos en `/admin/raffles` y puede editarlos o borrarlos.
  - Para publicar hacen falta las bases. Como mucho tres sin sortear a la vez y 90 días cada uno. Con gente apuntada no se acorta, no se quitan premios, no se cambian las bases ni se oculta; uno ya sorteado no se borra.
  - Quien organiza, y el equipo de la tienda, no participa. Los de una tienda suspendida o de una cuenta inactiva desaparecen y no se sortean mientras siga así.
- **Descartado:** revisar cada sorteo antes de publicarlo: la confianza ya se da al verificar la tienda o al dar el permiso. Dejarles poner la ventana de entrada: con varias tiendas, entrar en la app sería cerrar anuncios.
- **Consecuencias:** otros módulos preguntan por las tiendas con `shops.ShopTeams`. Quitar el permiso impide crear y editar, pero lo ya publicado se sortea: hay gente apuntada. El premio lo entrega quien organiza.

### ADR-327 · Quién puede participar en un sorteo <a id="adr-327"></a>

- **Contexto:** se piden sorteos libres, de pago y con personas elegidas.
- **Decisión:**
  - `raffles.access`: `OPEN` (todo el mundo), `PREMIUM` (quien tiene un plan de pago) o `SELECTED` (las personas de `raffle_invites`, hasta 200, elegidas por su usuario). Lo eligen la administración, las tiendas y las personas con permiso. Los segmentos de la administración se suman a los dos primeros.
  - Quien no puede participar no ve el sorteo. Las personas elegidas reciben un aviso (`RAFFLE_INVITED`), una sola vez y cuando ya está abierto.
  - Con gente apuntada, una tienda o una persona solo puede abrirlo a más gente: ni cerrarlo a Premium ni quitar a quien ya participa.
- **Descartado:** cobrar por participar o vender papeletas. La Ley 13/2011 llama rifa al sorteo entre quienes compran una papeleta y hace falta autorización previa de la DGOJ; además, los pagos en la app están desactivados ([ADR-106](#adr-106)).
- **Consecuencias:** en «Solo Premium» el plan se comprueba al apuntarse; si caduca después, se sigue participando. Antes de publicar el primero conviene que lo revise un profesional: no hemos encontrado un criterio oficial sobre sorteos reservados a quien paga una suscripción.

### ADR-328 · «No me interesa» y deseados que se quedan <a id="adr-328"></a>

- **Contexto:** en webs parecidas se pide poder quitar una recomendación y elegir qué pasa con lo deseado al conseguirlo. Lo segundo ya se quita solo ([ADR-155](#adr-155)), pero sin poder evitarlo.
- **Decisión:**
  - Cada recomendación lleva un botón para quitarla. Se guarda en `recommendation_dismissals`, no vuelve a salir en ningún dispositivo y se puede deshacer en el momento.
  - `record_preferences.keep_wished`, en Ajustes → Al apuntar: lo que entra en la colección sigue en deseados. Desactivado, como hasta ahora.
- **Descartado:** usar lo descartado para recomendar otras cosas: con tan poca gente quitaría más de lo que afina. Quitarlo también del catálogo: ahí se busca, no se propone.
- **Consecuencias:** al unir dos items, lo descartado pasa al que queda. Sale en la descarga de datos y se borra con la cuenta.

### ADR-329 · Reseñas a medias <a id="adr-329"></a>

- **Contexto:** al salir de la ficha se perdía lo escrito.
- **Decisión:** la nota y el texto se guardan en el dispositivo mientras se escriben (`core/network/drafts.ts`) y vuelven al abrir la ficha. Se borran al publicar, al cancelar y al cerrar sesión. Cada persona tiene los suyos.
- **Descartado:** guardarlos en el servidor: habría que moderar y borrar texto que nadie ha querido publicar.
- **Consecuencias:** un borrador no pasa de un dispositivo a otro. Otro formulario largo puede usar `readDraft` y `writeDraft`.

### ADR-330 · Listas de la gente <a id="adr-330"></a>

- **Contexto:** las listas públicas solo se encontraban desde el perfil de su autor o en el buscador.
- **Decisión:**
  - Pestaña «De la gente» en las listas de cada hobby (`GET /me/discover-lists`): listas públicas y no vacías de otras personas, las más guardadas primero, con el botón de guardar.
  - Una lista sin hobby cuenta como de uno si al menos la mitad de sus items son de él; con sección, si lo son de esa sección.
  - No salen las de quien no enseña sus listas ni las de gente con la que hay un bloqueo.
- **Descartado:** mezclarlas con «Explorar»: allí hay miles de expansiones y quedaban al final.
- **Consecuencias:** se miran las 300 más guardadas que puedan ser del hobby y 30 items de cada una. Si algún día hay más, habrá que guardar el hobby de cada lista.

### ADR-331 · Con qué se envía una venta <a id="adr-331"></a>

- **Contexto:** en una disputa por un paquete que no llega no había nada que mirar. Las tiendas ya ponían el seguimiento en sus pedidos; las ventas entre personas, no.
- **Decisión:**
  - Quien manda algo (quien vende y, en un intercambio, también quien compra) puede poner empresa, número de seguimiento y hasta cuatro fotos del paquete. Todo es opcional y se cambia hasta que se cierra la transacción (`marketplace_shipments`).
  - Lo ven las dos partes y quien resuelve la disputa. Si el número llega después de marcarlo como enviado, se avisa a la otra parte.
- **Descartado:** consultar el estado a las empresas de transporte: cada una pide su contrato y su clave. Enlazar a su web: el nombre lo escribe la persona y no se sabe cuál es.
- **Consecuencias:** las fotos usan el propósito `PACKAGE_PHOTO` y se pide tapar la dirección. Se borran con la cuenta de quien las puso.

### ADR-332 · Productos precintados <a id="adr-332"></a>

- **Contexto:** quien colecciona cartas también guarda sobres y cajas sin abrir, y no había dónde apuntarlos ni su valor.
- **Decisión:**
  - Tipo de contenido `SEALED` («Precintado») en Juegos de cartas, con el mismo atributo de sección (`game`). Se colecciona, no se sigue ni entra en los sets.
  - Fuente: TCGCSV ([ADR-246](#adr-246)), que ya se usa para otros juegos. Un producto es precintado si no tiene número, rareza ni tipo de carta; su clase sale del nombre (`SealedProducts`). Las cajas de cajas y los códigos del juego en línea no entran.
  - Una integración por juego (`SEALED_<JUEGO>`), con sus precios al día cada semana. Entran activas en los juegos que ya tienen cartas, y ahí la primera importación arranca sola.
  - Qué atributo es el precio de un tipo lo dice `content_types.price_attribute`; ya no depende de que el tipo tenga sets.
  - En el catálogo, un juego con más de un tipo los enseña como «Carta» y «Precintado», sin «Todos» (`HobbySectionNav.otherTypes`).
- **Descartado:** meterlos como cartas: ensuciarían los sets, los mazos y el escáner. Un hobby aparte: son del mismo juego.
- **Consecuencias:** el precio es el de TCGplayer, en Estados Unidos y pasado a euros; muchos productos antiguos no lo tienen. Los nombres vienen en inglés.

### ADR-333 · Precio de cartas graduadas: sin fuente <a id="adr-333"></a>

- **Contexto:** se quiere el precio de una carta según la empresa y la nota. Cada copia ya guarda empresa, nota y el valor que le ponga su dueño ([ADR-248](#adr-248)).
- **Decisión:** no se añade. Ninguna fuente encontrada es gratuita, vale para una app con plan de pago y cubre todos los juegos. Pokémon Price Tracker tiene ventas de graduadas, pero solo de Pokémon, y el uso comercial exige su plan de 99 $ al mes; PriceCharting pide suscripción.
- **Descartado:** calcularlo multiplicando el precio sin graduar: sería inventarlo, la diferencia cambia mucho de una carta a otra.
- **Consecuencias:** si se contrata una, entra como otro `PriceSource` ([ADR-100](#adr-100)).

### ADR-334 · Traducir en el propio dispositivo <a id="adr-334"></a>

- **Contexto:** en el móvil, «Traducir» abría el traductor de Google y no salía el texto: lo más probable es que el enlace lo abra su app, que lo pierde. Cambia [ADR-191](#adr-191).
- **Decisión:**
  - Del inglés al español traduce la ficha, con el motor de Firefox (Bergamot, `@browsermt/bergamot-translator`) y el modelo de Mozilla (`@langle/mt-en-es`). Va en un worker (`shared/translator.ts`).
  - Los ficheros se sirven desde `/mt` (unos 37 MB): se bajan la primera vez que alguien traduce y los guarda el service worker. Nadie los baja si no traduce.
  - Si el navegador ya tiene su traductor listo, se usa el suyo; si no contesta en 1,5 segundos, no se le espera. Para otros idiomas sigue el de Google; en la app, en una pestaña suya para que no se pierda el texto.
- **Descartado:** un servicio de traducción o la IA: cuestan dinero por texto y sacan los datos fuera. Traducir todo el catálogo de antemano: son decenas de miles de textos.
- **Consecuencias:** la primera traducción tarda lo que tarde la descarga, con su porcentaje. El motor se suelta de la memoria a los dos minutos sin usarse. El texto no sale del dispositivo. Los dos paquetes son MPL-2.0 y se sirven sin cambios.

### ADR-335 · Sin conexión, una pantalla <a id="adr-335"></a>

- **Contexto:** la barra de aviso era larga y dejaba usar la web a medias. Petición del propietario: sin conexión no se usa nada, y una pantalla dice si es el servidor o la conexión. Cambia lo que se ve de [ADR-145](#adr-145) y [ADR-251](#adr-251).
- **Decisión:**
  - `hc-offline-screen` lo tapa todo mientras no se llega al servidor y se quita sola. Dice «HobbyCenter no está disponible» si contesta con error, «Sin internet» si el dispositivo no tiene red, y las dos posibilidades si no se sabe.
  - Un corte suelto no la enseña: se pregunta otra vez a los 1,5 segundos.
  - Al volver, si la pantalla estaba a medio cargar, se carga de nuevo; si no, sigue donde estaba, con lo escrito.
- **Consecuencias:** la cola de cambios ([ADR-251](#adr-251)) sigue por debajo: lo que se pulsó justo al cortarse se envía al volver. La pantalla propia de la app ([ADR-143](#adr-143)) no cambia.

### ADR-336 · «¿Qué toca ahora?» propone de verdad <a id="adr-336"></a>

- **Contexto:** el botón elegía entre lo pendiente de las 100 cosas cambiadas más recientes, y solo enlazaba a la ficha.
- **Decisión:** lo elige el servidor (`GET /me/items/next`) entre todo lo pendiente o en pausa del hobby y su sección que ya haya salido. Sale en una ventana: empezarlo ahí mismo, pedir otra cosa o ir a su ficha.
- **Consecuencias:** es al azar, sin repetir lo último propuesto si hay más.

### ADR-337 · Aviso cuando baja el precio de mercado <a id="adr-337"></a>

- **Contexto:** la alerta de la lista de deseos ([ADR-095](#adr-095)) solo miraba anuncios y tiendas de HobbyCenter.
- **Decisión:** tras apuntar los precios de la noche se avisa si lo que se quiere vale lo mismo o menos que su precio máximo. Una vez al cruzarlo; si sube y vuelve a bajar, otra (`market_alerted_at`). Se apunta cada noche el precio de todo lo que tenga máximo, aunque nadie lo tenga (`PriceWatch`).
- **Descartado:** avisar sin máximo: el precio de una carta se mueve cada día.
- **Consecuencias:** solo compara si la moneda es la misma.

### ADR-338 · Varios anuncios a la vez <a id="adr-338"></a>

- **Contexto:** vender una carpeta pedía rellenar un anuncio por carta.
- **Decisión:** en la colección, «Seleccionar» → «Anunciar en el mercado». Un porcentaje de lo que valen pone todos los precios y cada uno se puede cambiar. `POST /marketplace/listings/batch` admite 50 y cada anuncio va por su cuenta.
- **Consecuencias:** lo que no se pueda anunciar se queda en la ventana con su motivo. Son ventas; para intercambiar o poner fotos, el anuncio de siempre.

### ADR-339 · Inventario en PDF <a id="adr-339"></a>

- **Contexto:** para un seguro hace falta un documento con lo que se tiene, su estado y lo que vale. El CSV no lleva fotos ni valor.
- **Decisión:** el servidor da los datos (`GET /me/items/inventory`, con los mismos valores que «Valor de la colección») y el PDF se hace en el dispositivo, con un escritor propio y pequeño (`shared/pdf.ts`). Un título en otra escritura, como el japonés, se dibuja como imagen.
- **Descartado:** una librería de PDF: pesa cientos de KB para texto, líneas y fotos. Hacerlo en el servidor: gasta su memoria con miles de fotos.
- **Consecuencias:** llevan foto las 1.000 cosas más valiosas. Las de webs que no dejan leer sus imágenes salen sin ella. El valor es una estimación y lo dice cada página.

### ADR-340 · El calendario, en el del móvil <a id="adr-340"></a>

- **Contexto:** los recordatorios y lanzamientos solo se veían dentro de HobbyCenter.
- **Decisión:** un enlace privado (iCalendar) con los apuntes, lo que se espera y lo deseado con fecha. Quien tiene el enlace lo lee sin cuenta; por eso el código es largo y aleatorio, solo se guarda su huella (SHA-256) y se enseña una vez. Cambiarlo o quitarlo deja sin valor el anterior.
- **Descartado:** conectar con la cuenta de Google: pide permisos sobre todo el calendario y su revisión.
- **Consecuencias:** cada calendario decide cuándo lo vuelve a leer. Google Calendar lo lee desde sus servidores: con HobbyCenter en una red privada no puede; el calendario del propio dispositivo, sí.

### ADR-341 · Buscar en los mensajes <a id="adr-341"></a>

- **Contexto:** no había forma de encontrar algo ya hablado.
- **Decisión:** cada módulo con conversaciones busca en las suyas (`InboxSource.search`), sin acentos ni mayúsculas, y la bandeja junta lo encontrado. Al pulsar un mensaje directo se abre el chat en él, aunque sea antiguo (`?m=`).
- **Consecuencias:** solo las conversaciones propias, sin mensajes borrados ni personas bloqueadas; 50 resultados como mucho. Un módulo nuevo con conversaciones tiene que implementar `search`.

### ADR-342 · Menos trabajo por petición <a id="adr-342"></a>

- **Contexto:** con 175.000 items y una persona con 4.600 fichas, ordenar por precio tardaba 9 s y las tiendas 0,5 s. La configuración, ya en memoria, abría una transacción cada vez que se leía; varias listas preguntaban a la base de datos por cada elemento.
- **Decisión:**
  - Lo que está en memoria se lee sin transacción: `CatalogService` solo abre una para cargarlo.
  - Para una lista se pregunta de una vez: `EntitlementService.having`, `UserDirectory.viewable` e `ItemCatalog.sectionOf`. Contestan lo mismo que `has`, `canViewProfile` e `inSection`.
  - `ItemCatalog.find` lee solo las columnas del resumen (`ItemRow`), no la ficha entera.
  - Al escribir en el buscador, si los que empiezan por el texto ya llenan la lista no se ordena el resto.
  - PostgreSQL sin `jit`: en los recuentos de administración, preparar la consulta costaba 0,2 s de 0,6 s.
  - Se quita `spring-modulith-observability`: medía cada llamada entre módulos y nadie leía esos datos. Las métricas HTTP siguen.
  - A igual fecha, la colección y los lanzamientos se ordenan por id. Lo importado a la vez comparte fecha y podía repetirse o faltar al pasar de página.
- **Descartado:** cambiar `random_page_cost` y `work_mem`: medidos, sin diferencia clara. Aligerar el arranque de la web quitando los campos de Material: casi todas las pantallas los usan.
- **Consecuencias:** un listado nuevo no llama a `has`, `canSee` ni `inSection` dentro de un bucle. PostgreSQL se reinicia al desplegar esta versión, por el cambio de `jit`.

### ADR-343 · Las integraciones, a las 23:00 hora de España <a id="adr-343"></a>

- **Contexto:** cada fuente empezaba a una hora distinta y en UTC, así que con el cambio de hora se movía. El propietario las quiere todas a las 23:00.
- **Decisión:** `schedule_cron` se lee en `Europe/Madrid`. Todas empiezan a las 23:00 y conservan sus días; Scryfall (martes) y YGOPRODeck (miércoles), que no tenían horario, pasan a ser semanales. Las desactivadas siguen desactivadas.
- **Primera vez:** una fuente sin sincronizaciones anteriores tiene 5 minutos de margen. Antes era de uno, y si la revisión llegaba tarde esperaba otra semana.
- **Consecuencias:** las que coinciden el mismo día van en cola. Una migración que añada una fuente pone su hora en hora de España (`0 0 23 …`).

### ADR-344 · Al pasar de página, arriba <a id="adr-344"></a>

- **Contexto:** lo que se desplaza es el panel del menú lateral, no la ventana. Noticias subía la ventana, que no hace nada, y las demás listas por páginas ni lo intentaban. Había siete paginadores copiados.
- **Decisión:** un solo paginador, `hc-pager`, que sube al principio cuando llega la página pedida. Los filtros y volver atrás no mueven nada ([ADR-149](#adr-149)). Las tablas de administración hacen lo mismo. Para subir desde código, `pageTop()` (`shared/page-top.ts`).
- **Listas dentro de una página larga:** con `[section]` (las reseñas de una ficha) se sube solo hasta donde empieza la lista.
- **Consecuencias:** nada de `window.scrollTo` ni de `.pager` propios. «Cargar más» añade debajo y no mueve la página.

### ADR-345 · El icono de un botón, centrado <a id="adr-345"></a>

- **Contexto:** en la app Android con la letra del sistema agrandada, los iconos de los botones redondos quedaban 2 px por debajo del centro. La regla que les deja crecer con la letra (`html.text-zoomed .mat-icon`) los ponía en `inline-flex`, apoyados en la línea de texto del botón.
- **Decisión:** dentro de un `mat-icon-button`, el icono es un bloque centrado y no se apoya en esa línea; con `text-zoomed`, un `flex` sin alto mínimo (`styles.scss`). Vale para toda la app.
- **Corrección (0.33.5):** la 0.33.4 lo atribuyó a Safari y solo arregló el caso sin letra agrandada, así que en el móvil seguía igual.
- **Consecuencias:** `e2e/icon-buttons.spec.ts` agranda la letra como Android, al 115 % y al 130 %, y mide todos los botones.

### ADR-346 · Una animación al entrar y otra para los datos <a id="adr-346"></a>

- **Contexto:** al abrir la app la pantalla quedaba en blanco hasta que arrancaba. Las cargas de datos usaban la barra y la rueda de Material, y 19 pantallas (catálogo, ficha, comunidad, mercado…) no enseñaban nada mientras llegaba lo suyo.
- **Al entrar:** el logo se monta pieza a pieza. Está en `index.html`, con los estilos en `styles/loading.scss`, para que salga antes que Angular. `core/splash.ts` lo quita con la primera pantalla o si no hay conexión, y nunca antes de 0,75 s, lo que tarda en montarse. No recibe toques. Al volver de una actualización deja su sitio a la suya ([ADR-311](#adr-311)).
- **Datos:** `hc-loading`, tres cartas que saltan por turnos; `small` en un botón y `floating` encima de algo que ya se ve, sin moverlo. No sale si la espera es muy corta. También avisa si la pantalla siguiente tarda. Las siluetas (`hc-skeleton-grid`) siguen, con el brillo del color de la app pasando de una a otra.
- **Consecuencias:** nada de `mat-spinner` ni de `mat-progress-bar` indeterminada; la barra, solo para un avance que se conoce. Una pantalla que espera sus datos lleva su `@else` con `hc-loading`. Con «Movimiento reducido» todo queda quieto.

### ADR-347 · Por dónde se empieza y accesos rápidos <a id="adr-347"></a>

- **Contexto:** todo el mundo entraba por Inicio, aunque solo usara un hobby, y llegar a lo de siempre eran varios toques.
- **Al abrir la app:** Inicio, un hobby (con su sección, si se divide) o el último que se usó en ese dispositivo. Se elige en Ajustes → Apariencia. Abrir es la primera pantalla de la visita (`openingGuard` en `/`, marca `hc.opened` en `sessionStorage`): después, el botón Inicio lleva a Inicio, y un enlace o un aviso abre lo suyo. Si el hobby ya no está, Inicio.
- **Accesos rápidos:** hasta 8 en Inicio, ordenados por la persona. Se eligen en su diálogo o con «Fijar en Inicio», en el menú de la foto, desde cualquier pantalla: un solo sitio en lugar de repetirlo en los ⋮ de cada una. A quien acaba de llegar no le salen.
- **Datos:** `user_settings.preferences.start` (`open`, `hobby`, `section`, `shortcuts`). El nombre y el icono salen del menú, así siguen al idioma y a lo que cambie la administración; se guarda un nombre solo para lo que no está en él (una lista, una comunidad).
- **Consecuencias:** `StartService` va en la carga inicial y solo decide con qué se abre; lo que cambia algo está en `ShortcutsService`, que se carga al usarlo. Un sitio nuevo del menú se puede elegir sin hacer nada.

### ADR-348 · Los filtros del catálogo, en expansiones y listas <a id="adr-348"></a>

- **Contexto:** dentro de una expansión solo se podía filtrar por rareza, y en una lista propia por nada.
- **Decisión:** el mismo panel (`hc-item-filters`) en el catálogo, en una expansión y en una lista, con buscador y orden. Las dos últimas ya tienen todo cargado, así que filtran en el navegador (`ItemFiltering`, con `hc-list-filters` alrededor), sin pedir nada más: el servidor manda con cada item sus valores en los atributos filtrables (`facts`).
- **Qué filtros salen:** los del tipo de lo que hay, si sirven para elegir. Si todos comparten el valor, el filtro no sale: dentro de una expansión no está «Expansión», y en una lista con varias, sí. Con cosas de varios tipos se juntan los de todos.
- **Consecuencias:** en una expansión que se colecciona, cada opción dice cuántas se tienen («3/10»), y sustituye al selector de rareza. Una lista se ordena a mano solo entera y en su orden. Un atributo `filterable` nuevo sale en los tres sitios sin tocar nada.

### ADR-349 · La cabecera del hobby, en una fila <a id="adr-349"></a>

- **Contexto:** en el móvil, la cabecera del inicio de un hobby ocupaba casi un quinto de la pantalla con un título grande, una descripción que no decía nada nuevo y «Siguiendo», que casi nunca se toca.
- **Decisión:** una fila con el icono, el nombre y el menú ⋮, con el color del hobby y las portadas detrás. «Seguir» solo sale a quien no lo sigue; «Dejar de seguir» está en el menú. La descripción queda en Explorar, que es donde se elige.
- **Consecuencias:** la misma en móvil y ordenador. Lo que se añada a la cabecera va al menú.

### ADR-350 · Los precintados, en Cardmarket por lo que comparten sus nombres <a id="adr-350"></a>

- **Contexto:** los precintados vienen de TCGplayer ([ADR-332](#adr-332)) y su enlace buscaba en Cardmarket el nombre entero. Allí se llaman de otra forma («Triumphant Booster», no «… Booster Pack»; «Legends of Galar Tins: Zamazenta V Tin», no «… Tin [Zamazenta V]») y la búsqueda no encontraba nada.
- **Decisión:** `SealedSearch` deja solo las palabras que están en los dos nombres: fuera la tirada, el acabado, cuántos trae y la marca; «Pack» y «Display» como los dice Cardmarket; lo que va entre corchetes, solo si dice cuál es. Las latas de Yu-Gi-Oh!, por año. Mejor varios resultados que ninguno.
- **Juegos:** Gundam (por su número, como One Piece en [ADR-254](#adr-254)) y Riftbound también enlazan. Union Arena no está en Cardmarket.
- **Consecuencias:** abre una búsqueda, no la ficha: ninguna fuente da el número de producto de Cardmarket de un precintado. Un nombre que falle se añade a `SealedSearchTests` con el que tiene allí, y luego su regla.

### ADR-351 · Cuatro noticias principales por página <a id="adr-351"></a>

- **Contexto:** la portada ([ADR-275](#adr-275)) era siempre la última noticia, fuera un anuncio o una oferta, y las demás se veían todas iguales.
- **Decisión:** cada página enseña cuatro principales a lo grande, en mosaico, y el resto en su orden. Se eligen al pintarla (`top-news.ts`), con lo que ya trae cada noticia: suma si anuncia algo, si la cuentan varias webs o si habla de algo del catálogo; resta si es oferta, encuesta, guía u opinión, o si no tiene foto. No se repite tema y se reparte entre fuentes. A igualdad, la más reciente. Con menos de ocho, una.
- **Consecuencias:** nada que marcar a mano ni que guardar. En el móvil ya no sale una grande de cada cinco ([ADR-289](#adr-289)): las grandes son las principales. El widget del dashboard sigue igual.

### ADR-352 · Ofrecer traer los datos solo a quien no los ha traído <a id="adr-352"></a>

- **Contexto:** el aviso «¿Lo tienes ya apuntado en otra web?» ([ADR-167](#adr-167)) salía siempre en el inicio del hobby hasta decir «Ahora no», y eso se guardaba en el navegador: en otro dispositivo volvía.
- **Decisión:** el servidor recuerda por persona y tipo de contenido (`import_answers`) si ya los ha traído, de una lista, un fichero o Steam, o si ha dicho que no. Tampoco se ofrece con 10 o más apuntados. El anime, el manga, las películas y las series van por separado; en los demás hobbies, una vez vale para todo.
- **Consecuencias:** traer el anime no quita la oferta del manga. Importar sigue en el menú «⋮» del hobby. A quien dijo «Ahora no» antes, en un hobby con menos de 10 cosas, se le pregunta una vez más.

### ADR-353 · El estado de los juegos de Steam, a la vista y a elegir <a id="adr-353"></a>

- **Contexto:** «Poner estado» lo decidía según lo jugado ([ADR-133](#adr-133)) sin decir cuál iba a ser.
- **Decisión:** cada juego sin estado enseña el que tendrá, y arriba, cuántos habrá de cada uno. Se puede elegir otro para un juego (lo marca) o el mismo para todos; por defecto, «Automático». El interruptor de los juegos nuevos explica la regla, que no cambia.
- **Consecuencias:** un estado ya puesto a mano no se toca. El backend da el código del hobby (`status`), no el genérico.

### ADR-354 · Fotos de TCGplayer y cartas nuevas de Pokémon <a id="adr-354"></a>

- **Contexto:** el propietario no encontraba la promo Zeraora MEP 103. Estaba en el catálogo, pero sin foto, como las 119 de «MEP Black Star Promos» y otras 319. Además, la sincronización solo miraba las cartas ya importadas de los últimos 180 días: las nuevas no llegaban.
- **Decisión:** si TCGdex no tiene la foto ni está en pokemontcg.io ([ADR-188](#adr-188)), se usa la de TCGplayer con el número de producto que da TCGdex. Se comprobó por nombre y número: 400 de 402 coinciden, y las otras dos no tienen foto allí. Con al menos el 80 % del catálogo, la sincronización trae también las cartas nuevas, y siempre vuelve a mirar las que siguen sin imagen.
- **Consecuencias:** cuando TCGdex tenga la foto, sustituye a la de TCGplayer. Cada sincronización pide hasta 1.800 cartas más.

### ADR-355 · Relacionar con el catálogo lo que se registró sin estar en él <a id="adr-355"></a>

- **Contexto:** en compras y ventas se puede registrar algo escribiendo solo su nombre. Si después llegaba al catálogo, había que corregir cada registro y elegirlo de la lista, y nada lo recordaba.
- **Decisión:**
  - «Relacionar con el catálogo» enlaza de una vez todas las compras, ventas y líneas de intercambios de esa persona o tienda con ese nombre y ese hobby. Toman el nombre, la foto y el precio de la ficha; los importes no cambian.
  - El listado propone lo que ya hay con un nombre casi igual, sin enlazarlo solo: el nombre no basta para saber que es lo mismo ([ADR-148](#adr-148)). «Sin relacionar» filtra lo que falta.
  - Lo que sigue sin vender se puede sumar a la colección. Si ya se tiene, viene sin marcar, para no contarlo dos veces.
  - Un producto propio de una tienda ([ADR-140](#adr-140)) también se relaciona: pasa a ser ese item, con sus reservas y pedidos, y sale en su ficha. Conserva precio, estado y existencias; su descripción queda de nota si no tenía otra.
- **Consecuencias:** no hay tablas nuevas. Los anuncios del mercado y la colección siempre son de un item, así que no lo necesitan.

### ADR-356 · Las fotos de One Piece que la fuente trae cambiadas <a id="adr-356"></a>

- **Contexto:** la Robin manga de OP18 (OP18-031) enseñaba el dibujo de la normal. La web de la que salen las cartas sirve la misma foto para las dos. Pasa en 49 grupos de versiones, y a 138 promos les falta la foto.
- **Decisión:** cuando dos versiones con distinto nombre comparten foto, o una no tiene, se usa la de TCGplayer, buscada por expansión, número y nombre. Si TCGplayer tampoco la tiene, la normal se queda con la suya y la otra conserva la portada que ya hubiera. La versión normal va siempre primera: es la que lleva el número sin sufijo.
- **Consecuencias:** comprobado con las 5.613 cartas: ninguna foto se repite y 18 no tienen la suya en ninguna de las dos webs. Si TCGplayer no responde, vale lo último leído. La V164 borra la fecha de la última sincronización: las fotos llegan con la siguiente (los lunes a las 23:00) o al pulsar «Sincronizar» en administración, no al arrancar. Para eso, una migración tiene que vaciar también `checksum` ([ADR-138](#adr-138)).

### ADR-357 · Abrir sobres con el escáner y su historial <a id="adr-357"></a>

- **Contexto:** el propietario quería abrir sobres con la cámara leyendo sin parar y que quedara guardado. `card_scans` no sirve de historial: su fila se borra al revisar la carta.
- **Decisión:**
  - Cada vez que se escanea se guarda una tanda (`scan_sessions`) con sus cartas y lo que valían al salir. Las sueltas forman una por visita; al cabo de una hora sin escanear empieza otra.
  - «Abrir sobres» lee sola y sin preguntar. «Otro sobre» separa las cartas y «Terminar» lleva a lo que ha salido. Si se cierra la app, sigue donde estaba durante 12 horas.
  - Se puede apuntar lo que costaron los sobres: se compara con lo que valen hoy.
  - Borrar una tanda no toca la colección. Quitar o corregir una carta escaneada sí cambia la tanda.
- **Consecuencias:** el id de la tanda lo pone el dispositivo, como el de cada carta, así que no hace falta otra petición. Hasta 1.000 cartas por tanda. El modo feria no guarda historial.

### ADR-358 · Escanear con el móvil y verlo en el ordenador <a id="adr-358"></a>

- **Contexto:** el propietario quería enlazar la web con el móvil para ver al momento lo que escanea.
- **Decisión:** no hay nada que emparejar: basta la misma cuenta. El canal de avisos que ya está abierto (`/me/notifications/stream`) gana el evento `scan`, que solo dice qué tanda ha cambiado; la pantalla la vuelve a pedir. En las demás pantallas sale un aviso, una vez por tanda, para verlo. «Escanear con el móvil» espera la primera carta y enseña un QR con la dirección del escáner.
- **Consecuencias:** el QR no da acceso a la cuenta: hay que entrar en el móvil. Entrando por `localhost` no salía; desde el [ADR-360](#adr-360), sí. Al volver la conexión se pide otra vez.

### ADR-359 · La cámara del móvil, vista en el ordenador <a id="adr-359"></a>

- **Contexto:** al escanear con el móvil, en el ordenador solo salía la carta ya leída ([ADR-358](#adr-358)). El propietario quería ver también lo que enfoca la cámara. Hasta ahora ninguna imagen salía del móvil ([ADR-059](#adr-059)).
- **Decisión:**
  - Es una excepción a esa regla, solo entre pantallas de la misma cuenta y solo mientras alguien la mira. Las fotos con las que se lee la carta siguen sin salir del móvil.
  - El móvil envía imágenes pequeñas (480 px, unas ocho por segundo, con el contorno de la carta) y espera a que llegue una para mandar la siguiente: con mala red van menos. El servidor guarda la última en memoria (`CameraRelay`) y la suelta cuando nadie mira.
  - El móvil enseña un ojo mientras se ve en otra pantalla; al tocarlo se deja de enviar hasta volver a abrir la app.
  - Quien del equipo está «viendo como» otra persona no puede mirar su cámara.
- **Alternativa descartada** (desde el [ADR-362](#adr-362) se usan las dos): WebRTC, de móvil a ordenador sin pasar por el servidor. Va más fluido, pero no conecta en algunas redes y con datos móviles haría falta un servidor intermedio de otra empresa.
- **Consecuencias:** estas peticiones no cuentan en el tope por minuto ([ADR-207](#adr-207)) ni en los tiempos de rendimiento. Con varias instancias del servidor, los dos dispositivos tendrían que caer en la misma.

### ADR-360 · El QR abre la app <a id="adr-360"></a>

- **Contexto:** el QR de «Escanear con el móvil» abría el navegador aunque estuviera la app. Android solo abre la app con un enlace si pudo verificar el dominio al instalarla ([ADR-129](#adr-129)).
- **Decisión:** el QR lleva a `/open?to=`. Si Android abre la app, sigue a su sitio; si abre el navegador, un botón pasa a la app (o a la web, si no está instalada) y otro sigue en el navegador. En los demás dispositivos no se ve: sigue a la web.
- **Consecuencias:** no hace falta otra APK. No se abre sola desde el navegador porque Chrome no lo deja sin un toque. Entrando por `localhost` el QR ya sale, con la dirección pública del servidor (`webUrl` de `/system/settings`).

### ADR-361 · Elegir la carta con dudas viendo qué la distingue <a id="adr-361"></a>

- **Contexto:** al revisar lo escaneado, las cartas posibles salían pequeñas y solo con edición y número. En otra pantalla no había forma de saber de qué carta se hablaba, y la cámara del móvil ([ADR-359](#adr-359)) solo se veía en «En directo».
- **Decisión:**
  - Las posibles salen en `hc-card-options`: imagen grande que se puede ampliar, nombre, edición, rareza, tipo, ilustrador y precio. Es la misma pieza al revisar, al confirmar y al buscar a mano.
  - Se guarda lo que se leyó en la carta (`card_scans.read_text`: nombre y número) hasta revisarla. La foto sigue sin guardarse.
  - La cámara del móvil se ve también en Escanear y en Revisar del ordenador (`hc-phone-camera`), y lo que se lee sale en la lista sin recargar.
- **Alternativa descartada:** guardar una foto pequeña de las que no se reconocen. Ayudaría más, pero cambia la regla de no guardar fotos ([ADR-059](#adr-059)): decide el propietario.
- **Consecuencias:** con Escanear o Revisar abiertos en el ordenador, el móvil envía su cámara al encenderla; el ojo lo avisa y lo quita.

### ADR-362 · La cámara del móvil, en vídeo <a id="adr-362"></a>

- **Contexto:** el [ADR-359](#adr-359) enseñaba unas ocho imágenes por segundo a través del servidor. El propietario quiere la cámara duplicada en tiempo real. Aquel ADR descartó WebRTC porque no conecta en todas las redes.
- **Decisión:**
  - Las dos cosas. Se empieza con las imágenes y, en cuanto llega la primera, el ordenador pide el vídeo. Si los dos dispositivos se conectan directamente (WebRTC, 720 px y hasta 30 por segundo), las imágenes se dejan de enviar; si no, se sigue con ellas.
  - El servidor solo pasa la petición y la respuesta entre pantallas de la misma cuenta, en memoria. El vídeo no pasa por él.
  - Sin servidores de fuera (STUN o TURN): funciona en la misma wifi o por Tailscale.
  - El ojo del móvil sigue avisando, y al tocarlo se corta también el vídeo.
- **Consecuencias:** con el móvil en datos y el ordenador en casa, lo normal es quedarse en las imágenes. En vídeo, cada dispositivo conoce la dirección de red del otro: los dos son de la misma persona.

### ADR-363 · Todas las noticias con el mismo estilo, y con foto <a id="adr-363"></a>

- **Contexto:** bajo las cuatro principales ([ADR-351](#adr-351)) las demás eran líneas de texto, y en el dashboard, una lista. Al propietario le gusta el estilo de las grandes. Además, Ramen Para Dos no pone la foto en su feed y MyAnimeList la pone dentro de `media:thumbnail`, que no se leía.
- **Decisión:**
  - En la página, desde 600 px, todas llevan el titular sobre su foto; las principales siguen siendo mayores. Son 22 por página, para llenar las filas. En el dashboard, igual, con la última más grande; sustituye al dibujo del [ADR-274](#adr-274). En el móvil la página no cambia ([ADR-289](#adr-289)), y ahorrando datos siguen en lista.
  - Si el feed no trae foto, se usa la que la web da para compartir el artículo (`og:image`). Se lee el principio de la página, una vez por noticia y hasta diez por minuto, con las mismas comprobaciones de direcciones que los feeds.
- **Consecuencias:** las que ya estaban sin foto se completan solas. Si una web no la da o falla, se queda el fondo de color y no se vuelve a pedir.

### ADR-364 · El móvil, de cámara del ordenador sin QR <a id="adr-364"></a>

- **Contexto:** el vídeo del [ADR-362](#adr-362) iba a tirones: el móvil redibujaba cada fotograma en el mismo hilo que busca la carta. Y para empezar había que leer el QR o ir a Escanear en el móvil.
- **Decisión:**
  - Se envía la señal de la cámara tal cual. Qué parte se ve y el contorno de la carta van aparte por la misma conexión, y los pone el ordenador. Si no conectan a la primera, se prueba tres veces; después se avisa de que la wifi tiene que ser la misma.
  - Al entrar en Escanear en el ordenador, la app abierta en el móvil abre su cámara en ese juego. La primera vez pregunta; se cambia en Escanear o en Ajustes → Aplicación y vale para ese móvil. Una vez por visita: si se cierra en el móvil, no vuelve hasta que se entre otra vez en el ordenador. Si se está escribiendo, solo se avisa.
- **Consecuencias:** solo entre dispositivos de la misma cuenta. La app tiene que estar abierta: un móvil bloqueado no enciende la cámara.

### ADR-365 · Vídeo del móvil nítido desde el principio, y aviso si se para <a id="adr-365"></a>

- **Contexto:** con el [ADR-364](#adr-364) mejoró, pero seguía sin ir bien. Medido: WebRTC empezaba a 300 kbit/s y 480 × 270, y tardaba más de diez segundos en subir, a saltos. Y al pararse la cámara, en el ordenador desaparecía sin más, o se quedaba la última imagen.
- **Decisión:**
  - Se empieza a 2 Mbit/s: 1280 × 720 y 30 imágenes por segundo desde el primer momento. Se prefiere H.264, que casi todos los móviles codifican con un chip; el ordenador guarda 80 ms de margen, y mientras se ve fuera, el móvil busca la carta menos veces por segundo.
  - Si no da para más, baja la nitidez antes que la fluidez.
  - Tres segundos sin una imagen nueva, o el móvil en segundo plano, y el ordenador dice «Cámara no conectada». Al volver, se conecta sola.
- **Consecuencias:** al pasar el ratón por el vídeo sale cómo va («30 fps · H264», y lo que lo frena, si algo lo frena).

### ADR-366 · Si no hay conexión directa, el vídeo pasa por el servidor <a id="adr-366"></a>

- **Contexto:** la conexión directa ([ADR-362](#adr-362)) no siempre se consigue: el móvil entra por la dirección pública, un cortafuegos la corta o están en redes distintas. Quedaban las imágenes sueltas: cada una espera la ida y vuelta de la anterior, y por internet salían 4 o 5 por segundo. Además, si se perdía el aviso del servidor, el móvil dejaba de enviar con la cámara encendida, y el ordenador decía «Cámara no conectada».
- **Decisión:**
  - El móvil comprime lo que se ve (WebCodecs: H.264, o VP8 si no puede) y lo envía a trozos de unos 60 ms, hasta cuatro a la vez. El servidor los ordena y los pasa a quien mira por una respuesta que no termina. Solo están en memoria, nunca se guardan.
  - El ordenador enseña cada imagen a su hora, con el retraso justo para que vayan seguidas. La calidad se ajusta sola a lo que da la red.
  - Se empieza por el servidor y se prueba también la directa: si se consigue, se pasa a ella. Las imágenes sueltas quedan para los navegadores sin WebCodecs.
  - Con la cámara encendida, el móvil pregunta cada 4 s si alguien mira: ya no depende del aviso.
- **Descartado:** un servidor TURN (otro servicio y otro puerto abierto en casa) y WebSocket (otra dependencia para lo mismo).
- **Consecuencias:** el vídeo sí pasa ahora por el servidor propio. Al pasar el ratón por él pone «server» si va por ahí, y el registro del servidor dice cuánto duró y cuánto ocupaba, sin decir de quién. Con varias instancias, los dos dispositivos tienen que caer en la misma, como hasta ahora.

### ADR-367 · Cada noticia cita su fuente <a id="adr-367"></a>

- **Contexto:** el nombre de la fuente salía en pequeño junto a la fecha, sin decir qué era.
- **Decisión:** en todos los sitios pone «Fuente: …». En la página de noticias y en la ficha de un item enlaza a la noticia original; en el dashboard y en el inicio del hobby, donde toda la tarjeta ya es ese enlace, va en el texto.
- **Consecuencias:** una pantalla nueva con noticias la cita igual (`news.source`).

### ADR-368 · La app pide la red local que exige Android 17 <a id="adr-368"></a>

- **Contexto:** con el móvil y el ordenador en la misma wifi, la conexión directa ([ADR-362](#adr-362)) no se conseguía nunca. Desde Android 17, una app con `targetSdk` 37 no puede hablar con otro aparato de la red local sin el permiso `ACCESS_LOCAL_NETWORK`, y el WebView hereda ese bloqueo ([Android](https://developer.android.com/privacy-and-security/local-network-permission)). La nuestra va dirigida a esa versión y no lo pedía. Tampoco había manera de saber qué pasaba en un móvil ajeno.
- **Medido** con la app en un emulador de Android 17 (WebView 145), contra un Chrome de escritorio:

  | Vídeo directo | Sin el permiso | Con el permiso |
  |---|---|---|
  | A una dirección de su misma red | no conecta | conecta en 1,8 s |
  | A una dirección privada de otra red | conecta | conecta en 1,8 s |

  Solo se bloquea la misma red: es el caso de la misma wifi, no el de una red como Tailscale. El vídeo por el servidor funciona en los dos casos.
- **Decisión:**
  - La app declara el permiso, y Android lo pide la primera vez que el ordenador mira la cámara. En `/settings/app` se ve y se cambia. Hasta Android 16 no hace falta.
  - Mientras se ve por el servidor ([ADR-366](#adr-366)), la directa se sigue probando: tres veces seguidas y después cada 20 s. Al dar el permiso o volver a la wifi se pasa a ella sin recargar.
  - Si la app instalada es anterior, o el permiso está denegado, se dice debajo de la imagen cómo arreglarlo.
  - Un códec de vídeo que falla o no da nada en 3 s no se vuelve a usar: se prueba el siguiente.
  - Cada dispositivo cuenta por dónde va el vídeo y cómo (`POST /me/scan-camera/report`), en una línea del registro del servidor sin decir de quién.
- **Descartado:** un servidor de vídeo o TURN en casa (LiveKit, MediaMTX, coturn): en la misma wifi no aporta nada a la conexión directa, y fuera de ella haría lo que ya hace el vídeo por el servidor, con otro servicio y otro puerto abiertos. Bajar el `targetSdk` a 36 evitaría el permiso, pero Google Play acaba exigiendo el último.
- **Consecuencias:** hace falta instalar la app nueva (`home-server.sh app`). La wifi no puede tener aislados a sus aparatos entre sí (algunas redes de invitados): entonces sigue por el servidor.

### ADR-369 · El juego elegido, en la barra de arriba <a id="adr-369"></a>

- **Contexto:** petición del propietario. En las cartas, el juego ([ADR-124](#adr-124)) ocupaba una fila propia bajo la barra en el móvil e iba suelto al lado de las pestañas en el ordenador.
- **Decisión:** `hc-section-switch`, en la barra superior de todas las pantallas del hobby: dice qué juego es y abre un menú con los demás. Cambiar de juego deja en el mismo apartado (el catálogo sigue siendo el catálogo; desde una ficha se va a su lista).
  - Lleva el cuerpo de los botones, el icono con el degradado y la flecha de los desplegables, en el color del hobby.
  - Donde falta sitio cede, por este orden: el nombre de la app, el buscador, el dibujo del hobby y la flecha. El nombre del juego se queda.
  - La opción de un menú en la que se está (`aria-current`) va teñida y con la barrita, como en los desplegables.
- **Consecuencias:** en el móvil no hay ninguna fila de menú sobre la página. Las pestañas del hobby (`hc-hobby-tabs`) son solo del ordenador y se descargan aparte.

### ADR-370 · Dashboards que se ajustan a los datos <a id="adr-370"></a>

> Cómo se reparten los bloques lo sustituye el [ADR-373](#adr-373): ya no queda ningún hueco.

- **Contexto:** petición del propietario: que los bloques midan lo que piden sus datos, sin que cada persona elija tamaños y sin crecer hasta el infinito. Con tamaños a mano ([ADR-039](#adr-039), [ADR-196](#adr-196), [ADR-253](#adr-253)) quedaban huecos en blanco o contenido cortado, y un importe largo se partía con el «€» en otra línea.
- **Decisión:**
  - Nadie elige tamaños. El ancho sale de lo que hay (`spanOf` en `pages/dashboard/layout.ts`: tres items caben en una columna, doce piden tres) y el alto es el del contenido.
  - El tope son 440 px. Si falta más de un poco para verlo entero, «Ver más» lo despliega hasta 1200 px, y desde ahí se desplaza dentro.
  - `hc-widget-grid` coloca los bloques en una a cuatro columnas según el ancho, respetando el orden elegido. Solo adelanta uno si así tapa un hueco, y estira los de una misma fila para que acaben a la vez. En el móvil, una columna.
  - El orden, las secciones y las opciones de cada bloque se siguen eligiendo en el editor.
  - Un importe nunca se parte: si no cabe, se escribe más pequeño. `e2e/mobile.spec.ts` lo vigila en todas sus pantallas.
- **Descartado:** CSS *masonry* (los navegadores no lo tienen todos) y una dependencia para la rejilla: el reparto son unas cien líneas con sus pruebas.
- **Consecuencias:** la V171 borra `x, y, w, h` de los bloques y los tamaños por defecto y mínimos del catálogo de widgets: los tamaños elegidos hasta ahora se pierden. Una web antigua que aún los envíe no falla: se ignoran.

### ADR-371 · La cámara del móvil, al gusto del ordenador <a id="adr-371"></a>

- **Contexto:** petición del propietario: verla más grande, invertirla, ponerla en horizontal o en vertical y elegir su resolución.
- **Decisión:** debajo de la imagen, en `hc-camera-view`: más pequeña o más grande (de 220 a 760 px), girar a cuartos de vuelta, invertir, acercar (1×, 1,5×, 2×, 3×), resolución y pantalla completa.
  - Es solo cómo se ve: el móvil y lo que lee no cambian. El contorno de la carta gira y se acerca con la imagen.
  - La resolución (automática, 360p, 720p o 1080p, por el lado corto) sí llega al móvil, que es quien comprime. Por la conexión directa va en su canal de datos; por el servidor, en `POST /me/scan-camera/stream/film/quality`. Si por el servidor miran varias pantallas, vale la última en pedirla.
  - En automática, 720p por la conexión directa (la mitad con «Ahorro de datos») y hasta 480p por el servidor, menos si la red no da.
  - Se recuerda en ese navegador (`hc.camera.look`), no en la cuenta: depende de la pantalla y de cómo esté puesto el móvil.
- **Consecuencias:** 1080p pide buena wifi. El móvil no da más de lo que saque su cámara.

### ADR-372 · El vídeo por el servidor, fuera del hilo de la página <a id="adr-372"></a>

- **Contexto:** petición del propietario: que la cámara vaya aún más fluida. Su móvil daba 10-12 imágenes por segundo por el servidor. Cada una se recortaba, se comprimía y se enviaba en el mismo hilo que busca la carta y dibuja la pantalla.
- **Medido** en local, con una cámara simulada de 1080 × 1920 a 30 imágenes por segundo, frenando el hilo de la página. Imágenes que se ven por segundo, y lo que pasa entre una y otra en el 95 % de los casos:

  | Freno | Antes | Ahora |
  |---|---|---|
  | 4 veces | 27 · 61 ms | 30 · 50 ms |
  | 8 veces | 22 · 78 ms | 30 · 50 ms |
  | 14 veces, como lo que registró el móvil | 10 · 217 ms | 30 · 50 ms |
  | 20 veces | 5 · 372 ms | 30 · 56 ms |

  Directa, frenada 14 veces: 30 · 50 ms. El freno solo actúa en el hilo de la página: en un móvil los dos comparten procesador, y la mejora puede ser menor.
- **Decisión:**
  - La cámara entrega cada imagen a un hilo aparte (`film.worker.ts`, con `MediaStreamTrackProcessor`), que la recorta, la comprime y la envía. La página solo le pasa qué parte se ve, el contorno de la carta y la sesión. Donde no existe (Safari, Firefox) o el hilo no arranca, se hace en la página, como antes.
  - Cada imagen lleva la hora a la que la hizo la cámara, no a la que se dibujó. Lo que va encima sale siempre con la siguiente: con una cámara lenta, el contorno de la carta no llegaba nunca.
  - Con vídeo, el ordenador deja de esperar imágenes sueltas: esa espera retrasaba hasta 16 s decir «Cámara no conectada»; ahora son unos 5.
  - El móvil dice cuántas imágenes da su cámara, por las dos vías. Con poca luz, Chrome en Android la deja bajar (a unas 15) para que no salga oscura: por debajo de 20, el ordenador dice que falta luz. También sale al pasar el ratón y en el registro del servidor («camera 15 fps»).
- **Descartado:** enseñar las imágenes sin el lienzo intermedio o elegirlas en cada refresco de la pantalla del ordenador: medido, no cambia nada. Y fijar la exposición para mantener 30 imágenes a oscuras: la carta saldría con ruido o con la luz mal al moverse, y es la misma imagen que se lee.
- **Consecuencias:** lo del hilo (`film-sender.ts`, `film.worker.ts`) no puede usar Angular ni la página. No hace falta instalar otra app.

### ADR-373 · Dashboards sin huecos <a id="adr-373"></a>

- **Contexto:** petición del propietario, con una captura de su ordenador: bajo un bloque corto quedaba un hueco de 400 × 460 px, porque un bloque ancho solo se estiraba hacia la derecha ([ADR-370](#adr-370)). Dentro de los bloques también sobraba sitio: doce portadas en filas de nueve y tres, o una gráfica pequeña en un bloque alto.
- **Decisión:**
  - Los bloques van en filas que ocupan siempre todo el ancho y acaban a la vez. Una fila son de uno a cinco bloques seguidos, en uno o varios montones. Se calculan todas las maneras de repartirlos y se queda la que menos sitio desaprovecha: lo que habría que estirar, lo que quedaría tras «Ver más», las portadas que faltarían en la última fila y cuánto se aparta del ancho y del orden que pide cada uno.
  - Para compararlas, cada bloque se mide con todos los anchos posibles de una vez, antes de pintarlo.
  - Lo que sobra de alto lo llena el contenido: crecen la gráfica y las portadas, y las listas se reparten. Un valor sin nada con que compararse sale en grande y en el centro; una sola portada, con su nombre al lado.
  - Las portadas por fila se eligen para que ninguna fila quede a medias (doce donde caben nueve son dos de seis); si no puede ser, la última se estira.
- **Descartado:** dejar huecos pequeños y estirar solo los grandes: el límite siempre acaba viéndose.
- **Consecuencias:** al cambiar los datos, un bloque puede cambiar de ancho o de sitio. `layout.spec.ts` comprueba con 300 repartos al azar que no se pisan ni dejan hueco, y `e2e/personalize.spec.ts`, en la pantalla con tres anchos.

### ADR-374 · La cámara a pantalla completa y la mesa de escanear <a id="adr-374"></a>

> La vista normal, y la completa en horizontal, las cambia el [ADR-383](#adr-383).

- **Contexto:** petición del propietario: la pantalla completa dejaba la cámara del móvil entre dos barras negras. La quiere partida en dos, con la cámara muy grande arriba y las cartas que van saliendo debajo, con un marco propio, y la pantalla de escanear con el mismo estilo.
- **Decisión:**
  - A pantalla completa, arriba la cámara, tan grande como quepa sin cortar la carta; debajo, las cartas numeradas, con la última delante y su precio. Las que no caben, bajando.
  - A los lados, en vez de negro: la luz de lo que se está viendo, la última carta en grande y los controles. Esa luz son 12 × 8 puntos que se copian del vídeo cada 0,4 s y se estiran, sin desenfoque: no le quita fluidez.
  - Un solo marco para todo lo que enfoca una cámara, la de aquí o la del móvil (`LENS`, en `shared/scan/lens.ts`): filo con la chispa, esquinas de visor y halo. Se enciende con cada carta nueva.
  - Escanear es una mesa (`DESK`): lo que enfoca a un lado y lo que sale al otro, a la vista las dos cosas. Con el móvil enlazado, sus cartas salen ahí mismo, sin ir a otra pantalla (`LiveScan`). Lo mismo en «En directo».
  - Con la cámara apagada, el marco se queda con lo que se puede hacer: encenderla, elegir fotos o buscar a mano. Se quitan los dos textos que explicaban la pantalla.
- **Descartado:** llenar todo el ancho con la imagen: el móvil la envía de pie, y cortaría la carta. Para verla más ancha están «Girar» y «Acercar».
- **Consecuencias:** hay una sola `hc-camera-view` por pantalla, fuera de las partes que cambian al llegar una carta: si se volviera a crear, el navegador saldría de la pantalla completa.

### ADR-375 · Los dashboards llenan justo la pantalla <a id="adr-375"></a>

- **Contexto:** petición del propietario, con una captura de su ordenador: los bloques ya no dejaban huecos entre ellos ([ADR-373](#adr-373)), pero el dashboard acababa a media pantalla. Quiere que la llene justa.
- **Decisión:**
  - `roomFor` mide lo que queda de ventana, descontado lo que va encima y debajo, y `pack` reparte ese alto entre las filas. Si el contenido no cabe, todo sigue como antes y la página se desplaza.
  - No crece todo por igual: `growOf` dice cuánto gana cada bloque con más alto. Las noticias y las portadas, mucho; una lista, algo; un «Nada por aquí todavía», nada.
  - Si aun así sobra, letras e iconos van un 10, un 20 o un 30 % más grandes, lo más que quepa.
  - Con el alto ya dado, las portadas se reparten en las filas con las que salen más grandes (`tileIn`), y no se estira un bloque cuyas portadas ya no pueden crecer.
  - En el móvil, y con una sola columna, nada de esto: se baja como siempre.
- **Descartado:** agrandar solo las noticias: sin ellas, el hueco seguiría ahí. Y estirar los bloques sin agrandar lo de dentro: el hueco pasaría a estar en cada uno.
- **Consecuencias:** el mismo dashboard se ve distinto en cada pantalla, y cambia al estirar la ventana. `e2e/personalize.spec.ts` comprueba con tres tamaños que llega al final sin desplazarse ni cortar nada.

### ADR-376 · Una carta repetida en un sobre es otra copia <a id="adr-376"></a>

- **Contexto:** el propietario avisó de que, abriendo sobres, una carta repetida se leía pero no se sumaba. La lectura automática no añade dos veces seguidas la misma, para no contar una que se ha quedado delante ([ADR-215](#adr-215)): la dejaba como «repetida», a la espera de un toque en «+1».
- **Decisión:** abriendo sobres, si la carta se ha retirado y vuelve a salir la misma, es otra copia y se añade sola. Retirada quiere decir 0,6 s sin verse una carta bien puesta ni nada parecido a ella: un reflejo o perder los bordes un momento no cuentan.
  - Fuera de los sobres sigue igual, con «+1». Ese botón sale ahora también encima de la cámara, junto al número de copias.
- **Consecuencias:** poner la copia justo encima, sin que se vea la mesa entre las dos, no se distingue de no haberla movido. Para eso está «+1».

### ADR-377 · Con el ordenador delante, la carta se elige en él <a id="adr-377"></a>

- **Contexto:** petición del propietario: si la cámara se está viendo en el navegador, la pregunta de qué carta es debe salir solo allí, y no en el móvil.
- **Decisión:**
  - Mientras otra pantalla mira (`CameraMirror.watched`), el móvil no abre ninguna ventana y sigue escaneando. Una dudosa dice «Elígela en el ordenador».
  - En el ordenador, `hc-card-choice` pregunta por la que más lleva esperando, sin tapar la cámara: en Escanear, en «En directo» y a pantalla completa, con su buscador. Pregunta por las dudosas, y por todas si el móvil tiene puesto «Confirmar cada carta».
  - El aviso del servidor lleva qué carta se acaba de decir cuál es (`chosen`). El móvil la da por buena en cuanto acaba de leer su idioma. Lo que se deja para luego queda en «Revisar».
  - Si se cierra el ordenador, el móvil solo pregunta por la última: la que se tiene delante.
- **Descartado:** preguntar en los dos y quedarse con la primera respuesta: la ventana del móvil para la cámara, que es lo que se quería evitar.
- **Consecuencias:** una pestaña que miraba la cámara del móvil y enciende la suya no cuenta como otra pantalla, aunque el servidor tarde unos segundos en olvidarla.

### ADR-378 · La pantalla completa toma los colores de la carta <a id="adr-378"></a>

- **Contexto:** petición del propietario: a pantalla completa seguía viéndose mucho negro. La luz de los lados se copiaba del vídeo ([ADR-374](#adr-374)), y una mesa oscura daba una luz oscura.
- **Decisión:**
  - El fondo son los colores de la última carta, tomados de su portada, sobre los del hobby: no depende de lo que enfoque la cámara. Va detrás de todo, también de la fila de cartas.
  - A la izquierda, la última carta en grande con su precio. A la derecha, lo que hay que elegir o, si no hay nada, cómo va la tanda: el sobre, cuántas cartas, cuánto suman y la que más vale (`hc-scan-board`).
  - Siempre en oscuro, con cualquier tema: encima van colores vivos.
  - Si hay algo que elegir, tiene sitio reservado aunque la cámara vaya a lo ancho.
- **Descartado:** el lienzo que copiaba el vídeo cada 0,4 s: sobra.

### ADR-379 · La administración cambia las expansiones y las series <a id="adr-379"></a>

- **Contexto:** petición del propietario: poder modificar las listas originales; por ejemplo, en Pokémon faltan las promos. La fuente las trae, pero en su propia expansión («MEP Black Star Promos»), y no dice con cuál salió cada una.
- **Decisión:**
  - Quien tiene `content.item.write` edita desde la página de la expansión («Editar lista»): añade cartas buscándolas o abriendo otra expansión y marcando todas o unas cuantas por sus números, quita las que sobran y las devuelve.
  - Se guarda solo la diferencia con la fuente, en `set_edits`: una importación no la borra, y lo nuevo de la fuente sigue entrando solo.
  - Una carta añadida está en las dos expansiones y cuenta en las dos. Va al final, con el código de la suya delante del número («MEP103»), para no confundirse con el de la expansión.
  - Solo entra lo del mismo tipo y juego. Tiene que quedar al menos una de las suyas (`set-empty`): sin ninguna, la expansión dejaría de existir.
  - Vale igual para las series (el juego base y sus expansiones), y cada cambio queda en la auditoría.
- **Descartado:** cambiar el atributo «expansión» de la carta: la siguiente importación lo devolvería, y perdería la suya. Y adivinar la expansión de cada promo por la fecha: se equivocaría y habría que repasarlas igual.
- **Consecuencias:** `ItemCatalog.catalogSetOf` sigue diciendo la expansión original de una carta; `catalogSetsOf`, todas en las que está. El filtro por expansión del catálogo usa el atributo, así que no enseña las añadidas. Al unir dos items, los cambios pasan al que queda.

### ADR-380 · Compras y ventas en gráficas, con el antes y el ahora <a id="adr-380"></a>

- **Contexto:** petición del propietario: gráficas más visuales en compras y ventas; lo de «valor anterior» y «valor actual» se había quedado atrás. Eran barras de lo ganado cada mes, dos listas de texto y una tabla.
- **Decisión:**
  - «Antes y ahora»: lo pagado y lo que vale hoy lo que queda por vender, y su línea día a día, con lo ganado en verde y lo perdido en rojo entre las dos (`/me/ledger/worth`). Sale de los precios guardados de cada día.
  - «Lo que más ha cambiado», de lo que queda y de lo vendido, en lugar de lo que más y lo que menos ha dejado: así se ve también lo que aún no se ha vendido.
  - «Mes a mes»: lo comprado y lo vendido, la ganancia y el acumulado.
  - Un importe que cambia se dibuja siempre igual (`hc-money-move`): antes, ahora, diferencia, y dos puntos en una regla que comparten las filas de la lista. También en «Gastos y valor».
  - Un intercambio, con lo dado y lo recibido enfrentados, ese día y hoy.
  - Los mismos colores en todas: naranja lo que se pone, azul lo que se recibe o vale (`--hc-money-out`, `--hc-money-in`), comprobados para quien no distingue bien los colores; ganar y perder llevan además signo y flecha. Los números están también en una tabla.
- **Descartado:** una biblioteca de gráficas: son dos formas, y pesaría más que toda la página.
- **Consecuencias:** la línea empieza el día en que se empezaron a guardar precios, no el de la primera compra. Lo que no está en el catálogo no tiene precio de hoy y no cuenta en «Antes y ahora».

### ADR-381 · Lo que tiene un orden se coloca arrastrando <a id="adr-381"></a>

- **Contexto:** petición del propietario: poder arrastrar los módulos en administración para colocarlos. El orden se cambiaba con flechas, de uno en uno, y el de los hobbies, con un número en su ficha.
- **Decisión:**
  - Se arrastran por su asa los módulos de un hobby, las entradas de su menú, los hobbies y las entradas del menú general (cada una entre las de su nivel). Con el teclado, el asa se mueve con las flechas arriba y abajo.
  - Un módulo no tiene orden propio: lo que se ve en la web son sus secciones. Mover un módulo mueve juntas las suyas en el menú de ese hobby. Los que no tienen ninguna (Logros, Reseñas…) van aparte, sin asa.
  - Se guarda la lista entera al soltar (`/admin/hobbies/order`, `/admin/hobbies/{id}/menu/order`), y el menú de quien lo cambia se actualiza al momento.
- **Descartado:** arrastrar la fila entera: en el móvil no se podría bajar la página.
- **Consecuencias:** desaparece el campo «Orden» de la ficha del hobby. Los estados de seguimiento siguen con flechas: son tres o cuatro.

### ADR-382 · El estado de un juego sigue a lo que se juega en Steam <a id="adr-382"></a>

- **Contexto:** petición del propietario: lo pendiente que registra horas debe pasar a «Jugando», y lo que lleva dos semanas sin abrirse, a pendiente. Hasta ahora, Steam solo ponía estado a los juegos nuevos ([ADR-243](#adr-243)).
- **Decisión:**
  - Pendiente o en pausa, y se ha jugado después de ponerlo así: pasa a «Jugando».
  - Jugando, y han pasado dos semanas sin abrirlo: pasa a pendiente. Con todos los logros, a completado.
  - Lo terminado, lo completado y lo abandonado no se tocan, salvo un terminado que se completa. Un juego que no tiene estado sigue sin él.
  - Lo puesto a mano manda durante dos semanas: `user_items.status_since` dice desde cuándo está así. Volver a pendiente no se publica en la actividad.
  - Cada cuenta lo puede quitar en la página de Steam (`auto_status`, puesto de serie).
  - Steam se consulta cada 6 horas, no cada 24, para que el cambio se note el mismo día.
- **Descartado:** cambiar el estado con cada minuto que suma: quien lo pone en pendiente después de jugar lo vería volver a «Jugando» sin haberlo abierto.
- **Consecuencias:** un juego que no se ha abierto nunca en Steam no cambia: puede estar jugándose en otra consola. Otra plataforma que diga cuándo se usó algo pasa por `CollectionTransfers.follow`.

### ADR-383 · La cámara del móvil, igual de grande con y sin pantalla completa <a id="adr-383"></a>

- **Contexto:** petición del propietario: la vista normal no gustaba (dos recuadros de puntos y mucho hueco); a pantalla completa los controles cambiaban de sitio, y en horizontal la cámara dejaba los lados vacíos.
- **Decisión:**
  - Una sola mesa en los dos modos: la última carta, la cámara en medio y, al otro lado, lo que hay que elegir o cómo va la tanda, sobre los colores de la carta ([ADR-378](#adr-378)). Mientras se espera al móvil, el código QR sale en el mismo marco.
  - Los controles van debajo de la cámara, centrados. A pantalla completa no se mueven de ese punto al girar, con más o menos cartas ni al salir un aviso: la fila de cartas mide siempre lo mismo y los avisos se ponen encima de la imagen.
  - A pantalla completa y en horizontal, la cámara llega a los bordes y enseña también lo que el móvil recortaba (`widen`). Lo demás va encima, translúcido.
  - De serie sale al tamaño más grande que cabe con los controles a la vista; se puede dejar más pequeña.
  - En pantallas estrechas va todo en una columna.
- **Descartado:** estirar la imagen para llenar la pantalla: deformaría la carta.
- **Consecuencias:** si la pantalla es más ancha que el vídeo (16:9), quedan dos franjas con los colores de la carta.
