# 03 · Dominios DDD (bounded contexts)

Cada contexto es un módulo Spring Modulith ([02](02-arquitectura.md)). Se indica: responsabilidad, agregados, invariantes clave, eventos publicados y dependencias.

## Mapa de contextos

```
                 ┌──────────────┐
                 │   Identity   │◄────────────── todos (userId)
                 └──────┬───────┘
                        │
   ┌───────────────┐    │    ┌──────────────┐
   │ Entitlements  │◄───┼────┤ Configuration│◄──── Content, Navigation, Dashboard
   └──────▲────────┘    │    └──────▲───────┘
          │             │           │
   ┌──────┴───┐   ┌─────▼──────┐   ┌┴────────────┐
   │Navigation│   │  Content   │◄──┤ Integration │
   └──────────┘   └─────▲──────┘   └─────────────┘
                        │
     ┌──────────────────┼───────────────────┬───────────────┐
┌────┴──────┐  ┌────────┴───┐  ┌────────────┴─┐  ┌──────────┴──┐
│Collection │  │  Reviews   │  │ Marketplace  │  │  Community  │
└────┬──────┘  └────────────┘  └──────────────┘  └─────────────┘
     │ eventos
┌────▼─────┐   ┌──────────────┐   ┌──────────┐   ┌──────────────┐
│  Social  │──►│ Notification │   │   News   │   │  Dashboard   │
└──────────┘   └──────────────┘   └──────────┘   └──────────────┘
  Transversales: Files, Audit, Moderation, Billing (pagos)
```

---

## Identity <a id="identity"></a>
**Paquete:** `identity` · **Fase:** 2

Autenticación, cuentas, perfil, ajustes, roles y permisos.

