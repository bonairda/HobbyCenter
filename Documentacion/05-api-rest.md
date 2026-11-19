# 05 · API REST

## Convenciones

- Base: `/api/v1`. Versionado en la ruta; cambios incompatibles → `/api/v2`.
- JSON `camelCase`. Fechas ISO-8601 UTC. Ids UUID como string.
- Recursos en plural; acciones que no son CRUD como sub-recurso verbal (`POST /items/{id}/publish`).
- Rutas del usuario autenticado bajo `/me`. Administración bajo `/admin` (requiere permisos).
- **Paginación**: `?page=0&size=20&sort=createdAt,desc` → respuesta
  ```json
  { "content": [ ... ], "page": 0, "size": 20, "totalElements": 134, "totalPages": 7 }
  ```
  El feed de actividad usa **cursor** (`?cursor=<opaque>&size=20` → `{ "content": [], "nextCursor": "..." }`).
- **Filtros**: query params simples (`?hobby=gaming&status=PLAYING`); filtros sobre atributos dinámicos `?attr.platform=PS5&attr.year.gte=2020`.
- **Idioma**: cabecera `Accept-Language`; los campos `*_i18n` se resuelven al idioma pedido (con fallback `es`). Admin recibe el objeto i18n completo.
- **Errores**: RFC 9457 Problem Details.
  ```json
  { "type": "https://hobbycenter.app/problems/validation", "title": "Validation failed",
    "status": 400, "detail": "...", "instance": "/api/v1/items", "traceId": "...",
    "errors": [ { "field": "attributes.platform", "code": "REQUIRED" } ] }
  ```
  Códigos: 400 validación, 401 no autenticado, 403 sin permiso **o sin entitlement** (`type: .../problems/entitlement-required`, incluye `feature`), 404, 409 conflicto/versión, 422 regla de negocio, 429 rate limit.
- **Concurrencia**: `ETag` = `version`; `If-Match` obligatorio en `PUT/PATCH` de agregados con versión.
- **Autenticación**: `Authorization: Bearer <accessToken>`. El refresh token viaja en cookie `HttpOnly; Secure; SameSite=Strict` con path `/api/v1/auth`.
- **Contrato**: OpenAPI generado por springdoc; el frontend genera su cliente TypeScript a partir de él.

Leyenda: 🔓 público · 🔐 autenticado · 🛡️ permiso admin (indicado) · ⭐ requiere entitlement.

---

