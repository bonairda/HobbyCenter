# 04 · Modelo de datos (PostgreSQL 16)

Convenciones:
- Nombres en `snake_case`, tablas en plural. Esquema único `public`; prefijo implícito por módulo vía propiedad (cada módulo es dueño de sus tablas, ver [02](02-arquitectura.md)).
- `id uuid PK` (UUID v7) salvo tablas de unión.
- **Columnas de auditoría** (marcadas *[A]*): `created_at timestamptz not null default now()`, `updated_at timestamptz not null`, `created_by uuid null`, `updated_by uuid null`.
- **Soft delete** (marcadas *[D]*): `deleted_at timestamptz null`. Índices únicos con `WHERE deleted_at IS NULL`.
- **Versionado optimista** (marcadas *[V]*): `version int not null default 0`.
- Campos `*_i18n jsonb` = `{"es": "...", "en": "..."}`.
- Enumeraciones como `varchar` + `CHECK` (más fácil de evolucionar que tipos `ENUM`).
- Migraciones con Flyway: `backend/src/main/resources/db/migration/V<n>__<modulo>_<descripcion>.sql`.

Leyenda de fase: **[F2]** = se crea en la Fase 2 del [plan](07-plan-por-fases.md).

---

## Identity <a id="identity"></a>

**users** [F2] *[A][D][V]*
| columna | tipo | notas |
|---|---|---|
| email | citext | único |
| username | citext | único, 3–30, `[a-z0-9_.]` |
| password_hash | varchar(255) | Argon2id; null si solo OAuth |
| status | varchar(20) | `PENDING_VERIFICATION, ACTIVE, SUSPENDED, DELETED` |
| email_verified_at | timestamptz | |
| last_login_at | timestamptz | |

