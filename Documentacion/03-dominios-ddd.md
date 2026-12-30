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
  Transversales: Files, Audit, Moderation, Billing (pagos), Messaging (mensajes directos y bandeja única, Fase 24), Support (ayuda y sugerencias)
```

---

## Identity <a id="identity"></a>
**Paquete:** `identity` · **Fase:** 2

Autenticación, cuentas, perfil, ajustes, roles y permisos.

- **Agregados:** `User` (credenciales, estado, roles), `Profile` (nombre público, avatar, bio, visibilidad), `UserSettings` (idioma, tema, privacidad, notificaciones).
- **Invariantes:** email y `username` únicos (se guardan en minúsculas); solo las cuentas `ACTIVE` (email verificado, no suspendidas ni borradas) pueden autenticarse ([ADR-021](08-registro-decisiones.md#adr-021)); los refresh tokens se rotan y un token reutilizado revoca toda la familia; nadie puede cambiar su propio estado/roles desde administración y los roles ADMIN/SUPER_ADMIN solo los asigna quien tiene `admin.role.manage`.
- **Cuentas externas (Fase 9, [ADR-046](08-registro-decisiones.md#adr-046)):** login y vinculación con Google (OIDC + PKCE); una cuenta de Google en un solo usuario; desvincular exige otra forma de entrar; al entrar con un email verificado por Google se vincula la cuenta con ese email (si no estaba verificada, pierde la contraseña).
- **Login desde la app móvil (Fase 16, [ADR-058](08-registro-decisiones.md#adr-058)):** `AppLoginCodes` emite al volver de Google un código de un solo uso (2 min) que la app canjea por su sesión; el login con Google empezado en la app nunca pone la cookie en el navegador del sistema.
- **Grafo social (Fase 8, [ADR-044](08-registro-decisiones.md#adr-044)):** `Follow`, `Friendship` (`PENDING/ACCEPTED/DECLINED`; una por pareja) y `Block`. No se puede seguir, pedir amistad ni bloquear a uno mismo; un bloqueo borra follows y amistad e impide relaciones nuevas en ambos sentidos.
- **API pública:** `UserDirectory` (usuario activo por nombre o id, ajustes de privacidad y `canViewProfile` / `canSee`: PUBLIC, FRIENDS con amistad aceptada, PRIVATE; bloqueos en cualquier sentido), `SocialGraph` (seguidos, amigos, bloqueos), `UserContacts` (email e idioma de cuentas activas y verificadas, para enviar avisos) y `PersonalDataContributor` (cada módulo aporta su sección a la exportación RGPD) para otros módulos.
- **Eventos** (`identity.events`): `UserRegistered`, `UserEmailVerified`, `UserLoggedIn`, `LoginFailed`, `PasswordChanged`, `RefreshTokenReused`, `UserStatusChanged`, `UserRolesChanged`, `UserDeletionRequested`, `UserDataExported`, `UserFollowed`, `FriendRequestSent`, `FriendRequestAccepted`, `UserBlocked`, `UserAnonymized` (al anonimizar una cuenta borrada: cada módulo borra sus datos personales).
- **Depende de:** Entitlements (asigna el plan FREE al registrar, [ADR-023](08-registro-decisiones.md#adr-023)). Los emails los envía `shared.mail`.

- **Preferencias de interfaz (0.18.1, [ADR-067](08-registro-decisiones.md#adr-067)):** apariencia (color, esquinas, densidad) e inicio (dashboard fijo o rotando) en `user_settings.preferences`.
- **Seguridad de la cuenta (Fase 24, [ADR-093](08-registro-decisiones.md#adr-093)):** verificación en dos pasos (`MfaService`, TOTP y códigos de recuperación), retos del inicio de sesión, sesiones propias y dispositivos (`AccountSecurityService`) e historial de seguridad (`SecurityHistory`). Contratos en `shared.security`: `MfaGuard` (exigirla) y `MfaRequirement` (quién la necesita; Shops lo implementa).

- **Apariencia (Fase 25, [ADR-098](08-registro-decisiones.md#adr-098)):** la apariencia de cada persona (tema, botones, letra, fondo, listas, tarjetas, accesibilidad y color de cada hobby) es una preferencia de la cuenta que valida Identity; el frontend la aplica.

## Entitlements <a id="entitlements"></a>
**Paquete:** `entitlements` · **Fase:** 2 (motor) / Premium (planes de pago)

Resuelve qué capacidades tiene un usuario. Sustituye al "Premium Engine".

- **Agregados:** `Plan` (FREE, PREMIUM, PREMIUM_PLUS) con `PlanFeature`; `Feature` (clave, tipo booleano o con límite); `UserSubscription`; `UserEntitlement` (solo concesiones manuales y promociones; el efectivo se calcula, [ADR-022](08-registro-decisiones.md#adr-022)).
- **Invariantes:** todo usuario tiene exactamente una suscripción activa (FREE por defecto); el entitlement efectivo = features del plan + concesiones manuales vigentes.
- **Fase 14 ([ADR-051](08-registro-decisiones.md#adr-051), [ADR-052](08-registro-decisiones.md#adr-052)):** plan `PREMIUM` activo; `changePlan` (lo usa Billing) cambia el plan activo cerrando el anterior; planes públicos en `GET /plans`.
- **API pública:** `EntitlementService` (`has`, `limit`, `require`, `requireBelowLimit`, `assignDefaultPlan`, `effective`, `grant`) y la anotación `@RequiresFeature` para endpoints.
- **Eventos:** `EntitlementGranted` (`EntitlementsChanged` cuando existan planes de pago).
- **Depende de:** nada (Identity la invoca).

- **Suscripción manual (0.18.1, [ADR-068](08-registro-decisiones.md#adr-068)):** `EntitlementService.subscription`; administración da, alarga o quita un plan `MANUAL` que caduca solo.
## Configuration <a id="configuration"></a>
**Paquete:** `configuration` · **Fase:** 3 ✅

Metadatos de la plataforma: hobbies, módulos por hobby, tipos de contenido, schemas versionados de atributos, categorías, tags, menús, ajustes del sistema y el catálogo de widgets y temas de dashboard (tablas de la Fase 3; gestión y API `WidgetCatalog` en la Fase 6).

- **Agregados:**
  - `Hobby` (slug, nombre/descripción i18n, icono, color, orden, estado `DRAFT/ACTIVE/ARCHIVED`) con sus módulos (`hobby_modules`: habilitado, config JSON, feature requerida).
  - Un módulo apagado desaparece de todo su hobby (notas, ordenaciones, listados, cifras, perfil); los datos se conservan ([ADR-092](08-registro-decisiones.md#adr-092)).
  - `Module`: catálogo fijo (`COLLECTION`, `WISHLIST`, `TRACKING`, `LISTS`, `REVIEWS`, `STATISTICS`, `ACHIEVEMENTS`, `MARKETPLACE`, `COMMUNITY`, `NEWS`) con `available` = el módulo existe en código. Un hobby puede tener un módulo habilitado antes de que exista; solo cuenta (menú, API pública) cuando está disponible.
  - `ContentType` (código `UPPER_SNAKE` único por hobby, nombre i18n, icono, coleccionable, con seguimiento, schema publicado actual).
  - `ContentSchema` versionado (`DRAFT → PUBLISHED → DEPRECATED`) con sus `AttributeDefinition` (clave camelCase, etiqueta i18n, tipo, obligatorio, opciones, reglas, buscable, filtrable, grupo, orden).
  - `Category` (árbol por hobby), `Tag` (por hobby).
  - `MenuItem` (scope, audiencia, ruta con plantillas, condiciones: módulo, permiso, feature; un nivel de anidación).
  - `SystemSetting` (clave → valor JSON).
- **Invariantes:** un schema publicado es inmutable; cambiarlo = borrador nuevo (versión + 1, copia la publicada); un solo borrador por tipo; publicar exige ≥ 1 atributo y deja la versión anterior `DEPRECATED`. Un hobby solo pasa a `ACTIVE` con ≥ 1 tipo con schema publicado; solo se borran (lógicamente) hobbies no activos. Las categorías no forman ciclos. Las rutas de menú son internas (`/…`). Los textos i18n exigen `es`.
- **API pública:** `HobbyCatalog` (hobbies activos con módulos efectivos, tipos de contenido, schema publicado, categorías y tags), `MenuCatalog`, `AttributeValidator`, `SystemSettings` (`registration.open`, `platform.announcement`, …).
- **Caché:** hobbies activos, menú y ajustes en memoria; cualquier escritura de configuración la vacía entera ([ADR-029](08-registro-decisiones.md#adr-029)).
- **Depende de:** nada. (Identity lo usa para `registration.open`.)

### Formato de los valores de atributos <a id="valores-atributos"></a>
Validados por `AttributeValidator` ([ADR-030](08-registro-decisiones.md#adr-030)):

| Tipo | Valor JSON | Reglas |
|---|---|---|
| STRING | texto | minLength, maxLength, pattern |
| TEXT | texto | minLength, maxLength |
| INTEGER | entero | min, max |
| DECIMAL | número | min, max |
| BOOLEAN | `true`/`false` | — |
| DATE | `"AAAA-MM-DD"` | — |
| ENUM | valor de una opción | opciones |
| MULTI_ENUM | lista de valores sin repetir | opciones, maxItems |
| URL | `http(s)://…` | minLength, maxLength |
| ITEM_REF | UUID (Content comprueba que exista) | — |
| MONEY | `{"amount": céntimos, "currency": "EUR"}` | min, max (céntimos) |