## Auth e Identity <a id="identity"></a> — Fase 2

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/auth/register` | 🔓 | Registro (email, username, password, language) |
| POST | `/auth/verify-email` | 🔓 | Verifica con token |
| POST | `/auth/verify-email/resend` | 🔓 | Reenvía la verificación (no revela si el email existe) |
| POST | `/auth/login` | 🔓 | `{identifier, password}` (email o username). Devuelve `{accessToken, tokenType, expiresIn}` + cookie refresh. 401 `invalid-credentials`, 403 `email-not-verified` / `account-suspended` |
| POST | `/auth/refresh` | 🔓 cookie | Rota refresh, nuevo access |
| POST | `/auth/logout` | 🔓 cookie | Revoca la familia de refresh y borra la cookie |
| POST | `/auth/password/forgot` | 🔓 | Envía email de reset |
| POST | `/auth/password/reset` | 🔓 | Reset con token |
| GET | `/me` | 🔐 | Usuario + perfil + roles + entitlements resumidos |
| PATCH | `/me/profile` | 🔐 | Edita perfil (`displayName`, `bio`, `location`, `visibility`) |
| GET/PATCH | `/me/settings` | 🔐 | Ajustes (`language`, `theme`, `timezone`, `privacy`); el PATCH envía el objeto completo |
| PUT | `/me/password` | 🔐 | Cambio de contraseña con la actual; cierra el resto de sesiones y devuelve tokens nuevos |
| GET | `/me/entitlements` | 🔐 | Features efectivas y límites |
| POST | `/me/export` | 🔐 | Export RGPD. Versión mínima: descarga JSON síncrona ([ADR-025](08-registro-decisiones.md#adr-025)) |
| DELETE | `/me` | 🔐 | Borrado de cuenta con `{password}`: baja inmediata, anonimización a los 30 días |
| GET | `/users/{username}` | 🔓 | Perfil público (respeta privacidad) |
| GET | `/admin/users` | 🛡️ `admin.user.read` | Buscar usuarios |
| GET | `/admin/users/{id}` | 🛡️ `admin.user.read` | Detalle |
| PATCH | `/admin/users/{id}` | 🛡️ `admin.user.write` | `{status?, roles?}`; ADMIN/SUPER_ADMIN requieren `admin.role.manage` |
| GET | `/admin/roles` | 🛡️ `admin.user.read` | Roles y sus permisos |
| GET | `/admin/users/{id}/entitlements` | 🛡️ `admin.user.read` | Efectivo + concesiones |
| POST | `/admin/users/{id}/entitlements` | 🛡️ `admin.entitlement.grant` | Concesión manual `{featureKey, enabled, limit?, validUntil?, reason?}` |
| GET | `/admin/plans` | 🛡️ `admin.billing.read` | Planes y sus features (solo lectura hasta Fase 14) |

Todo `/admin/**` exige además el permiso `admin.access`. Los endpoints de `/auth` públicos tienen rate limiting por IP (429 `rate-limited`).

## Configuration y Navigation <a id="configuration"></a> — Fase 3

Lectura pública (lo que la app necesita para pintarse):

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/hobbies` | 🔓 | Hobbies `ACTIVE` |
| GET | `/hobbies/{slug}` | 🔓 | Detalle + módulos activos + content types |
| GET | `/hobbies/{slug}/content-types/{code}/schema` | 🔓 | Schema publicado (atributos para formularios y filtros) |
| GET | `/hobbies/{slug}/categories` | 🔓 | Árbol de categorías |
| GET | `/hobbies/{slug}/tags?q=` | 🔓 | Tags |
| GET | `/widgets` | 🔐 | Widgets disponibles para el usuario |
| GET | `/me/navigation` | 🔐 | Menú compuesto (Navigation) |
| GET | `/navigation/public` | 🔓 | Menú de visitante |

Administración (🛡️ `config.*`):

| Método | Ruta | Descripción |
|---|---|---|
| GET/POST | `/admin/hobbies` | Listar / crear |
| GET/PUT/DELETE | `/admin/hobbies/{id}` | Detalle / editar / archivar |
| POST | `/admin/hobbies/{id}/activate` | Activar (valida invariantes) |
| PUT | `/admin/hobbies/{id}/modules/{moduleCode}` | Habilitar módulo + config |
| GET/POST | `/admin/hobbies/{id}/content-types` | Tipos de contenido |
| PUT/DELETE | `/admin/content-types/{id}` | Editar / eliminar |
| GET/POST | `/admin/content-types/{id}/schemas` | Versiones / crear borrador |
| PUT | `/admin/schemas/{id}` | Editar borrador (atributos) |
| POST | `/admin/schemas/{id}/publish` | Publicar versión |
| CRUD | `/admin/hobbies/{id}/categories`, `/admin/tags` | Categorías y tags |
| CRUD | `/admin/menu-items` | Menús |
| CRUD | `/admin/widget-definitions`, `/admin/themes` | Widgets y temas |
| GET/PUT | `/admin/system-settings/{key}` | Ajustes de plataforma |
| CRUD | `/admin/plans`, `/admin/features` | Planes y features (🛡️ `admin.billing.*`) |

## Content <a id="content"></a> — Fase 4

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/items?hobby=&type=&q=&category=&tag=&attr.*=` | 🔓 | Búsqueda y filtrado |
| GET | `/items/autocomplete?q=&hobby=` | 🔓 | Sugerencias rápidas (trigram) |
| GET | `/items/{id}` | 🔓 | Detalle (incluye relaciones e imágenes) |
| GET | `/items/{id}/relations?type=` | 🔓 | Items relacionados |
| POST | `/items` | 🔐 ⭐ `content.propose` | Proponer item (`PENDING_REVIEW`) |
| PATCH | `/items/{id}` | 🔐 autor si pendiente / 🛡️ `content.item.write` | Editar |
| POST | `/admin/items` | 🛡️ `content.item.write` | Crear publicado |
| POST | `/admin/items/{id}/publish` · `/reject` · `/merge` | 🛡️ `content.item.moderate` | Moderación |
| GET | `/admin/items/pending` | 🛡️ `content.item.moderate` | Cola de revisión |
| POST | `/files` | 🔐 | Subida (multipart) → `fileId` |
| GET | `/files/{id}` | según visibilidad | Redirección a URL firmada |

## Collection <a id="collection"></a> — Fase 5

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET/PUT/DELETE | `/me/hobbies` · `/me/hobbies/{slug}` | 🔐 | Hobbies que sigo |
| GET | `/me/items?hobby=&inCollection=&inWishlist=&status=&q=` | 🔐 | Mis items |
| PUT | `/me/items/{itemId}` | 🔐 ⭐ `collection.max_items` | Crear/actualizar relación (upsert) |
| PATCH | `/me/items/{itemId}` | 🔐 | Cambios parciales (p.ej. estado tracking) |
| DELETE | `/me/items/{itemId}` | 🔐 | Quitar relación |
| GET | `/me/items/stats?hobby=` | 🔐 | Totales, valor, por estado |
| GET | `/users/{username}/collection?hobby=` | 🔓 | Colección pública |
| GET | `/users/{username}/wishlist?hobby=` | 🔓 | Wishlist pública |
| GET/POST | `/me/lists` | 🔐 ⭐ `lists.max_lists` | Mis listas |
| GET/PATCH/DELETE | `/me/lists/{id}` | 🔐 | Lista |
| PUT/DELETE | `/me/lists/{id}/items/{itemId}` | 🔐 | Añadir/quitar |
| PUT | `/me/lists/{id}/order` | 🔐 | Reordenar |
| GET | `/lists/{id}` | 🔓 si pública | Lista pública |
| POST | `/reports` | 🔐 | Reportar contenido |

## Dashboard <a id="dashboard"></a> — Fase 6

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET/POST | `/me/dashboards` | 🔐 ⭐ `dashboard.max_dashboards` | Listar / crear (opcional desde plantilla) |
| GET/PUT/DELETE | `/me/dashboards/{id}` | 🔐 | Detalle / guardar layout completo / borrar |
| GET | `/me/dashboards/{id}/widgets/{widgetId}/data` | 🔐 | Datos del widget |
| GET | `/dashboards/{id}` | 🔓 si público | Dashboard público |
| GET | `/dashboard-templates?hobby=` | 🔐 | Plantillas |
| POST | `/me/dashboards/{id}/share-as-template` | 🔐 ⭐ `dashboard.share_template` | Publicar como plantilla |

## Social y Notification — Fase 8

| Método | Ruta | Descripción |
|---|---|---|
| PUT/DELETE | `/me/following/{userId}` | Seguir / dejar de seguir |
| GET | `/users/{username}/followers` · `/following` | Listas |
| GET | `/me/friends` · POST `/me/friends/requests` · POST `/me/friends/requests/{id}/accept`·`/decline` · DELETE `/me/friends/{userId}` | Amistades |
| PUT/DELETE | `/me/blocks/{userId}` | Bloquear |
| GET | `/me/feed?cursor=` | Feed (seguidos + amigos) |
| GET | `/users/{username}/activity?cursor=` | Actividad de un usuario |
| GET/POST | `/activities/{id}/comments` | Comentarios |
| PUT/DELETE | `/activities/{id}/reactions` | Reacción propia |
| GET | `/me/notifications?unread=` · POST `/me/notifications/read` | Notificaciones |
| GET/PUT | `/me/notification-preferences` | Preferencias |
| POST/DELETE | `/me/devices` | Tokens push (Fase 9/Móvil) |

## Fases posteriores (resumen; se detallan al iniciar cada fase)

| Fase | Recursos |
|---|---|
| Community (10) | `/communities`, `/communities/{slug}/members`, `/communities/{slug}/forums`, `/forums/{id}/topics`, `/topics/{id}/posts` |
| News (11) | `/news?hobby=`, `/admin/news-sources` |
| Engagement (12) | `/items/{id}/reviews`, `/me/reviews`, `/me/achievements`, `/users/{username}/stats` |
| Premium (14) | `/plans`, `/me/subscription`, `/me/subscription/checkout`, `/webhooks/billing` |
| Marketplace (15) | `/marketplace/listings`, `/marketplace/listings/{id}/offers`, `/me/marketplace/transactions`, `/users/{username}/feedback` |
| Integration (7+) | `/admin/integrations`, `/admin/integrations/{id}/jobs`, `/items/import/{provider}/{externalId}` |
| Moderation | `/admin/reports`, `/admin/reports/{id}/actions` |