**profiles** [F2] *[A][V]* — `user_id uuid PK FK users`, `display_name varchar(60)`, `bio varchar(500)`, `avatar_file_id uuid`, `banner_file_id uuid`, `avatar_frame varchar(20) null` (marco elegido, V147, [ADR-314](08-registro-decisiones.md#adr-314)), `location varchar(100)`, `visibility varchar(20)` (`PUBLIC, FRIENDS, PRIVATE`).

**user_settings** [F2] *[A]* — `user_id uuid PK FK users`, `language varchar(5)` (`es`), `theme varchar(10)` (`SYSTEM, LIGHT, DARK`), `timezone varchar(50)`, `privacy jsonb` (qué se muestra: colección, wishlist, actividad), `preferences jsonb` (`appearance`, `home`, `hobbyDashboards` y `start`, [ADR-347](08-registro-decisiones.md#adr-347)).

**roles** [F2] — `id`, `code varchar(50)` único (`USER, MODERATOR, ADMIN, SUPER_ADMIN`), `name_i18n jsonb`.

**permissions** [F2] — `id`, `code varchar(100)` único (p.ej. `config.hobby.write`, `content.item.moderate`), `description`.

**role_permissions** [F2] — PK (`role_id`, `permission_id`).

**user_roles** [F2] — PK (`user_id`, `role_id`), `granted_at`, `granted_by`.

**refresh_tokens** [F2] — `id`, `user_id FK`, `token_hash varchar(128)` único, `family_id uuid`, `expires_at`, `revoked_at`, `replaced_by uuid`, `user_agent`, `ip inet`, `created_at`.

**email_tokens** [F2] — `id`, `user_id FK`, `type` (`VERIFY_EMAIL, RESET_PASSWORD`), `token_hash` (SHA-256), `expires_at` (24 h verificación / 1 h reset), `used_at`, `created_at`. Un solo uso; pedir uno nuevo invalida los anteriores.

> Implementado en `V2__identity.sql` (incluye seed de roles y permisos: `admin.access`, `admin.user.read`, `admin.user.write`, `admin.role.manage`, `admin.entitlement.grant`, `admin.billing.read`). Entitlements en `V3__entitlements.sql`, auditoría en `V4__audit.sql`.

**app_login_codes** [F16] — Implementado en `V37`. `code_hash` PK (SHA-256 del código), `user_id`, `return_url`, `expires_at` (2 min), `used_at`. Código de un solo uso que la app móvil canjea por su sesión tras el login con Google ([ADR-058](08-registro-decisiones.md#adr-058)).

**oauth_accounts** [F9] — Implementado en `V13`. `id`, `user_id FK`, `provider` (`GOOGLE`), `provider_user_id` (`sub`), `email` (el de Google al vincular), `created_at`, `last_login_at`. Únicos (`provider`, `provider_user_id`) y (`user_id`, `provider`). `users.password_hash` es null en las cuentas creadas con Google hasta que el usuario crea una contraseña.

## Entitlements <a id="entitlements"></a>

**plans** [F2] — `id`, `code` único (`FREE, PREMIUM, PREMIUM_PLUS`), `name_i18n`, `price_monthly_cents int`, `price_yearly_cents int`, `currency char(3)`, `active bool`.

**features** [F2] — `id`, `key varchar(100)` único (p.ej. `collection.max_items`, `dashboard.max_dashboards`, `marketplace.sell`), `type` (`BOOLEAN, LIMIT`), `description`, `name_i18n jsonb` (V130).

**plan_features** [F2] — PK (`plan_id`, `feature_id`), `enabled bool`, `limit_value bigint null` (null = ilimitado).

**user_subscriptions** [F2] *[A]* — `id`, `user_id FK`, `plan_id FK`, `status` (`ACTIVE, CANCELLED, EXPIRED, PAST_DUE`), `started_at`, `ends_at`, `provider` (`STRIPE`) / `provider_subscription_id` / `provider_customer_id` (null hasta Premium). Único parcial: un `ACTIVE` por usuario.

> Seed inicial: plan FREE activo con los límites de [ADR-014](08-registro-decisiones.md#adr-014); PREMIUM y PREMIUM_PLUS creados con `active = false`.
> `V22__premium_billing.sql` (Fase 14, [ADR-051](08-registro-decisiones.md#adr-051)): PREMIUM activo (499 / 4.999 céntimos, EUR) con sus límites; features `dashboard.premium_themes`, `profile.supporter_badge`, `stats.advanced` y `early_access`; temas `AURORA`, `MIDNIGHT` y `GOLD` con `required_feature`; concesiones `PROMOTION` de 3 meses para las cuentas existentes (fundadores de la beta); menú USER «Premium».

**user_entitlements** [F2] — `id`, `user_id`, `feature_id FK`, `enabled`, `limit_value`, `source` (`GRANT, PROMOTION`), `valid_from`, `valid_until`, `reason`, `created_at`, `created_by`. **Solo concesiones**: el efectivo = `plan_features` del plan activo + concesiones vigentes (la última prevalece). Se calcula al consultar ([ADR-022](08-registro-decisiones.md#adr-022)).

## Billing <a id="billing"></a>

Implementado en `V22__premium_billing.sql` ([ADR-052](08-registro-decisiones.md#adr-052)). Copia local de lo que hay en Stripe; el plan efectivo está en Entitlements.

**billing_customers** [F14] — `user_id` PK, `stripe_customer_id` único, `trial_used` (ya disfrutó la prueba gratuita), `created_at`, `updated_at`.
**billing_subscriptions** [F14] — `id` (id de la suscripción en Stripe) PK, `user_id`, `stripe_customer_id`, `status` (el de Stripe: `trialing, active, past_due, canceled, unpaid…`), `billing_interval` (`month, year`), `current_period_end`, `cancel_at_period_end`, `trial_end`, `created_at`, `updated_at`. Índice (`user_id`, `updated_at desc`).
**billing_events** [F14] — `id` (id del evento de Stripe) PK, `type`, `received_at`. Evita procesar dos veces el mismo webhook.
> `V23__premium_notifications_admin.sql`: textos de los avisos `PREMIUM_STARTED`, `PREMIUM_TRIAL_ENDING` (marcador `{date}`), `PREMIUM_PAYMENT_FAILED` y `PREMIUM_ENDED`; permiso `admin.billing.write` (ADMIN, SUPER_ADMIN); menú ADMIN «Planes y suscripciones».

## Configuration <a id="configuration"></a>

Implementado en `V5__configuration.sql`. Las referencias a módulos, permisos y features se guardan **por código**, no por id, para no crear FKs entre módulos ([ADR-027](08-registro-decisiones.md#adr-027)).

**hobbies** [F3] *[A][D][V]* — `slug` (`^[a-z0-9]+(-[a-z0-9]+)*$`, único entre no borrados), `name_i18n`, `description_i18n`, `icon varchar(100)` (Material Symbols), `color varchar(7)` (`#RRGGBB`), `status` (`DRAFT, ACTIVE, ARCHIVED`), `sort_order int`.

**modules** [F3] — `code varchar(30) PK` (`COLLECTION, WISHLIST, TRACKING, LISTS, REVIEWS, STATISTICS, ACHIEVEMENTS, MARKETPLACE, COMMUNITY, NEWS`), `name_i18n`, `available bool` (existe en código; se pone a `true` en la migración de la fase que lo implementa), `available_in varchar(20)` (fase prevista). Catálogo fijo cargado por migración.

**hobby_modules** [F3] — PK (`hobby_id`, `module_code` FK modules), `enabled bool`, `config jsonb` (p.ej. estados de tracking por content type, Fase 5), `required_feature varchar(100) null`.

**content_types** [F3] *[A][D][V]* — `hobby_id FK`, `code varchar(50)` (`UPPER_SNAKE`, único por hobby), `name_i18n`, `icon`, `is_collectible bool`, `is_trackable bool`, `current_schema_id FK content_schemas`, `sort_order`.

**content_schemas** [F3] *[A]* — `content_type_id FK`, `version int`, `status` (`DRAFT, PUBLISHED, DEPRECATED`), `published_at`, `lock_version int` (bloqueo optimista). Único (`content_type_id`, `version`); único parcial: un `DRAFT` por tipo.

**attribute_definitions** [F3] — `schema_id FK` (cascade), `key varchar(60)` (camelCase, único por schema), `label_i18n`, `data_type` (`STRING, TEXT, INTEGER, DECIMAL, BOOLEAN, DATE, ENUM, MULTI_ENUM, URL, ITEM_REF, MONEY`), `required bool`, `options jsonb` (`[{"value": "PS5", "label": {"es": "PS5"}}]`; vacío en un `ENUM`/`MULTI_ENUM`, lista abierta: cualquier valor, [ADR-139](08-registro-decisiones.md#adr-139)), `validation jsonb` (`{"minLength","maxLength","min","max","pattern","maxItems"}`), `searchable bool`, `filterable bool`, `sort_order int`, `group_key varchar(60)`. Formato de los valores: [03 · Formato de los valores](03-dominios-ddd.md#valores-atributos).

**categories** [F3] *[A][D]* — `hobby_id FK`, `parent_id FK self null`, `slug`, `name_i18n`, `sort_order`. Único (`hobby_id`, `slug`) entre no borradas.

**tags** [F3] — `id`, `hobby_id FK null` (null = global), `slug`, `name_i18n`. Único (`hobby_id`, `slug`).

**menu_items** [F3] *[A]* — `id`, `parent_id FK self` (un nivel), `scope` (`MAIN, HOBBY, USER, ADMIN`), `audience` (`ALL, ANONYMOUS, AUTHENTICATED`), `hobby_id null` (solo HOBBY; null = todos los hobbies), `label_i18n`, `icon`, `route varchar(200)` (interna; plantillas `:hobby`, `:username`), `required_module` (FK modules.code), `required_permission varchar(100)`, `required_feature varchar(100)`, `sort_order`, `visible bool`. Seed: el menú por defecto de [06](06-navegacion-y-pantallas.md#menú-por-defecto-seed).

**widget_definitions** [F3, se usa en F6] — `id`, `code` único, `name_i18n`, `module_code null`, `required_feature null`, `config_schema jsonb`, `active`.

**themes** [F3, se usa en F6] — `id`, `code` único, `name_i18n`, `tokens jsonb`, `required_feature null`, `active`.

**system_settings** [F3] — `key varchar(100) PK`, `value jsonb`, `description`, `updated_at`, `updated_by`. Seed: `registration.open = true`, `platform.announcement = null` (`{"es": "...", "en": "..."}` muestra un aviso en la cabecera).

> Permisos añadidos en V5: `config.read`, `config.write` (ADMIN, SUPER_ADMIN) y `config.settings.write` (SUPER_ADMIN).

## Content <a id="content"></a>

Implementado en `V7__content.sql` (Fase 4). Las referencias a tablas de otros módulos (hobby, content type, categorías, tags, ficheros, usuarios) se guardan como id **sin FK** ([ADR-032](08-registro-decisiones.md#adr-032)); las FKs solo existen entre tablas de Content.

**items** [F4] *[A][D][V]*
| columna | tipo | notas |
|---|---|---|
| hobby_id | uuid | denormalizado del content type para filtrar por hobby |
| content_type_id | uuid | |
| schema_version | int | versión del schema con la que se validaron los atributos ([ADR-033](08-registro-decisiones.md#adr-033)) |
| title | varchar(300) | título original |
| title_i18n | jsonb | títulos localizados opcionales |
| slug | varchar(320) | generado del título; único por content type entre no borrados (`-2`, `-3`… si se repite) |
| description | text | máx. 10 000 caracteres |
| attributes | jsonb | valores dinámicos ([ADR-030](08-registro-decisiones.md#adr-030)); índice GIN `jsonb_path_ops` |
| cover_file_id | uuid | fichero de Files (`ITEM_IMAGE`) |
| release_date | date | para ordenar/filtrar |
| origin | varchar(20) | `ADMIN, INTEGRATION, USER` |
| status | varchar(20) | `PENDING_REVIEW, PUBLISHED, REJECTED, MERGED` |
| merged_into_id | uuid FK self | item canónico si `MERGED` |
| review_note | varchar(500) | motivo del rechazo |
| reviewed_by, reviewed_at | uuid, timestamptz | última revisión |
| search_vector | tsvector | lo calcula la aplicación al guardar (título A; títulos traducidos y atributos `searchable` con sus etiquetas B; descripción D), configuración `simple` sin acentos; índice GIN ([ADR-034](08-registro-decisiones.md#adr-034)) |

Índices adicionales: trigram (`gin_trgm_ops`) sobre `hc_unaccent(lower(title))` para autocompletado y búsqueda parcial; `(hobby_id, content_type_id, status)`; `(status, created_at)` para la cola; `(created_by, created_at)` para el límite diario de propuestas. Función `hc_unaccent(text)`: envoltorio `IMMUTABLE` de `unaccent` (extensión creada en V7) para poder indexarla. Función `hc_item_conflict(fecha, atributos, fecha, atributos, set_grouping)` (V99): si dos items con el mismo título son distintos por año o edición ([ADR-148](08-registro-decisiones.md#adr-148)).

**item_categories** [F4] — PK (`item_id` FK cascade, `category_id`).
**item_tags** [F4] — PK (`item_id` FK cascade, `tag_id`).
**item_images** [F4] — `id`, `item_id FK` (cascade), `file_id`, `sort_order`, `kind` (`COVER, SCREENSHOT, ART, PHOTO`). Galería; la portada va en `items.cover_file_id`.
**item_relations** [F4] — `id`, `source_item_id FK`, `target_item_id FK` (cascade), `relation_type` (`PART_OF, EXPANSION_OF, SEQUEL_OF, VARIANT_OF, CONTAINS, ADAPTATION_OF` y, desde la 0.27.19, `SIDE_STORY_OF` para historias paralelas, OVA y especiales, [ADR-160](08-registro-decisiones.md#adr-160); se lee «source es TYPE de target»), `sort_order`, `metadata jsonb`, `created_at`. Único (`source`, `target`, `type`); `source <> target`.

> **Eliminada** respecto a v3: `item_attributes` (EAV) → sustituida por `items.attributes` JSONB ([ADR-004](08-registro-decisiones.md#adr-004)).

> Permisos añadidos en V7: `content.item.write` (ADMIN, SUPER_ADMIN) y `content.item.moderate` (MODERATOR, ADMIN, SUPER_ADMIN). Menú: MAIN «Buscar», HOBBY «Catálogo» y «Proponer item» (feature `content.propose`), USER «Mis propuestas», ADMIN «Catálogo» y «Revisión de items».

## Collection <a id="collection"></a>

Implementado en `V8__collection.sql` (Fase 5). Usuarios, hobbies e items se referencian por id **sin FK** ([ADR-032](08-registro-decisiones.md#adr-032)).

**user_hobbies** [F5] — PK (`user_id`, `hobby_id`), `followed_at`, `sort_order`. Añadir un item a la colección, wishlist o seguimiento sigue el hobby automáticamente.

**user_items** [F5] *[A][D][V]*
| columna | tipo | notas |
|---|---|---|
| user_id | uuid | único (`user_id`, `item_id`) entre no borrados |
| item_id | uuid | |
| hobby_id, content_type_id | uuid | denormalizados del item para filtrar sin consultar Content ([ADR-037](08-registro-decisiones.md#adr-037)) |
| in_collection | bool | requiere módulo `COLLECTION` y tipo coleccionable; cuenta para `collection.max_items` |
| in_wishlist | bool | requiere módulo `WISHLIST`; pasa a `false` al entrar en la colección ([ADR-155](08-registro-decisiones.md#adr-155)) |
| wishlist_priority | smallint | 1–5 |
| tracking_status | varchar(30) | uno de los estados del módulo `TRACKING` del hobby ([ADR-036](08-registro-decisiones.md#adr-036)); requiere tipo con seguimiento |
| progress | jsonb | `{"episode": 12, "percent": 50}`, por unidades ([ADR-121](08-registro-decisiones.md#adr-121)), o `{"achievements": 12, "achievementsTotal": 48, "percent": 25}` en los juegos ([ADR-303](08-registro-decisiones.md#adr-303)) |
| quantity | int | ≥ 1, default 1 |
| condition | varchar(20) | `MINT, NEAR_MINT, GOOD, PLAYED, POOR` |
| acquired_at | date | |
| purchase_price_cents | bigint | ≥ 0; precio por unidad |
| currency | varchar(3) | ISO 4217 |
| personal_rating | smallint | 1–10 |
| notes | text | máx. 5000 |
| custom_attributes | jsonb | extras del usuario (sin UI todavía) |
| visibility | varchar(20) | `PRIVATE` lo oculta del perfil público; null = según ajustes ([ADR-038](08-registro-decisiones.md#adr-038)) |
| started_at / finished_at | date | tracking (`finished_at` ≥ `started_at`) |

Una relación sin colección, sin wishlist y sin seguimiento se borra (lógico).

**user_lists** [F5] *[A][D]* — `user_id`, `hobby_id null` (si se fija, solo admite items de ese hobby), `name` (máx. 100), `description` (máx. 1000), `visibility` (`PUBLIC, PRIVATE`), `is_ranked bool`.
**user_list_items** [F5] — PK (`list_id` FK cascade, `item_id`), `position int`, `note varchar(500)`, `added_at`.
**user_list_shares** [0.27.13] — PK (`list_id` FK cascade, `user_id`), `can_edit bool`, `created_at`. Con quién se comparte una lista ([ADR-141](08-registro-decisiones.md#adr-141)).

Atributos `marketPrice` y `marketPriceLow` (`MONEY`, euros) en el esquema de las cartas [0.27.19]: precio en Cardmarket ([ADR-162](08-registro-decisiones.md#adr-162)).

**list_donations** [0.27.19] — `id`, `list_id` FK cascade, `item_id`, `donor_id`, `recipient_id`, `status` (`PENDING`, `RECEIVED`, `CANCELLED`), `cancelled_by`, `still_has` (tras cancelar: vuelve a la colección de quien la daba o no), `created_at`, `resolved_at`. Una pendiente por persona, lista e item ([ADR-168](08-registro-decisiones.md#adr-168)).

Configuración del módulo `TRACKING`: cada estado de `states` admite `types` y `labels` por tipo, y se comprueba al guardarla ([ADR-163](08-registro-decisiones.md#adr-163), [ADR-169](08-registro-decisiones.md#adr-169)).

`hobby_menu_overrides.is_primary` [0.27.19]: sección principal del hobby; null = sin decidir ([ADR-164](08-registro-decisiones.md#adr-164)).

**user_list_saves** [0.27.19] — PK (`list_id` FK cascade, `user_id`), `created_at`. Listas de otras personas que alguien se guarda en «Mis listas»; no da permisos ([ADR-160](08-registro-decisiones.md#adr-160)).

> Al fusionar un item (`ItemMerged`), sus relaciones y entradas de listas pasan al item canónico (se combinan si el usuario ya lo tenía).

> V8 marca `COLLECTION`, `WISHLIST`, `TRACKING` y `LISTS` como disponibles y añade al menú HOBBY «Mi colección», «Wishlist» y «Seguimiento» (condicionados a su módulo), USER «Mis listas» y ADMIN «Reportes».

## Dashboard <a id="dashboard"></a>

**dashboards** [F6] *[A][D][V]* — `user_id`, `name varchar(80)`, `hobby_id null`, `is_default bool` (único por usuario entre los no borrados), `visibility` (`PRIVATE, PUBLIC`), `template_id null`, `theme_code null` (null = predeterminado), `copied_from null` (el panel ajeno del que es copia; único por usuario entre los no borrados, [ADR-263](08-registro-decisiones.md#adr-263)).
**dashboard_widgets** [F6] — `id`, `dashboard_id FK` (cascade), `widget_code varchar(50)`, `position int` (orden), `config jsonb`. Sin tamaño ni sitio: los calcula la web según los datos ([ADR-370](08-registro-decisiones.md#adr-370)).
**dashboard_templates** [F6] *[A]* — `code varchar(50) null único` (plantillas del sistema: `HOME`, `COLLECTOR`), `name_i18n`, `description_i18n`, `hobby_id null`, `layout jsonb` (`[{widget, config}]` en orden), `is_public bool`, `author_user_id null`.

> Usuarios, hobbies, widgets y temas se referencian sin FK (son tablas de otros módulos, [ADR-032](08-registro-decisiones.md#adr-032)); widgets y temas por código, que es estable.
> V9 siembra los widgets de la Fase 6 en `widget_definitions` (`config_schema`: `{clave: {type: integer|string|text, min, max, default}}`), los temas `DEFAULT`, `OCEAN`, `FOREST`, `SUNSET`, `BERRY` (`tokens.accent`), las plantillas `HOME` y `COLLECTOR`, y las entradas de menú USER «Dashboards» y ADMIN «Widgets y temas».

## Social <a id="social"></a>

Implementado en `V11__social.sql` (Fase 8). `follows`, `friendships` y `user_blocks` son de **Identity** (FK a `users`); el resto, de Social, referencia usuarios e items sin FK ([ADR-032](08-registro-decisiones.md#adr-032), [ADR-044](08-registro-decisiones.md#adr-044)).

**follows** [F8 · Identity] — PK (`follower_id`, `followee_id`), `created_at`. CHECK `follower_id <> followee_id`. Índice (`followee_id`, `created_at desc`).
**friendships** [F8 · Identity] — `id`, `requester_id`, `addressee_id`, `status` (`PENDING, ACCEPTED, DECLINED`), `created_at`, `responded_at`. Único sobre el par (`least`, `greatest`). Una solicitud rechazada se borra si se vuelve a enviar; el bloqueo no es un estado de la amistad sino `user_blocks`.
**user_blocks** [F8 · Identity] — PK (`blocker_id`, `blocked_id`), `created_at`. Índice (`blocked_id`).
**activities** [F8] — `id` (UUID v7: el orden por id es cronológico, cursor del feed), `actor_id`, `verb` (`ADDED_TO_COLLECTION, ADDED_TO_WISHLIST, TRACKING_CHANGED, CREATED_LIST, FOLLOWED`; más en fases siguientes), `object_type` (`ITEM, USER, LIST`), `object_id`, `hobby_id null`, `payload jsonb` (`status`, `statusLabel` i18n, `name` de la lista), `visibility` (`PUBLIC, PRIVATE`: privada si el item estaba marcado privado), `created_at`, `deleted_at`. Índices (`actor_id`, `id desc`) y (`object_type`, `object_id`).
**activity_comments** [F8] *[A][D]* — `id`, `activity_id FK`, `author_id`, `body text` (1-2000), `parent_id null` (FK a sí misma).
**activity_reactions** [F8] — PK (`activity_id`, `user_id`), `reaction` (`LIKE, LOVE, FIRE, LAUGH, WOW`), `created_at`.
**mentions** [F8] — `id`, `mentioned_user_id`, `author_id`, `source_type` (`ACTIVITY_COMMENT, POST`), `source_id`, `created_at`. Único (`source_type`, `source_id`, `mentioned_user_id`).

## Notification <a id="notification"></a>

**notifications** [F8] — `id` (UUID v7, cursor), `recipient_id`, `type varchar(60)`, `actor_id null`, `payload jsonb` (`requestId`, `activityId`, `commentId`, `reaction`, `itemId`, `title`, `hobby`, `reason`), `read_at`, `created_at`. Índices (`recipient_id`, `id desc`) y parcial de no leídas. Las leídas se borran a los 90 días.
**notification_preferences** [F8] — PK (`user_id`, `type`, `channel`), `enabled bool`. Sin fila = activada. En la Fase 8 solo `IN_APP`.

> V11 añade al menú MAIN «Actividad» (`/feed`) y USER «Amigos» (`/friends`) y «Notificaciones» (`/notifications`).
> V12 admite `COMMENT` en `reports.target_type` (reportes de comentarios de actividad) y siembra el widget `MY_ACTIVITY` («Mi actividad», `limit` 1-10).
Implementadas en `V13__external_notifications_oauth.sql` (Fase 9, [ADR-045](08-registro-decisiones.md#adr-045)).

**notification_channels** [F9] — `code` PK (`IN_APP, EMAIL, WEB_PUSH, MOBILE_PUSH`), `enabled bool` (interruptor global; `MOBILE_PUSH` activado en V37 con la app móvil, Fase 16).
**device_tokens** [F9] — `id`, `user_id` (sin FK), `platform` (`WEB, ANDROID, IOS`), `token` único (WEB: endpoint del servicio push; ANDROID/IOS: token de FCM, Fase 16), `keys jsonb` (WEB: `p256dh`, `auth`), `user_agent`, `created_at`, `last_seen_at`.
**notification_deliveries** [F9] — `id`, `notification_id FK` (cascade), `recipient_id`, `channel` (`EMAIL, WEB_PUSH, MOBILE_PUSH`), `status` (`PENDING, SENT, FAILED, SKIPPED`), `attempts`, `next_attempt_at`, `last_error`, `sent_at`, `created_at`. Único (`notification_id`, `channel`); índice parcial de pendientes por `next_attempt_at`.
**notification_settings** [F9] — PK `user_id`, `digest` (`NONE, DAILY, WEEKLY`; por defecto `NONE`), `last_digest_at`.
> `notification_preferences` usa ya los canales `IN_APP`, `EMAIL` y `WEB_PUSH`; sin fila vale el valor por defecto del tipo.

**notification_templates** [F9] — Implementado en `V14`. PK `code` (tipo de notificación o `DIGEST`), `title_i18n` (asunto del email / título del push), `body_i18n` (texto), `updated_at`, `updated_by`. Marcadores `{actor}`, `{title}`, `{reason}`, `{count}`. V14 siembra los 9 textos y el menú ADMIN «Notificaciones» (`/admin/notifications`).

## Community <a id="community"></a>

Implementado en `V15__community.sql` (Fase 10, [ADR-047](08-registro-decisiones.md#adr-047)). Usuarios y hobby sin FK.

**communities** [F10] *[A][D][V]* — `slug` único entre las no borradas, `name`, `description`, `hobby_id null`, `section null` (la del hobby que se divide, ADR-124), `visibility` (`PUBLIC, PRIVATE`), `owner_id`, `avatar_file_id`, `member_count int` (miembros activos).
**community_members** [F10] — PK (`community_id`, `user_id`), `role` (`OWNER, MODERATOR, MEMBER`), `status` (`ACTIVE, PENDING, BANNED`), `joined_at`.
**forums** [F10] *[A]* — `community_id FK`, `name`, `description`, `sort_order`.
**topics** [F10] *[A][D]* — `forum_id FK`, `community_id` (para consultas), `author_id`, `title`, `pinned bool`, `locked bool`, `post_count int`, `last_post_at`.
**posts** [F10] *[A][D][V]* — `topic_id FK`, `author_id`, `body text` (1–10000), `reply_to_id null`, `edited_at`, `deleted_at` (borrado lógico: se muestra el hueco).

> V15 añade las features `community.create` (BOOLEAN) y `community.max_owned` (LIMIT, FREE = 3); activa el módulo `COMMUNITY` (y lo habilita en Videojuegos); siembra los textos `COMMUNITY_REPLY`, `COMMUNITY_MENTION`, `COMMUNITY_JOIN_REQUEST` y `COMMUNITY_JOIN_APPROVED` (marcador nuevo `{community}`); y el menú MAIN «Comunidades» (`/communities`) y HOBBY «Comunidad» (`/h/:hobby/community`, módulo `COMMUNITY`). `reports.target_type` admite `POST` y `activities` el verbo `POSTED_TOPIC` (objeto `TOPIC`).

**community_topic_reads** [F10] — Implementado en `V16`. PK (`user_id`, `topic_id`), `topic_id FK` (cascade), `read_at` (fecha del último post visto). Índice por `topic_id`. Se borra al anonimizar.
> V16 siembra también el widget `MY_COMMUNITIES` («Mis comunidades», `limit` 1-10).
> V17 añade `communities.banner_file_id` (imagen de cabecera) y el propósito de fichero `BANNER` en `files.purpose`.

> **Eliminada** respecto a v3: `comments` (genérica) — cubierta por `posts` y `activity_comments` ([01 · I4](01-revision-documento-v3.md)).

## News <a id="news"></a>

Implementado en `V18__news.sql` ([ADR-048](08-registro-decisiones.md#adr-048)).

**news_sources** [F11] *[A][V]* — `id`, `name`, `type` (`RSS`; `API` previsto, aún no admitido), `url`, `hobby_id`, `section null` (ADR-124), `language` (`es`, `en`), `active`, `fetch_interval_minutes` (15-1440, por defecto 60), `last_fetched_at`, `last_error` (null si la última importación fue bien). Único (`hobby_id`, `url`).
**news** [F11] — `id` (UUID v7), `source_id FK` (cascade), `external_id` (`guid`/`id` del feed o la URL), `title`, `summary` (texto plano, ≤ 500), `url`, `image_url`, `hobby_id`, `language` (el de la fuente), `published_at`, `created_at`, `image_checked_at` (cuándo se buscó la foto en el artículo, V167), `hidden_at` (oculta por moderación; se conserva para no reimportarla). Únicos (`source_id`, `external_id`) y (`hobby_id`, `url`); índice por (`hobby_id`, `published_at`) de las visibles. Se borran pasada la retención (365 días).
**news_items** [F11] — PK (`news_id` FK cascade, `item_id`); índice por `item_id`.
> V18 crea también el permiso `news.manage` (ADMIN, SUPER_ADMIN), activa el módulo `NEWS` (en Videojuegos), siembra el widget `NEWS` («Noticias», `limit` 1-10) y los menús HOBBY «Noticias» y ADMIN «Fuentes de noticias».

## Engagement <a id="engagement"></a>

Implementado en `V19__engagement.sql` ([ADR-049](08-registro-decisiones.md#adr-049)).

**item_reviews** [F12] *[A][D][V]* — `id` (UUID v7), `item_id`, `hobby_id` (desnormalizado), `user_id` (sin FK, ADR-032), `rating smallint` (1–10), `title` (≤ 150, opcional), `body` (≤ 10000, opcional), `contains_spoilers bool`. Único (`item_id`, `user_id`) entre las no borradas; índices por item y por usuario.
**achievements** [F12] *[A][V]* — `id`, `code` único (`A-Z0-9_`), `hobby_id null` (null = todos), `name_i18n`, `description_i18n`, `icon`, `rule jsonb` (`{"metric": "COLLECTION_SIZE", "threshold": 25}`; métricas `COLLECTION_SIZE`, `WISHLIST_SIZE`, `COMPLETED`, `REVIEWS`, `COMMUNITY_POSTS`), `points int` (0-1000), `active`, `sort_order`.
> **V147** añade `achievements.frame varchar(20) null`: el marco que da el logro ([ADR-314](08-registro-decisiones.md#adr-314)).

**user_achievements** [F12] — PK (`user_id`, `achievement_id` FK cascade), `unlocked_at`, `progress jsonb` (`{"value": n}` al desbloquear). Índice por (`user_id`, `unlocked_at`).
> V19 siembra 9 logros (`FIRST_ITEM`, `COLLECTOR_25`, `COLLECTOR_100`, `WISHFUL_10`, `FINISHER_10`, `FIRST_REVIEW`, `CRITIC_10`, `CONVERSATIONALIST` y `GAMER_10` de Videojuegos), activa los módulos `REVIEWS`, `STATISTICS` y `ACHIEVEMENTS` (en Videojuegos), crea el permiso `achievement.manage`, admite reportes `REVIEW`, el aviso `ACHIEVEMENT_UNLOCKED`, el widget `ACHIEVEMENTS` («Logros», `limit` 1-12) y los menús USER «Estadísticas y logros» y ADMIN «Logros».

## Marketplace <a id="marketplace"></a>

Migración `V24__marketplace.sql` ([ADR-053](08-registro-decisiones.md#adr-053)). Usuarios, items y ficheros sin FK ([ADR-032](08-registro-decisiones.md#adr-032)).

**marketplace_listings** [F15] *[A][V]* — `id`, `seller_id`, `user_item_id`, `item_id`, `hobby_id`, `type` (`SALE, TRADE, SALE_OR_TRADE`), `price_cents bigint` (obligatorio salvo en `TRADE`), `currency char(3)` (EUR por defecto), `condition null` (`MINT, NEAR_MINT, GOOD, PLAYED, POOR`), `description varchar(2000)`, `quantity` (≥ 1), `shipping jsonb` (`["IN_PERSON", "SHIPPING"]`), `location varchar(100)`, `photo_file_ids jsonb` (hasta 6, ficheros `LISTING_PHOTO`), `status` (`ACTIVE, RESERVED, SOLD, CANCELLED, EXPIRED`), `expires_at` (60 días). Único parcial (`seller_id`, `item_id`) con `status` `ACTIVE` o `RESERVED`; índices para explorar (`hobby_id, status, id`), por item y por vendedor.
**marketplace_offers** [F15] — `listing_id FK`, `buyer_id` (comprador de la negociación), `author_id` (quien hace esta oferta: el comprador o, en una contraoferta, el vendedor), `amount_cents null`, `offered_item_ids jsonb` (items del comprador para intercambiar, hasta 10), `message varchar(1000)`, `status` (`PENDING, ACCEPTED, REJECTED, COUNTERED, WITHDRAWN, EXPIRED`), `parent_offer_id FK null`, `created_at`, `responded_at`. Único parcial (`listing_id`, `buyer_id`) con `status = 'PENDING'`.
**marketplace_transactions** [F15] *[V]* — `listing_id FK`, `offer_id FK null`, `seller_id`, `buyer_id`, `amount_cents null`, `currency`, `offered_item_ids jsonb`, `fee_cents` (0 en v1), `status` (`AGREED, SHIPPED, COMPLETED, DISPUTED, CANCELLED`; v2 añadirá estados de pago), `payment_provider`, `payment_reference` (null en v1, ver [ADR-011](08-registro-decisiones.md#adr-011)), `shipped_at`, `completed_at`, `cancelled_at`, `disputed_at`, `seller_collection_at` y `buyer_collection_at` (V25: cuándo aplicó cada parte el traspaso a su colección; null = pendiente).
**marketplace_messages** [F15] — `transaction_id FK`, `author_id`, `body text` (1-2000), `created_at`. Mensajes entre las dos partes para acordar pago y envío.
**marketplace_feedback** [F15] — `transaction_id FK`, `from_user_id`, `to_user_id`, `rating smallint` (1–5), `comment varchar(1000)`. Único (`transaction_id`, `from_user_id`); índice por (`to_user_id`, `created_at`).

> V24 activa el módulo `MARKETPLACE` en todos los hobbies, añade los textos de los avisos `MARKETPLACE_OFFER`, `MARKETPLACE_OFFER_ACCEPTED`, `MARKETPLACE_OFFER_REJECTED`, `MARKETPLACE_TRANSACTION` y `MARKETPLACE_MESSAGE` y los menús MAIN «Mercado», HOBBY «Mercado» (`/h/:hobby/marketplace`) y USER «Mis compras y ventas». Los reportes admiten `LISTING`.

> **Renombrada** respecto a v3: `reviews` → `item_reviews` + `marketplace_feedback` ([01 · I5](01-revision-documento-v3.md)).

## Integration <a id="integration"></a>

Implementado en `V10__gaming_integration.sql` (Fase 7). Hobby, tipo destino e item se referencian por id **sin FK** ([ADR-032](08-registro-decisiones.md#adr-032)). Ver [ADR-043](08-registro-decisiones.md#adr-043).

**integrations** [F7] *[A][V]* — `code` único (`IGDB, ANILIST, SCRYFALL…`), `name`, `hobby_id`, `target_content_type_id`, `credentials_encrypted bytea` (AES-256-GCM: iv + texto cifrado de un JSON `{clave: valor}`), `mapping jsonb` (ids del proveedor → valores de opciones del schema: `platforms`, `genres`, `gameModes`; `dlcType`; opcional `typeField` + `dlcTypeIds`; en la Fase 13 también `mangaType`, `seriesType`, `language`, `seriesStatus`). Sin credenciales si el conector no pide ninguna, `active`, `schedule_cron` (6 campos, UTC), `last_sync_at` (inicio de la última sincronización incremental correcta), `updated_by`, `version`.
**integration_jobs** [F7] — `id`, `integration_id FK`, `type` (`FULL, INCREMENTAL, SINGLE`), `status` (`QUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED`), `heartbeat_at` (última señal de vida), `cancel_requested`, `params jsonb` (`limit`, `all`, `externalId`), `requested_by` (null = programado), `created_at`, `started_at`, `finished_at`, `stats jsonb` (`created`, `updated`, `unchanged`, `skipped`, `failed`, `imageErrors`, `droppedAttributes`, `errors`, `requested`, `processed`), `error text`. Índice (`integration_id`, `created_at desc`). Al arrancar, los que quedaron `QUEUED`/`RUNNING` pasan a `FAILED`.
**external_references** [F7] — `id`, `item_id` (sin FK), `integration_id FK`, `external_id`, `external_url`, `external_updated_at`, `last_synced_at`, `checksum` (SHA-256 de los datos importados), `media jsonb` (URL de imagen externa → id de fichero ya guardado). Únicos (`integration_id`, `external_id`) e (`integration_id`, `item_id`).

> Seed de V10: hobby **Gaming** (`gaming`, activo) con módulos Colección, Wishlist, Listas y Seguimiento (estados `PLAYING, BACKLOG, ON_HOLD, COMPLETED, DROPPED`); tipos `GAME` (plataformas, géneros, modos, desarrolladora, editora, PEGI, valoración IGDB, web), `DLC` (plataformas, géneros, desarrolladora, editora, valoración) y `PLATFORM` (fabricante, tipo, generación), con schema v1 publicado; integración `IGDB` inactiva con su mapping; permiso `integration.manage` (ADMIN, SUPER_ADMIN) y menú ADMIN «Integraciones».

> Seed de V20 (Fase 13, [ADR-050](08-registro-decisiones.md#adr-050), sin cambios de esquema), todos activos con Colección, Wishlist, Listas, Reseñas, Estadísticas, Logros, Comunidad y Noticias:
> - **Anime y manga** (`anime-manga`): tipos `ANIME` (formato, episodios, estado, géneros, estudio, título original, puntuación) y `MANGA` (formato, capítulos, tomos, estado, géneros, autor, título original, puntuación); seguimiento `IN_PROGRESS, PLANNED, ON_HOLD, COMPLETED, DROPPED`; integración `ANILIST` (mapping `mangaType`, `genres`).
> - **TCG** (`tcg`): tipo `CARD` (juego, edición, código, número, rareza, colores, coste, tipo, ilustrador); sin seguimiento; integraciones `SCRYFALL` y, desde `V21__tcg_integrations.sql` (solo datos), Pokémon (mapping `rarities`; `TCGDEX` desde `V90`, antes `POKEMONTCG`, [ADR-131](08-registro-decisiones.md#adr-131)) y `YGOPRODECK`.
> - **LEGO** (`lego`): tipo `SET` (número, tema, año, piezas); seguimiento `SEALED, BUILDING, COMPLETED, DISASSEMBLED`; integración `REBRICKABLE`.
> - **Libros** (`books`): tipo `BOOK` (autores, año, páginas, ISBN, editorial); seguimiento `READING, PLANNED, ON_HOLD, COMPLETED, DROPPED`; integración `OPENLIBRARY`.
> - **Series y películas** (`screen`): tipos `MOVIE` (géneros, duración, dirección, título original, valoración) y `SERIES` (géneros, temporadas, episodios, estado, creación, cadena, título original, valoración); seguimiento `WATCHING, PLANNED, ON_HOLD, COMPLETED, DROPPED`; integración `TMDB` (mapping `seriesType`, `language`, `genres`, `seriesStatus`).
> - **Warhammer** (`warhammer`): tipo `KIT` (sistema, facción, miniaturas, referencia); seguimiento `UNBUILT, BUILT, PRIMED, PAINTING, COMPLETED`; sin integración.
> - Un logro por hobby (`OTAKU_10`, `DECK_BUILDER_100`, `MASTER_BUILDER_5`, `BOOKWORM_12`, `BINGE_WATCHER_20`, `PAINTER_10`).

## Transversales

**files** [F4] *[A][D]* — Implementado en `V6__files.sql`. `owner_id`, `bucket`, `object_key` único (`<propósito>/<uuid>.<ext>`), `original_name`, `content_type`, `size_bytes`, `checksum_sha256`, `width`, `height` (null en WebP), `purpose` (`AVATAR, BANNER, ITEM_IMAGE, POST_ATTACHMENT, LISTING_PHOTO`; `BANNER` desde V17), `visibility` (`PUBLIC, PRIVATE`). El binario vive en S3 ([ADR-035](08-registro-decisiones.md#adr-035)).

**audit_logs** [F2] — `id`, `occurred_at`, `actor_id null`, `action varchar(100)`, `target_type`, `target_id`, `ip inet`, `user_agent`, `trace_id`, `details jsonb`. Solo inserción; particionado mensual cuando crezca.

**reports** [F5] *[A]* — Implementado en V8. `reporter_id`, `target_type` (`ITEM, USER, LIST, POST, ACTIVITY, COMMENT, LISTING, REVIEW`; en la Fase 5 se usan los tres primeros, `REVIEW` desde la 12), `target_id`, `reason` (`SPAM, ABUSE, WRONG_DATA, DUPLICATE, ILLEGAL, OTHER`), `details` (máx. 1000), `status` (`OPEN, IN_REVIEW, RESOLVED, DISMISSED`), `resolution`. Único parcial: un reporte abierto por (`reporter`, `target_type`, `target_id`). Permiso `moderation.report.manage` (MODERATOR, ADMIN, SUPER_ADMIN).

**moderation_actions** [F5] — Implementado en V8. `id`, `report_id null`, `moderator_id`, `action` (`APPROVE, REJECT, MERGE, HIDE, WARN, SUSPEND, RESOLVE, DISMISS`), `target_type`, `target_id`, `reason`, `created_at`. Hoy se registran `RESOLVE` y `DISMISS` al cerrar reportes; la moderación de items de la Fase 4 se audita en `audit_logs`.

**event_publication** [F1] — tabla de Spring Modulith para entrega fiable de eventos (gestionada por la librería).

---

## Cambios de la deuda técnica (V26–V36) <a id="deuda-tecnica"></a>

| Migración | Cambio |
|---|---|
| V26 | Textos de los avisos `MODERATION_WARNING` y `ACCOUNT_SUSPENDED` (`notification_templates`) |
| V27 | **account_email_templates** (Identity) — `code` PK (`VERIFY_EMAIL`, `PASSWORD_RESET`), `subject_i18n`, `intro_i18n`, `button_i18n`, `outro_i18n`, `updated_at`, `updated_by`. Marcador `{username}` |
| V28 | `items.rating_avg numeric(4,2)` y `items.rating_count int` (copia de la nota de las reseñas, ADR-057) con índice por tipo y nota; se rellenan desde `item_reviews` |
| V29 | `files.thumb_key` (miniatura de 480 px) e índice de ficheros vivos por fecha |
| V30 | `search_vector tsvector` generado (sin acentos; puntuación como espacio) con índice GIN en `communities` (nombre A, descripción B), `topics` (título) y `posts` (texto) |
| V31 | **review_votes** — PK (`review_id` FK cascade, `user_id`), `created_at`. **review_replies** — `id`, `review_id` FK cascade, `user_id`, `body text` (1-2000), `created_at`, `deleted_at`. Texto del aviso `REVIEW_REPLY` |
| V32 | `news_sources.etag` y `news_sources.last_modified` (peticiones condicionales) |
| V33 | **cluster_locks** — `name` PK, `locked_until`, `owner`. **rate_limits** (`UNLOGGED`) — PK (`key`, `window_start`), `count`, `expires_at` (ADR-054) |
| V34 | `dashboard_templates.reviewed_at` (null = plantilla de usuario pendiente de revisión; las existentes se dan por revisadas) |
| V35 | Mapping de la integración IGDB con `platformType: PLATFORM` (importación de plataformas) |
| V36 | `items.description_i18n jsonb` (descripción por idioma) |

> `user_items.custom_attributes` ya existía: ahora se valida (hasta 20 pares; nombres de 1-50 caracteres; texto de hasta 500, número o sí/no) y se devuelve en la API.

## Fase 17: escanear y novedades (V38) <a id="fase-17"></a>

**item_codes** (Content) — PK (`code varchar(20)`, `item_id` FK items cascade), `added_by uuid`, `created_at`. Índice por `item_id`. Códigos de barras (EAN/UPC/ISBN, solo dígitos y X) que los usuarios confirmaron al escanear ([ADR-059](08-registro-decisiones.md#adr-059)).

**item_pictures** (Content) — PK `item_id` (FK items cascade), `file_id uuid` (la portada de la que se sacó), `fine bytea` (12 × 12 × 3 bytes con signo), `coarse bytea` (6 × 6 × 3), `computed_at`. Huella del dibujo de la portada de cada carta (tipos con `set_grouping`) para reconocerla por la imagen ([ADR-159](08-registro-decisiones.md#adr-159)); `fine`/`coarse` null si la imagen no se pudo leer. Si `file_id` no es la portada actual, se vuelve a calcular.

**releases** (System) — `version varchar(20)` PK (`MAJOR.MINOR.PATCH`), `released_on date`, `title_i18n jsonb`, `changes jsonb` (`[{type: NEW|IMPROVED|FIXED|SECURITY, text: {es, en}}]`), `published bool`, `created_at`, `updated_at`, `updated_by` ([ADR-060](08-registro-decisiones.md#adr-060)).

> V38 también crea el permiso `system.release.manage` (ADMIN y SUPER_ADMIN), el menú HOBBY «Escanear» (`/h/:hobby/scan`, módulo `COLLECTION`), MAIN «Novedades» (`/changelog`) y ADMIN «Novedades» (`/admin/releases`), y siembra las versiones 0.1.0 a 0.17.0 y 0.15.1.

## Fase 18: IA (V39) <a id="fase-18"></a>

**ai_settings** (AI) — una fila (`id` = 1): `provider` (`ANTHROPIC`, `OPENAI_COMPATIBLE`), `base_url`, `model`, `api_key bytea` (cifrada), `price_input_per_mtok`, `price_output_per_mtok` (dólares por millón de tokens), `monthly_budget_usd` (null = sin tope), `features jsonb` (funciones activas: `AUTOCOMPLETE`, `NEWS_SUMMARY`), `updated_at`, `updated_by`. Semilla: Claude `claude-haiku-5-5`, 0,10/0,50, 20 $, sin clave ([ADR-061](08-registro-decisiones.md#adr-061)).

**ai_usage** (AI) — `id`, `user_id` (null tras anonimizar), `feature`, `input_tokens`, `output_tokens`, `cost_usd numeric(12,6)`, `created_at`. Índices por (`user_id`, `created_at`) y por `created_at`.

> V39 también añade `news.ai_summary_i18n jsonb` (`{"es": [puntos], "en": [...]}`), las features `ai.assist` (BOOLEAN, solo PREMIUM), `ai.daily_requests` (LIMIT, PREMIUM = 100) y `recommendations` (BOOLEAN, FREE y PREMIUM), el permiso `ai.manage`, el menú ADMIN «Inteligencia artificial» (`/admin/ai`) y las novedades 0.18.0.

## Mejoras 0.18.1 (V40) <a id="v40"></a>

**hobby_menu_overrides** (Configuration) — PK (`hobby_id` FK cascade, `menu_item_id` FK cascade), `visible bool`, `label_i18n jsonb` (null = el de la entrada), `sort_order int` (null = el de la entrada), `updated_at`, `updated_by` ([ADR-066](08-registro-decisiones.md#adr-066)).

> V40 también: `content_types.is_collectible = false` para ANIME; `marketplace_transactions.resolution` (`BUYER_CONFIRMED`, `SELLER_REFUNDED`, `MODERATOR_SELLER`, `MODERATOR_BUYER`), `resolution_note`, `resolved_at`, `resolved_by` e índice de disputas abiertas; permiso `marketplace.dispute.resolve` (MODERATOR, ADMIN, SUPER_ADMIN) y menú ADMIN «Disputas del mercado»; `integrations.connector` (conector que la atiende; `GENERIC_REST` para las APIs configuradas); novedades 0.18.1. Las preferencias `appearance` y `home` van en `user_settings.preferences` (sin cambio de esquema).

> **V60** (Fase 23, [ADR-090](08-registro-decisiones.md#adr-090), [ADR-091](08-registro-decisiones.md#adr-091)):
> - **system_setting_changes** (Configuration) — `id`, `key`, `old_value`, `new_value`, `changed_by`, `changed_by_name`, `changed_at`;
> - **announcements** (Notification) — `id`, `message_i18n`, `level` INFO/WARNING, `audience` ALL/AUTHENTICATED/PREMIUM/SHOP_TEAM, `starts_at`, `ends_at`, `created_by`, `created_at`, `updated_at`; el antiguo `platform.announcement` se convierte en un anuncio y se borra el ajuste;
> - **broadcasts** (Notification) — `id`, `title_i18n`, `body_i18n`, `link`, `channels`, `segments` (jsonb `[{key, param}]`), `status` DRAFT/SCHEDULED/SENDING/SENT/CANCELLED, `scheduled_at`, `sent_at`, `recipients`, `created_by`, …;
> - índice de avisos por `payload->>'broadcastId'`; plantilla `ANNOUNCEMENT`; permiso `notification.broadcast` (ADMIN, SUPER_ADMIN); área «Comunicación» del menú.

> **V59** (Fase 23, [ADR-089](08-registro-decisiones.md#adr-089)): `roles.system bool` (los cuatro del sistema); permiso `admin.impersonate` (SUPER_ADMIN); **admin_user_notes** (Identity) — `id`, `user_id` FK cascade, `author_id`, `body` (≤ 2000), `created_at`; plantilla del aviso `ACCOUNT_VIEWED_BY_SUPPORT`; menú «Roles y permisos» en Personas.

> **V58** (Fase 23, [ADR-086](08-registro-decisiones.md#adr-086)): áreas del menú ADMIN (entradas padre con ruta `#catalog`, `#community`, `#people`, `#editorial`, `#config`, `#system`) y `parent_id` de cada pantalla del panel.

> **V57**: completa y publica las novedades de 0.22.0 (cierre de la Fase 22).

> **V56** (Fase 22, [ADR-084](08-registro-decisiones.md#adr-084)): `reports.automatic bool` (revisión preventiva) e índice; **moderation_contributions** (Moderation) — `user_id` PK, `count`, `last_at`: aportaciones públicas de cada cuenta; ajustes `moderation.*` en `system_settings`; novedades 0.22.0 (sin publicar).

> **V55**: publica las novedades de 0.21.0 (cierre de la Fase 21).

> **V54** (Fase 21, [ADR-083](08-registro-decisiones.md#adr-083)): `notification_settings.group_emails bool` (agrupar los avisos en el resumen); **shop_followers** (Shops) — PK (`shop_id` FK cascade, `user_id`), `created_at`, índice por usuario; novedades.

> **V53** (Fase 21, [ADR-082](08-registro-decisiones.md#adr-082)): **item_duplicate_dismissals** (Content) — PK (`item_id`, `other_id`, ambos FK a `items` cascade, `item_id < other_id`), `dismissed_by`, `dismissed_at`: parejas marcadas como «no son el mismo»; menú de administración «Calidad del catálogo» e «Importar al catálogo»; novedades 0.21.0 (sin publicar).

> **V52** (Fase 20, [ADR-081](08-registro-decisiones.md#adr-081)): novedades de 0.20.0, ya publicadas. La fase no cambia el esquema.

> **V51**: publica las novedades de 0.19.0 (cierre de la Fase 19).

> **V50** (Fase 19, [ADR-080](08-registro-decisiones.md#adr-080)):
> - `shops.latitude/longitude`;
> - `shop_events` (título, descripción, inicio y fin, plazas, precio y `status` ACTIVE/CANCELLED) y `shop_event_signups`;
> - `shop_reviews` (una por reserva, 1–5);
> - `shop_daily_views` (visitas por día);
> - plantilla `SHOP_EVENT_CANCELLED`, menú MAIN «Tiendas» y SHOP «Eventos» y «Estadísticas», y novedades.

> **V49** ([ADR-079](08-registro-decisiones.md#adr-079)): `post_votes` (`post_id`, `user_id`, `value` ±1), `posts.score`, `topics.score` y `topics.solution_post_id`; novedades.

> **V96** ([ADR-140](08-registro-decisiones.md#adr-140)): productos propios.
> - `shop_products.item_id` admite null (producto propio); nuevas `description varchar(2000)`, `photo_file_ids jsonb` (hasta 6) y `section varchar(60)`. `CHECK`: sin item, `item_title` y `hobby_id` obligatorios.
> - `shop_reservations.item_id` admite null.

> **V48** (Fase 19, [ADR-078](08-registro-decisiones.md#adr-078)):
> - `shop_reservations`: producto, item y título copiados, usuario, cantidad, precio, `status`, mensaje, `sold_amount_cents` y fechas de confirmación, venta y caducidad.
> - `shop_reservation_messages`.
> - `shop_products.hobby_id` e `item_title`.
> - Plantillas `SHOP_RESERVATION` y `SHOP_MESSAGE`, menú USER «Mis reservas» y SHOP «Reservas», y novedades.

> **V47** (Fase 19, [ADR-077](08-registro-decisiones.md#adr-077)):
> - `shop_products`: tienda, item, `price_cents`, `currency`, `condition`, `stock`, `note` y `visible`.
> - Features `shop.max_products` (LIMIT: 20 en Gratis y Premium), `shop.inventory.import`, `shop.events`, `shop.featured` y `shop.stats`.
> - Plan `SHOP_PRO` (todo Premium más las de tienda, 14,99 €/mes · 149,90 €/año).
> - Permiso `shop.moderate`, menú ADMIN `/admin/shops` y SHOP «Productos», y novedades.

> **V46** (Fase 19, [ADR-076](08-registro-decisiones.md#adr-076)):
> - `shops`: `slug` único, nombre, descripción, logo (`logo_file_id`), ciudad, dirección, país, web, teléfono, email, horario, `verified`/`verified_at`, `status` ACTIVE/SUSPENDED y auditoría.
> - `shop_members` (`shop_id`, `user_id`, `role` OWNER/MANAGER/STAFF).
> - Feature `shop.manage` en todos los planes, scope `SHOP` en `menu_items` con sus 4 entradas, y novedades 0.19.0 (sin publicar).

> **V45**: índices para buscar personas (`lower(users.username)` por prefijo y trigramas de `profiles.display_name`) y novedades de 0.18.1.

> **V44**: permiso `audit.read` (ADMIN, SUPER_ADMIN), entrada «Auditoría» del menú ADMIN y novedades de 0.18.1. `audit_logs` no cambia.

> **V43**: novedades de navegación de 0.18.1 (solo datos).

> **V42**: novedades visuales de 0.18.1 (solo datos).

> **V41** ([ADR-069](08-registro-decisiones.md#adr-069)): `content_types.is_sellable boolean` (falso donde no se colecciona), `marketplace_listings.content_type_id` (copia del tipo del item, rellenada para los anuncios existentes) con índice de los activos, y dos novedades más en 0.18.1.

## Fase 24: seguridad de las cuentas (V62) <a id="fase-24"></a>

| Tabla | Para qué |
|---|---|
| `user_mfa` | Verificación en dos pasos: `secret` cifrado (bytea), `confirmed_at` (null = activación a medias), `last_used_step` (un código no vale dos veces) ([ADR-093](08-registro-decisiones.md#adr-093)) |
| `user_mfa_recovery_codes` | 10 códigos de recuperación por persona: `code_hash`, `used_at` |
| `mfa_challenges` | Reto del segundo paso al entrar: `token_hash`, `user_id`, `return_url`, `app`, `attempts` (máx. 5), `expires_at` (5 min), `used_at` |
| `refresh_tokens` + `mfa`, `device_id` | La sesión pasó el segundo paso (se hereda al rotar) y desde qué dispositivo se abrió |
| `mfa_trusted_devices` | Dispositivos recordados 30 días: `token_hash` (cookie `hc_trust`), `device_id`, `user_agent`, `expires_at`; único por secreto y persona ([ADR-258](08-registro-decisiones.md#adr-258)) |
| `dashboard_ratings` | Valoraciones de los paneles públicos: `dashboard_id` (cascade), `user_id`, `stars` 1–5, `rated_at`; clave: panel y persona ([ADR-262](08-registro-decisiones.md#adr-262)) |
| `user_devices` | Dispositivos de cada persona (`device_id` de la cookie `hc_device`, `user_agent`, `first_seen`, `last_seen`) para el aviso de dispositivo nuevo |
| `security_events` | Historial de seguridad de cada persona (`type`, `ip`, `user_agent`, `detail` jsonb, `created_at`); se guarda un año |

Plantilla nueva de email de cuenta `NEW_SIGN_IN` en `account_email_templates`.

**Mensajes directos (V63, módulo Messaging, [ADR-094](08-registro-decisiones.md#adr-094)):**

| Tabla | Para qué |
|---|---|
| `dm_conversations` | Una conversación por pareja: `user_low`, `user_high` (únicos, `user_low < user_high`), `started_by`, `last_message_at` |
| `dm_messages` | `conversation_id`, `author_id`, `body` (≤ 2000), `created_at`, `deleted_at` (borrado por su autor o por moderación) |
| `inbox_reads` | Hasta dónde ha leído cada persona cada hilo de su bandeja: `user_id`, `source` (`DIRECT`, `MARKETPLACE`, `RESERVATION`), `thread_id`, `read_at` |

**Alertas de la lista de deseos (V64, Collection, [ADR-095](08-registro-decisiones.md#adr-095)):** `wishlist_alert_settings` (`user_id`, `item_id`, `enabled`, `max_price_cents`, `currency`) y `wishlist_alerts_sent` (`user_id`, `item_id`, `kind`, `sent_at`: una al día por tipo); plantilla de aviso `WISHLIST_AVAILABLE`.

`reports.target_type` admite `MESSAGE`; plantilla de aviso `DIRECT_MESSAGE`; entrada de menú «Mensajes» (`/messages`). La privacidad (`user_settings.privacy`) añade `messages` (`EVERYONE`, `FOLLOWING`, `FRIENDS`, `NOBODY`).

## Fase 26: coleccionismo a fondo <a id="fase-26"></a>

**Ediciones (V67, Content, [ADR-099](08-registro-decisiones.md#adr-099)):** `item_editions` (`item_id`, `label` único por item sin mayúsculas, `year`, `language`, `format`, `finish`, `code`, `created_by`, `deleted_at`). Columna `edition_id` (sin FK) en `user_items`, `marketplace_listings` y `shop_products`.

**Valor de la colección (V68, Collection, [ADR-100](08-registro-decisiones.md#adr-100)):** `collection_value_snapshots` (`user_id`, `day`, `currency`, `value_cents`, `items`): una foto al día cuando se consulta.

**Series (V69, [ADR-101](08-registro-decisiones.md#adr-101)):** sin tablas nuevas; se usan las relaciones `PART_OF`, `EXPANSION_OF` y `CONTAINS` de `item_relations`. La migración solo añade la entrada «Mis series» a `menu_items` (en la Fase 27 pasa a «Mis sets», ver [más abajo](#fase-27)).

**Diario y retos (V70, [ADR-102](08-registro-decisiones.md#adr-102)):**
- Collection: `activity_logs` (`user_id`, `item_id`, `hobby_id`, `kind` PLAY|READ|WATCH|SESSION, `day`, `duration_minutes`, `players` texto JSON `[{name, winner}]`, `notes`, `visibility`).
- Engagement: `user_goals` (`user_id`, `year`, `hobby_id` opcional, `metric` FINISHED|COMPLETED|ADDED|SESSIONS|HOURS|CUSTOM, `kind` = cuál de los del hobby, `title` y `manual_done` en los propios, `target`, `reached_at`), únicos por persona, año, métrica, `kind` y hobby salvo los propios (V148, [ADR-316](08-registro-decisiones.md#adr-316)).
- Datos iniciales: plantilla de aviso `GOAL_REACHED`, logros `GOAL_REACHED_1` y `GOAL_REACHED_5`, widget `GOALS` y menú «Diario» y «Mis retos».

**Lanzamientos y Tu año (V71, [ADR-103](08-registro-decisiones.md#adr-103)):** sin tablas nuevas. Usan `items.release_date`, `user_items`, `activity_logs`, `item_reviews`, `user_achievements` y `user_goals`. La migración añade al menú «Lanzamientos» (de cada hobby) y «Mi año».

**Intercambios y préstamos (V72, [ADR-104](08-registro-decisiones.md#adr-104)):**
- `user_items.for_trade`.
- `item_loans` (`owner_id`, `item_id`, `borrower_id` o `borrower_name`, `lent_on`, `due_on`, `remind`, `reminded_at`, `notes`, `returned_on`, `borrower_hidden`).
- Plantilla de aviso `LOAN_DUE` y menú «Intercambios» y «Préstamos».

**Pago protegido (V73, Marketplace, [ADR-106](08-registro-decisiones.md#adr-106)), preparado y sin uso:**
- `marketplace_payments` (`transaction_id` único, `buyer_id`, `seller_id`, `amount_cents`, `fee_cents`, `currency`, `status` REQUIRES_PAYMENT|HELD|DISPUTED|RELEASED|REFUNDED|CANCELLED|FAILED, `provider`, `provider_payment_id`, `provider_transfer_id`, `hold_until`, `paid_at`, `released_at`, `refunded_at`).
- `seller_payout_accounts` (`user_id`, `provider`, `provider_account_id`, `status` PENDING|ACTIVE|RESTRICTED).

**Compra directa en tiendas (V75-V77, [ADR-107](08-registro-decisiones.md#adr-107)):**
- `shops`: `sale_payment_methods`, `ships`, `shipping_cents` y `payment_instructions`.
- `shop_reservations`: `kind` RESERVATION|ORDER, `fulfilment` PICKUP|SHIPPING, `payment_method`, `shipping_cents`, `ship_name`, `ship_address`, `ship_phone`, `paid_at`, `shipped_at` y `tracking`.
- Menú renombrado a «Mis pedidos y reservas» y «Pedidos y reservas».

## Fase 27: coleccionar sets (V82) <a id="fase-27"></a>

[ADR-116](08-registro-decisiones.md#adr-116).
- **Configuration:** `content_types.set_grouping jsonb`: qué atributos hacen de `key` (código del set), `name`, `number`, `rarity` y `group` (estos dos, de lista de opciones). Lo tiene la carta de TCG: `{"key": "setCode", "name": "set", "number": "collectorNumber", "rarity": "rarity", "group": "game"}`.
- **Content:** índice `items_card_set_idx` (tipo y valor del set) para las cartas.
- **Collection:**
  - `user_lists.is_set`: la lista se sigue como set propio (necesita hobby).
  - `set_follows` (`user_id`, `set_key` varchar(300), `hobby_id`, `goal`, `goal_due`, `alert_on_sale`, `completed_at`), clave (`user_id`, `set_key`). La clave es `series:<item>`, `card:<tipo>:<valor en base64url>` o `list:<lista>`. Lo que se tiene sale de `user_items`.
- **Datos iniciales:** plantillas de aviso `SET_COMPLETED` y `SET_ITEM_AVAILABLE`; logros `SET_COMPLETED_1` y `SET_COMPLETED_5` (métrica `SETS_COMPLETED`); el menú «Mis series» pasa a «Mis sets» (`/h/:hobby/sets`), salvo en libros, anime y manga y series y películas, donde sigue llamándose «Mis series»; novedades 0.27.0.

**Progreso y popularidad (V83, [ADR-121](08-registro-decisiones.md#adr-121)):**
- `hobby_modules.config.progress` del módulo `TRACKING`: tipo de contenido → unidades (`code`, `total` = atributo, `label`, `plural`). `user_items.progress` guarda cada unidad en minúsculas (`{"episode": 12, "percent": 54}`); el porcentaje lo calcula el servidor.
- `item_part_ratings` (Engagement): `item_id`, `unit`, `number` (1-20000), `user_id`, `rating` (1-10), `created_at`, `updated_at`; clave (`item_id`, `unit`, `number`, `user_id`).
- `items.popularity_rank` (null = sin dato; 1 = el más popular de su fuente).

**Ayuda y sugerencias (V84, [ADR-122](08-registro-decisiones.md#adr-122)):**
- `support_tickets`: `user_id` (null si la cuenta se borró), `kind` (FEATURE, IMPROVEMENT, BUG, HELP), `title`, `body`, `status` (NEW, REVIEWING, PLANNED, IN_PROGRESS, WAITING, DONE, DECLINED), `note` (respuesta visible), `image_ids` y `context` (jsonb), `awaiting_staff`, `created_at`, `updated_at`.
- `support_messages`: `ticket_id`, `author_id`, `staff`, `body`, `created_at`.
- `support_votes`: clave (`ticket_id`, `user_id`).
- `files.purpose` admite `SUPPORT`; permiso `support.manage`; plantillas `SUPPORT_NEW`, `SUPPORT_REPLY` y `SUPPORT_STATUS`.

**Listas de otras webs (V93, [ADR-135](08-registro-decisiones.md#adr-135)):** `member_list_keys`: `source` (clave: `MYANIMELIST`, `TRAKT`), `api_key` (cifrada; null = quitada), `updated_at` y `updated_by`. De las listas no se guarda nada.

**Importaciones ([ADR-136](08-registro-decisiones.md#adr-136)):** en `integration_jobs`, `params.resumes` (veces reanudada), `stats.waitingUntil` (esperando a la fuente hasta) y `stats.credentialsRejected`.

**Pedir otra vez lo importado ([ADR-138](08-registro-decisiones.md#adr-138)):** una fila de `external_references` sin `checksum` cuenta como cambiada. El tipo `MANGA` tiene el atributo `origin`. El tipo `CARD` tiene `year`, `category`, `pokemon`, `pokemonTypes` y `ygoAttribute`, y `set` y `artist` son listas abiertas ([ADR-139](08-registro-decisiones.md#adr-139)).

**Steam (V91, [ADR-133](08-registro-decisiones.md#adr-133)):**
- `steam_settings`: una fila con `api_key` (cifrada), `updated_at` y `updated_by`.
- `steam_accounts`: `user_id` (clave), `steam_id` (único), `name`, `profile_url`, `linked_at`, `auto_add_since` (null = no se añaden solos), `next_sync_at`, `last_sync_at`, `last_error` y la actualización en marcha (`heartbeat_at`, `phase`, `phase_done`, `phase_total`).
- `steam_apps`: juego de Steam, común a todas las cuentas: `app_id` (clave), `item_id`, `checked_at` (última búsqueda) y `achievements` (JSON con sus logros en español e inglés).
- `steam_games`: clave (`user_id`, `app_id`); `name`, `minutes`, `minutes_2weeks`, `last_played_at`, `first_seen_at`, `auto_added`, `unlocked` (JSON: logro → segundos), `unlocked_count`, `achievement_count` y `achievements_minutes`. Se borra con la cuenta.
- `steam_playtime`: clave (`user_id`, `day`, `app_id`) y `minutes`. Se borra con la cuenta.

## Versión 0.27.20 (V105) <a id="v105"></a>

[ADR-172](08-registro-decisiones.md#adr-172) a [ADR-178](08-registro-decisiones.md#adr-178).
- **Collection:** `release_reminders` (nueva): clave (`user_id`, `item_id`) y `created_at`. Quien pidió que le avisaran cuando salga; se borra al avisar y con la cuenta.
- **Dashboard:** los `NOW_PLAYING` de un panel de todos los hobbies quedan con `status: PLAYING`.
- **Configuration:** la carta de TCG gana el atributo `rarityDetail` («Rareza exacta», lista abierta) y su `set_grouping`, `cover`, `coverValue` y `price` (portada de la expansión).
- **Integration:** se vuelve a pedir TCGdex entero (`checksum` y `last_sync_at` a null).
- **Textos:** el widget `NOW_PLAYING` pasa a «Por estado: jugando, viendo…» (en el panel se titula como su estado); el menú «Mis sets», a «Listas» (`/h/:hobby/lists`), y «Mis series», a «Listas y series»; los avisos y logros de sets hablan de expansiones y listas.

## Versión 0.27.21 (V106) <a id="v106"></a>

[ADR-173](08-registro-decisiones.md#adr-173).
- **Content:** `set_covers` (nueva): clave (`content_type_id`, `set_value`), `item_id` y `chosen_at`. La portada que eligió la administración para una expansión; se borra con la carta.
- **Configuration:** la carta de TCG pierde `cover` y `coverValue` de su `set_grouping`; la portada sale de `price`.

## Resumen de cambios frente a la lista de v3

| v3 | Ahora |
|---|---|
| `settings` | `user_settings` + `system_settings` |
| `subscriptions` | `plans` |
| `features` | `features` + `plan_features` |
| `user_subscriptions` | igual, más `user_entitlements` |
| `item_attributes` | eliminada (JSONB en `items.attributes`) |
| `widgets` | `widget_definitions` |
| `user_widgets` | `dashboards` + `dashboard_widgets` |
| `comments` | eliminada |
| `reviews` | `item_reviews` + `marketplace_feedback` |
| — | añadidas: `role_permissions`, `refresh_tokens`, `email_tokens`, `oauth_accounts`, `plan_features`, `user_entitlements`, `menu_items`, `themes`, `system_settings`, `item_categories`, `item_tags`, `item_images`, `user_hobbies`, `user_blocks`, `mentions`, `notification_preferences`, `device_tokens`, `notification_deliveries`, `community_members`, `news_items`, `achievements`, `user_achievements`, `external_references`, `reports`, `moderation_actions` |

## 0.28.0 (V108)

- **Content:** función `hc_card_set(atributos, clave, nombre, grupo)`: la expansión de una carta, `juego~código~nombre` ([ADR-185](08-registro-decisiones.md#adr-185)); la usa el índice `items_card_set_idx`.
- **Content / Collection:** `set_covers.set_value` y `set_follows.set_key` (ahora varchar(700)) pasan a esa clave.
- **Configuration:** atributos `aliases` (juegos, DLC, anime y manga; se puede buscar) y `cardmarketId` (cartas); el número de una carta se puede buscar. Ajuste `catalog.market-price-min-cents` ([ADR-187](08-registro-decisiones.md#adr-187)).
- **Collection:** `user_items.languages jsonb`: copias por idioma ([ADR-189](08-registro-decisiones.md#adr-189)).
- `event_publication` se vacía de lo ya entregado, y desde ahora cada evento se borra al entregarse ([ADR-190](08-registro-decisiones.md#adr-190)).

## 0.28.1 (V109)

- **Content:** `item_duplicates` (parejas parecidas y cuánto) e `item_duplicate_checks` (huella con la que se comparó cada item), que rellena `DuplicateIndex` en segundo plano ([ADR-192](08-registro-decisiones.md#adr-192)).
- **Moderation:** `reports.hobby_id` y `hobby_known`: de qué hobby es lo reportado; null si no es de ninguno.

## 0.28.2 (V110 a V112)

- **Marketplace:** `quantity` en `marketplace_offers` y `marketplace_transactions`, y `buyer_shipped_at` en la segunda ([ADR-193](08-registro-decisiones.md#adr-193)).
- **Shops:** `shop_invitations (shop_id, user_id, role, invited_by)`; al aceptarla se pasa a `shop_members`.
- **Social:** `activities.group_id`, la novedad que encabeza el grupo.
- **Moderation:** `target_label` y `target_author_id` en `reports`; motivo `SPOILER`.
- **Notification:** plantillas `LOAN_RECEIVED`, `SHOP_INVITATION`, `REPORT_CLOSED` y `STAFF_REVIEW`.
- **Collection:** `collection_value_by_hobby` (valor de cada día por hobby), `item_price_days` (precio de cada item por día; [ADR-194](08-registro-decisiones.md#adr-194)) y `user_list_items.added_by` (null en lo anterior).

## 0.28.3 (V113)

- **Configuration:** `content_types.section_attribute`, el atributo que divide el hobby en secciones ([ADR-195](08-registro-decisiones.md#adr-195)).
- **Content:** atributo `origin` en ANIME, y en MANGA con las opciones `MANGA`, `MANHWA`, `MANHUA` y `NOVEL`. Los items que había quedan con el suyo.
- **Dashboard:** `limit` admite 0 (sin límite) en los bloques de items, logros y comunidades ([ADR-196](08-registro-decisiones.md#adr-196)).
- **Ledger:** `ledger_lots` ([ADR-197](08-registro-decisiones.md#adr-197)): dueño (`user_id` o `shop_id`), `item_id` y `hobby_id` opcionales, `title`, `quantity`, `currency`, `buy_cents` (null si no se sabe), `bought_on`, `sell_cents`, `costs_cents`, `sold_on`, `note` y `source`, que evita apuntar dos veces lo que se apunta solo.

## 0.28.4 (V114)

- **Shops:** `shop_products.condition` admite `SEALED` ([ADR-199](08-registro-decisiones.md#adr-199)).
- **Notification:** plantilla `MARKETPLACE_OFFER_CLOSED`.
- **Identity:** `user_settings.appearance` lleva además `cardSize`, `width`, `hiddenBlocks` ([ADR-201](08-registro-decisiones.md#adr-201)). `hobbyTabs` desapareció en la V150.
- **Audit:** acciones `admin.request`, `auth.new_device`, `auth.mfa_enabled`, `auth.mfa_disabled` y `auth.mfa_recovery_used` ([ADR-202](08-registro-decisiones.md#adr-202)).

## 0.28.9 (V119)

Sin tablas nuevas. `support_tickets` gana `moved_at` y `moved_by`: el último cambio de estado o de la respuesta visible y quién lo hizo ([ADR-225](08-registro-decisiones.md#adr-225)). `card_language_prices` se usa también, sin decir de quién es, para calcular el precio de los demás ([ADR-223](08-registro-decisiones.md#adr-223)). En `menu_items`, `/ledger` pasa a `MAIN` ([ADR-224](08-registro-decisiones.md#adr-224)).

## 0.28.8 (V118)

Sin tablas nuevas: solo las novedades de la versión.

## 0.28.7 (V117)

- **Collection:** `card_scans`, una fila por copia escaneada que falta revisar: `id` (lo pone el móvil), `user_id`, `hobby_id`, `item_id` (null si falta elegir cuál es), `alternatives` jsonb, `language`, `condition`, `sure`, `read_text` (nombre y número leídos, [ADR-361](08-registro-decisiones.md#adr-361)) y `created_at` ([ADR-214](08-registro-decisiones.md#adr-214)). Es un dato personal: se exporta y se borra con la cuenta. Al fusionar dos items, pasa al que queda.

## 0.28.6 (V116)

Sin tablas nuevas. En `hobby_modules.config.progress` de «Series y películas», la unidad `EPISODE` de `SERIES`; las unidades admiten `ongoing`, los valores de `status` con los que saldrán más ([ADR-210](08-registro-decisiones.md#adr-210)).

## 0.28.5 (V115)

- **Ledger:** `ledger_trades` (dueño, día, sitio, persona, dinero dado y recibido, `in_accounts`, `source`) y `ledger_trade_lines` (lado, item o nombre, unidades, idioma, `unit_cents` y `market_cents` de ese día) ([ADR-203](08-registro-decisiones.md#adr-203)). `ledger_lots.purchase_id` une lo comprado de una vez ([ADR-204](08-registro-decisiones.md#adr-204)).
- **Collection:** `card_language_prices`, el precio que apunta cada persona para un idioma, con lo que valía la carta entonces ([ADR-205](08-registro-decisiones.md#adr-205)); `record_preferences`, lo que sale ya puesto al apuntar ([ADR-206](08-registro-decisiones.md#adr-206)). Las dos son datos personales: se exportan y se borran con la cuenta.
- **Shared:** `exchange_rates`, el último cambio del Banco Central Europeo.

## 0.28.10 (V120)

**app_returns** (módulo Shared): `state_hash` PK (SHA-256 del `state`), `path` cifrada y `expires_at` (2 minutos). Cómo acabó lo que la app empezó en el navegador del sistema ([ADR-229](08-registro-decisiones.md#adr-229)). Lo caducado se borra al guardar otra.

## 0.28.11 (V121)

Sin tablas nuevas. `user_items.for_sale boolean`: lo que se lleva a vender, solo visible para su dueño ([ADR-232](08-registro-decisiones.md#adr-232)). Atributos y mappings de los tipos importados ([ADR-231](08-registro-decisiones.md#adr-231)): listas abiertas en lugar de texto, `year` como texto, `authors` como lista, y los datos nuevos de cada tipo. Integración `OPTCG` con su primera importación pendiente ([ADR-230](08-registro-decisiones.md#adr-230)). `external_references.checksum` e `integrations.last_sync_at` a null, menos en `TCGDEX`, para volver a pedir lo importado.

## 0.28.12 (V122)

- `hobbies.visibility` (`AUTO`, `VISIBLE`, `HIDDEN`): si se ofrece en los menús ([ADR-237](08-registro-decisiones.md#adr-237)).
- `item_duplicates.same` y `.different` (`text[]`): en qué coinciden y en qué no; claves de atributos o señales con `@` ([ADR-235](08-registro-decisiones.md#adr-235)).
- Hobby `music`, tipo `ALBUM`, integración `MUSICBRAINZ` ([ADR-234](08-registro-decisiones.md#adr-234)). Las importaciones llenan también `item_codes` e `item_editions`.
- Ajuste `integration.sources-reviewed` ([ADR-238](08-registro-decisiones.md#adr-238)).

## 0.28.13 (V123)

- `calendar_notes` (`user_id`, `hobby_id`, `section`, `day`, `at_time`, `title`, `notes`, `remind_before` 0, 1 o 7, `reminded_at`) ([ADR-244](08-registro-decisiones.md#adr-244)).
- `dashboards.part` y widget `SECTION` ([ADR-245](08-registro-decisiones.md#adr-245)).

## 0.28.14 (V124)

- Hobbies `comics` y `board-games` con sus tipos, e integraciones `OPENLIBRARY_COMICS` y `BOARDGAMEGEEK` ([ADR-247](08-registro-decisiones.md#adr-247)).
- Ocho opciones más en el juego de las cartas e integraciones `TCGCSV_*` ([ADR-246](08-registro-decisiones.md#adr-246)).

## 0.28.15 (V125)

- `user_items.location` varchar(60) ([ADR-249](08-registro-decisiones.md#adr-249)).
- `item_copies` (`user_id`, `item_id`, `company`, `grade`, `certificate`, `value_cents`, `currency`, `location`, `notes`, `photo_file_ids` jsonb) ([ADR-248](08-registro-decisiones.md#adr-248)). `files.purpose` admite `COPY_PHOTO`.
- `decks` y `deck_cards` (`zone` `MAIN`, `EXTRA` o `SIDE`; `quantity` 1 a 99) ([ADR-250](08-registro-decisiones.md#adr-250)).

## 0.28.16 (V126 y V127)

- `backup_runs` (`kind` `DATABASE` o `FILES`, `finished_at`, `late_checks`): la última copia buena, que escribe `home-backup.sh` ([ADR-252](08-registro-decisiones.md#adr-252)).
- `widget_definitions.min_h` pasa a 1 en todos ([ADR-253](08-registro-decisiones.md#adr-253)); la V171 la borra.

## 0.28.23 (V134)

Solo las novedades de la versión.

## 0.28.22 (V133)

Solo las novedades de la versión.

## 0.28.21 (V132)

Solo las novedades de la versión.

## 0.28.20 (V131)

Solo las novedades de la versión.

## 0.28.19 (V130)

- `features.name_i18n`: nombre de cada función en los dos idiomas ([ADR-266](08-registro-decisiones.md#adr-266)). Plantilla `ACCOUNT_CHANGED` y aviso en la bandeja a quien ya tenía un plan dado a mano.
- «Importar» pasa de `USER` a `MAIN` en `menu_items` ([ADR-267](08-registro-decisiones.md#adr-267)).

## 0.28.24 (V135)

Solo las novedades de la versión.

## 0.28.25 (V136)

`files.small_key`: lo que se sirve en pequeño (320 px); null, aún no se ha mirado ([ADR-285](08-registro-decisiones.md#adr-285)).

## 0.30.0 (V138)

`ledger_lots`: `buy_value_cents` y `sell_value_cents`, lo que valían todas sus unidades el día de comprarlas y el de venderlas (null si no se sabe), y `language` ([ADR-295](08-registro-decisiones.md#adr-295)).

## 0.30.2 (V140)

Sin tablas nuevas. `hobby_modules.config.progress`: la unidad `PAGE` en libros y cómics, y `parts` en las unidades (`false`: ni se votan ni se suman de una en una). `user_items.progress` recibe los logros que ya había en `steam_games` ([ADR-303](08-registro-decisiones.md#adr-303)).

## 0.30.5 (V149)

Sin tablas nuevas. Feature `profile.all_frames` (BOOLEAN), que no da ningún plan. Lo que concede «Desbloquear todo» son filas de `user_entitlements` con `source = GRANT` y `reason = 'unlock-all'` ([ADR-319](08-registro-decisiones.md#adr-319)).

## 0.30.4 (V145 a V148)

`dm_messages` gana `reply_to` (FK a la misma tabla, `ON DELETE SET NULL`) e `item_id` (item del catálogo, sin FK por ser de otro módulo). `body` puede ir vacío si lleva un item ([ADR-313](08-registro-decisiones.md#adr-313)).

`menu_items` gana `alternative_module` (FK a `modules`, opcional): la entrada sale con `required_module` o con este. «Listas» pasa a depender de `LISTS` ([ADR-312](08-registro-decisiones.md#adr-312)).

## 0.30.3 (V141 a V144)

Sin tablas nuevas; la V142, la V143 y la V144 solo completan las novedades. «Wishlist» pasa a «Lista de deseos» en los textos en español (`modules`, `menu_items`, `widget_definitions`, `hobbies`, `dashboard_templates` y `achievements`) y «Contacto» queda dentro de «Más opciones» ([ADR-306](08-registro-decisiones.md#adr-306)).

V148: `hobby_modules.config.goals` del módulo `ACHIEVEMENTS`, los retos de cada hobby: `[{code, metric, types, name, one, many}]`, con los textos en `{es, en}` y `{n}` donde va la meta. En `config.states` de Videojuegos, el estado `FINISHED` («Terminado») antes de `COMPLETED` ([ADR-316](08-registro-decisiones.md#adr-316)).

## 0.30.6 (V150)

Sin tablas nuevas. `refresh_tokens`: una sola familia abierta por `user_id` y `device_id`. `menu_items`: Steam pasa a `HOBBY`, de Videojuegos ([ADR-321](08-registro-decisiones.md#adr-321)).

## 0.31.0 (V151)

- **raffles** (Raffle, [ADR-323](08-registro-decisiones.md#adr-323)) — `id`, `title_i18n`, `text_i18n`, `terms_i18n`, `image_file_id`, `link`, `segments` JSON, `starts_at`, `ends_at`, `prizes`, `popup`, `auto_draw`, `published`, `drawn_at`, `shop_id` o `owner_id` (quién lo organiza; sin ninguno, el equipo; [ADR-326](08-registro-decisiones.md#adr-326)), `access` (`OPEN`, `PREMIUM`, `SELECTED`; [ADR-327](08-registro-decisiones.md#adr-327)), `created_by`, `created_at`, `updated_at`.
- **raffle_entries** — `raffle_id`, `user_id`, `won`, `created_at`.
- **raffle_invites** — `raffle_id`, `user_id`, `notified_at`: las personas elegidas y si ya se les avisó.
- **raffle_views** — `raffle_id`, `user_id`, `seen_at`: a quién se le enseñó ya la ventana.
- **announcements** suma `placement` MAIN/SECONDARY y `dismissible` ([ADR-324](08-registro-decisiones.md#adr-324)).
- Se vuelven a contar `communities.member_count`, `posts.score` e `items.rating_avg`/`rating_count` ([ADR-325](08-registro-decisiones.md#adr-325)).

### 0.32.0 (V154)

- **import_answers** (Collection, [ADR-352](08-registro-decisiones.md#adr-352)) — PK (`user_id`, `content_type_id`), `answered_at`: de qué ha traído ya sus datos alguien, o ha dicho que no.
- **recommendation_dismissals** (Collection, [ADR-328](08-registro-decisiones.md#adr-328)) — PK (`user_id`, `item_id`), `created_at`.
- **record_preferences.keep_wished** — bool, por defecto `false`.
- **marketplace_shipments** (Marketplace, [ADR-331](08-registro-decisiones.md#adr-331)) — PK (`transaction_id` FK, `user_id`), `carrier` (60), `tracking` (60), `photo_file_ids` jsonb, `updated_at`. `files.purpose` admite `PACKAGE_PHOTO`.
- **content_types.price_attribute** — atributo con el precio de mercado ([ADR-332](08-registro-decisiones.md#adr-332)). Tipo nuevo `SEALED` en `tcg`: `game`, `kind`, `set`, `setCode`, `year`, `marketPrice`.

### 0.33.0 (V155)

- **calendar_feeds** (Collection, [ADR-340](08-registro-decisiones.md#adr-340)) — `user_id` PK, `token_hash` único (SHA-256 del código), `language`, `created_at`, `read_at` (última lectura).
- **wishlist_alert_settings.market_alerted_at** — cuándo se avisó de que el mercado llegó al máximo; vacío si está por encima ([ADR-337](08-registro-decisiones.md#adr-337)).

### 0.33.1 (V156)

- **items** — índice parcial por `merged_into_id` ([ADR-342](08-registro-decisiones.md#adr-342)).

### 0.33.2 (V157)

- **integrations.schedule_cron** — en hora de España (antes, UTC); todas a las 23:00, cada una en sus días ([ADR-343](08-registro-decisiones.md#adr-343)).

### 0.35.0 (V164)

- **scan_sessions** (Collection, [ADR-357](08-registro-decisiones.md#adr-357)) — `id` (lo pone el dispositivo), `user_id`, `hobby_id`, `section`, `opening` (sobres o cartas sueltas), `name`, `cost_cents` (euros), `started_at`, `last_at`.
- **scan_session_cards** — `id` (el mismo que en `card_scans`), `session_id` (se borra con ella), `item_id` (null si falta elegir cuál es), `pack`, `language`, `value_cents` (lo que valía al salir), `created_at`. Las dos son datos personales: se exportan y se borran con la cuenta. Al fusionar dos items, pasan al que queda.

### 0.36.0 (V171)

- **dashboard_widgets** — sin `x`, `y`, `w`, `h`; **widget_definitions** — sin `default_w`, `default_h`, `min_w`, `min_h`; las plantillas, sin tamaños ([ADR-370](08-registro-decisiones.md#adr-370)).

### 0.39.0 (V175)

- **set_edits** (Content, [ADR-379](08-registro-decisiones.md#adr-379)) — lo que la administración cambia en una expansión o una serie: `scope_id` (el tipo de contenido, o el item base de la serie), `set_value` (la expansión; vacío en las series), `item_id` (se borra con él), `included` (añadida o quitada), `edited_by`, `edited_at`. Clave: los tres primeros. Solo hay fila si se aparta de la fuente.

### 0.40.0 (V176)

- **user_items** — `status_since`: desde cuándo tiene su estado de seguimiento; null si se puso antes de esta versión ([ADR-382](08-registro-decisiones.md#adr-382)).
- **steam_accounts** — `auto_status`: el estado sigue a lo que se juega; de serie, sí.