`null`, `""` y `[]` cuentan como ausentes. Claves desconocidas → error `UNKNOWN_ATTRIBUTE`.

- **Tipos vendibles (0.18.1, [ADR-069](08-registro-decisiones.md#adr-069)):** cada tipo de contenido indica si se puede vender (`is_sellable`, solo si es coleccionable); `ContentTypeSummary.sellable`.
## Navigation <a id="navigation"></a>
**Paquete:** `navigation` · **Fase:** 3 ✅

Compone el menú de un usuario sin datos propios: definiciones de `MenuCatalog` + hobbies activos (`HobbyCatalog`) + autoridades del JWT (roles y permisos) + entitlements. Reglas por entrada: `visible`; audiencia (`ALL`, `ANONYMOUS`, `AUTHENTICATED`); permiso; feature; y en scope `HOBBY`, módulo habilitado y disponible en ese hobby. Las entradas `HOBBY` sin `hobby_id` se repiten en cada hobby activo sustituyendo `:hobby` por su slug; `:username` se sustituye en el resto; una ruta con variables sin resolver no se muestra. Resultado: `{main, hobbies[{slug, name, icon, color, items}], user, admin}` con textos resueltos según `Accept-Language`. Las definiciones se cachean; la composición por usuario no (es barata).

- **Menú por hobby (0.18.1, [ADR-066](08-registro-decisiones.md#adr-066)):** aplica los ajustes de cada hobby (`MenuCatalog.hobbyOverrides`: ocultar, renombrar, reordenar).
## Content <a id="content"></a>
**Paquete:** `content` · **Fase:** 4

Catálogo universal de items.

- **Agregados:** `Item` (contentType, schemaVersion, título, slug, atributos JSONB, categorías, tags, imágenes, origen `ADMIN/INTEGRATION/USER`, estado `PENDING_REVIEW/PUBLISHED/REJECTED/MERGED`), `ItemRelation` (p.ej. *carta pertenece a set*, *DLC de juego*, *volumen de serie*).
- **Invariantes:** los atributos validan contra el schema de su versión; un item de origen `USER` empieza en `PENDING_REVIEW` y no es visible para terceros hasta publicarse; items duplicados se fusionan (`MERGED` → apunta al canónico).
- **API pública:** `ItemCatalog` (resúmenes de items por id, búsqueda por título dentro de un conjunto, items mencionados en un texto) para Collection, Moderation y News; `ItemImporter` (Fase 7: alta y actualización de items importados, publicados con origen `INTEGRATION`, y relaciones entre ellos) para Integration ([ADR-043](08-registro-decisiones.md#adr-043)).
- **Eventos** (`ContentEvents`): `ItemProposed`, `ItemPublished`, `ItemRejected`, `ItemUpdated`, `ItemMerged`, `ItemDeleted`. Audit registra publicación, rechazo, fusión y borrado. Una importación no publica `ItemPublished` ([ADR-272](08-registro-decisiones.md#adr-272)).
- **Depende de:** Configuration (`HobbyCatalog`: tipos de contenido, schema publicado, categorías y tags; `AttributeValidator`), Entitlements (`content.propose`, `content.max_proposals_per_day`) y Files (`FileCatalog`: las imágenes deben ser `ITEM_IMAGE` públicas y, para usuarios, suyas).
- **Implementado (Fase 4):** búsqueda FTS + trigram con filtros por atributos `filterable` ([ADR-034](08-registro-decisiones.md#adr-034)), moderación de propuestas y relaciones. Los atributos validan contra el schema **publicado actual** al crear, editar y publicar ([ADR-033](08-registro-decisiones.md#adr-033)).

- **Escanear (Fase 17, [ADR-059](08-registro-decisiones.md#adr-059)):** candidatos de un hobby por código de barras (códigos aprendidos `item_codes` y atributos de texto, con equivalencias UPC/EAN e ISBN-10/13) o por texto reconocido (trigramas sobre el título); los códigos que confirman los usuarios se asocian al item (60 por hora) y los modera quien edita el catálogo. Las cartas escaneadas entran solas en la colección (Collection, `CardScanService`) y quedan por revisar ([ADR-214](08-registro-decisiones.md#adr-214)).
- **IA y duplicados (Fase 18):** autocompletar fichas con `AiAssistant` validando cada valor ([ADR-062](08-registro-decisiones.md#adr-062)); posibles duplicados por trigramas para la revisión ([ADR-064](08-registro-decisiones.md#adr-064)).
- **Ediciones (Fase 26, [ADR-099](08-registro-decisiones.md#adr-099)):** cada item puede tener ediciones o variantes (`EditionService`); `ItemCatalog.editions`/`editionsById` para los demás módulos.

## Collection <a id="collection"></a>
**Paquete:** `collection` · **Fase:** 5

Relación del usuario con los items: módulos Collection, Wishlist, Tracking y Lists.

- **Agregados:** `UserHobby` (hobbies que sigue el usuario), `UserItem` (usuario + item, con `in_collection`, `in_wishlist`, `tracking_status`, cantidad, condición, valor, notas, progreso, puntuación personal), `UserList` (lista personalizada ordenada, pública o privada).
- **Invariantes:** un `UserItem` por (usuario, item); `tracking_status` debe ser uno de los estados configurados para el ContentType (p.ej. Game: `PLAYING, COMPLETED, BACKLOG, DROPPED`); límites de colección según entitlement.
- **Eventos** (`CollectionEvents`): `ItemAddedToCollection`, `ItemAddedToWishlist`, `TrackingStatusChanged`, `ListCreated`, `CardsScanned` (lo escucha Notification para enseñarlo en las demás pantallas de la persona, [ADR-358](08-registro-decisiones.md#adr-358)). Escucha `ItemMerged` de Content para mover relaciones y listas al item canónico.
- **Depende de:** Content (`ItemCatalog`), Configuration (`HobbyCatalog`: módulos y estados de seguimiento), Identity (`UserDirectory`: perfil público y privacidad), Entitlements (`collection.max_items`, `lists.*`, `collection.export_csv`).
- **API pública:** `ListCatalog` (nombres de listas, para Moderation) y `CollectionInsights` (resumen, items por estado/wishlist/recientes, recuento por estado, hobbies seguidos y, desde la Fase 12, estadísticas por hobby, mes, año y puntuación, para los widgets de Dashboard y Engagement; en vista pública sin importes ni items privados; desde la Fase 15, `owned`: qué items tiene un usuario en colección y cuántas unidades, para Marketplace) y `CollectionTransfers` (Fase 15: restar o sumar unidades por un traspaso del mercado, con las reglas habituales de la colección).
- **Implementado (Fase 5):** [ADR-036](08-registro-decisiones.md#adr-036) a [ADR-038](08-registro-decisiones.md#adr-038).

- **Te puede interesar (Fase 18, [ADR-064](08-registro-decisiones.md#adr-064)):** recomendaciones sin IA a partir de colecciones parecidas (mínimo dos usuarios por item); permiso `recommendations`.
- **Alertas de la lista de deseos (Fase 24, [ADR-095](08-registro-decisiones.md#adr-095)):** API pública `WishlistAlerts`, que llaman Marketplace y Shops al poner algo a la venta. Collection elige a quién avisar (alertas activadas, precio máximo, una al día) y publica `WishlistItemAvailable`.

- **Importar la colección (Fase 24, [ADR-096](08-registro-decisiones.md#adr-096)):** `CollectionImportService` lee un CSV, empareja cada fila (id, código, título exacto o parecido, con `ItemCatalog`) y guarda lo confirmado con las reglas de siempre.

- **Valor de la colección (Fase 26, [ADR-100](08-registro-decisiones.md#adr-100)):** `ValuationService` estima el valor con los precios de las `PriceSource` (Marketplace, Shops y, en las cartas, el precio de Cardmarket que da Content, [ADR-179](08-registro-decisiones.md#adr-179)) y guarda una foto diaria. `DailyValues` lo hace cada noche para todos, después de pedir los precios de lo que hay en colecciones a Integration (`LivePrices`, [ADR-181](08-registro-decisiones.md#adr-181)).

- **Sets (Fase 27, [ADR-116](08-registro-decisiones.md#adr-116)):** `SetService` sustituye al `SeriesService` de la Fase 26 ([ADR-101](08-registro-decisiones.md#adr-101)). Un set es una serie, un set de cartas (los dos, de `ItemCatalog`: Content agrupa las cartas por los atributos de `set_grouping`) o una lista propia marcada como set. Cruza sus items con la colección; marcar pasa por `CollectionService`.
  - Seguir sets: `set_follows`, con objetivo y aviso de venta.
  - Al añadir algo a la colección se mira si completa un set seguido y se publica `SetCompleted` (Notificaciones avisa; Engagement lo cuenta en `SETS_COMPLETED` con `CollectionInsights.completedSets`).
  - `WishlistAlerts.itemAvailable` también avisa a quien sigue el set con aviso (`SetItemAvailable`).

- **Secciones de un hobby ([ADR-124](08-registro-decisiones.md#adr-124)):** `ItemCatalog.sections` (valores del atributo de grupo con algún item) e `inSection` (qué items son de una); la colección, los sets y el mercado filtran con ellas.
- **Progreso por unidades ([ADR-121](08-registro-decisiones.md#adr-121)):** `ProgressRules` recorta y calcula el porcentaje con `HobbySummary.progressUnits`; `saveProgress` mueve el estado. Los logros de los juegos los trae Steam con `CollectionTransfers.achieved` ([ADR-303](08-registro-decisiones.md#adr-303)).
- **Diario (Fase 26, [ADR-102](08-registro-decisiones.md#adr-102)):** `JournalService` guarda cada partida, lectura o sesión y publica `ActivityLogged`; `CollectionInsights.yearCounts` da lo hecho en un año para los retos de Engagement.

- **Lanzamientos (Fase 26, [ADR-103](08-registro-decisiones.md#adr-103)):** `ReleaseDayAlerts` avisa cada mañana a quien tiene en la wishlist algo que sale hoy o pidió un recordatorio (`ReleaseReminderService`, [ADR-178](08-registro-decisiones.md#adr-178)). `CollectionInsights.yearReview` da el resumen público de un año para «Tu año».

- **Intercambios y préstamos (Fase 26, [ADR-104](08-registro-decisiones.md#adr-104)):** `TradeService` cruza lo que cada persona ofrece con las listas de deseos (respetando la privacidad que da `UserDirectory`); `LoanService` lleva los préstamos y publica `LoanDue` el día del plazo.

- **Importar de otras apps y en bloque (Fase 26, [ADR-105](08-registro-decisiones.md#adr-105)):** `ForeignFormats` traduce las exportaciones al formato del importador; `BulkEditService` aplica una acción a varios items.
- **0.28.13 a 0.28.15:** apuntes del calendario ([ADR-244](08-registro-decisiones.md#adr-244)), fichas de copias ([ADR-248](08-registro-decisiones.md#adr-248)), sitios ([ADR-249](08-registro-decisiones.md#adr-249)) y mazos ([ADR-250](08-registro-decisiones.md#adr-250)). Los mazos leen las cartas con `ItemCatalog.byCardNumber`.

## Dashboard <a id="dashboard"></a>
**Paquete:** `dashboard` · **Fase:** 6

- **Agregados:** `Dashboard` (usuario, nombre, ámbito global o un hobby, visibilidad, tema, por defecto), `DashboardWidget` (código de widget, orden, config), `DashboardTemplate` (del sistema con `code`, o compartida por un usuario).
- **Invariantes:** un widget solo se puede añadir si está activo en el catálogo, su módulo está activo en el hobby del dashboard (o en algún hobby, si es global) y el usuario tiene su feature; la config se limpia contra el `config_schema` del widget; los widgets no se solapan (el servidor los coloca, [ADR-039](08-registro-decisiones.md#adr-039)); como mucho un dashboard por defecto por usuario; número de dashboards limitado por `dashboard.max_dashboards`.
- **Implementado (Fase 6):** widgets `COLLECTION_SUMMARY`, `NOW_PLAYING`, `WISHLIST_TOP`, `RECENTLY_ADDED`, `TRACKING_STATS`, `MY_HOBBIES` y `NOTE`; dashboard por defecto creado desde la plantilla `HOME`; dashboards públicos con la privacidad de [ADR-038](08-registro-decisiones.md#adr-038) ([ADR-040](08-registro-decisiones.md#adr-040)).
- **Widgets de fases posteriores:** `MY_ACTIVITY` (Fase 8), `MY_COMMUNITIES` (Fase 10) y `NEWS` (Fase 11).
- **Depende de:** Configuration (`WidgetCatalog`, `HobbyCatalog`), Entitlements, Identity (`UserDirectory`: privacidad del dueño), Collection (`CollectionInsights`: datos de los widgets), Social, Community y News (datos de sus widgets).

## Social <a id="social"></a>
**Paquete:** `social` · **Fase:** 8

- **Agregados:** `Activity` (actor, verbo, objeto, hobby, payload, visibilidad), `ActivityComment`, `ActivityReaction`, `Mention`. `Follow`, `Friendship` y `Block` viven en Identity ([ADR-044](08-registro-decisiones.md#adr-044)).
- **Verbos (Fase 8):** `ADDED_TO_COLLECTION`, `ADDED_TO_WISHLIST`, `TRACKING_CHANGED` (con la etiqueta del estado), `CREATED_LIST` (listas públicas), `FOLLOWED`; `POSTED_TOPIC` (Fase 10) y `REVIEWED` (Fase 12, con la nota como etiqueta).
- **Invariantes:** la visibilidad se decide al leer: bloqueos en cualquier sentido ocultan actividad y comentarios; perfil (PUBLIC / FRIENDS / PRIVATE); `showActivity` y el ajuste de la sección (colección, wishlist, listas); un item marcado privado no aparece. Solo se comenta y reacciona lo que se puede ver; una reacción por usuario y actividad; comentarios de 1-2000 caracteres; las menciones `@usuario` (máx. 10, sin bloqueados) notifican. Borran: la actividad, su autor; un comentario, su autor, el dueño de la actividad o moderación.
- **Escucha:** eventos de Collection (`ItemAddedToCollection`, `ItemAddedToWishlist`, `TrackingStatusChanged`, `ListCreated`) e Identity (`UserFollowed`, `UserBlocked`).
- **Eventos:** `ActivityCommented`, `ActivityReacted`, `UserMentioned`.
- **API pública:** `ActivityCatalog` (actividad o comentario visible para un usuario, actividad reciente de alguien) para Moderation (reportes) y Dashboard (widget «Mi actividad»).
- **Datos personales:** exporta su sección `activity` y borra actividad, comentarios, reacciones y menciones al recibir `UserAnonymized`.
- **Depende de:** Identity (`UserDirectory`, `SocialGraph`), Collection (eventos, `ListCatalog`: una lista que pasa a privada deja de verse en la actividad), Content (`ItemCatalog`) y Configuration.

## Notification <a id="notification"></a>
**Paquete:** `notification` · **Fase:** 8 (in-app) / 9 (email, web push) / Móvil (FCM)

- **Agregados:** `Notification` (destinatario, tipo, actor, payload, leída), `NotificationPreference` (por tipo y canal: bandeja, email, push), `NotificationDelivery` (entrega por canal externo con reintentos), `DeviceToken` (suscripción Web Push), `NotificationSettings` (resumen por email).
- **Tipos (Fase 8):** `NEW_FOLLOWER`, `FRIEND_REQUEST`, `FRIEND_ACCEPTED`, `ACTIVITY_COMMENT`, `ACTIVITY_REACTION`, `MENTION`, `PROPOSAL_PUBLISHED`, `PROPOSAL_REJECTED`.
- **Escucha:** eventos de Identity, Social y Content; no notifica a uno mismo, ni con bloqueo entre actor y destinatario, ni tipos desactivados por el usuario. Las leídas se borran a los 90 días.
- **Tiempo real:** stream SSE por usuario con el contador de no leídas (máx. 5 pestañas por usuario, en memoria).
- **Canales externos (Fase 9, [ADR-045](08-registro-decisiones.md#adr-045)):** email (SMTP, Resend en producción) y Web Push (VAPID, cifrado propio), entregados en segundo plano con reintentos; resumen diario o semanal opcional de lo no leído; textos editables (`notification_templates`); baja en un clic de cada tipo de email; interruptor global por canal.
- **Resumen con lo que sigues (Fase 21, [ADR-083](08-registro-decisiones.md#adr-083)):** además de los avisos sin leer, las novedades que aportan los módulos con `shared.digest.DigestSource` (Community, Social y Shops); con «agrupar los avisos», los emails sueltos se quedan en el resumen; vista previa en los ajustes.
- **Push móvil (Fase 16, [ADR-058](08-registro-decisiones.md#adr-058)):** `FcmSender` envía por FCM HTTP v1 (cuenta de servicio); los móviles (`DeviceToken` `ANDROID`/`IOS`) se registran con sesión y se borran cuando FCM los rechaza; la preferencia de push de cada tipo vale para web y móvil.
- **Datos personales:** exporta la bandeja y las preferencias; al anonimizar borra la bandeja, las preferencias y los avisos que la cuenta provocó.
- **Depende de:** Identity (`UserDirectory`, `SocialGraph`, eventos), Social (eventos), Content (eventos, `ItemCatalog`) y Configuration ([ADR-044](08-registro-decisiones.md#adr-044)).

## Identity · administración de personas (Fase 23)
- Ficha de persona, sesiones (familias de refresh tokens), notas internas (`admin_user_notes`), roles personalizados (`roles.system`) y «ver como esta persona» con un JWT de solo lectura (`imp_by`) ([ADR-089](08-registro-decisiones.md#adr-089)). Las cifras de la ficha las aporta cada módulo con `shared.admin.AdminUserFacts`.

## Notification · comunicación (Fase 23)
- Anuncios de la cabecera (`announcements`) y comunicaciones a grupos de personas (`broadcasts`) con el tipo de aviso `ANNOUNCEMENT` (email solo con consentimiento) ([ADR-091](08-registro-decisiones.md#adr-091)). Los grupos los resuelve cada módulo con `shared.audience.AudienceSegments`.

## Moderation · antispam (Fase 22)
- **Antispam y revisión preventiva** ([ADR-084](08-registro-decisiones.md#adr-084)): `ContentGuardService` implementa `shared.safety.ContentGuard`, que llaman Community, Social, Engagement, Marketplace y Shops al publicar texto. Hace reportes automáticos (`reports.automatic`) y cuenta las aportaciones (`moderation_contributions`). Depende de Identity (`UserDirectory.memberSince`) y Configuration (`SystemSettings`).

## Community <a id="community"></a>
**Paquete:** `community` · **Fase:** 10

- **Agregados:** `Community` (opcionalmente ligada a un hobby, pública/privada), `CommunityMember` (rol `OWNER/MODERATOR/MEMBER`), `Forum`, `Topic`, `Post`.
- **Invariantes:** solo miembros activos escriben (y en las privadas, solo ellos leen); un topic bloqueado solo admite posts de moderadores; un único propietario, que no puede abandonarla; un baneado no puede volver a unirse; un foro solo se borra vacío.
- **Implementado (Fase 10, [ADR-047](08-registro-decisiones.md#adr-047)):** búsqueda y alta (por entitlements `community.create` / `community.max_owned`), membresía con solicitudes en las privadas, roles y moderación (fijar, bloquear, mover, expulsar, banear), foros ordenables, topics paginados con marcas de leído, posts con cita, mención, edición y borrado lógico, búsqueda en los foros, e imagen y cabecera de la comunidad.
- **API pública:** `CommunityCatalog` (post y topics visibles, borrado de un post desde un reporte y comunidades de un usuario para el widget) y eventos `TopicCreated`, `PostReplied`, `UserMentionedInPost`, `JoinRequested`, `JoinApproved`.
- **Datos personales:** exporta membresías, topics y posts; al anonimizar borra el contenido de sus posts y traspasa la propiedad.
- **Depende de:** Identity (`UserDirectory`, `SocialGraph`), Configuration (hobbies y módulos) y Entitlements. Notification, Social y Moderation dependen de él.

## Messaging <a id="messaging"></a>

- **Fase 24 ([ADR-094](08-registro-decisiones.md#adr-094)).** Conversaciones de dos personas (una por pareja) y la bandeja única. Un mensaje puede responder a otro y llevar un item, que se pide a `ItemCatalog` ([ADR-313](08-registro-decisiones.md#adr-313)). Las tarjetas de un enlace las da cada módulo con `shared.links.LinkTarget`, según lo que puede ver quien mira ([ADR-315](08-registro-decisiones.md#adr-315)).
- **Reglas:**
  - empezar una conversación depende de la privacidad de quien recibe (todos, a quien sigue, amistades o nadie);
  - los bloqueos la cortan;
  - antispam con `ContentGuard` y 20 conversaciones nuevas al día.
- **Bandeja:** junta los hilos de las `InboxSource` (Messaging, Marketplace, Shops) y lleva lo leído (`inbox_reads`).
- **Depende de:** Identity (`UserDirectory`, `SocialGraph`).
- **API pública:** `MessagingCatalog` (Moderation: ver y retirar un mensaje reportado) y `MessagingEvents.DirectMessageSent` (Notification).

## News <a id="news"></a>
**Paquete:** `news` · **Fase:** 11

- **Agregados:** `NewsSource` (feed RSS/Atom, hobby, idioma, intervalo), `NewsArticle` (título, resumen, url, imagen, hobby, items relacionados). Importación programada.
- **Invariantes:** una noticia no se repite en una fuente (misma entrada) ni en un hobby (misma URL); una noticia oculta no vuelve a importarse; solo se leen fuentes http(s) públicas; las noticias solo se ven en hobbies con el módulo `NEWS`.
- **Implementado (Fase 11, [ADR-048](08-registro-decisiones.md#adr-048)):** fuentes RSS 2.0, RSS 1.0 y Atom gestionadas en administración (`news.manage`), importación cada cierto tiempo o a mano con deduplicación, relación automática con los items que menciona el título, ocultar noticias, retención de un año, página de noticias del hobby, noticias en la ficha del item y widget «Noticias».
- **API pública:** `NewsCatalog` (últimas noticias de unos hobbies, para el widget de Dashboard).
- **Depende de:** Configuration (`HobbyCatalog`: hobbies y módulo `NEWS`) y Content (`ItemCatalog`: items mencionados y sus títulos). Dashboard depende de él.

- **Resúmenes con IA (Fase 18, [ADR-063](08-registro-decisiones.md#adr-063)):** solo Premium, en el idioma del usuario, guardados por idioma.
## Reviews, Statistics, Achievements <a id="engagement"></a>
**Paquete:** `engagement` · **Fase:** 12

- `ItemReview` (una por usuario e item, puntuación + texto). `Achievement` (definición configurable con regla) y `UserAchievement`. Statistics son proyecciones de lectura sobre Collection (no agregado propio).
- **Invariantes:** una reseña por usuario e item, solo en items publicados de hobbies con `REVIEWS`, nota 1-10; un logro se desbloquea una sola vez y no se pierde; la regla es métrica + umbral; a otros usuarios no se les muestra lo que su privacidad oculta.
- **Implementado (Fase 12, [ADR-049](08-registro-decisiones.md#adr-049)):** reseñas con nota media y reparto, spoilers ocultos, reseñas de un usuario, reportar y borrar; logros por reglas sobre 5 métricas con evaluación por eventos y al consultar, avisos, administración y 9 logros iniciales; estadísticas personales (por hobby, por mes, por año, puntuaciones); widget «Logros»; actividad `REVIEWED`.
- **API pública:** `EngagementCatalog` (reseña visible y su borrado, para Moderation; últimos logros, para Dashboard) y eventos `ReviewPublished`, `ReviewRemoved` y `AchievementUnlocked`.
- **Retos ([ADR-316](08-registro-decisiones.md#adr-316)):** los que ofrece un hobby (`GoalKind`) salen de la configuración del módulo `ACHIEVEMENTS`; los propios (`CUSTOM`) se cuentan a mano. El recuento lo da `CollectionInsights.yearCounts`.
- **Marcos ([ADR-314](08-registro-decisiones.md#adr-314)):** un logro puede dar un marco para la foto. `AchievementFrames` contesta a Identity (`shared.profile.AvatarFrames`) si alguien lo ha conseguido.
- **Datos personales:** exporta reseñas y logros; al anonimizar los borra.
- **Depende de:** Identity (`UserDirectory`, `SocialGraph`), Configuration (hobbies y módulos), Content (`ItemCatalog`), Collection (eventos y `CollectionInsights`), Community (eventos y `CommunityCatalog.postCount`) y Files. Social, Notification, Moderation y Dashboard dependen de él.

- **Retos anuales (Fase 26, [ADR-102](08-registro-decisiones.md#adr-102)):** `GoalService` guarda los retos del año, calcula el progreso con Collection y, al cumplirse, publica `GoalReached` (aviso) y evalúa la métrica `GOALS_REACHED` de los logros.

- **Tu año (Fase 26, [ADR-103](08-registro-decisiones.md#adr-103)):** `YearReviewService` junta lo público de Collection con las reseñas, los logros y los retos de un año.

## Ledger <a id="ledger"></a>
**Paquete:** `ledger` · **Versión:** 0.28.3 ([ADR-197](08-registro-decisiones.md#adr-197)); intercambios y compras conjuntas, 0.28.5 ([ADR-203](08-registro-decisiones.md#adr-203), [ADR-204](08-registro-decisiones.md#adr-204))

- **Agregado:** lote (`ledger_lots`): lo comprado y, si se vendió, su venta. Es de una persona o de una tienda, nunca de las dos.
- **Agregado:** intercambio (`ledger_trades` y sus líneas): lo dado y lo recibido, con lo que valía ese día. Tiene al menos una cosa o dinero por cada lado, y lo que valía no cambia solo.
- **Invariantes:** un lote vendido no se vuelve a vender (se deshace antes); no se venden más unidades de las que tiene; la venta no es anterior a la compra ni futura; lo que se apunta solo no se repite.
- **API pública:** `LedgerBooks` (cuentas de una persona o de una tienda) y `TradeBooks` (sus intercambios), que usan Shops (pantalla y pedidos entregados) y Marketplace (acuerdos completados).
- **Datos personales:** exporta los lotes de la persona y los borra al anonimizarla. Los de una tienda son de la tienda.
- **Depende de:** Content (`ItemCatalog`), Configuration (hobbies) y Collection (`CollectionInsights`, `CollectionTransfers`) y Files (portadas).

## Marketplace <a id="marketplace"></a>
**Paquete:** `marketplace` · **Fase:** 15

- **Agregados:** `Listing` (venta, intercambio o ambos; item de la colección, condición, precio, cantidad, entrega, ubicación, fotos; estados `ACTIVE → RESERVED → SOLD`, `CANCELLED`, `EXPIRED`), `Offer` (importe y/o items para intercambiar, mensaje; contraofertas encadenadas con `parent_offer_id`; estados `PENDING, ACCEPTED, REJECTED, COUNTERED, WITHDRAWN, EXPIRED`), `Transaction` (el acuerdo, con mensajes entre las partes) y `MarketplaceFeedback` (reputación).
- **v1 sin pagos en plataforma** ([ADR-011](08-registro-decisiones.md#adr-011), reglas en [ADR-053](08-registro-decisiones.md#adr-053)): la transacción registra el acuerdo (`AGREED → SHIPPED → COMPLETED`, o `CANCELLED` antes del envío, o `DISPUTED` tras él). Pagos con Stripe Connect en v2.
- **Invariantes:** solo se anuncia un item que está en la colección del vendedor (y no más unidades de las que tiene); un anuncio vivo por vendedor e item; una negociación abierta por comprador y anuncio; aceptar una oferta crea la transacción y reserva el anuncio (las demás ofertas pendientes caducan); cancelar la transacción lo reactiva y completarla lo marca vendido; cada parte valora una vez y solo con la transacción completada; con la transacción completada, cada parte puede aplicar una vez el traspaso a su colección (el vendedor resta lo vendido y suma lo recibido en intercambio; el comprador al revés, con el precio por unidad); los usuarios bloqueados no se ven ni negocian entre sí. Vender requiere `marketplace.sell` y respeta `marketplace.max_active_listings` (ADR-006). Los anuncios caducan a los 60 días (tarea diaria).
- **API pública:** `MarketplaceCatalog` (anuncio para los reportes y su retirada, para Moderation) y eventos `OfferReceived`, `OfferAccepted`, `OfferRejected`, `TransactionUpdated` y `MessagePosted` (avisos de Notification).
- **Datos personales:** exporta anuncios, ofertas, transacciones, mensajes y valoraciones; al anonimizar retira sus anuncios activos, retira sus ofertas pendientes y borra el texto de sus mensajes y valoraciones.
- **Depende de:** Identity (`UserDirectory`, `SocialGraph`), Entitlements, Configuration (hobbies y módulo `MARKETPLACE`), Content (`ItemCatalog`), Collection (`CollectionInsights.owned` y `CollectionTransfers`) y Files (fotos `LISTING_PHOTO`).

- **Disputas (0.18.1, [ADR-068](08-registro-decisiones.md#adr-068)):** se cierran por las partes (comprador confirma, vendedor acepta devolución) o por moderación con nota; se registra la resolución.
- **Tipos y facetas (0.18.1, [ADR-069](08-registro-decisiones.md#adr-069)):** solo se anuncian tipos vendibles; cada anuncio guarda su tipo; facetas por hobby, tipo, estado, modalidad y entrega.
- **Pago protegido (Fase 26, [ADR-106](08-registro-decisiones.md#adr-106)), preparado y desactivado:** `ProtectedPaymentService` retiene, entrega o devuelve el pago de una transacción siguiendo su estado. La pasarela es el puerto `PaymentGateway`, hoy sin implementación real.

- **Compra directa en tiendas (Fase 26, [ADR-107](08-registro-decisiones.md#adr-107)):** el pedido es una reserva de tipo `ORDER` (`ReservationService.order`, `markPaid`, `ship` y `received`). `ShopSalesService` guarda cómo vende cada tienda. El dinero no pasa por HobbyCenter.

## Integration <a id="integration"></a>
**Paquete:** `integration` · **Fase:** 7 (IGDB) y siguientes

Conectores con catálogos externos. Cada conector mapea datos externos a `Item` + atributos del ContentType destino ([ADR-043](08-registro-decisiones.md#adr-043)).
- **Agregados:** `Integration` (proveedor, hobby y tipo destino, credenciales cifradas con AES-GCM, mapping de ids externos, programación), `IntegrationJob` (`FULL` populares / `INCREMENTAL` / `SINGLE`, estado, estadísticas), `ExternalReference` (item ↔ id externo, huella e imágenes descargadas).
- **Implementado (Fase 7):** conector IGDB (`IgdbConnector`) y motor común (`ImportEngine`); jobs en un hilo propio, de uno en uno; sincronización incremental programada (`IntegrationScheduler`, cron en hora de España, [ADR-343](08-registro-decisiones.md#adr-343)); búsqueda e importación a petición de los usuarios con `content.propose`.
- **Implementado (Fase 13, [ADR-050](08-registro-decisiones.md#adr-050)):** conectores AniList (anime y manga), Scryfall (Magic), TCGdex (Pokémon, ADR-131; antes Pokémon TCG API), YGOPRODeck (Yu-Gi-Oh!), OPTCG API (One Piece, ADR-230), MusicBrainz con ListenBrainz (música, ADR-234), Rebrickable (LEGO), Open Library (libros) y TMDB (películas y series) sobre un ayudante HTTP común (`ConnectorHttp`); integraciones que no piden credenciales; títulos localizados (TMDB y AniList) vía `ItemImporter`.
- **Invariantes:** un id externo apunta a un solo item por integración; solo se activa con las credenciales que pide su conector (ninguna en AniList, Scryfall, TCGdex, YGOPRODeck y Open Library); un único job `FULL`/`INCREMENTAL` en marcha por integración; un item importado que se borró no se recrea en la sincronización incremental.
- **Depende de:** Content (`ItemImporter`), Configuration (`HobbyCatalog`: tipos y opciones del schema), Files (`ImageStore`), Entitlements (`content.propose`, `content.max_proposals_per_day`). No expone API a otros módulos.

- **Fuentes configurables (0.18.1, [ADR-065](08-registro-decisiones.md#adr-065)):** conector `GENERIC_REST` para cualquier API REST con JSON creado desde administración; imágenes importadas como ficheros del sistema.
## Cambios de la deuda técnica (tras la Fase 15) <a id="deuda-tecnica"></a>

Resumen por módulo de lo que se añadió al cerrar la deuda pendiente (detalle en la [bitácora](09-bitacora-fases.md) y en ADR-054 a ADR-057):

- **Shared**: `shared.cluster` con `ClusterLock` (tareas en una sola instancia), `RateLimiter` (límites en base de datos) y `ClusterEvents` (avisos entre instancias por LISTEN/NOTIFY) ([ADR-054](08-registro-decisiones.md#adr-054)).
- **Identity**: API `UserModeration` (suspender desde un reporte) y `UserContacts.accountContact` (avisar a una cuenta suspendida); textos editables de los emails de cuenta (`AccountEmailTemplates`, propios de Identity porque Notification depende de Identity); `FileReferences` de avatares y cabeceras; el perfil público lleva el id (para reportarlo).
- **Configuration**: evento `SchemaPublished`; los temas admiten `surface`, `surfaceDark`, `radius` y `header` además de `accent` (valores cerrados).
- **Content**: `ItemCatalog.proposer` y `ItemCatalog.hide` (moderación), API `ItemRatings` (nota media que mantiene Engagement), facetas, orden por nota, reindexado al publicar un schema, descripción por idioma y `FileReferences` de portadas e imágenes ([ADR-057](08-registro-decisiones.md#adr-057)).
- **Collection**: exportación y borrado RGPD de colección, wishlist, seguimiento, listas y hobbies seguidos; `ListCatalog.owner` y `ListCatalog.hide`; `CollectionTransfers`; atributos propios (hasta 20 pares) visibles en la API.
- **Dashboard**: exportación y borrado RGPD de dashboards (las plantillas compartidas quedan sin autor); las plantillas que comparte un usuario esperan revisión (`reviewed_at`).
- **Moderation**: avisar o suspender al autor y ocultar items y listas al resolver ([ADR-055](08-registro-decisiones.md#adr-055)); evento `UserWarned`.
- **Notification**: avisos obligatorios `MODERATION_WARNING`, `ACCOUNT_SUSPENDED` y `ACCOUNT_CHANGED` (lo que el equipo cambia en una cuenta: escucha `PlanGiven` y `EntitlementGranted` de Entitlements, `ShopReviewed` de Shops y los de Identity, [ADR-266](08-registro-decisiones.md#adr-266)) y aviso `REVIEW_REPLY`; contador SSE y cachés entre instancias.
- **Engagement**: votos por episodio (`PartRatingService`, [ADR-121](08-registro-decisiones.md#adr-121)); votos «útil» y respuestas en reseñas (orden por útiles, aviso al autor, exportación y borrado RGPD).
- **Community**: búsqueda de texto completo (columnas `tsvector` generadas con índice GIN); `FileReferences`.
- **News**: peticiones condicionales (ETag / Last-Modified), filtro por idioma, relación manual con items y resolución DNS que impide conectar a direcciones internas durante la descarga (`PublicOnlyResolverProvider`).
- **Files**: cuota del plan, 60 subidas por hora, miniaturas y borrado de ficheros huérfanos ([ADR-056](08-registro-decisiones.md#adr-056)).
- **Integration**: IGDB importa PEGI, web oficial y plataformas (tipo `PLATFORM`, ids `platform:N`); TMDB, sinopsis en español e inglés; programador y jobs interrumpidos válidos con varias instancias.

## Transversales

| Módulo | Responsabilidad |
|--------|----------------|
| `files` | Fase 4. Subida de imágenes (tipo detectado por contenido, máx. 5 MB, dimensiones), metadatos en `files` y redirección a URLs firmadas de S3. API: `FileCatalog` e `ImageStore` (Fase 7: guardar imágenes obtenidas por otros módulos, p.ej. portadas importadas); `ObjectStorage` es la interfaz de almacenamiento (en memoria en los tests) ([ADR-035](08-registro-decisiones.md#adr-035)). |
| `shops` | Tiendas (`shops`) y su equipo (`shop_members`, papeles OWNER/MANAGER/STAFF). Cambio de cuenta en el cliente; cada endpoint comprueba la membresía. Desde la Fase 19 ([ADR-075](08-registro-decisiones.md#adr-075), [ADR-076](08-registro-decisiones.md#adr-076)). Seguidores (`shop_followers`) y fuente del resumen por email desde la Fase 21 ([ADR-083](08-registro-decisiones.md#adr-083)). |
| `audit` | `audit_logs` de acciones sensibles (login, fallos de login, cambios de contraseña, rol y estado, concesiones, export, baja). Escucha eventos con entrega fiable (Modulith). Desde Fase 2. Administración lo consulta en `/admin/audit` y aporta señales de seguridad al resumen (`AdminMetrics`, ADR-072). |
| `shared.mail` | `EmailSender` (SMTP: Mailpit en local, Resend en prod). Estaba en `notification` hasta la Fase 8 ([ADR-044](08-registro-decisiones.md#adr-044)). |
| `system` | Endpoints técnicos de la plataforma (`/api/v1/system/info`, con la versión del `pom.xml`). Desde la Fase 17, novedades por versión (`releases`, [ADR-060](08-registro-decisiones.md#adr-060)). |
| `moderation` | Fase 5. Reportes de usuarios sobre items, perfiles, listas, actividades y comentarios (Fase 8), posts (Fase 10), reseñas (Fase 12) y anuncios del mercado (Fase 15), cola para moderación y registro en `moderation_actions`; al resolver puede borrar actividades, comentarios, posts y reseñas y retirar anuncios. Depende de Content, Identity, Configuration, Collection, Social, Community, Engagement y Marketplace (solo sus APIs públicas). |
| `billing` | Fase 14. Suscripción Premium con Stripe ([ADR-052](08-registro-decisiones.md#adr-052)): Checkout (prueba de 14 días, Stripe Tax), Customer Portal y webhooks firmados e idempotentes que cambian el plan con `EntitlementService.changePlan`; copia del estado en `billing_customers` / `billing_subscriptions`; eventos `PremiumStarted`, `PremiumTrialEnding`, `PremiumPaymentFailed` y `PremiumEnded` (avisos de Notification); listado de suscripciones para administración. Depende de Entitlements e Identity. Connect para el Marketplace v2 ([ADR-011](08-registro-decisiones.md#adr-011)). |
| `support` | Ideas con votos, errores y peticiones de ayuda, con su conversación y la cola del equipo ([ADR-122](08-registro-decisiones.md#adr-122)). Depende de Identity (`UserDirectory`, `StaffDirectory`) y Files (`SUPPORT`). Publica `SupportEvents` (Notification) e implementa `InboxSource`, `AdminMetrics`, `AdminUserFacts`, `FileReferences` y `PersonalDataContributor`. |
| `steam` | Cuenta de Steam de cada persona: juegos, horas, logros y lo jugado cada día ([ADR-133](08-registro-decisiones.md#adr-133)). Depende de Integration (`SteamCatalog`: de número de Steam a item, importándolo), Content (`ItemCatalog`), Collection (`CollectionTransfers.track` y `follow`, que mueve el estado según lo jugado ([ADR-382](08-registro-decisiones.md#adr-382)); `CollectionInsights`) y Configuration. Escucha `UserAnonymized` e `ItemMerged`, e implementa `PersonalDataContributor` y `SetupChecks`. |
| `raffle` | Sorteos: a quién van, la ventana de entrada, quién participa y los ganadores ([ADR-323](08-registro-decisiones.md#adr-323)). Usa `shared.audience.Audience` para elegir personas y `shared.menu.MenuCondition` para salir en el menú; publica `RaffleWon`, que Notification convierte en aviso. También los organizan las tiendas verificadas (`shops.ShopTeams`) y las personas con `raffles.create` ([ADR-326](08-registro-decisiones.md#adr-326)). |
| `integration` · `MemberLists` | Listas públicas de una persona en otras webs (AniList, MyAnimeList, Letterboxd, Trakt), leídas con su nombre de usuario; no guarda nada de ellas ([ADR-135](08-registro-decisiones.md#adr-135)). La usa Collection al importar, que por eso depende de Integration |
| `shared` | Tipos comunes (ids, paginación, errores, i18n). Sin lógica de negocio. |
| `ai` | Fase 18. Ayudas de IA solo para Premium ([ADR-061](08-registro-decisiones.md#adr-061)): API `AiAssistant` (JSON que cumple un schema), proveedor intercambiable por configuración (`ANTHROPIC` con el SDK oficial, `OPENAI_COMPATIBLE`), permiso `ai.assist`, límite diario, presupuesto mensual y registro de uso. La usan Content (autocompletar fichas) y News (resúmenes). Depende de Entitlements e Identity (RGPD). |
| `shared.crypto` | `SecretCipher`: cifrado AES-256-GCM de secretos guardados en BD (credenciales de integraciones, incluidas las fuentes REST configuradas, y clave de la IA). |
| `shared.mobile` | Fase 16. `/.well-known/assetlinks.json` para los App Links de Android (`MobileAppProperties`: paquete y huellas) ([ADR-058](08-registro-decisiones.md#adr-058)). |

### Puesta en marcha (ADR-110)

Contrato `shared.admin.SetupChecks` (como `AdminMetrics`): cada módulo informa de lo que necesita configurado para funcionar (`SetupCheck`: clave, nivel, hecho, pantalla, permiso, orden). Lo implementan Identidad, Notificaciones, Integraciones, Pagos e IA; `System` los junta para `/admin/setup`. La carga inicial del catálogo es de Integraciones (`CatalogSetupService`), que activa las fuentes y lanza sus importaciones con su propio servicio.
