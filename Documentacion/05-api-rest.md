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

> **Desde la 0.27.6 todo exige cuenta** ([ADR-130](08-registro-decisiones.md#adr-130)). Sin sesión solo responden `/auth/**`, `/system/**`, `/notifications/unsubscribe`, `/webhooks/billing` y `GET /files/{id}`; el resto da 401. En las demás rutas, 🔓 significa «cualquiera con cuenta, sin más permiso».

---

## Auth e Identity <a id="identity"></a> — Fase 2

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/auth/register` | 🔓 | Registro (email, username, password, language, `returnUrl?`: ruta interna a la que volver, que viaja en el email; [ADR-315](08-registro-decisiones.md#adr-315)) |
| POST | `/auth/verify-email` | 🔓 | Verifica con token |
| POST | `/auth/verify-email/resend` | 🔓 | `{email, returnUrl?}`. Reenvía la verificación (no revela si el email existe) |
| POST | `/auth/login` | 🔓 | `{identifier, password}` (email o username). Devuelve `{accessToken, tokenType, expiresIn}` + cookie refresh. 401 `invalid-credentials`, 403 `email-not-verified` / `account-suspended` |
| POST | `/auth/refresh` | 🔓 cookie | Rota refresh, nuevo access |
| POST | `/auth/logout` | 🔓 cookie | Revoca la familia de refresh y borra la cookie |
| POST | `/auth/password/forgot` | 🔓 | `{email, returnUrl?}`. Envía email de reset |
| POST | `/auth/password/reset` | 🔓 | Reset con token |
| GET | `/auth/providers` | 🔓 | Proveedores externos configurados (`["GOOGLE"]` o vacío) |
| GET | `/auth/oauth/google/start?returnUrl=&link=` | 🔓 | Navegación: redirige a Google (estado en cookie firmada `hc_oauth`). `link` = token de vinculación |
| GET | `/auth/oauth/google/callback` | 🔓 | Navegación: vuelta de Google. Login → cookie de refresh y redirección a `/auth/callback?returnUrl=`; vinculación → `/settings/account?linked=google`; error → `?oauthError=<código>` |
| GET | `/auth/oauth/google/start?client=app` | 🔓 | Fase 16: login desde la app móvil (navegador del sistema). La vuelta redirige a `/auth/app-callback?code=` (sin cookie) o, si falla, a `/auth/app-callback?error=<código>` ([ADR-058](08-registro-decisiones.md#adr-058)) |
| POST | `/auth/oauth/app-exchange` `{code}` | 🔓 | Fase 16: canjea el código de un solo uso (2 min) por la cookie de refresh de la app; devuelve `{returnUrl}`. 400 `invalid-token`. Con límite de peticiones |
| POST | `/auth/app-return` `{state}` | 🔓 | Cómo acabó lo que la app empezó en el navegador (Google o Steam): `{path}`, o `path` null si aún no se sabe. Una sola vez, 2 minutos ([ADR-229](08-registro-decisiones.md#adr-229)) |
| GET | `/.well-known/assetlinks.json` | 🔓 | Fase 16 (fuera de `/api/v1`): Digital Asset Links de la app Android (paquete y huellas SHA-256); lista vacía sin huellas configuradas |
| POST | `/me/oauth/google/link-token` · GET `/me/oauth` · DELETE `/me/oauth/{provider}` | 🔒 | Token de vinculación (5 min), cuentas vinculadas, desvincular (422 `last-login-method` si es la única forma de entrar) |
| GET | `/me` | 🔐 | Usuario + perfil + roles + entitlements resumidos |
| PATCH | `/me/profile` | 🔐 | Edita perfil (`displayName`, `bio`, `location`, `visibility`) |
| PUT | `/me/profile/look` `{avatarFileId?, bannerFileId?, avatarFrame?}` | 🔐 | Foto, banner y marco; lo que falta se quita. 400 `invalid-file` si la imagen no es suya o no es para eso; 409 `frame-locked` si no ha conseguido el marco ([ADR-314](08-registro-decisiones.md#adr-314)) |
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
| PUT · DELETE | `/admin/users/{id}/entitlements/all` | 🛡️ `admin.entitlement.grant` | «Desbloquear todo» (todas las features, sin límites) y deshacerlo; devuelve efectivo + concesiones ([ADR-319](08-registro-decisiones.md#adr-319)) |
| GET | `/admin/plans` | 🛡️ `admin.billing.read` | Planes y sus features (solo lectura hasta Fase 14) |

Todo `/admin/**` exige además el permiso `admin.access`. Los endpoints de `/auth` públicos tienen rate limiting por IP (429 `rate-limited`).

## Configuration y Navigation <a id="configuration"></a> — Fase 3 ✅

Lectura pública (textos resueltos según `Accept-Language`, fallback `es`):

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/hobbies` | 🔓 | Hobbies `ACTIVE` con sus módulos efectivos |
| GET | `/hobbies/{slug}` | 🔓 | Detalle + tipos de contenido publicados (con nº de atributos) |
| GET | `/hobbies/{slug}/content-types/{code}/schema` | 🔓 | Schema publicado (atributos para formularios y filtros) |
| GET | `/hobbies/{slug}/categories` | 🔓 | Categorías (lista plana con `parentId`) |
| GET | `/hobbies/{slug}/tags?q=` | 🔓 | Tags (máx. 50) |
| GET | `/system/settings` | 🔓 | `{registrationOpen, contactEmail, contactText}` ([ADR-261](08-registro-decisiones.md#adr-261)) |
| GET | `/navigation/public` | 🔓 | Menú de visitante (la web ya no lo usa: sin cuenta no hay menú, ADR-130) |
| GET | `/me/navigation` | 🔐 | Menú compuesto: `{main, hobbies[], user, admin}` |

Administración (🛡️ `config.read` para leer, `config.write` para escribir; ajustes del sistema: `config.settings.write`). Los textos se envían y devuelven como objetos i18n completos:

| Método | Ruta | Descripción |
|---|---|---|
| GET/POST | `/admin/hobbies` | Listar / crear (`slug`, `name`, `description`, `icon`, `color`, `sortOrder`) |
| GET/PUT/DELETE | `/admin/hobbies/{id}` | Detalle / editar / borrar (solo no activos) |
| POST | `/admin/hobbies/{id}/activate` · `/archive` | Activar (422 `hobby-not-ready` sin tipo publicado) / archivar |
| GET | `/admin/modules` | Catálogo de módulos y disponibilidad |
| PUT | `/admin/hobbies/{id}/modules/{code}` | `{enabled, config, requiredFeature}` |
| GET/POST | `/admin/hobbies/{id}/content-types` | Tipos de contenido |
| GET/PUT/DELETE | `/admin/content-types/{id}` | Detalle / editar / borrar |
| GET/POST | `/admin/content-types/{id}/schemas` | Versiones / crear borrador (409 `draft-exists`) |
| PUT | `/admin/content-types/{id}/set-grouping` | Sets del tipo ([ADR-116](08-registro-decisiones.md#adr-116)): `{key?, name?, number?, rarity?, group?, cover?, coverValue?, price?}` con atributos del esquema publicado (rareza y grupo, de lista de opciones; `cover`, `coverValue` y `price` eligen la portada, [ADR-173](08-registro-decisiones.md#adr-173)); sin `key` ni `name` se quitan. `config.write` |
| PUT · DELETE | `/admin/items/{id}/set-cover` | `content.item.write` | Poner esa carta de portada de su expansión o volver a la automática ([ADR-173](08-registro-decisiones.md#adr-173)); 422 `not-in-set`. `GET /hobbies/{hobby}/sets/{key}` trae `coverChosen` |
| GET/PUT/DELETE | `/admin/schemas/{id}` | Ver / sustituir atributos del borrador / descartar borrador |
| POST | `/admin/schemas/{id}/publish` | Publicar (422 `empty-schema`, `schema-not-draft`) |
| POST | `/admin/schemas/{id}/validate` | Valida `{values}` contra el schema → `{valid, errors[{key, code}]}` |
| GET/POST | `/admin/hobbies/{id}/categories` | Categorías |
| PUT/DELETE | `/admin/categories/{id}` | Editar / borrar (422 si tiene hijas) |
| GET/POST | `/admin/hobbies/{id}/tags` · DELETE `/admin/tags/{id}` | Tags |
| GET/POST | `/admin/menu-items` | Entradas de menú |
| PUT/DELETE | `/admin/menu-items/{id}` | Editar / borrar |
| PUT | `/admin/menu-items/order` | `[{id, sortOrder}]` |
| GET | `/admin/system-settings` · PUT `/admin/system-settings/{key}` | Ajustes `{value}` (JSON) |

Widgets y temas: ver [Dashboard](#dashboard) (Fase 6).

## Content y Files <a id="content"></a> — Fase 4 ✅

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/items?hobby=&type=&q=&category=&tag=&attr=&sort=&page=&size=` | 🔓 | Búsqueda de items publicados de hobbies activos. `type`, `category` y `tag` (slugs) requieren `hobby`. `q`: texto completo por prefijos (título, otros nombres, expansión y número) + coincidencia parcial del título ([ADR-186](08-registro-decisiones.md#adr-186)). `sort=price` en los tipos con precio. Cada tarjeta lleva `detail` (expansión y número) y `market` `{amountCents?, currency?, url}` ([ADR-187](08-registro-decisiones.md#adr-187)). `attr` (repetible, requiere `type`, solo atributos `filterable`): `clave:v1\|v2` (cualquiera de los valores) o `clave:min..max` (rango, extremos opcionales; MONEY en céntimos). `sort`: `relevance` (por defecto con `q`), `title` (por defecto sin `q`), `releaseDate`, `createdAt`, con `,desc` opcional. `size` máx. 100 Sin `sort`, por relevancia: mejor coincidencia y popularidad ([ADR-121](08-registro-decisiones.md#adr-121)) |
| GET | `/items/autocomplete?q=&hobby=&section=&limit=` | 🔓 | Sugerencias por título (mín. 2 caracteres) y otros nombres; si nada coincide, por parecido |
| GET | `/items/{id}` | 🔓 / autor / staff | Detalle con categorías, tags, imágenes y relaciones. Los no publicados solo los ven su autor y moderación (404 al resto). Un `MERGED` devuelve `mergedIntoId` |
| GET | `/items/{id}/relations?type=` | 🔓 | Relacionados (`direction` `OUTGOING`/`INCOMING`) |
| POST | `/items` | 🔐 ⭐ `content.propose` + límite `content.max_proposals_per_day` | Proponer item → `PENDING_REVIEW`. Errores de atributos: 400 `validation` con `errors[{field: "attributes.<clave>", code}]` |
| PATCH | `/items/{id}` | 🔐 autor (no publicado) · 🛡️ `content.item.moderate` (no publicado) · 🛡️ `content.item.write` (cualquiera) | Cambios parciales (null = sin cambios). `If-Match: "<version>"` opcional → 409 `version-conflict`. Editar una propuesta rechazada la reenvía a revisión |
| DELETE | `/items/{id}` | 🔐 autor (no publicado) · 🛡️ `content.item.write` | Borrado lógico (retirar propuesta) |
| POST | `/items/{id}/price-refresh` | 🔐 | Pide otra vez a su fuente una ficha con precio (cartas) si lleva más de un día sin mirarse → `{updated}`. Si no toca o la fuente falla, `false` ([ADR-174](08-registro-decisiones.md#adr-174)) |
| GET | `/me/proposals` | 🔐 | Mis propuestas en cualquier estado |
| GET | `/admin/items?hobby=&type=&q=&status=&sort=` | 🛡️ `content.item.write` o `content.item.moderate` | Catálogo completo (todos los estados, también hobbies no activos) |
| GET | `/admin/items/pending?hobby=` | 🛡️ `content.item.moderate` | Cola de revisión, las más antiguas primero |
| POST | `/admin/items` | 🛡️ `content.item.write` | Crear publicado (también en hobbies aún no activos) |
| POST | `/admin/items/{id}/publish` | 🛡️ `content.item.moderate` | Desde `PENDING_REVIEW`/`REJECTED`. 422 `invalid-attributes` si ya no cumple el schema actual |
| POST | `/admin/items/{id}/reject` | 🛡️ `content.item.moderate` | `{reason?}` (máx. 500) |
| POST | `/admin/items/{id}/merge` | 🛡️ `content.item.moderate` | `{targetId}`: publicado y del mismo tipo (422 `invalid-merge`) |
| POST | `/admin/items/{id}/relations` · DELETE `/admin/item-relations/{id}` | 🛡️ `content.item.write` | `{targetId, type}` (409 `relation-exists`) |
| POST | `/files?purpose=` | 🔐 | Subida multipart (`file`); `purpose` `ITEM_IMAGE` (por defecto), `AVATAR` o `BANNER`. Solo imágenes JPEG/PNG/GIF/WebP detectadas por contenido (400 `unsupported-file-type`), máx. 5 MB (413 `file-too-large`) → `{id, url, contentType, sizeBytes, width, height}` |
| GET | `/files/{id}` | 🔓 públicos · dueño si privado | 302 a URL firmada de S3 (1 h; `Cache-Control: private, max-age` casi igual) |

Otros errores: 400 `hobby-required`, `type-required`, `attribute-not-filterable`, `invalid-filter`, `invalid-sort`, `unknown-category`, `unknown-tag`, `invalid-file`; 422 `invalid-status`, `type-not-published`.

## Collection <a id="collection"></a> — Fase 5 ✅

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/hobbies` · PUT/DELETE `/me/hobbies/{slug}` | 🔐 | Hobbies que sigo / seguir / dejar de seguir |
| GET | `/hobbies/{slug}/tracking-states` | 🔓 | Estados de seguimiento del hobby `[{code, label}]`. Con `?type=`, solo los de ese tipo y con su nombre ([ADR-163](08-registro-decisiones.md#adr-163)) |
| GET | `/me/items?hobby=&inCollection=&inWishlist=&status=&q=&minQuantity=&maxQuantity=&language=&forSale=&sort=&page=&size=` | 🔐 | Mis items. `forSale`: lo que llevo a vender, que con `sort=sale` va primero. `status`: código o `ANY` (con seguimiento). `sort`: `updated` (defecto), `added`, `title`, `priority`, `rating`, `quantity`, `price`. `language`: idioma de la carta o `NONE`, sin indicar ([ADR-189](08-registro-decisiones.md#adr-189)). `minQuantity`/`maxQuantity`: copias, ambas incluidas ([ADR-183](08-registro-decisiones.md#adr-183)) |
| GET | `/me/items/by-hobby` | 🔐 | `[{hobby, count}]`: cuánto se tiene de cada hobby ([ADR-310](08-registro-decisiones.md#adr-310)) |
| GET | `/me/items/stats?hobby=&section=` | 🔐 | `{collectionCount, totalQuantity, wishlistCount, trackedCount, values[{currency, amountCents}], byStatus, byLanguage}` |
| GET | `/me/items/export?hobby=` | 🔐 ⭐ `collection.export_csv` | CSV UTF-8 con BOM separado por comas; las celdas que empiezan por `= + - @` se neutralizan (inyección de fórmulas) |
| GET | `/me/items/{itemId}` | 🔐 | Mi relación con el item (`exists: false` si no hay) |
| PUT | `/me/items/{itemId}` | 🔐 ⭐ `collection.max_items` | Estado completo (upsert). Vacío → se borra. 422 `module-disabled`, `item-not-published`; 400 `invalid-tracking-status`; `If-Match` opcional |
| PATCH | `/me/items/{itemId}` | 🔐 | Solo los campos presentes (`trackingStatus: ""` lo quita) |
| PUT | `/me/items/{itemId}/progress` `{unit, value}` | 🔐 | Por dónde voy (`unit`: `key` de `units` en la vista, p. ej. `episode`). Empieza, termina o reabre el seguimiento ([ADR-121](08-registro-decisiones.md#adr-121)). 400 si la unidad no es del item |
| DELETE | `/me/items/{itemId}` | 🔐 | Quitar relación |
| GET | `/users/{username}/collection?hobby=` · `/users/{username}/wishlist?hobby=` | 🔓 | Sin precios ni notas; 403 `private-content` si el perfil o la sección son privados ([ADR-038](08-registro-decisiones.md#adr-038)) |
| GET | `/users/{username}/lists` | 🔓 | Listas públicas (todas si es la propia) |
| GET | `/me/lists?itemId=` | 🔐 | Mis listas (`containsItem` si se pasa `itemId`) |
| POST | `/me/lists` | 🔐 ⭐ `lists.max_lists` | `{name, description, visibility, ranked, hobby?, set?}`. `set`: se sigue como set propio y necesita hobby ([ADR-116](08-registro-decisiones.md#adr-116)). Si es pública, el nombre y la descripción pasan por `ContentGuard`. La respuesta lleva `set` |
| POST | `/me/lists?from=` | 🔐 ⭐ límites de listas | La nueva lleva los items de esas listas (hasta 20, que se puedan ver) ([ADR-146](08-registro-decisiones.md#adr-146)) |
| POST | `/me/lists/{id}/from/{sourceId}` | 🔐 dueño o con permiso para editar ⭐ `lists.max_items_per_list` | Añade todo lo de otra lista que se pueda ver. `{added, skipped}` |
| PATCH/DELETE | `/me/lists/{id}` | 🔐 dueño | Editar / borrar |
| PUT/DELETE | `/me/lists/{id}/items/{itemId}` | 🔐 dueño o con permiso para editar ⭐ `lists.max_items_per_list` | Añadir (al final; `{note?}`) / quitar. 422 `wrong-hobby` |
| PUT | `/me/lists/{id}/order` | 🔐 dueño o con permiso para editar | `{itemIds}`: esos primero, en ese orden |
| GET | `/lists/{id}` | 🔓 si pública · dueño · con quien se comparte | Lista con sus items (404 si no se puede ver). `canEdit`, `shared`; cada item lleva `facts`, sus valores en los atributos filtrables ([ADR-348](08-registro-decisiones.md#adr-348)) |
| GET | `/me/shared-lists?itemId=` | 🔐 | Listas que otras personas comparten conmigo, con `canEdit` y su dueño ([ADR-141](08-registro-decisiones.md#adr-141)) |
| DELETE | `/me/shared-lists/{id}` | 🔐 | Dejar de tener acceso |
| GET | `/me/saved-lists?itemId=` | 🔐 | Listas de otras personas que me he guardado, con su dueño ([ADR-160](08-registro-decisiones.md#adr-160)) |
| GET | `/me/following-lists` | 🔐 | Las 24 listas públicas (con algo dentro) cambiadas hace menos de la gente que sigo |
| PUT | `/lists/{id}/save` | 🔐 quien la ve | Guardarla en Mis listas (204; 422 `cannot-target-self` si es mía) |
| DELETE | `/lists/{id}/save` | 🔐 | Quitarla de Mis listas |
| POST | `/lists/{id}/donations` | 🔐 quien la ve | `{itemId}`: donar algo de mi colección que está en la lista; sale de ella y queda pendiente (422 `not-in-collection`, `cannot-target-self`) ([ADR-168](08-registro-decisiones.md#adr-168)) |
| GET | `/lists/{id}/donations` | 🔐 | Todas para su dueño; las mías para quien dona |
| POST | `/donations/{id}/received` | 🔐 quien la recibe | Me ha llegado: entra en mi colección |
| POST | `/donations/{id}/cancel` | 🔐 las dos personas | `{stillHas}` obligatorio si cancela quien la da (409 `donation-closed` si ya no está pendiente) |
| POST | `/donations/{id}/decision` | 🔐 quien la daba | `{stillHas}` tras cancelarla la otra persona: vuelve a mi colección o no |
| GET | `/me/donations/waiting` | 🔐 | Las canceladas en las que tengo que decir si aún tengo el item |
| GET | `/me/lists/{id}/people` | 🔐 dueño | Con quién está compartida |
| PUT/DELETE | `/me/lists/{id}/people/{username}` | 🔐 dueño | Compartir o cambiar el permiso (`{canEdit}`) / quitar. 403 `share-not-allowed`, 422 `share-limit`, 422 `cannot-target-self`, 429 |
| POST | `/lists/{id}/copy` | 🔐 quien la ve ⭐ límites de listas | Copia propia y privada |

## Moderation <a id="moderation"></a> — Fase 5 ✅

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/reports` | 🔐 | `{targetType: ITEM\|USER\|LIST\|ACTIVITY\|COMMENT\|POST\|REVIEW\|LISTING, targetId, reason, details?}`. 409 `already-reported` si ya hay uno abierto; 422 `cannot-report-self` |
| GET | `/admin/reports?status=` | 🛡️ `moderation.report.manage` | Por defecto abiertos, los más antiguos primero; incluye etiqueta del objetivo (título, usuario, lista) y hobby del item |
| POST | `/admin/reports/{id}/resolve` · `/dismiss` | 🛡️ `moderation.report.manage` | `{resolution?, removeContent?}`: al resolver, `removeContent` borra el objetivo si es `ACTIVITY`, `COMMENT`, `POST` o `REVIEW`, o retira el anuncio si es `LISTING` y sigue activo (acción `HIDE` en el registro; 400 en otros casos o al descartar). 422 `report-closed` |

## Dashboard <a id="dashboard"></a> — Fase 6 ✅

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET/POST | `/me/dashboards` | 🔐 ⭐ `dashboard.max_dashboards` | Listar / crear `{name, hobby?, templateId?}` (de la plantilla se copian los widgets disponibles). El primero queda por defecto |
| GET | `/me/dashboards/default` | 🔐 | Dashboard de inicio; si el usuario no tiene ninguno lo crea desde la plantilla `HOME` (no cuenta para el límite) |
| GET/PUT/DELETE | `/me/dashboards/{id}` | 🔐 | Detalle / guardar todo `{name, hobby?, visibility, isDefault, theme?, version?, widgets[{id?, widget, config}]}` en orden (409 `version-conflict`; 422 `widget-unavailable`, `theme-unavailable`) / borrar |
| POST | `/me/dashboards/{id}/share-as-template` | 🔐 ⭐ `dashboard.share_template` | `{name, description?}`. Las notas no se copian. 422 `empty-dashboard` |
| POST | `/me/widgets/preview` | 🔐 | `{widget, hobby?, config}` → datos de un widget aún sin guardar (editor) |
| GET | `/widgets?hobby=` | 🔐 | Widgets activos con `unavailable` (`MODULE_DISABLED`, `ENTITLEMENT_REQUIRED`) si no se pueden añadir |
| GET | `/widgets/tracking-states?hobby=` | 🔐 | Estados de seguimiento para configurar `NOW_PLAYING`, uno por nombre y con código `CÓDIGO@hobby:TIPO` ([ADR-172](08-registro-decisiones.md#adr-172)) |
| GET | `/themes` | 🔐 | Temas activos con `accent` y `available` |
| GET | `/dashboard-templates?hobby=` | 🔐 | Plantillas públicas (globales o del hobby) y las propias; las del sistema primero |
| GET | `/dashboards/{id}` | 🔓 si público | Dashboard propio, o público si el perfil del dueño es público ([ADR-038](08-registro-decisiones.md#adr-038)); si no, 404 |
| GET | `/dashboards/{id}/widgets/{widgetId}/data` | 🔓 si público | Datos de un widget: `state` `OK`, `PRIVATE` (sección oculta por la privacidad del dueño) o `UNAVAILABLE`; en vista pública sin importes ni items privados ([ADR-040](08-registro-decisiones.md#adr-040)) |
| GET | `/users/{username}/dashboards` | 🔓 | Dashboards públicos de un perfil público (403 `private-content`) |
| GET | `/admin/widget-definitions` · PUT `/admin/widget-definitions/{code}` | 🛡️ `config.read` / `config.write` | Catálogo de widgets: nombre, feature, activo |
| GET/POST | `/admin/themes` · PUT `/admin/themes/{code}` | 🛡️ `config.read` / `config.write` | Temas; `tokens` solo admite colores `#rrggbb` |
| GET | `/admin/dashboard-templates` | 🛡️ `config.read` | Todas las plantillas |
| PATCH/DELETE | `/admin/dashboard-templates/{id}` | 🛡️ `config.write` | `{isPublic}` / borrar (422 `system-template` para las del sistema) |

## Social y Notification — Fase 8

| Método | Ruta | Descripción |
|---|---|---|
Los usuarios se indican por `username` ([ADR-044](08-registro-decisiones.md#adr-044)).

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/users/{username}` | Perfil público ampliado: `followers`, `following`, `friends` y `relation` (`self`, `following`, `followedBy`, `friendship` NONE/FRIENDS/OUTGOING/INCOMING, `friendRequestId`, `blocking`, `blockedBy`); `restricted` si el visitante no puede verlo |
| PUT/DELETE | `/me/following/{username}` | Seguir / dejar de seguir (idempotente; 422 `cannot-target-self`, 403 `user-blocked`) |
| GET | `/users/{username}/followers` · `/following?page=&size=` | Listas (si el perfil es visible) |
| GET | `/me/friends` · `/me/friends/requests` | Amigos; solicitudes recibidas y enviadas |
| POST | `/me/friends/requests` `{username}` | Solicitud (si el otro ya la había enviado, se acepta; 409 `already-friends` / `friend-request-exists`) |
| POST | `/me/friends/requests/{id}/accept` · `/decline` · DELETE `/me/friends/requests/{id}` | Aceptar o rechazar (destinatario); cancelar (solicitante) |
| DELETE | `/me/friends/{username}` | Eliminar amistad |
| GET · PUT/DELETE | `/me/blocks` · `/me/blocks/{username}` | Bloqueados; bloquear / desbloquear |
| GET | `/me/feed?cursor=&size=` | Feed (propia, seguidos y amigos): `{content, nextCursor}` |
| GET | `/users/{username}/activity?cursor=` | Actividad de un usuario (403 si el perfil o `showActivity` no lo permiten) |
| GET · DELETE | `/activities/{id}` | Una actividad (404 si no es visible); borrarla (autor) |
| GET | `/activities/{id}/day?zone=` | Todo lo que hizo esa persona ese día en el mismo hobby, sin juntar, como mucho 300 ([ADR-321](08-registro-decisiones.md#adr-321)) |
| GET/POST | `/activities/{id}/comments` · DELETE `/activity-comments/{id}` | Comentarios `{body, parentId}`; borrar (autor, dueño de la actividad o moderación) |
| PUT/DELETE | `/activities/{id}/reactions` | Reacción propia `{reaction}` (`LIKE, LOVE, FIRE, LAUGH, WOW`) |
| GET | `/me/notifications?cursor=&size=&unread=` · `/me/notifications/unread-count` | Bandeja (`{content, nextCursor, unreadCount}`) y contador |
| GET | `/me/notifications/stream` | Server-Sent Events: evento `unread` `{"count": n}` al conectar y en cada cambio; evento `scan` `{session, hobby, section, added, chosen}` al escanear con cualquier dispositivo ([ADR-358](08-registro-decisiones.md#adr-358)); `chosen`: de qué lectura se acaba de decir cuál es, o null ([ADR-377](08-registro-decisiones.md#adr-377)); comentario `ping` cada 25 s |
| POST | `/me/notifications/read` `{ids?}` | Marcar como leídas (sin ids: todas) |
| GET/PUT | `/me/notification-preferences` | `[{type, inApp, email, push}]` por tipo (Fase 9 añade email y push) |
| POST | `/reports` | Admite también `targetType` `ACTIVITY` y `COMMENT` (si el reportante los ve; 422 `cannot-report-self` si son suyos). En `/admin/reports`, `targetParentId` es la actividad de un comentario |
| POST | `/me/export` | La exportación incluye ahora `social` (seguidos, seguidores, amigos, solicitudes, bloqueados), `activity` (actividades, comentarios, reacciones) y `notifications` (bandeja y preferencias) |
| GET | `/notifications/push-config` | 🔓 `{enabled, publicKey}`: clave VAPID para suscribirse (Fase 9) |
| POST | `/me/devices` · `/me/devices/remove` | Alta (`{endpoint, keys: {p256dh, auth}}`, solo https) y baja de la suscripción Web Push de este navegador |
| POST | `/me/devices/mobile` · `/me/devices/mobile/remove` | Fase 16: alta y baja del móvil para el push por FCM (`{platform: ANDROID/IOS, token}`, token ≤ 1000; 400 si no). `GET /admin/notification-channels` da `MOBILE_PUSH` como configurado si hay cuenta de servicio de FCM |
| GET/PUT | `/me/notification-settings` | `{digest: NONE/DAILY/WEEKLY}` |
| GET · POST | `/notifications/unsubscribe?token=` | 🔓 Qué email desactiva el enlace (`{scope}`) · darse de baja (también destino de `List-Unsubscribe-Post`). 400 `invalid-token` |
| GET · PUT | `/admin/notification-channels` · `/admin/notification-channels/{code}` | Canales con `enabled` y `configured`; activar/apagar (422 `channel-required` para la bandeja) |
| GET · PUT | `/admin/notification-templates` · `/admin/notification-templates/{code}` | Textos de email y push por tipo (`es` obligatorio; título ≤ 200, texto ≤ 1000) |
| GET | `/admin/notification-stats` | Entregas de los últimos 7 días por canal y estado |

## Community (Fase 10) <a id="community"></a>

Permisos según [ADR-047](08-registro-decisiones.md#adr-047). Las lecturas de comunidades públicas no exigen sesión (🔓 opcional); las privadas devuelven 403 `private-content` a quien no es miembro activo. Escribir sin ser miembro → 403 `community-members-only` (o `community-banned`).

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/communities?hobby=&q=&page=&size=` | 🔓 Búsqueda (públicas y privadas, sin su contenido) con `membership` del visitante |
| GET | `/topics/recent?hobby=&section=&community=&limit=8` | 🔓 Últimos temas con actividad de las comunidades que quien mira puede leer (máx. 20); `community` (su slug) deja solo los de una: `[{id, title, communitySlug, communityName, author, replies, lastPostAt, excerpt}]` ([ADR-176](08-registro-decisiones.md#adr-176)) |
| GET | `/me/communities` | Comunidades del usuario (activas y pendientes) |
| POST | `/communities` | `{name, description, visibility, hobby}` → 201 `CommunityView`; exige `community.create` y respeta `community.max_owned`; 422 `module-disabled` si el hobby no tiene comunidades |
| GET · PATCH · DELETE | `/communities/{slug}` | 🔓 Ficha con foros, `avatarUrl` y `canRead/canPost/canModerate/isOwner` · editar (propietario, `If-Match`; `avatarFileId` / `bannerFileId` de una imagen subida por quien edita con `purpose=AVATAR` / `BANNER` —400 `invalid-file` si no— o `removeAvatar` / `removeBanner`; la ficha devuelve `avatarUrl` y `bannerUrl`) · borrar (propietario) |
| POST · DELETE | `/communities/{slug}/membership` | Unirse (pública: activo; privada: `PENDING` y aviso a moderadores) · abandonar (422 `owner-cannot-leave`) |
| GET | `/communities/{slug}/members?status=` | 🔓 Miembros activos; `PENDING` y `BANNED` solo para moderadores |
| PUT · DELETE | `/communities/{slug}/members/{username}` | `{role?: MEMBER/MODERATOR, status?: ACTIVE/BANNED}` (rol: solo el propietario; aprobar una solicitud avisa al usuario) · expulsar o rechazar. 422 `cannot-moderate-owner` |
| POST | `/communities/{slug}/forums` | Crear foro (moderadores) |
| PATCH · DELETE | `/forums/{id}` | Editar · borrar (422 `forum-not-empty`) |
| GET · POST | `/forums/{id}/topics?page=&size=` | 🔓 Topics (fijados primero, luego por último post) con `unread` (con sesión: hay posts posteriores a lo leído; lo propio cuenta como leído) · abrir `{title, body}` → 201 `{id}` |
| GET | `/topics/{id}?page=` | 🔓 Topic con 20 posts por página (sin `page`, la última); `canReply`, `canModerate`, `canEditTitle` y `firstUnreadPostId` (primer post ajeno sin leer de la página). Con sesión, marca como leído hasta el último post de la página |
| PATCH · DELETE | `/topics/{id}` | `{title?, pinned?, locked?, forumId?}` (fijar, bloquear y mover a otro foro de la misma comunidad: moderadores) · borrar (autor o moderadores) |
| PUT | `/communities/{slug}/forums/order` | `{forumIds}` con todos los foros en el nuevo orden (moderadores) → foros ordenados |
| GET | `/communities/{slug}/search?q=` | 🔓 Busca (2-100 caracteres) en títulos y textos: un resultado por topic (el post que coincide, o el inicial si coincide el título), máx. 30, recientes primero; sin autores con bloqueo |
| POST | `/topics/{id}/posts` | Responder `{body, replyToId?}` → 201 `{id}`; 422 `topic-locked`; menciones `@usuario` |
| PATCH · DELETE | `/posts/{id}` | Editar (autor) · borrar (autor o moderadores; borrado lógico; el inicial borra el topic) |
| POST | `/reports` | Admite `targetType` `POST`; en `/admin/reports` cada reporte trae `targetPath` (enlace al post) |

## Engagement (Fase 12) <a id="engagement"></a>

[ADR-049](08-registro-decisiones.md#adr-049). 🔓 = también sin sesión.

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/items/{id}/reviews?page=&size=` | 🔓 `summary` (`average` con un decimal, `count`, `distribution` de 10 posiciones), `canReview`, `mine` (la de quien mira) y una página de las demás, más recientes primero (`size` ≤ 50). Oculta las de usuarios bloqueados. 404 si el item no está publicado |
| PUT · DELETE | `/items/{id}/reviews/me` | `{rating 1-10, title?, body?, containsSpoilers?}` → 201 nueva / 200 editada (400 `validation`; 422 `module-disabled` si el hobby no tiene `REVIEWS`, `item-not-released-review` si aún no ha salido, [ADR-180](08-registro-decisiones.md#adr-180)) · borrar la propia (204; 404 si no hay) |
| GET | `/items/{id}/parts?page=&size=&upTo=` | Episodios o capítulos con nota media, votos y el mío; sin `page`, la página de `upTo` (por dónde voy). `label` null si el item no va por partes ([ADR-121](08-registro-decisiones.md#adr-121)) |
| PUT · DELETE | `/items/{id}/parts/{number}/rating` | `{rating 1-10}` → cómo queda la parte · quitar mi voto (400 fuera de rango; 422 `module-disabled`) |
| GET | `/users/{username}/reviews?page=&size=` | 🔓 Reseñas del usuario con el item (`id`, `title`, `hobby`, `coverUrl`); 404 si no se puede ver su perfil |
| GET | `/users/{username}/stats` | 🔓 `self`, `collection` (null si no la muestra a quien mira: totales, `hobbies` con el módulo `STATISTICS`, `addedPerMonth` de 12 meses, `completedPerYear`, `personalRatings`), `reviews` (resumen de sus notas), `achievements` y `points` |
| GET | `/users/{username}/achievements` | 🔓 `unlocked`, `total`, `points` y la lista; el propio usuario ve también los pendientes con `progress` (y recibe los que ya cumple); los demás, solo los desbloqueados. `frame`: el marco que da |
| GET · POST | `/admin/achievements` | Logros con `metric`, `threshold`, hobby y nº de usuarios que lo tienen · alta `{code, hobby?, name, description?, icon?, metric, threshold, points?, active?, sortOrder?}` (201; 400 `validation`; 409 `code-taken`) (`achievement.manage`) |
| PUT · DELETE | `/admin/achievements/{id}` | Editar (el código no cambia) · borrar con sus desbloqueos (204) |

Reportes: `targetType: REVIEW` (no las propias), con `targetPath` a la ficha del item (`#review-{id}`) y `removeContent` al resolver.

## Premium y Billing (Fase 14) <a id="billing"></a>

[ADR-051](08-registro-decisiones.md#adr-051), [ADR-052](08-registro-decisiones.md#adr-052).

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/plans` | 🔓 | Planes activos (del gratuito al de pago): nombre, precios en céntimos, moneda y features (`limit` null = sin límite) |
| GET | `/me/subscription` | 🔐 | `plan`, `billingEnabled`, `status` de Stripe, `interval`, `currentPeriodEnd`, `cancelAtPeriodEnd`, `trialEnd`, `trialAvailable`, `trialDays`, `promotionUntil` (fin de una promoción con ventajas Premium) y `canManage` |
| POST | `/me/subscription/checkout` | 🔐 | `{interval: month\|year}` → `{url}` de Stripe Checkout (400 `validation`; 409 `already-subscribed`; 503 `billing-unavailable` sin Stripe configurado; 502 si Stripe falla) |
| POST | `/me/subscription/portal` | 🔐 | `{url}` del Customer Portal (404 si nunca se suscribió) |
| GET | `/admin/subscriptions?status=&page=&size=` | 🛡️ `admin.billing.read` | Suscripciones de Stripe (más recientes primero) con usuario, email, estado, periodo, fin, cancelación al final y prueba; `counts` por estado |
| GET | `/admin/features` | 🛡️ `admin.billing.read` | Catálogo de features (clave, tipo, descripción) |
| PUT | `/admin/plans/{code}/features/{key}` | 🛡️ `admin.billing.write` | `{enabled, limit?}` → plan actualizado; `limit` solo en features LIMIT (null = sin límite; 400 si es BOOLEAN); 404 plan o feature desconocidos |
| POST | `/webhooks/billing` | firma | Eventos de Stripe con cabecera `Stripe-Signature` (400 `invalid-signature`); 204 también para eventos repetidos o no tratados |

`GET /users/{username}` devuelve también `supporter` (insignia) y `GET /users/{username}/stats` las estadísticas avanzadas (`advanced`, solo al dueño con `stats.advanced`) y `advancedLocked`.

## Marketplace (Fase 15) <a id="marketplace"></a>

v1 sin pagos en plataforma ([ADR-011](08-registro-decisiones.md#adr-011), [ADR-053](08-registro-decisiones.md#adr-053)). Importes en céntimos (0-100 000 000).

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/marketplace/listings?hobby=&item=&type=&q=&seller=&minPrice=&maxPrice=&condition=&location=&shipping=&sort=&page=&size=` | 🔓 | Anuncios activos, sin los de usuarios bloqueados: item (título localizado, portada, hobby), tipo, precio, condición, ubicación, primera foto y vendedor con su reputación. `q` busca en el título del item; `seller` es un nombre de usuario; `minPrice` / `maxPrice` en céntimos (excluyen los de solo intercambio); `condition` y `shipping` (`IN_PERSON`, `SHIPPING`) exactos; `location` contenida, sin distinguir mayúsculas ni acentos; `sort`: `RECENT` (por defecto), `PRICE_ASC`, `PRICE_DESC`. 400 `validation` con valores desconocidos o `minPrice` > `maxPrice` |
| POST | `/marketplace/listings` | 🔐 ⭐ `marketplace.sell` + límite `marketplace.max_active_listings` | `{itemId, type, priceCents?, currency?, condition?, description?, quantity?, shipping[], location?, photoFileIds[]}` → 201. 422 `not-in-collection`, `module-disabled`; 409 `listing-exists` (ya hay uno vivo de ese item); 400 `validation`, `invalid-file` |
| GET | `/marketplace/listings/{id}` | 🔓 | Anuncio con fotos, descripción, `mine` y `canOffer` (falso si ya tengo una negociación abierta en él); si está vendido, retirado o caducado, solo lo ven el vendedor y el comprador de su transacción (404 a los demás, y a los bloqueados) |
| PATCH | `/marketplace/listings/{id}` | 🔐 vendedor | Mismos campos (salvo el item); 422 `listing-closed` si no está activo |
| DELETE | `/marketplace/listings/{id}` | 🔐 vendedor | Retirar (`CANCELLED`; sus ofertas pendientes caducan). 422 `listing-reserved` con una transacción en curso |
| GET | `/me/marketplace/listings` | 🔐 | Mis anuncios en cualquier estado |
| GET | `/marketplace/listings/{id}/offers` | 🔐 | El vendedor ve todas; un comprador, solo su negociación. Cada oferta: autor, importe, items ofrecidos, mensaje, estado, `canRespond`, `transactionId` si se aceptó |
| POST | `/marketplace/listings/{id}/offers` | 🔐 | `{amountCents?, offeredItemIds[], message?}` (importe si hay venta, items de mi colección si hay intercambio, al menos uno) → 201. 422 `own-listing`, `listing-closed`, `not-in-collection`; 403 `user-blocked`; 409 `offer-exists` |
| GET | `/me/marketplace/offers` | 🔐 | Ofertas que he hecho y recibido (las que esperan mi respuesta, con `canRespond`) |
| POST | `/marketplace/offers/{id}/accept` · `/reject` | 🔐 a quien le toca responder | Aceptar crea la transacción (`AGREED`) y reserva el anuncio. 422 `offer-closed`, `listing-closed` |
| POST | `/marketplace/offers/{id}/counter` | 🔐 a quien le toca responder | `{amountCents, message?}`: la oferta queda `COUNTERED` y nace otra de quien responde |
| POST | `/marketplace/offers/{id}/withdraw` | 🔐 autor | Retirar mi oferta pendiente (422 `offer-closed`) |
| GET | `/me/marketplace/transactions` | 🔐 | Mis transacciones como comprador o vendedor |
| GET | `/marketplace/transactions/{id}` | 🔐 partes | Transacción con `role`, la otra parte, importe o items, unidades (`quantity`), estado, acciones posibles (`canShip`, `canComplete`, `canCancel`, `canDispute`, `canReview`, `canUpdateCollection`) y valoraciones; 404 a terceros |
| POST | `/marketplace/transactions/{id}/{action}` | 🔐 partes | `ship` (vendedor, desde `AGREED`), `complete` (comprador, desde `AGREED` o `SHIPPED`; el anuncio pasa a `SOLD`), `cancel` (cualquiera, desde `AGREED`; el anuncio vuelve a activo si no ha caducado), `dispute` (cualquiera, desde `SHIPPED`). 422 `invalid-transition` |
| POST | `/marketplace/transactions/{id}/collection` | 🔐 partes | Aplica la transacción completada a mi colección, una vez: el vendedor resta las unidades vendidas (si no quedan, sale de la colección) y suma los items recibidos en intercambio; el comprador suma las unidades (alta con el precio por unidad y la fecha de hoy, y fuera de la wishlist) y resta los que entregó. 422 `transaction-open`; 409 `collection-updated`; errores de la colección (p. ej. su límite) sin aplicar nada |
| GET · POST | `/marketplace/transactions/{id}/messages` | 🔐 partes | Mensajes (`{body}` 1-2000) para acordar pago y envío |
| POST | `/marketplace/transactions/{id}/feedback` | 🔐 partes | `{rating 1-5, comment?}` a la otra parte. 422 `transaction-open` si no está completada; 409 `feedback-exists` |
| GET | `/users/{username}/feedback?page=&size=` | 🔓 | Reputación: media, nº de valoraciones, ventas y compras completadas, y valoraciones recibidas (de quién, como comprador o vendedor, item y fecha) |

## News (Fase 11) <a id="news"></a>

[ADR-048](08-registro-decisiones.md#adr-048). 🔓 = también sin sesión.

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/news?hobby=&section=&item=&page=&size=` | 🔓 Noticias visibles, más recientes primero (`size` ≤ 50): título, resumen, url original, imagen, fuente, hobby, idioma, fecha e `items` relacionados (`id`, `title`, `hobby`). `hobby` = slug con el módulo `NEWS` (404 si no); sin él, de todos esos hobbies. `item` = solo las relacionadas con ese item |
| DELETE | `/admin/news/{id}` | Oculta la noticia (204; `news.manage`) |
| GET · POST | `/admin/news-sources` | Fuentes con hobby, estado, última importación, último error y nº de noticias · alta `{name, url, hobby, section, language, active, fetchIntervalMinutes}` (201; 400 `validation`; 409 `source-exists` si el hobby ya tiene esa URL) |
| PUT · DELETE | `/admin/news-sources/{id}` | Editar (mismos campos) · borrar con sus noticias (204) |
| POST | `/admin/news-sources/{id}/fetch` | Importa ahora (aunque esté en pausa): `{read, created, error}`; un fallo de la fuente no es un error HTTP, se devuelve en `error` y se guarda en la fuente |
| POST | `/admin/news-sources/fetch` | Lee ahora todas las activas: `{sources, created, failed}`, con los nombres de las que fallan ([ADR-318](08-registro-decisiones.md#adr-318)) |

## Integration (Fase 7) <a id="integration"></a>

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/admin/integrations` | Integraciones con estado, claves de credenciales (nunca los valores; lista vacía si no pide ninguna, y entonces `hasCredentials` es `true`), mapping, última sincronización y nº de items importados (`integration.manage`). Desde la Fase 13: `IGDB`, `ANILIST`, `SCRYFALL`, `TCGDEX` (Pokémon, ADR-131), `YGOPRODECK`, `REBRICKABLE`, `OPENLIBRARY`, `TMDB` ([ADR-050](08-registro-decisiones.md#adr-050)); ids externos según el proveedor (TMDB: `movie:603`, `tv:1396`; Scryfall: UUID; Pokémon: `swsh3-136`; YGOPRODeck: `46986414`; Rebrickable: `75192-1`; Open Library: `OL27448W`) |
| PUT | `/admin/integrations/{code}` | Activar, cron, mapping y credenciales (los valores vacíos conservan los guardados); `If-Match` opcional. Activar sin credenciales → 422 `integration-credentials-missing`; cron inválido → 400 `invalid-cron` |
| POST | `/admin/integrations/{code}/test` | Prueba las credenciales: 204, o 422 `integration-auth-failed` / 502 `integration-unavailable` |
| GET | `/admin/integrations/{code}/jobs?limit=` | Últimos jobs |
| POST | `/admin/integrations/{code}/jobs` | `{type: FULL, limit}` (populares, máx. 50 000), `{type: FULL, all: true}` (todo lo que falte, ADR-128) `{type: INCREMENTAL}` (lo que ha cambiado) o `{type: INCREMENTAL, all: true}` (todo lo importado otra vez, [ADR-279](08-registro-decisiones.md#adr-279)); 202 y se ejecuta en segundo plano; 409 `job-running` si ya hay uno |
| GET | `/integrations?hobby=` | Proveedores activos de un hobby, con su `section` si todo lo que traen es de una |
| POST | `/admin/integrations/{code}/jobs/{jobId}/cancel` | Detiene un job en cola o en curso; lo importado se queda. 204; 404 si ya terminó |
| POST | `/admin/integrations/sync` · `/admin/integrations/resume` | Actualiza todas las fuentes en uso · vuelve a lanzar lo que falló o se cortó. 202 `{started, running, failed}` ([ADR-318](08-registro-decisiones.md#adr-318)) |
| GET | `/integrations/{code}/search?q=&limit=&set=&number=&total=&passcode=` | Con `number` o `passcode` (lo leído en el pie de una carta, ADR-127), esa impresión; si no la encuentra, por `q`. Búsqueda en el proveedor (`content.propose` o `integration.manage`; 20/min por usuario): título, año, portada, plataformas (etiquetas del schema) e `itemId` si ya está importado |
| POST | `/items/import/{code}/{externalId}` | Importa el item (201) o devuelve el ya importado (200, `created: false`); cuenta para `content.max_proposals_per_day`; un DLC importa también su juego base |

## Deuda técnica (tras la Fase 15) <a id="deuda-tecnica"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/admin/reports/{id}/resolve` | 🛡️ `moderation.report.manage` | Además de `{resolution, removeContent}`: `removeContent` oculta items (rechazados) y listas (privadas); `warnAuthor` avisa al autor; `suspendAuthor` (con `admin.user.write`) suspende su cuenta. 422 `author-unknown`, `cannot-modify-self`; 403 al suspender administradores. `GET /admin/reports` devuelve `targetAuthor` |
| GET · PUT | `/admin/account-emails` · `/admin/account-emails/{code}` | 🛡️ `config.read` · `config.write` | Textos de los emails de verificación y de recuperación `{subject, intro, button, outro}` (cada uno `{es, en}`, español obligatorio; marcador `{username}`) |
| GET | `/items/facets?hobby=&type=&q=&category=&tag=&attr=&keys=` | 🔓 | Facetas del tipo: `[{key, values: [{value, count}]}]` para los atributos filtrables ENUM, MULTI_ENUM y BOOLEAN; en las cifras y el dinero (céntimos), `min` y `max`. `keys`: solo esos atributos (400 sin `type`) |
| GET | `/items?sort=rating,desc` | 🔓 | Orden por nota media (sin reseñas al final) |
| POST · PATCH | `/items`, `/items/{id}` (y admin) | | Aceptan `descriptionI18n` (`{es, en}`); la ficha la devuelve junto a `description` (original) |
| PUT · DELETE | `/reviews/{id}/vote` | 🔐 | Marcar o quitar «útil» (422 `own-review` en la propia); devuelve la reseña con `helpfulCount`, `votedByMe` y `replyCount` |
| GET · POST | `/reviews/{id}/replies` | 🔓 · 🔐 | Respuestas (sin las de usuarios bloqueados) · responder `{body}` 1-2000 (aviso `REVIEW_REPLY` al autor) |
| DELETE | `/review-replies/{id}` | 🔐 autor, autor de la reseña o moderación | Borrar una respuesta |
| GET | `/items/{id}/reviews?sort=helpful&stars=` | 🔓 | Reseñas más útiles primero; `stars` (1-5), solo las de esas estrellas ([ADR-304](08-registro-decisiones.md#adr-304)) |
| GET | `/news?language=es\|en` | 🔓 | Filtro por idioma (400 con otro valor) |
| PUT · DELETE | `/admin/news/{id}/items/{itemId}` | 🛡️ `news.manage` | Relacionar a mano una noticia con un item publicado de su hobby (422 `item-not-in-hobby`) o quitar la relación |
| GET | `/files/{id}?size=thumb\|small` | 🔓 | Miniatura (480 px) o pequeña (320 px, [ADR-285](08-registro-decisiones.md#adr-285)); si no existe, la siguiente más grande. `POST /files` responde 403 `entitlement-required` al superar `files.max_storage_mb` y 429 `rate-limited` con más de 60 subidas por hora |
| PUT | `/me/items/{itemId}` | 🔐 | `customAttributes` validado (20 pares) y devuelto en `UserItemView`. `languages` (`{"ES": 2}`; sin enviar no cambia, vacío los quita); la vista añade `languageOptions`, vacío si no es una carta |
| GET | `/users/{username}` | 🔓 | Incluye `id` (para reportar el perfil) |
| GET | `/me/notification-preferences` | 🔐 | Sin los avisos obligatorios (`MODERATION_WARNING`, `ACCOUNT_SUSPENDED`, `ACCOUNT_CHANGED`) |
| GET | `/dashboard-templates` · `PATCH /admin/dashboard-templates/{id}` | | `pendingReview` en cada plantilla; las compartidas por usuarios no se ven (ni se pueden usar) hasta que administración las aprueba con `{isPublic: true}` |
| GET · PUT | `/me/dashboards/{id}` | 🔐 | `themeTokens` (superficie clara y oscura, radio y cabecera) además de `themeAccent`; `POST/PUT /admin/themes` valida esos tokens |
| GET | `/integrations/IGDB/search` · `POST /items/import/IGDB/platform:{id}` | | Las plataformas aparecen con id `platform:N` y se importan como tipo `PLATFORM` |

## Escanear y novedades (Fase 17) <a id="fase-17"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/items/scan/code?hobby=&section=&code=` | 🔓 | Items publicados del hobby con ese código (EAN-8/13, UPC-A, ITF-14 o ISBN-10; guiones y espacios se ignoran) o un equivalente; `ItemCardView[]` (máx. 10). 400 `invalid-code`, 404 hobby |
| POST | `/items/scan/text` `{hobby, section, text, footer, picture}` | 🔒 | `{items, exactItemId, reading, nameFound, seen, sameArt}`: candidatos para el nombre y el pie de la carta (ADR-127); `exactItemId` es esa misma impresión y `reading`, lo entendido del pie (`setCode`, `number`, `total`, `year`, `passcode`). Texto (≤ 2000; hasta 12 líneas útiles), mejor coincidencia primero; `nameFound` si se llama como lo leído (ADR-152). `picture`: huella del dibujo de la foto (base64, 27 variantes; nunca la foto), que añade y sube las cartas de dibujo parecido; `seen` si el dibujo es el de `exactItemId` con seguridad (ADR-159); 400 si `picture` no tiene la forma esperada. `sameArt`: el dibujo es seguro pero lo llevan varias y no se sabe cuál (ADR-213). 429 `rate-limited` (300/min) |
| POST | `/items/{id}/codes` `{code}` | 🔒 | Asocia el código confirmado al item publicado (idempotente; 404 si no es público; 429 a partir de 60/h) → 204 |
| GET · DELETE | `/items/{id}/codes` · `/items/{id}/codes/{code}` | 🛡️ `content.item.write` | Códigos aprendidos del item; quitar uno (404 si no está) |
| GET | `/releases` | 🔓 | Versiones publicadas, la más alta primero: `[{version, releasedOn, title}]` (título según `Accept-Language`) |
| GET | `/releases/latest` · `/releases/{version}` | 🔓 | `{version, releasedOn, title, latest, changes: [{type, text}]}`; 404 si no existe o no está publicada |
| GET · PUT · DELETE | `/admin/releases` · `/admin/releases/{version}` | 🛡️ `system.release.manage` | Todas (también borradores) con textos completos; crear o editar `{releasedOn, title, changes, published}` (versión `MAJOR.MINOR.PATCH`, `title.es` ≤ 120, 1-50 cambios con `text.es` ≤ 500); borrar |

## IA, recomendaciones y duplicados (Fase 18) <a id="fase-18"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/ai/status` | 🔓 | `{features: [...]}`: funciones de IA disponibles ahora (proveedor configurado, activadas y con presupuesto) |
| POST | `/items/ai/suggest` `{hobby, type, title, description?}` | 🔒 `ai.assist` | `{attributes, description}`: valores propuestos y válidos para el schema del tipo. 403 sin Premium, 429 `ai-daily-limit`, 503 `ai-unavailable`, 502 `ai-failed`, 422 `ai-refused` |
| POST | `/news/{id}/summary` | 🔒 `ai.assist` | `{points: [...]}` en el idioma de `Accept-Language`; guardado por idioma (las siguientes no gastan peticiones) |
| GET | `/me/recommendations?hobby=&limit=` | 🔒 `recommendations` | «Te puede interesar»: `CollectionItemRef[]` (máx. 24) |
| GET | `/admin/items/{id}/similar` | 🛡️ `content.item.moderate` o `content.item.write` | Hasta 5 items publicados del mismo tipo con título parecido, sin los de otro año o edición |
| GET · PUT | `/admin/ai` | 🛡️ `ai.manage` | Configuración (sin la clave: `hasApiKey`), proveedores admitidos y uso del mes por función con coste. PUT `{provider, baseUrl, model, apiKey, priceInputPerMtok, priceOutputPerMtok, monthlyBudgetUsd, features}` (`apiKey` null = mantener, "" = quitar; `baseUrl` obligatoria en `OPENAI_COMPATIBLE`) |
| POST | `/admin/ai/test` | 🛡️ `ai.manage` | Petición mínima al proveedor; 422 `ai-not-configured`, 502 `ai-failed` |

## Mejoras 0.18.1 <a id="v0181"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET · PUT | `/admin/hobbies/{id}/menu` · `/admin/hobbies/{id}/menu/{itemId}` | 🛡️ `config.read` · `config.write` | Menú del hobby con lo propio de ese hobby; `{visible, label?, sortOrder?, primary?}` (label null = texto común; `moduleEnabled` dice si está encendido `requiredModule` o `alternativeModule`; `primary`: sección principal, [ADR-164](08-registro-decisiones.md#adr-164)) |
| GET | `/items/type-counts?hobby=` | 🔓 | Items publicados por código de tipo (los vacíos no aparecen) |
| POST | `/marketplace/transactions/{id}/complete` · `/cancel` | 🔒 | Ahora también cierran una disputa: el comprador (`complete`) o el vendedor (`cancel`) |
| GET | `/me/shops` | 🔒 | Tiendas de las que eres miembro, con tu papel (ADR-076) |
| POST | `/shops` `{name, slug?, description?, logoFileId?, city?, address?, country?, website?, phone?, email?, openingHours?}` | 🔒 `shop.manage` | Crea una tienda (tú, propietario; máx. 5); 409 `shop-limit`, 422 `invalid-logo`/`invalid-website` |
| GET | `/shops/{slug}` | — | Página pública (con `myRole` si eres miembro); suspendida → 404 salvo al equipo |
| PUT | `/shops/{id}` | 🔒 propietario o encargado | Edita los datos; 403 `shop-forbidden`, 404 si no eres miembro |
| GET | `/shops/{id}/members` | 🔒 miembro | Equipo `[{username, displayName, avatarUrl, role, since}]` |
| PUT | `/shops/{id}/members` `{username, role}` | 🔒 propietario | Añade o cambia el papel; 404 `user-not-found`, 409 `last-owner` |
| DELETE | `/shops/{id}/members/{username}` | 🔒 propietario (o uno mismo, para salir) | 409 `last-owner` |
| GET | `/shops/{id}/plan` | 🔒 miembro | `{pro, products, productLimit, features}` según la suscripción de los propietarios (ADR-077) |
| GET | `/shops/{id}/products` · `/shops/{slug}/catalog` | 🔒 miembro · — | Productos (todos) · catálogo público (visibles con existencias) |
| POST · PUT · DELETE | `/shops/{id}/products[/{productId}]` `{itemId?, priceCents, currency?, condition?, stock, note?, visible?}`; sin `itemId`, producto propio: `{title, hobby, section?, description?, photoFileIds?}`; un `PUT` con `itemId` relaciona un producto propio con ese item ([ADR-355](08-registro-decisiones.md#adr-355)) ([ADR-140](08-registro-decisiones.md#adr-140)) | 🔒 propietario o encargado | 409 `shop-product-limit`, 422 `item-not-found`/`not-sellable`/`invalid-photo`, 400 sin nombre, hobby o sección. Las vistas llevan `custom`, `description`, `section`, `photoFileIds` y `photoUrls`; en un producto propio `item.id` es null |
| GET | `/items/{id}/shop-offers` | — | Tiendas que venden el item (destacadas y verificadas primero) |
| POST | `/shops/{id}/products/{productId}/reservations` `{quantity, message?}` | 🔒 | Reservar (ADR-078); 409 `out-of-stock`/`reservation-limit`, 422 `own-shop`, 429 |
| GET | `/me/reservations` · `/shops/{id}/reservations?open=` · `/reservations/{id}` | 🔒 comprador o equipo | Reservas con la tienda, el item, el cliente (solo para el equipo) y qué puede hacer quien mira (`canConfirm`, `canComplete`, `canCancel`) |
| POST | `/reservations/{id}/confirm` · `/complete` `{amountCents?}` · `/cancel` | 🔒 equipo · equipo · cualquiera de las partes | Apartar (descuenta existencias), vendida (importe) o cancelar (devuelve existencias); 409 `reservation-closed` |
| GET · POST | `/reservations/{id}/messages` `{body}` | 🔒 comprador o equipo | Conversación de la reserva |
| PUT | `/posts/{id}/vote` `{value: 1\|-1\|0}` | 🔒 miembro | Votar un mensaje (0 quita el voto) → `{score, myVote}`; 422 `own-post` (ADR-079) |
| PUT | `/topics/{id}/solution` `{postId\|null}` | 🔒 autor del tema o moderación | Marcar o quitar la respuesta que lo resuelve; 422 `invalid-solution` |
| GET | `/forums/{id}/topics?sort=ACTIVE\|TOP\|NEW\|UNANSWERED` | — | Los temas llevan además `score`, `solved` y `excerpt`; los mensajes del tema, `score`, `myVote`, `canVote` y `solution`; el tema, `score`, `solution` y `canMarkSolution` |
| POST | `/shops/{id}/products/import` `{csv}` | 🔒 propietario o encargado · Tienda Pro | Importar inventario → `{created, updated, errors: [{line, value, reason}]}`; 403 `shop-pro-required`, 400 `csv-empty`/`csv-columns`/`csv-too-long` (ADR-080) |
| GET | `/shops?lat=&lng=` · `/shops?q=` | — | Directorio: cerca de una posición (redondeada, no se guarda; 50 km) o por nombre/ciudad → `[{slug, name, logoUrl, city, verified, featured, distanceKm, ratingAvg, ratingCount, products}]` |
| GET | `/shops/{slug}/events?all=` · `/shop-events?limit=` · `/shop-events/{id}` | — | Eventos de una tienda (con `all`, también pasados y cancelados, solo para el equipo) · próximos de todas · uno |
| POST · PUT | `/shops/{id}/events` · `/shop-events/{id}` `{title, description?, startsAt, endsAt?, capacity?, priceCents?}` | 🔒 propietario o encargado · Tienda Pro | Crear o editar; 409 `capacity-below-signups` |
| POST | `/shop-events/{id}/cancel` | 🔒 propietario o encargado | Cancelar (avisa a los apuntados) |
| PUT · DELETE | `/shop-events/{id}/signup` | 🔒 | Apuntarse o desapuntarse; 409 `event-full`/`event-closed` |
| GET | `/shop-events/{id}/signups` | 🔒 equipo | Quién se ha apuntado |
| POST | `/reservations/{id}/review` `{rating, body?}` | 🔒 comprador | Valorar la tienda tras una compra completada; 409 `review-not-allowed`/`already-reviewed`. Las reservas llevan `canReview` |
| GET | `/shops/{slug}/reviews` | — | Reseñas de la tienda; `ShopView` lleva `ratingAvg`, `ratingCount`, `latitude` y `longitude` |
| GET | `/shops/{id}/stats` | 🔒 equipo · Tienda Pro | Estadísticas de 30 días: visitas por día, reservas por estado, ventas, ingresos, lo más vendido y apuntados |
| GET | `/shop-offers?hobby=&section=&q=&page=&size=` | — | Productos de tiendas para el mercado (verificadas primero); `section`, la del hobby ([ADR-140](08-registro-decisiones.md#adr-140)) |
| GET | `/admin/shops?verified=&q=` | 🛡️ `shop.moderate` | Tiendas con equipo y productos, sin verificar primero |
| PUT | `/admin/shops/{id}/verification` `{verified}` · `/admin/shops/{id}/status` `{status: ACTIVE\|SUSPENDED}` | 🛡️ `shop.moderate` | Insignia y suspensión |
| GET | `/people?q=` | 🔒 | Buscar personas (usuario por prefijo o nombre; mín. 2 caracteres; 60/min). Sin perfiles privados ni bloqueos. `[{user, following, friend, requested, mutualFriends}]` (ADR-073) |
| GET | `/me/people/suggestions` | 🔒 | Personas que quizá conozcas (amigos de amigos, luego las más seguidas), mismo formato |
| GET | `/admin/overview` | 🛡️ `admin.access` | Cifras del resumen `[{key, group: ATTENTION\|SECURITY\|ACTIVITY, value, icon, route, permission, order}]`, solo las que permiten los permisos de quien pide (ADR-072) |
| GET | `/admin/audit?action=&actor=&target=&ip=&from=&to=&page=&size=` · `/admin/audit/actions` | 🛡️ `audit.read` | Registro de auditoría paginado (`action` exacta o prefijo terminado en punto; `actor` @usuario o id) y lista de acciones registradas |
| GET | `/admin/audit/stats` (mismos filtros, sin paginar) | 🛡️ `audit.read` | `{since, days: [{day, family, count}], actions, actors, ips}`: entradas por día y familia (30 días si no hay fechas) y las 5 acciones, personas e IPs más repetidas |
| GET | `/admin/marketplace/disputes?all=` · `/admin/marketplace/disputes/{id}/messages` | 🛡️ `marketplace.dispute.resolve` | Disputas abiertas (con `all`, también las resueltas en 30 días) y su conversación |
| POST | `/admin/marketplace/disputes/{id}/resolve` `{outcome: COMPLETED\|CANCELLED, note?}` | 🛡️ `marketplace.dispute.resolve` | Resuelve a favor del vendedor o del comprador; 409 `dispute-closed` |
| GET · PUT | `/admin/users/{id}/subscription` | 🛡️ `admin.user.read` · `admin.entitlement.grant` | Suscripción activa `{plan, provider, startedAt, endsAt}`; PUT `{plan, endsAt?}` da/alarga (`MANUAL`) o quita (`FREE`) |
| POST · DELETE | `/admin/integrations` · `/admin/integrations/{code}` | 🛡️ `integration.manage` | Crear una fuente desde una API REST (`{name, hobby, contentType, rest, apiKey?}`, 400 `invalid-rest-config`) y borrar una fuente propia (422 `integration-builtin` para las del código). `IntegrationView.custom` indica si es propia |
| GET | `/marketplace/listings?contentType=` · `/marketplace/listings/facets` | 🔓 | Filtro por tipo de contenido; facetas con los mismos parámetros: `{hobbies, contentTypes, conditions, types, shipping, parts}` (solo opciones con anuncios) y sus nombres `hobbyNames`, `contentTypeNames` |
| POST | `/marketplace/listings` | 🔒 | 422 `not-sellable` si el tipo del item no se puede vender. Los tipos de contenido (públicos y de administración) incluyen `sellable` |
| GET | `/me/items/ids` | 🔒 | `{collection: [ids], wishlist: [ids], tracking: {id: estado}, reminders: [ids]}` (máx. 5000 de cada) para marcar las tarjetas y sus botones rápidos ([ADR-160](08-registro-decisiones.md#adr-160)). `ItemCardView` incluye `ratingAvg` y `ratingCount`; `PublicProfileView`, `avatarUrl` y `bannerUrl` |
| PUT | `/me/preferences` `{appearance?, home?, hobbyDashboard?, start?}` | 🔒 | Apariencia (`accent`, `corners`, `density`) e inicio (`mode` PINNED/ROTATE, `dashboardId`, `intervalSeconds` 10-3600); `hobbyDashboard` `{hobby, dashboardId}`: el dashboard del inicio de ese hobby, sin id para quitarlo ([ADR-183](08-registro-decisiones.md#adr-183)); `start` `{open, hobby?, section?, shortcuts}`: con qué se abre la app (`HOME`, `HOBBY`, `LAST`) y hasta 8 accesos rápidos `{route, section?, label?, icon?}` ([ADR-347](08-registro-decisiones.md#adr-347)); `settings` los devuelve |

## Descubrir y empezar (Fase 20) <a id="fase-20"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/search?q=&types=&limit=` | 🔓 | Búsqueda global ([ADR-081](08-registro-decisiones.md#adr-081)): `{query, groups: [{type, hits: [{id, title, subtitle, imageUrl, icon, route}]}]}` con `type` ITEM, PERSON, SHOP, COMMUNITY o TOPIC, en ese orden y sin grupos vacíos. `types` filtra (varios); `limit` por tipo, 1-30 (5 por defecto). Mín. 2 caracteres; 120/min. Solo lo que puede ver quien busca |
| GET | `/items/popular?hobby=&limit=` | 🔓 | Lo más coleccionado o deseado del hobby (`CollectionItemRef[]`, máx. 24); con sesión, sin los que ya tienes |

## Catálogo y comunicación (Fase 21) <a id="fase-21"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/admin/items/incomplete?hobby=&type=&missing=&priority=&page=&size=` | 🛡️ `content.item.moderate` o `content.item.write` | Items publicados incompletos ([ADR-082](08-registro-decisiones.md#adr-082)): `{item, missingCover, missingDescription, missingReleaseDate, missingAttributes, priority}` paginado, lo más urgente primero; `missing` COVER, ATTRIBUTES, RELEASE_DATE o DESCRIPTION; `priority` HIGH, MEDIUM o LOW. Sin ninguno de los dos, alta y media ([ADR-150](08-registro-decisiones.md#adr-150)) |
| GET | `/admin/items/incomplete/counts?hobby=&type=` | 🛡️ ídem | `{high, medium, low, cover, attributes, releaseDate, description}` |
| GET | `/admin/items/duplicates?hobby=&type=&limit=&offset=` | 🛡️ ídem | Parejas `{item, other, similarity}` del mismo tipo con títulos parecidos (≥ 0,6), sin las descartadas ni las de otro año o edición ([ADR-148](08-registro-decisiones.md#adr-148)) |
| POST | `/admin/items/duplicates/dismissals` `{itemId, otherId}` | 🛡️ `content.item.moderate` | «No son el mismo» (204); la fusión es `POST /admin/items/{id}/merge` |
| POST | `/admin/integrations/{code}/imports` `{externalIds}` | 🛡️ `integration.manage` | Importación guiada (1-50) → `[{externalId, itemId, status: CREATED\|EXISTING\|FAILED, error}]`; 400 si la lista está vacía |
| GET | `/integrations/{code}/search` | — | Cada resultado lleva además `similarItemId` y `similarItemTitle` si hay un item publicado del tipo con un título muy parecido y sin otro año ni edición |
| GET · PUT · DELETE | `/shops/{id}/follow` | 🔓 lectura · 🔒 | Seguir una tienda ([ADR-083](08-registro-decisiones.md#adr-083)) → `{following, followers}` |
| GET · PUT | `/me/notification-settings` | 🔒 | Ahora `{digest, groupEmails}`: con resumen activo, los avisos van en él y no en un email cada uno |
| GET | `/me/digest/preview` | 🔒 | Lo que llevaría el próximo resumen: `{digest, since, unreadCount, sections: [{key, title, total, entries: [{title, detail, path}]}]}` |

## Comunidad segura (Fase 22) <a id="fase-22"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| — | Publicar texto (temas, respuestas, comentarios, reseñas y sus respuestas, anuncios, mensajes) | 🔒 | Pasa por el antispam ([ADR-084](08-registro-decisiones.md#adr-084)): 422 `content-blocked` (dominio bloqueado) o `too-many-links` (cuenta nueva, más de 3 enlaces); 429 `new-account-limit` (cuenta nueva, límite por hora) |
| GET | `/admin/reports?status=&automatic=` | 🛡️ `moderation.report.manage` | `automatic=true` solo la revisión preventiva, `false` solo los de personas; cada reporte lleva `automatic` |
| GET | `/me/subscription` | 🔒 | Además `grantedByAdmin` y `grantedUntil` (Premium dado por administración) |

## Administración (Fase 23) <a id="fase-23"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/admin/overview` | 🛡️ `admin.access` | Cada cifra lleva además `oldest` (lo más antiguo pendiente, en las colas) y hay un grupo `SYSTEM` (estado del sistema) ([ADR-087](08-registro-decisiones.md#adr-087)) |
| GET | `/admin/users?q=&status=&staffWithoutMfa=&sort=&page=&size=` | 🛡️ `admin.user.read` | `staffWithoutMfa=true`: solo el equipo sin verificación en dos pasos. `sort`: `username`, `email`, `status`, `createdAt` o `lastLoginAt`, con `,asc` o `,desc` (las más recientes primero si no se indica) |
| POST | `/admin/items/bulk` `{ids, action: PUBLISH\|REJECT\|HIDE, reason?}` | 🛡️ `content.item.moderate` | Varios items a la vez ([ADR-088](08-registro-decisiones.md#adr-088)) → `[{id, ok, error}]` |
| POST | `/admin/users/bulk` `{ids, action: SUSPEND\|REACTIVATE}` | 🛡️ `admin.user.write` | Mismas reglas que una a una (no a una misma ni a administradores sin `admin.role.manage`) → `[{id, ok, error}]` |
| POST | `/admin/reports/bulk` `{ids, action: RESOLVE\|DISMISS, resolution?, removeContent?}` | 🛡️ `moderation.report.manage` | → `[{id, ok, error}]`. Todas las acciones en bloque admiten de 1 a 100 ids |
| GET | `/admin/users/{id}/facts` | 🛡️ `admin.user.read` | Lo que ha hecho la persona `[{key, value, icon, route, order}]` (contrato `AdminUserFacts`, [ADR-089](08-registro-decisiones.md#adr-089)) |
| GET · DELETE | `/admin/users/{id}/sessions` · `/admin/users/{id}/sessions/{sessionId}` | 🛡️ `admin.user.read` · `admin.user.write` | Sesiones abiertas `[{id, startedAt, lastUsedAt, expiresAt, userAgent, ip}]`; cerrar todas o una → `{revoked}` |
| GET · POST · DELETE | `/admin/users/{id}/notes` · `/admin/users/{id}/notes/{noteId}` | 🛡️ `admin.user.read` · `admin.user.write` | Notas internas `{id, author, body, createdAt}`; alta `{body}` (1-2000); borra su autor o `admin.role.manage` |
| POST | `/admin/users/{id}/impersonation` `{reason}` | 🛡️ `admin.impersonate` | «Ver como esta persona» → `{accessToken, expiresInSeconds, username}` (30 min, solo lectura). 403 `impersonation-staff`, 422 `cannot-modify-self`/`invalid-status`, 400 si el motivo no tiene 5-500 caracteres |
| POST | `/impersonation/end` | 🔒 | Termina la suplantación (con su token); queda en la auditoría |
| GET | `/admin/roles/details` · `/admin/permissions` | 🛡️ `admin.user.read` | Roles `{code, name, system, permissions, members}` y permisos `{code, description}` |
| POST · PUT · DELETE | `/admin/roles` · `/admin/roles/{code}` | 🛡️ `admin.role.manage` | Roles personalizados `{code, name: {es, en}, permissions}`; 422 `system-role`, 409 `role-exists`, 400 `unknown-permission` |
| GET · PUT | `/admin/system-settings` · `/admin/system-settings/{key}` | 🛡️ `config.read` · `config.settings.write` | Cada ajuste lleva `definition` `{group, type, min, max, options, order}`, `updatedAt` y `updatedBy`; el PUT valida por tipo (400 `invalid-setting`, 404 si no existe) ([ADR-090](08-registro-decisiones.md#adr-090)) |
| GET · POST | `/admin/system-settings/{key}/history` · `/admin/system-settings/{key}/revert` `{changeId}` | 🛡️ `config.read` · `config.settings.write` | Últimos 50 cambios `{id, oldValue, newValue, changedBy, changedAt}` y volver al valor anterior a uno |
| GET | `/system/settings` | 🔓 | Ya sin `announcement`: los avisos van en `/announcements/active` |
| GET | `/announcements/active` | 🔓 | Anuncios vigentes para quien mira `[{id, message, level, placement, dismissible}]` ([ADR-091](08-registro-decisiones.md#adr-091)) |
| GET · POST · PUT · DELETE | `/admin/announcements` · `/admin/announcements/{id}` | 🛡️ `notification.broadcast` | `{message: {es, en}, level, audience, placement, dismissible, startsAt, endsAt}` → `{…, active}` |
| GET · POST | `/admin/audience-segments` · `/admin/audience-segments/count` `[{key, param}]` | 🛡️ `notification.broadcast` | Segmentos disponibles `{key, param, order}` y cuántas personas hay en su combinación `{recipients, email}` (400 `unknown-segment`) |
| GET · POST · PUT · DELETE | `/admin/broadcasts` · `/admin/broadcasts/{id}` | 🛡️ `notification.broadcast` | Comunicaciones `{title, body, link, channels, segments}` → `{…, status, scheduledAt, sentAt, recipients, delivered, failed, pending}`; editar y borrar solo en borrador (422 `broadcast-status`) |
| POST | `/admin/broadcasts/{id}/test` · `/schedule` `{scheduledAt?}` · `/cancel` | 🛡️ `notification.broadcast` | Prueba solo a quien la pide; programar (sin fecha: ahora); cancelar un envío programado |
| GET | `/admin/overview/trends?days=` | 🛡️ `admin.access` | `{from, series: [{key, icon, permission, order, counts}]}`: un valor por día desde `from` (7-90 días, 60 por defecto), solo las series que permiten los permisos de quien mira |

## Cuentas, mensajes y colecciones (Fase 24) <a id="fase-24"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/auth/login` | 🔓 | Con la verificación en dos pasos activada responde 401 `mfa-step` con `mfaToken` en vez de abrir sesión ([ADR-093](08-registro-decisiones.md#adr-093)). Pone la cookie `hc_device` si no la había |
| POST | `/auth/login/mfa/trusted` `{mfaToken}` | 🔓 | Segundo paso sin código en un dispositivo recordado; si no lo es, 401 `mfa-not-trusted` y el reto sigue valiendo ([ADR-258](08-registro-decisiones.md#adr-258)) |
| GET · DELETE | `/me/security/trusted-devices` | 🔒 | Dispositivos recordados `[{id, device, until}]`; olvidar todos |
| POST | `/auth/login/mfa` `{mfaToken, code, remember?}` | 🔓 | Con `remember`, pone la cookie `hc_trust` (30 días) y `/auth/login` no pide el código en ese dispositivo. Segundo paso con un código de la app o de recuperación → como `/auth/login`. 422 `invalid-mfa-code`; 401 `mfa-challenge-expired` (5 min o 5 intentos) |
| GET | `/me/security/mfa` | 🔒 | `{enabled, enabledAt, recoveryCodesLeft, required, sessionVerified}` |
| POST | `/me/security/mfa/setup` | 🔒 | Empieza la activación → `{secret, otpauthUri}` (409 `mfa-already-enabled`) |
| POST | `/me/security/mfa/confirm` `{code}` | 🔒 | La activa → `{codes}` (10 códigos de recuperación, solo esta vez); la sesión actual pasa a contar como verificada al renovar el token |
| POST | `/me/security/mfa/disable` `{password?, code}` | 🔒 | La desactiva (401 `invalid-credentials`, 403 `mfa-required-for-role` si es obligatoria) |
| POST | `/me/security/mfa/recovery-codes` `{code}` | 🔒 | Códigos nuevos (invalidan los anteriores) → `{codes}` |
| GET · DELETE | `/me/sessions` · `/me/sessions/{id}` | 🔒 | Sesiones abiertas `[{id, startedAt, lastUsedAt, device, ip, verified, current}]`; cerrar una (422 `current-session` si es la actual) |
| DELETE | `/me/sessions` | 🔒 | Cierra todas las demás → `{closed}` |
| GET | `/me/security/events?page=&size=` | 🔒 | Historial `{id, type, ip, device, detail, createdAt}` (más reciente primero) |
| GET | `/admin/users/{id}/security` | 🛡️ `admin.user.read` | `{mfaEnabled, mfaRequired, recent}` (10 últimas entradas del historial) |
| DELETE | `/admin/users/{id}/mfa` | 🛡️ `admin.user.write` | Le quita la verificación en dos pasos (perdió el móvil y los códigos) |
| * | `/admin/**` y gestión de tiendas | — | Sin el segundo paso en la sesión: 403 `mfa-required` con `enrolled` (si `hobbycenter.security.mfa-required`) |
| GET | `/admin/users/{id}` | 🛡️ `admin.user.read` | Queda en el historial de seguridad de la persona («el equipo consultó tu cuenta», una vez por hora) |
| GET | `/me/inbox?source=` | 🔒 | Bandeja única ([ADR-094](08-registro-decisiones.md#adr-094)): hasta 100 hilos `{source, id, title, other, lastBody, lastFromMe, lastAt, route, icon, unread}`; `source`: `DIRECT`, `MARKETPLACE` o `RESERVATION` |
| GET | `/me/inbox/unread` | 🔒 | `{count}`: hilos con mensajes sin leer |
| PUT | `/me/inbox/read` `{source, threadId}` | 🔒 | Marca leído un hilo del mercado o de una reserva, y sus avisos en la campana ([ADR-273](08-registro-decisiones.md#adr-273)) |
| GET | `/users/{username}/messaging` | 🔒 | `{other, allowed, reason, conversationId}`: si se le puede escribir (`user-blocked`, `messages-closed`, `messages-friends-only`, `messages-following-only`) y la conversación si ya existe |
| POST | `/conversations` `{username, body?, itemId?}` | 🔒 | Escribe a una persona (abre la conversación o sigue la que había) → 201 `{conversationId}`. 403 con el motivo, 422 `cannot-target-self`, 429 `rate-limited` (20 conversaciones nuevas al día) o `new-account-limit`, 422 `content-blocked`/`too-many-links` |
| GET | `/conversations/{id}?before=` | 🔒 | `{id, other, canReply, blockedReason, messages: [{id, mine, body, createdAt, deleted, item, itemGone, replyTo}], hasMore}` (50 por página, del más antiguo al más reciente); sin `before` la marca como leída. 404 si no es tuya |
| POST | `/conversations/{id}/messages` `{body?, itemId?, replyTo?}` | 🔒 | Responde → 201 el mensaje (403 `user-blocked`). Hace falta texto o item; 404 si el item no está publicado o `replyTo` es de otra conversación ([ADR-313](08-registro-decisiones.md#adr-313)) |
| DELETE | `/direct-messages/{id}` | 🔒 | Borra un mensaje propio |
| POST | `/links/cards` `{urls}` (≤ 30) | 🔒 | Título e imagen de los enlaces de la app: `[{url, route, card: {kind, title, subtitle, imageUrl, priceCents, currency}}]`. Lo de fuera y lo que no se puede ver no sale; 120 por minuto ([ADR-315](08-registro-decisiones.md#adr-315)) |
| POST | `/reports` | 🔒 | `targetType: MESSAGE`: solo quien está en la conversación y no un mensaje propio |
| PATCH | `/me/settings` | 🔒 | `privacy.messages`: quién puede escribirte (opcional; sin él, cualquiera) |
| GET · PUT | `/me/items/{itemId}/wishlist-alert` `{enabled, maxPriceCents?, currency?}` | 🔒 | Alerta de la lista de deseos del item ([ADR-095](08-registro-decisiones.md#adr-095)); sin ajustes, `{enabled: true}` |
| PUT · DELETE | `/me/items/{itemId}/release-reminder` | 🔒 | «Avísame cuando salga» ([ADR-178](08-registro-decisiones.md#adr-178)); 422 `item-already-released` si ya ha salido. Con fecha futura, guardar un estado que no sea «pendiente» da 422 `item-not-released` |
| POST | `/me/items/import/preview` `{hobby, csv}` | 🔒 | Lee el CSV y empareja cada fila ([ADR-096](08-registro-decisiones.md#adr-096)) → `{total, matched, doubtful, notFound, invalid, rows: [{line, title, code, match, candidate: {itemId, title, contentType, coverUrl, detail}, data, error}]}`; 400 `csv-empty`, `csv-columns`, `csv-too-long` |
| POST | `/me/items/import` `{rows: [{itemId, data}]}` | 🔒 | Guarda las filas confirmadas (se mezclan con lo que hubiera) → `{saved, errors: [{index, itemId, error}]}` |
| GET | `/me/items/export?hobby=` | 🔒 | El CSV lleva ahora `item_id` como primera columna (se puede volver a importar) |
| GET | `/items?sort=rating` | 🔓 | En un hobby con las reseñas apagadas ordena por título y las tarjetas no llevan nota media ([ADR-092](08-registro-decisiones.md#adr-092)) |

## Visibilidad y personalización (Fase 25) <a id="fase-25"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| PUT | `/me/preferences` `{appearance}` | 🔒 | La apariencia añade `theme`, `buttons`, `fontSize`, `font`, `background`, `listView`, `cardFields`, `contrast`, `colorVision`, `motion` y `hobbyColors` ([ADR-098](08-registro-decisiones.md#adr-098)). Los ausentes valen por defecto; un valor desconocido da 400 `validation` con el campo (`appearance.theme: unknown value`) |
| GET | `/me` | 🔒 | `settings.appearance` siempre completa (con los valores por defecto) |

## Coleccionismo a fondo (Fase 26) <a id="fase-26"></a>

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/items/{id}/editions` | 🔓 | Ediciones del item `[{id, itemId, label, year, language, format, finish, code}]` ([ADR-099](08-registro-decisiones.md#adr-099)) |
| POST | `/items/{id}/editions` `{label, year?, language?, format?, finish?, code?}` | 🔒 | Añade una edición (409 `edition-exists`, 422 `edition-limit`, antispam) |
| PUT · DELETE | `/editions/{id}` | 🔒 | La cambia o la borra quien la creó o el equipo del catálogo (403 si no) |
| PUT · PATCH | `/me/items/{itemId}` | 🔒 | `editionId` (de las del item; 400 si no) y `clearEdition`; la vista añade `editionId` y `editionLabel` |
| GET | `/items/{itemId}/price-history` | 🔓 | `{estimate: {valueCents, currency, basis: SALES\|ASKING, samples}, currency, weeks: [{week, medianCents, samples}]}` ([ADR-100](08-registro-decisiones.md#adr-100)) |
| GET | `/me/items/value?hobby=` | 🔒 | `{valueCents, currency, valuedItems, totalItems, purchaseCents, history: [{day, valueCents}]}` (el histórico, solo sin `hobby`); cuenta ventas, Cardmarket y lo que se pide, en ese orden ([ADR-179](08-registro-decisiones.md#adr-179)); se apunta cada día aunque no se consulte ([ADR-181](08-registro-decisiones.md#adr-181)) |
| GET | `/hobbies/{hobby}/sets?q=&group=&page=&size=` | 🔓 | Sets del hobby: de cartas, series y sets propios públicos, los más nuevos primero ([ADR-116](08-registro-decisiones.md#adr-116)) → `{content: [SetSummaryView], page, size, totalElements, groups: [{code, label}]}`. Con sesión, cada set lleva `owned`, `duplicates` y `follow` |
| GET | `/hobbies/{hobby}/sets/{key}` | 🔓 | Un set: `{set, members: [{item, number, rarity, rarityLabel, quantity, inWishlist}], rarities: [{code, label, total, owned}]}`. Un set propio privado, solo para su dueño (404 para el resto); cada item lleva `facts`, sus valores en los atributos filtrables ([ADR-348](08-registro-decisiones.md#adr-348)) |
| GET | `/me/sets?hobby=&section=` | 🔐 | La sección «Listas»: expansiones y series que sigo o he empezado y todas mis listas, también las vacías; primero los objetivos. Las normales llevan `plain: true` y cuentan solo lo de ese hobby ([ADR-177](08-registro-decisiones.md#adr-177)) |
| PUT | `/me/sets/{key}/follow` | 🔐 | `{goal, goalDue?, alertOnSale}` → `SetSummaryView`. Como mucho 200 (422 `too-many-sets`); `goalDue` no puede ser pasada |
| DELETE | `/me/sets/{key}/follow` | 🔐 | Deja de seguirlo → 204 |
| POST | `/me/sets/{key}/marks` | 🔐 | `{itemIds (1-500), owned}`: los añade a la colección o los quita (solo items del set, si no 400) → `SetSummaryView` |
| POST | `/me/sets/{key}/wishlist` | 🔐 | Pone en la wishlist lo que falta del set → `{added}` |
| GET | `/me/journal?hobby=&section=&itemId=&year=` | 🔒 | Mi diario: `{entries: [{id, item, kind, day, durationMinutes, players, notes, visibility}], sessions, minutes}` (hasta 500, [ADR-102](08-registro-decisiones.md#adr-102)) |
| POST · PUT · DELETE | `/me/journal` · `/me/journal/{id}` | 🔒 | `{itemId, kind, day?, durationMinutes?, players?: [{name, winner}], notes?, visibility?}`; 422 `day-in-future` |
| GET | `/me/goals?year=` · `/users/{username}/goals?year=` | 🔒 · 🔓 | Retos con su progreso: `{year, goals: [{id, year, hobby, hobbyName, label, metric, target, progress, reachedAt}]}`. `label` es el reto con sus palabras; falta en los genéricos |
| GET | `/goal-kinds?hobby=` | 🔒 | Retos que ofrece un hobby: `[{code, metric, name}]` ([ADR-316](08-registro-decisiones.md#adr-316)) |
| POST · PUT · DELETE | `/me/goals` · `/me/goals/{id}` | 🔒 | `{year?, hobby?, metric: FINISHED\|COMPLETED\|ADDED\|SESSIONS\|HOURS\|CUSTOM, kind?, title?, target}` (`kind`, uno de los del hobby; `title`, solo en `CUSTOM`); PUT `{target}`; 409 `goal-exists`, 422 `too-many-goals` |
| PUT | `/me/goals/{id}/count` `{done}` | 🔒 | Por dónde va un reto propio; 422 en los demás |
| GET | `/hobbies/{slug}/releases?month=yyyy-MM` | 🔓 | Lanzamientos del mes (`ItemCardView[]`, hasta 300; [ADR-103](08-registro-decisiones.md#adr-103)) |
| GET | `/users/{username}/year/{year}` | 🔓 | Tu año: `{username, year, collectionShown, hobbies[], added, completed, sessions, minutes, finished[], mostLogged[], reviews, reviewAverage, favorites[], achievements[], goalsReached, goals}`; 404 para años futuros |
| GET | `/me/trades/suggestions?hobby=` | 🔒 | `{offering, wishing, matches: [{user, theyHave[], theyWant[]}]}` (solo mutuas, hasta 50; [ADR-104](08-registro-decisiones.md#adr-104)). `forTrade` se cambia con PUT/PATCH `/me/items/{itemId}` |
| GET · POST | `/me/loans?itemId=` · `/me/loans` | 🔒 | `{lent[], borrowed[]}`; alta `{itemId, borrowerUsername \| borrowerName, lentOn?, dueOn?, remind?, notes?}` (422 `not-in-collection`) |
| POST · DELETE | `/me/loans/{id}/return` · `/me/loans/{id}` | 🔒 | Devuelto (quien prestó o quien lo tiene); borrar (quien prestó) u ocultar (quien lo tiene) |
| POST | `/me/items/import/preview` | 🔒 | Ahora con `format` (AUTO, CSV, GOODREADS, LETTERBOXD, LETTERBOXD_WATCHLIST, BGG, MAL) y `source` en la respuesta ([ADR-105](08-registro-decisiones.md#adr-105)) |
| POST | `/me/items/bulk` | 🔒 | `{itemIds[], action: STATUS\|ADD_TO_LIST\|VISIBILITY\|FOR_TRADE\|FOR_SALE\|ATTRIBUTE\|LANGUAGE\|REMOVE_FROM_COLLECTION\|REMOVE_FROM_WISHLIST\|REMOVE, …}` → `{done, failures: [{itemId, error}]}`. `LANGUAGE` lleva `language` (vacío lo quita) y pone todas las copias en ese idioma; `no-language` si no es una carta |
| GET | `/marketplace/protected-payments` | 🔓 | `{enabled, feePercent, holdDays}`: ahora `enabled: false` ([ADR-106](08-registro-decisiones.md#adr-106)) |
| POST · GET | `/marketplace/transactions/{id}/protected-payment` | 🔒 | Empezar a pagar (409 `protected-payments-disabled` mientras esté desactivado) o ver el pago (204 si no hay) |
| POST | `/shops/{id}/products/{productId}/orders` | 🔒 | Comprar: `{quantity, fulfilment: PICKUP\|SHIPPING, paymentMethod, shipName?, shipAddress?, shipPhone?, message?}`. 422 `shop-no-shipping` o `payment-method`; 409 `out-of-stock` ([ADR-107](08-registro-decisiones.md#adr-107)) |
| POST | `/reservations/{id}/paid` · `/reservations/{id}/ship` · `/reservations/{id}/received` | 🔒 | La tienda marca pagado o enviado (`{tracking?}`); el comprador confirma que llegó |
| GET · PUT | `/shops/{id}/sales` · `/shops/{id}/sales/settings` | 🔓 · 🔒 | Cómo vende la tienda `{paymentMethods[], ships, shippingCents, paymentInstructions}`; las instrucciones solo en la configuración |
| POST · PUT | `/marketplace/listings` · `/shops/{id}/products` | 🔒 | `editionId` opcional; las vistas añaden `editionLabel` |

### Secciones de un hobby (ADR-124)

- `/me/navigation` y `/navigation/public`: cada hobby lleva `sections[{code, label, contentType, attribute}]`, vacío si no se divide.
- Crear una comunidad (`POST /communities`) o una fuente de noticias en un hobby que se divide exige `section` (400 `validation`).
- `section` (código, p. ej. `MAGIC`) filtra en `/me/items`, `/me/items/stats`, `/me/items/value`, `/me/recommendations`, `/me/sets`, `/me/journal`, `/me/items/export`, `/me/items/import/preview` (lo de otra sección: error `wrong-section`), `/items/autocomplete`, `/items/scan/*`, `/communities`, `/news`, `/hobbies/{slug}/releases`, `/marketplace/listings` y sus facetas. En `/items` se usa `attr=game:MAGIC`; en `/hobbies/{slug}/sets`, `group`.

### Ayuda y sugerencias (ADR-122) y avisos de prueba (ADR-123)

| Método | Ruta | Auth | Descripción |
|---|---|---|---|
| POST | `/support/tickets` | 🔒 | `{kind, title, body, context?, imageIds[≤3]}` → `{id}`. 429 `support-limit` a partir de 10 al día. Las capturas, con `POST /files?purpose=SUPPORT` |
| GET | `/me/support/tickets` | 🔒 | Solicitudes propias, las últimas que se movieron primero |
| GET | `/support/ideas?q=&status=&sort=VOTES\|NEWEST` | 🔒 | Ideas ya revisadas; sin `status`, las cerradas van al final |
| GET | `/support/tickets/{id}` | 🔒 | La propia, entera; una idea publicada, sin mensajes ni capturas; el resto, 404 |
| PUT · DELETE | `/support/tickets/{id}/vote` | 🔒 | Votar o quitar el voto (422 `support-closed` si está cerrada) |
| POST | `/support/tickets/{id}/messages` · `/support/tickets/{id}/solve` | 🔒 | Responde su autor (422 `support-closed` si está cerrada, [ADR-225](08-registro-decisiones.md#adr-225)) · «ya está solucionado» (422 `support-kind` en una idea) |
| GET | `/admin/support/tickets?kind=&closed=&q=` · `/admin/support/tickets/{id}` | `support.manage` | Cola (lo que espera al equipo, primero) y detalle con autor y contexto |
| PATCH | `/admin/support/tickets/{id}` | `support.manage` | `{status?, kind?, note?}`; sacar una idea de `NEW` la publica |
| POST | `/admin/support/tickets/{id}/messages` | `support.manage` | Responder como equipo (422 `support-closed` si está cerrada) |
| POST | `/me/devices/test` | 🔒 | Aviso de prueba a los dispositivos propios (10 por hora): `{devices, sent, error?}` |
| GET | `/notifications/push-config` | 🔒 | Añade `mobile`: el servidor puede avisar a la app Android |

### Listas de otras webs (ADR-135)

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/items/import/sources?hobby=` | 🔒 | Webs de las que se puede traer la lista en ese hobby, o en todos sin `hobby`: `[{code, name, hobby}]` |
| GET | `/me/items/import/pending?hobby=&section=` | 🔒 | Tipos de contenido de los que aún tiene sentido ofrecer traer los datos; vacío: no preguntar ([ADR-352](08-registro-decisiones.md#adr-352)) |
| POST | `/me/items/import/dismiss` | 🔒 | `{hobby, section?}`: «Ahora no», en todos los dispositivos |
| POST | `/me/items/import/list-preview` `{hobby, source, username}` | 🔒 | Lee la lista pública y la empareja; no guarda nada. Como `/me/items/import/preview`, con `toAdd` y filas `NEW` con `externalId`. 404 `list-user-not-found` (no existe o es privada), 422 `list-source-disabled`, 429 `list-rate-limited` (20 por hora), 502 `list-source-unavailable` |
| POST | `/me/items/import` | 🔒 | Además: `source`, `toCollection` y, en las filas `NEW`, `externalId` en lugar de `itemId` (hasta 20 por petición; error de fila `list-item-unavailable`) |
| GET | `/admin/member-lists` | `integration.manage` | `[{source, name, hasKey}]` de las webs que piden clave |
| PUT | `/admin/member-lists/{source}` `{apiKey}` | `integration.manage` | Vacía = quitarla. 422 `list-source-key-invalid` si la web no la acepta |

### Steam (ADR-133)

| Método | Ruta | Auth | Descripción |
|---|---|---|---|
| GET | `/me/steam` | 🔒 | `{enabled, linked, name?, profileUrl?, lastSyncAt?, autoAdd, autoStatus, syncing, phase?, phaseDone, phaseTotal, error?, stats?}`; `stats` con los totales y los minutos de los últimos 30 días |
| POST | `/me/steam/link` | 🔒 | `{app}` → `{url}` de Steam. 422 `steam-disabled` sin clave |
| GET | `/auth/steam/callback` | 🔓 | Vuelta de Steam: redirige a `/steam` (o `/auth/app-callback`) con `steamCode` o `steamError` |
| POST | `/me/steam/confirm` | 🔒 | `{code}`; solo quien pidió el enlace. 400 `steam-link-expired`, 409 `steam-already-linked` o `steam-linked-elsewhere` |
| PUT · DELETE | `/me/steam` | 🔒 | `{autoAdd?, autoStatus?}`, solo lo que cambia ([ADR-382](08-registro-decisiones.md#adr-382)) · desvincular (borra horas y logros; la colección se queda) |
| POST | `/me/steam/sync` | 🔒 | Actualizar ahora (202). 429 a partir de 6 por hora |
| GET | `/me/steam/games?q=&filter=ALL\|TO_ADD\|UNPLAYED\|PERFECT\|NOT_FOUND&sort=PLAYTIME\|RECENT\|NAME\|ACHIEVEMENTS&page=&size=` | 🔒 | Juegos, con su ficha del catálogo y si están en la colección |
| POST | `/me/steam/games/add` | 🔒 | `{appIds?, status?, statuses?}` → `{added, failed, error?}`; sin `appIds`, todos los que faltan. `status`, el mismo para todos; `statuses`, por número de Steam; sin ellos, según lo jugado ([ADR-353](08-registro-decisiones.md#adr-353)) |
| GET | `/me/steam/games/{appId}/achievements` | 🔒 | Logros, los conseguidos primero |
| GET | `/me/steam/items/{itemId}` | 🔒 | Lo jugado a un item; 204 si no lo tengo en Steam |
| GET · PUT | `/admin/steam` | `integration.manage` | `{hasApiKey, accounts}` · `{apiKey}` (vacía = quitarla). 422 `steam-key-invalid` si Steam no la acepta |

## Fases posteriores (resumen; se detallan al iniciar cada fase)

| Fase | Recursos |
|---|---|
| Moderation | `/admin/reports`, `/admin/reports/{id}/actions` |

### Puesta en marcha (ADR-110)

| Método | Ruta | Permiso | Qué hace |
|---|---|---|---|
| GET | `/api/v1/admin/setup/checks` | `admin.access` (y el permiso de cada comprobación) | Lo que le falta a la instalación: `key`, `level` (`REQUIRED`/`RECOMMENDED`/`OPTIONAL`), `done`, `route`, ordenado por nivel |
| GET | `/api/v1/admin/setup/catalog` | `integration.manage` | Fuentes del catálogo de los hobbies activos: estado (`READY`, `NEEDS_CREDENTIALS`, `IMPORTING`, `UNAVAILABLE`), importados y última importación |
| POST | `/api/v1/admin/setup/test-email` | `config.read` | Correo de prueba a la propia cuenta (5 por hora; ADR-112). Devuelve `{to, sent, error}`: `error` es el motivo del servidor de correo si no salió |
| POST | `/api/v1/admin/setup/catalog/load` | `integration.manage` | Carga inicial: `{perSource, onlyActive}` (1–1000, 200 por defecto). Activa las fuentes listas (salvo con `onlyActive`) y lanza una importación `FULL` en cada una. 202 con el resultado por fuente (`STARTED`, `ALREADY_RUNNING`, `NEEDS_CREDENTIALS`, `FAILED`) |

## 0.28.1 · Todo por hobby ([ADR-192](08-registro-decisiones.md#adr-192))

Los recuentos por hobby devuelven `[{hobby?, count}]`; sin `hobby`, lo que no es de ninguno.

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/admin/items/duplicates?hobby=&section=…` | 🛡️ | Ahora `{pairs, total, pending}`; `pending`, items aún sin comparar |
| GET | `/admin/items`, `/admin/items/pending`, `/admin/items/incomplete` (y `/counts`) | 🛡️ | Admiten `section`; `none`, las cartas sin juego |
| GET | `/admin/items/pending/counts` | 🛡️ `content.item.moderate` | Propuestas por hobby y sección |
| GET | `/admin/reports?hobby=` · `/admin/reports/counts` | 🛡️ `moderation.report.manage` | Reportes de un hobby (o `general`) y cuántos hay de cada uno |
| GET | `/me/feed?hobby=` · `/me/feed/hobbies` | 🔐 | Actividad de un hobby (o `general`) y cuánta hay de cada uno |
| GET | `/me/proposals?hobby=` · `/me/proposals/hobbies` | 🔐 | Propuestas de un hobby y cuántas hay de cada uno |
| GET | `/items/search-hobbies?q=` | 🔐 | En qué hobbies hay resultados, primero el del mejor |
| GET | `/search?hobby=` | 🔐 | Los items, solo de ese hobby; personas, tiendas, comunidades y temas no cambian |

## 0.28.2 · Entre varios y gastos ([ADR-193](08-registro-decisiones.md#adr-193), [ADR-194](08-registro-decisiones.md#adr-194))

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/money?hobby=&period=WEEK\|MONTH\|YEAR&at=` | 🔐 `stats.advanced` | Gasto del periodo y su comparación, valor, barras, gasto por hobby, compras y lo que sube y baja |
| POST | `/marketplace/listings/{id}/offers` y `/marketplace/offers/{id}/counter` | 🔐 | Admiten `quantity`; 422 `not-enough-units` si no quedan tantas |
| POST | `/marketplace/transactions/{id}/ship-mine` | 🔐 comprador | En un intercambio, lo mío ya va de camino |
| GET · POST · DELETE | `/me/shop-invitations`, `/{shopId}/accept`, `/{shopId}` | 🔐 | Invitaciones a equipos de tiendas: verlas, aceptar, rechazar |
| GET | `/items/{itemId}/sets` | 🔐 | Expansiones y series del catálogo en las que está un item (`key`, `name`) |
| GET | `/admin/item-proposers?ids=` | 🛡️ | Quién propuso cada item |
| GET | `/admin/items/incomplete/by-hobby` · `/admin/items/duplicates/by-hobby` | 🛡️ | Cuántos hay de cada hobby y sección |

La gente con gustos parecidos, lo que se tiene en común con alguien y las amistades que tienen un item están en `PeopleController` (Collection). Cancelar una reserva admite un motivo, que recibe el cliente.

## 0.28.3 · Compras y ventas ([ADR-197](08-registro-decisiones.md#adr-197)) y botones rápidos ([ADR-198](08-registro-decisiones.md#adr-198))

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/ledger/lots?sold=&hobby=&q=&year=&unlinked=&page=&size=` | 🔐 | Mis apuntes. Los importes son del lote entero. `unlinked`, solo lo que no está en el catálogo; `match`, lo que hay ya con ese nombre |
| GET | `/me/ledger/stats?hobby=&year=&currency=` | 🔐 | Ganado o perdido, comprado, vendido, sin vender, por meses, y lo que más ha cambiado, sin vender (`openMoves`) y vendido (`soldMoves`) |
| POST · PUT · DELETE | `/me/ledger/lots`, `/me/ledger/lots/{id}` | 🔐 | Apuntar, corregir o borrar. Sin fecha de compra, hoy. 400 `ledger-date` y `ledger-date-order` |
| POST | `/me/ledger/lots/{id}/sell` · `/reopen` | 🔐 | Vender (todo o parte) y deshacer la venta. 409 `ledger-sold` |
| GET · POST | `/me/ledger/from-collection?hobby=&estimated=` | 🔐 | Cuánto hay por traer (`{paid, estimated}`) y traerlo: `{added}`. Con `estimated`, también lo que no tiene precio de compra, con lo que vale hoy ([ADR-324](08-registro-decisiones.md#adr-324)) |
| — | `/shops/{shopId}/ledger/…` | 🔐 equipo | Lo mismo para una tienda, sin `from-collection`. Cambiar algo, solo el dueño y los encargados |

`GET /me/items/ids` añade `quantities: {id: copias}`, solo de lo que se tiene repetido.

## 0.28.4 · Balance, paneles de otros y rendimiento ([ADR-199](08-registro-decisiones.md#adr-199) a [ADR-202](08-registro-decisiones.md#adr-202))

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/ledger/report?from=&to=&hobby=&currency=` | 🔐 | Balance de esos días (sin fechas, hoy) con sus movimientos, hasta 1.000. 400 `ledger-date-order` |
| GET | `/shops/{shopId}/ledger/report` | 🔐 equipo | Lo mismo para una tienda |
| GET | `/shared-dashboards?hobby=&owner=&sort=` | 🔐 | Paneles públicos de otras personas, hasta 30; `sort`: `RATING` (de serie) o `RECENT`; `owner`: usuario ([ADR-262](08-registro-decisiones.md#adr-262)) |
| GET | `/shared-dashboards/owners?hobby=` | 🔐 | Quién tiene paneles públicos, y cuántos |
| PUT · DELETE | `/dashboards/{id}/rating` | 🔐 | Valorar un panel público ajeno (`{stars}`, 1–5) o quitar la valoración; devuelve la media |
| GET | `/admin/performance` | `audit.read` | Tiempos de cada dirección, conexiones y avisos internos sin entregar |

`POST /me/dashboards` admite `copyOf`, el id de un panel público. Si ya se tiene una copia, devuelve esa ([ADR-263](08-registro-decisiones.md#adr-263)); `myCopy` la dice en `/dashboards/{id}` y `/shared-dashboards`. Los datos de un bloque admiten `mine=true`: el panel ajeno con lo de quien mira ([ADR-264](08-registro-decisiones.md#adr-264)).

## 0.28.7 · Cartas escaneadas ([ADR-214](08-registro-decisiones.md#adr-214))

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/me/scans` `{id, itemId, alternatives, language, condition, sure}` | 🔐 | Añade una copia a la colección y la deja por revisar. Sin `itemId`, solo guarda las alternativas. Repetir el `id` no añade otra. 422 `too-many-scans` a partir de 3.000 |
| GET | `/me/scans?hobby=&section=` · `/me/scans/count` | 🔐 | Las que faltan por revisar, o cuántas |
| PATCH | `/me/scans` `{ids, itemId, language, condition}` | 🔐 | Corrige esas copias; `itemId`, de una en una |
| POST | `/me/scans/reviewed` `{ids}` o `{itemId}` | 🔐 | Ya están bien. Las que faltan por elegir se quedan |
| DELETE | `/me/scans/{id}` | 🔐 | Quita esa copia de la colección |

`GET /me/items/ids` lleva además `toReview`.

## 0.28.6 · Sin rutas nuevas

- `hiddenBlocks` admite `QUEUE` y `GENRES` ([ADR-209](08-registro-decisiones.md#adr-209)).
- En `rest.attributes` de una fuente, `=VALOR` es un valor fijo ([ADR-211](08-registro-decisiones.md#adr-211)).
- Crear a la vez algo que ya existe responde 409 `version-conflict`, no 500 ([ADR-212](08-registro-decisiones.md#adr-212)).

## 0.28.5 · Intercambios, compras conjuntas y precio por idioma ([ADR-203](08-registro-decisiones.md#adr-203) a [ADR-208](08-registro-decisiones.md#adr-208))

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/ledger/trades` | 🔐 | Mis intercambios, con la diferencia de ese día y la de hoy |
| POST · PUT · DELETE | `/me/ledger/trades`, `/me/ledger/trades/{id}` | 🔐 | Apuntar, corregir o borrar. Un lado puede ser solo dinero (ADR-276). 400 `ledger-trade-sides` si le falta todo |
| GET | `/me/ledger/trades/stats` | 🔐 | Totales de los intercambios |
| GET | `/me/ledger/trades/{id}/history` | 🔐 | Lo que ha valido cada lado, por días |
| POST | `/me/ledger/purchases` | 🔐 | Varias cosas compradas de una vez, ya repartidas |
| POST | `/me/ledger/sales` | 🔐 | Vende a la vez varias cosas de mi colección, que salen de ella (ADR-232): `{lines: [{itemId, quantity, sellCents, language}], soldOn, currency}`. Todo o nada; 422 `not-in-collection` si no tengo tantas |
| GET | `/me/ledger/quotes` | 🔐 | Lo que vale hoy cada carta, en mi moneda y en su idioma |
| POST | `/me/ledger/link` · `/shops/{shopId}/ledger/link` | 🔐 | `{title, hobby?, itemId, updateCollection?}` → `{linked, hobby}`. Relaciona con el item todo lo registrado con ese nombre sin estar en el catálogo; 404 si no hay nada ([ADR-355](08-registro-decisiones.md#adr-355)) |
| — | `/shops/{shopId}/ledger/trades…`, `/purchases` | 🔐 equipo | Lo mismo para una tienda |
| GET · PUT | `/me/items/{itemId}/language-prices[/{language}]` | 🔐 | Precio de una carta por idioma, con `origin` (`MINE`, `SHARED`, `ESTIMATED`) y `basedOn` ([ADR-223](08-registro-decisiones.md#adr-223)); sin importe, se quita el propio |
| GET · PUT | `/me/record-preferences` | 🔐 | Lo que sale ya puesto al apuntar |

`GET /me/ledger/lots` admite `purchase`. Errores nuevos: 429 `login-locked` y `rate-limited` (con `Retry-After`) en cualquier dirección, y 413 `image-too-large` al subir una imagen.

## 0.28.12

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| PUT | `/admin/hobbies/{id}/visibility` `{visibility}` | 🛡️ `config.write` | Si se ofrece en los menús ([ADR-237](08-registro-decisiones.md#adr-237)) |
| GET | `/me/navigation` · `/hobbies` | — | Cada hobby lleva `hidden` |
| GET | `/admin/items/duplicates` | 🛡️ | Cada pareja lleva `same` y `different`, ya traducidos ([ADR-235](08-registro-decisiones.md#adr-235)) |

## 0.28.12 a 0.28.15

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/items?releasedFrom=&releasedTo=` | 🔐 | Por fecha de salida ([ADR-242](08-registro-decisiones.md#adr-242)) |
| GET · POST | `/me/hobbies/{hobby}/calendar` (`month=yyyy-MM`, `section`) | 🔐 | Mis apuntes del calendario ([ADR-244](08-registro-decisiones.md#adr-244)) |
| PUT · DELETE | `/me/hobbies/{hobby}/calendar/{id}` | 🔐 | Cambiar o borrar un apunte |
| GET | `/me/hobbies/{hobby}/calendar/reminders` (`section`) | 🔐 | Lo que espero con la campanita, por fecha ([ADR-301](08-registro-decisiones.md#adr-301)) |
| GET · POST | `/me/items/{itemId}/copies` | 🔐 | Fichas de mis copias ([ADR-248](08-registro-decisiones.md#adr-248)). 422 `not-in-collection`, `all-copies-detailed`, `invalid-photo` |
| PUT · DELETE | `/me/items/{itemId}/copies/{id}` | 🔐 | Cambiar o borrar una ficha |
| GET | `/me/items?location=` | 🔐 | Lo guardado en un sitio; `NONE`, sin sitio ([ADR-249](08-registro-decisiones.md#adr-249)) |
| PUT | `/me/items/locations` `{from, to}` | 🔐 | Cambiar el nombre de un sitio |
| GET · POST | `/me/decks?hobby=&section=` | 🔐 | Mis mazos ([ADR-250](08-registro-decisiones.md#adr-250)). `too-many-decks`, `not-a-card-game` |
| GET · PUT · DELETE | `/me/decks/{id}` | 🔐 | Un mazo, con lo que tengo, lo que falta y lo que cuesta |
| PUT | `/me/decks/{id}/cards` `{itemId, zone, quantity}` | 🔐 | Pone una carta; 0 la quita. `deck-too-big`, `other-game` |
| POST | `/me/decks/{id}/import` `{text}` | 🔐 | Pega una lista; devuelve lo que no se encuentra |
| POST | `/me/decks/{id}/wish` | 🔐 | Lo que falta, a la wishlist |

`UserItemRequest.location`: ausente no cambia nada y vacío lo quita. La edición en bloque admite `LOCATION`. Los paneles llevan `part` ([ADR-245](08-registro-decisiones.md#adr-245)).

## 0.28.16

- `GET /dashboards/{id}/widgets/{widgetId}/data` y `GET /me/money` admiten `part`, y el primero también `hobby` ([ADR-256](08-registro-decisiones.md#adr-256)).

## 0.30.0

| Método | Ruta | | |
|---|---|---|---|
| GET | `/me/ledger/hobbies?trades=` · `/shops/{shopId}/ledger/hobbies` | 🔐 | Cuántas compras (o intercambios) hay de cada hobby; con 0, los hobbies de los que solo se tiene algo en la colección |

- Los apuntes llevan `language`, `buyValueCents` y `sellValueCents`; al apuntar, `valueCents` es lo que vale si no se sabe. `stats` y `report` suman `soldPricedCents`/`soldValueCents` y `boughtPricedCents`/`boughtValueCents`, y los intercambios `paidCents`/`gotCents` ([ADR-295](08-registro-decisiones.md#adr-295)).
- `hobby=general`, lo que no es de ninguno, en `/me/ledger/…`, `/communities`, `/topics/recent`, `/shared-dashboards` y sus autores ([ADR-297](08-registro-decisiones.md#adr-297)).
- `GET /users/{username}/stats` y `/users/{username}/year/{year}` admiten `hobby`: las cifras son de ese, y `hobbies` sigue diciendo en cuáles hay algo.

## Sorteos ([ADR-323](08-registro-decisiones.md#adr-323))

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/raffles` | 🔐 | Los que son para mí, abiertos o terminados hace poco, con sus ganadores |
| GET | `/raffles/popup` | 🔐 | Lista con el que toca enseñar en la ventana de entrada, o vacía |
| POST | `/raffles/{id}/seen` | 🔐 | La ventana ya se ha visto |
| PUT · DELETE | `/raffles/{id}/entry` | 🔐 | Participar y dejar de participar, mientras esté abierto |
| GET · POST | `/raffles/hosted?shop=` | 🔐 | Los que organizo yo o, con `shop` (slug), esa tienda; `blocked` dice por qué no puede (`NOT_VERIFIED`, `NOT_ENABLED`, `NOT_EDITOR`). Mismo cuerpo que en administración, sin `segments`, `popup` ni `autoDraw` |
| PUT · DELETE | `/raffles/hosted/{id}` | 🔐 quien lo organiza | Con gente apuntada no se puede empeorar (409 `raffle-started`) |
| GET · POST · PUT · DELETE | `/admin/raffles` · `/admin/raffles/{id}` | 🛡️ `notification.broadcast` | `{title, text, terms, imageId, link, access, people, segments, startsAt, endsAt, prizes, popup, autoDraw, published}` |
| POST | `/admin/raffles/{id}/draw` | 🛡️ `notification.broadcast` | Saca los ganadores: solo una vez y ya terminado |

### 0.32.0

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| PUT · DELETE | `/me/recommendations/{itemId}/dismissed` | 🔐 | «No me interesa» y deshacerlo (204; [ADR-328](08-registro-decisiones.md#adr-328)) |
| GET | `/me/discover-lists?hobby=&section=&page=&size=` | 🔐 | Listas públicas de otras personas, las más guardadas primero ([ADR-330](08-registro-decisiones.md#adr-330)) |
| PUT | `/marketplace/transactions/{id}/shipment` | 🔐 quien envía | `{carrier?, tracking?, photoFileIds?}`; vacío, lo quita. 422 si no envía nada o la transacción está cerrada ([ADR-331](08-registro-decisiones.md#adr-331)) |

- `TransactionView` y `DisputeView` llevan `shipments`; la primera, también `canEditShipment`.
- `/me/record-preferences` lleva `keepWished`. Las secciones del menú llevan `otherTypes` ([ADR-332](08-registro-decisiones.md#adr-332)).

### 0.33.0

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/items/next?hobby=&section=&not=` | 🔐 | Algo pendiente o en pausa que ya se puede empezar; 204 si no hay ([ADR-336](08-registro-decisiones.md#adr-336)) |
| GET | `/me/items/inventory?hobby=&section=` | 🔐 ⭐ `collection.export_csv` | Datos del inventario: `{currency, valueCents, copies, unvalued, lines[]}`, lo más valioso primero ([ADR-339](08-registro-decisiones.md#adr-339)) |
| POST | `/marketplace/listings/batch` | 🔐 ⭐ `marketplace.sell` | `{listings[]}` (1 a 50) → `{created[], failures: [{itemId, error}]}` ([ADR-338](08-registro-decisiones.md#adr-338)) |
| GET | `/me/inbox/search?q=` | 🔐 | Mensajes propios con ese texto (2 a 100 letras), como hilos de la bandeja ([ADR-341](08-registro-decisiones.md#adr-341)) |
| GET · POST · DELETE | `/me/calendar-feed` | 🔐 | `{active, createdAt, readAt}`; crear o cambiar el enlace (`{path}`, solo esta vez); quitarlo ([ADR-340](08-registro-decisiones.md#adr-340)) |
| GET | `/calendar/{token}.ics` | 🔓 con el enlace | El calendario; 404 si el enlace ya no vale, 429 con más de 120 lecturas por hora |

- El aviso `WISHLIST_AVAILABLE` admite `kind` `MARKET_PRICE` ([ADR-337](08-registro-decisiones.md#adr-337)).

### 0.36.0

- Los bloques de un dashboard ya no llevan `x, y, w, h`, ni el catálogo de widgets sus tamaños. Si llegan en una petición, se ignoran ([ADR-370](08-registro-decisiones.md#adr-370)).
- `POST /me/scan-camera/stream/film/quality?lines=` 🔐: con cuánta resolución se quiere ver la cámara cuando va por el servidor: 0 (automática), 360, 720 o 1080; 204 ([ADR-371](08-registro-decisiones.md#adr-371)).

### 0.35.6

- `POST /me/scan-camera/report` (`{from: phone|computer, text}`): cómo le va a cada dispositivo; una línea en el registro del servidor, sin decir de quién ([ADR-368](08-registro-decisiones.md#adr-368)).

### 0.35.3

- `GET /me/scan-camera/stream/film`: el vídeo según llega del móvil (`application/octet-stream`; formato en `camera-film.ts`). `POST /me/scan-camera/stream/film?film=&n=&key=`: un trozo, de hasta 400 kB; devuelve `{watching, calls, film, key}`, igual que `PUT /me/scan-camera/stream` ([ADR-366](08-registro-decisiones.md#adr-366)).
- `GET /me/scan-camera/stream` acepta `visit`, `hobby` y `section`: la pantalla de escanear que espera la cámara. `GET /me/scan-camera` devuelve `{watching, visit}` ([ADR-364](08-registro-decisiones.md#adr-364)).

### 0.35.2

- La cámara del móvil, en vídeo ([ADR-362](08-registro-decisiones.md#adr-362)); fuera del cliente generado:
  - `POST /me/scan-camera/stream/call` (`{id, sdp}`): el ordenador pide el vídeo y espera la respuesta del móvil hasta 15 s; si no llega, 204.
  - `POST /me/scan-camera/answer` (`{id, sdp}`): el móvil contesta.
  - `PUT /me/scan-camera/stream` devuelve además `calls`: quién pide el vídeo.
- `POST /me/scans` acepta `read` (lo leído en la carta, hasta 120 caracteres) y `CardScanView` lo devuelve. Sus `alternatives` son ahora `CardOptionView`: además de título, edición, portada y precio, `rarity`, `cardType` y `artist` ([ADR-361](08-registro-decisiones.md#adr-361)).

### 0.35.1

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/scan-camera` | 🔐 | `{watching}`: si alguien mira la cámara del móvil ([ADR-359](08-registro-decisiones.md#adr-359)) |
| GET | `/me/scan-camera/stream?seen=` | 🔐 | La siguiente imagen (JPEG, su número en `X-Frame`); espera hasta 15 s y, si no llega, 204 |
| PUT | `/me/scan-camera/stream` | 🔐 | Una imagen JPEG de hasta 200 kB; devuelve `{watching}` |

- No están en el cliente generado. `/me/notifications/stream` gana el evento `camera`: alguien ha empezado a mirar.
- `/system/settings` lleva además `webUrl`.

### 0.35.0

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| GET | `/me/scan-sessions?hobby=&section=&page=` | 🔐 | Tandas escaneadas, la última primero, de 20 en 20: `{content, hasMore}` ([ADR-357](08-registro-decisiones.md#adr-357)) |
| GET | `/me/scan-sessions/{id}` | 🔐 | `{session, cards[]}`, con lo que valía y vale cada carta, en euros; `pending`: sigue por revisar; `sure`: es esa misma impresión ([ADR-377](08-registro-decisiones.md#adr-377)) |
| PUT | `/me/scan-sessions/{id}` `{name, costCents}` | 🔐 | Nombre y lo que costaron los sobres |
| DELETE | `/me/scan-sessions/{id}` | 🔐 | La quita del historial; la colección no cambia |

- `POST /me/scans` admite `session` `{id, section, pack}`: en qué tanda entra. Sin `pack`, son cartas sueltas.

### 0.39.0

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| PUT | `/admin/sets/{key}/items` `{itemIds, included}` | `content.item.write` | Añade a una expansión o serie, o quita de ella ([ADR-379](08-registro-decisiones.md#adr-379)). 400 si son de otro tipo o juego; 422 `set-empty` si no quedaría ninguna de las suyas |
| GET | `/admin/sets/{key}/removed` | `content.item.write` | Lo quitado, para devolverlo |
| GET | `/me/ledger/worth?hobby=&currency=` | 🔐 | Lo pagado y lo que valía cada día lo que estaba sin vender: `[{day, paidCents, valueCents}]`, hasta un año ([ADR-380](08-registro-decisiones.md#adr-380)). También en las cuentas de una tienda |

- `GET /hobbies/{hobby}/sets/{key}`: cada carta dice si la ha añadido la administración (`added`).

### 0.40.0

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| PUT | `/admin/hobbies/order` `{ids}` | 🛡️ `config.write` | El orden de los hobbies, con la lista entera ([ADR-381](08-registro-decisiones.md#adr-381)) |
| PUT | `/admin/hobbies/{id}/menu/order` `{ids}` | 🛡️ `config.write` | El orden de las entradas del menú de ese hobby; no toca lo demás que tenga cambiado |