- **Agregados:** `User` (credenciales, estado, roles), `Profile` (nombre público, avatar, bio, visibilidad), `UserSettings` (idioma, tema, privacidad, notificaciones).
- **Invariantes:** email y `username` únicos (se guardan en minúsculas); solo las cuentas `ACTIVE` (email verificado, no suspendidas ni borradas) pueden autenticarse ([ADR-021](08-registro-decisiones.md#adr-021)); los refresh tokens se rotan y un token reutilizado revoca toda la familia; nadie puede cambiar su propio estado/roles desde administración y los roles ADMIN/SUPER_ADMIN solo los asigna quien tiene `admin.role.manage`.
- **Eventos** (`identity.events`): `UserRegistered`, `UserEmailVerified`, `UserLoggedIn`, `LoginFailed`, `PasswordChanged`, `RefreshTokenReused`, `UserStatusChanged`, `UserRolesChanged`, `UserDeletionRequested`, `UserDataExported`.
- **Depende de:** Entitlements (asigna el plan FREE al registrar, [ADR-023](08-registro-decisiones.md#adr-023)) y Notification (emails).

## Entitlements <a id="entitlements"></a>
**Paquete:** `entitlements` · **Fase:** 2 (motor) / Premium (planes de pago)

Resuelve qué capacidades tiene un usuario. Sustituye al "Premium Engine".

- **Agregados:** `Plan` (FREE, PREMIUM, PREMIUM_PLUS) con `PlanFeature`; `Feature` (clave, tipo booleano o con límite); `UserSubscription`; `UserEntitlement` (solo concesiones manuales y promociones; el efectivo se calcula, [ADR-022](08-registro-decisiones.md#adr-022)).
- **Invariantes:** todo usuario tiene exactamente una suscripción activa (FREE por defecto); el entitlement efectivo = features del plan + concesiones manuales vigentes.
- **API pública:** `EntitlementService` (`has`, `limit`, `require`, `requireBelowLimit`, `assignDefaultPlan`, `effective`, `grant`) y la anotación `@RequiresFeature` para endpoints.
- **Eventos:** `EntitlementGranted` (`EntitlementsChanged` cuando existan planes de pago).
- **Depende de:** nada (Identity la invoca).

## Configuration <a id="configuration"></a>
**Paquete:** `configuration` · **Fase:** 3

Metadatos de la plataforma: hobbies, módulos, tipos de contenido, schemas, atributos, categorías, tags, widgets disponibles, menús, temas e integraciones.

- **Agregados:**
  - `Hobby` (slug, nombre i18n, icono, estado `DRAFT/ACTIVE/ARCHIVED`) con sus `HobbyModule` (módulo habilitado + config JSON).
  - `Module` (catálogo fijo de módulos que existen en código: `COLLECTION`, `WISHLIST`, `TRACKING`, `LISTS`, `REVIEWS`, `STATISTICS`, `ACHIEVEMENTS`, `MARKETPLACE`, `COMMUNITY`, `NEWS`).
  - `ContentType` (pertenece a un Hobby; p.ej. Game, Card, Deck) con su `ContentSchema` versionado y sus `AttributeDefinition`.
  - `Category` (árbol por hobby), `Tag` (por hobby).
  - `MenuDefinition` (ítems de menú con condiciones: módulo, permiso, feature).
  - `WidgetDefinition` (widgets disponibles y su config schema).
- **Invariantes:** un `ContentSchema` publicado es inmutable; cambiarlo crea una versión nueva. Solo se pueden eliminar atributos opcionales sin datos o mediante migración explícita. Un hobby solo pasa a `ACTIVE` si tiene al menos un ContentType con schema publicado.
- **Eventos:** `HobbyActivated`, `ContentSchemaPublished`, `MenuChanged`.
- **Depende de:** nada (lo leen los demás).

## Navigation <a id="navigation"></a>
**Paquete:** `navigation` · **Fase:** 3

Compone el menú de un usuario. No tiene datos propios: combina `MenuDefinition` + hobbies del usuario + módulos activos + permisos + entitlements. Resultado cacheable por usuario, invalidado con `MenuChanged`, `EntitlementsChanged` y cambios en `UserHobby`.

## Content <a id="content"></a>
**Paquete:** `content` · **Fase:** 4

Catálogo universal de items.

- **Agregados:** `Item` (contentType, schemaVersion, título, slug, atributos JSONB, categorías, tags, imágenes, origen `ADMIN/INTEGRATION/USER`, estado `PENDING_REVIEW/PUBLISHED/REJECTED/MERGED`), `ItemRelation` (p.ej. *carta pertenece a set*, *DLC de juego*, *volumen de serie*).
- **Invariantes:** los atributos validan contra el schema de su versión; un item de origen `USER` empieza en `PENDING_REVIEW` y no es visible para terceros hasta publicarse; items duplicados se fusionan (`MERGED` → apunta al canónico).
- **Eventos:** `ItemPublished`, `ItemUpdated`, `ItemMerged`.
- **Depende de:** Configuration.

## Collection <a id="collection"></a>
**Paquete:** `collection` · **Fase:** 5

Relación del usuario con los items: módulos Collection, Wishlist, Tracking y Lists.

- **Agregados:** `UserHobby` (hobbies que sigue el usuario), `UserItem` (usuario + item, con `in_collection`, `in_wishlist`, `tracking_status`, cantidad, condición, valor, notas, progreso, puntuación personal), `UserList` (lista personalizada ordenada, pública o privada).
- **Invariantes:** un `UserItem` por (usuario, item); `tracking_status` debe ser uno de los estados configurados para el ContentType (p.ej. Game: `PLAYING, COMPLETED, BACKLOG, DROPPED`); límites de colección según entitlement.
- **Eventos:** `ItemAddedToCollection`, `ItemAddedToWishlist`, `TrackingStatusChanged`, `ListCreated`.
- **Depende de:** Content, Configuration, Entitlements.

## Dashboard <a id="dashboard"></a>
**Paquete:** `dashboard` · **Fase:** 6

- **Agregados:** `Dashboard` (usuario, nombre, visibilidad, layout), `DashboardWidget` (definición de widget, posición `x,y,w,h`, config), `DashboardTemplate` (compartible, creado por admin o usuarios).
- **Invariantes:** un widget solo se puede añadir si su módulo está activo y el usuario tiene el entitlement; número de dashboards limitado por entitlement.
- **Depende de:** Configuration, Entitlements, y las APIs de lectura de los módulos que alimentan widgets.

## Social <a id="social"></a>
**Paquete:** `social` · **Fase:** 8

- **Agregados:** `Follow` (unidireccional), `Friendship` (bidireccional con estados `PENDING/ACCEPTED/BLOCKED`), `Activity` (feed: actor, verbo, objeto, visibilidad), `ActivityComment`, `ActivityReaction`, `Mention`.
- **Invariantes:** no se puede seguir/añadir a uno mismo; un bloqueo oculta actividad en ambos sentidos; la visibilidad de actividad respeta los ajustes de privacidad.
- **Escucha:** eventos de Collection, Reviews, Community para generar actividades.
- **Eventos:** `UserFollowed`, `FriendRequestSent`, `FriendRequestAccepted`, `ActivityCommented`.

## Notification <a id="notification"></a>
**Paquete:** `notification` · **Fase:** 8 (in-app) / 9 (email, web push) / Móvil (FCM)

- **Agregados:** `Notification` (destinatario, tipo, payload, leída), `NotificationPreference` (por tipo y canal), `DeviceToken`.
- **Escucha:** eventos de todos los módulos y decide por preferencias del usuario qué canales usar.

## Community <a id="community"></a>
**Paquete:** `community` · **Fase:** 10

- **Agregados:** `Community` (opcionalmente ligada a un hobby, pública/privada), `CommunityMember` (rol `OWNER/MODERATOR/MEMBER`), `Forum`, `Topic`, `Post`.
- **Invariantes:** solo miembros escriben en comunidades privadas; un topic bloqueado no admite posts.

## News <a id="news"></a>
**Paquete:** `news` · **Fase:** 11

- **Agregados:** `NewsSource` (RSS/API, hobby), `NewsArticle` (título, resumen, url, imagen, hobby, items relacionados). Importación programada.

## Reviews, Statistics, Achievements <a id="engagement"></a>
**Paquete:** `engagement` · **Fase:** 12

- `ItemReview` (una por usuario e item, puntuación + texto). `Achievement` (definición configurable con regla) y `UserAchievement`. Statistics son proyecciones de lectura sobre Collection (no agregado propio).

## Marketplace <a id="marketplace"></a>
**Paquete:** `marketplace` · **Fase:** 15

- **Agregados:** `Listing` (venta / intercambio, item, condición, precio, estado), `Offer` (sobre un listing, contraoferta), `Transaction` (estados `PENDING_PAYMENT → PAID → SHIPPED → COMPLETED / DISPUTED / CANCELLED`), `MarketplaceFeedback` (reputación).
- **Invariantes:** solo se puede publicar un listing de un `UserItem` en colección; una oferta aceptada cierra el listing; el feedback solo tras transacción completada.
- **v1 sin pagos en plataforma** ([ADR-011](08-registro-decisiones.md#adr-011)): la transacción registra el acuerdo entre usuarios (`AGREED → SHIPPED → COMPLETED / CANCELLED / DISPUTED`). Pagos con Stripe Connect en v2.

## Integration <a id="integration"></a>
**Paquete:** `integration` · **Fase:** 7 (IGDB) y siguientes

Conectores con catálogos externos. Cada conector mapea datos externos a `Item` + atributos del ContentType destino.
- **Agregados:** `Integration` (proveedor, credenciales cifradas, mapeo), `IntegrationJob` (import completo/incremental, estado, estadísticas), `ExternalReference` (item ↔ id externo).

## Transversales

| Módulo | Responsabilidad |
|--------|----------------|
| `files` | Subida, metadatos y URLs firmadas (S3). Validación de tipo y tamaño. |
| `audit` | `audit_logs` de acciones sensibles (login, fallos de login, cambios de contraseña, rol y estado, concesiones, export, baja). Escucha eventos con entrega fiable (Modulith). Desde Fase 2. |
| `notification` | Fase 2: solo `EmailSender` (SMTP: Mailpit en local, Resend en prod). Resto en Fases 8-9. |
| `system` | Endpoints técnicos de la plataforma (`/api/v1/system/info`). |
| `moderation` | Reportes de usuarios sobre items, posts, perfiles, listings; acciones de moderación. |
| `billing` | Integración con Stripe: Billing para Premium (Fase 14) y Connect para Marketplace v2 ([ADR-011](08-registro-decisiones.md#adr-011)). |
| `shared` | Tipos comunes (ids, paginación, errores, i18n). Sin lógica de negocio. |
