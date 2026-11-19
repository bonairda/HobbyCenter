# 06 · Navegación y pantallas

## Principios de navegación

- El menú **no está en código**: lo devuelve `GET /me/navigation` (o `/navigation/public`) a partir de `menu_items` filtrados por hobbies del usuario, módulos activos, permisos y entitlements ([03 · Navigation](03-dominios-ddd.md#navigation)).
- Los componentes de pantalla **sí** están en código; los menús solo apuntan a rutas existentes. Las rutas por hobby son genéricas (`/h/:hobby/...`) y se pintan con el schema del ContentType, así un hobby nuevo no necesita pantallas nuevas.
- **Selector de hobby** global: cambia el contexto (`/h/:hobby`) y el menú lateral.
- Layout responsive:
  - **Escritorio**: barra superior (logo, buscador global, selector de hobby, notificaciones, avatar) + menú lateral contextual.
  - **Móvil**: barra superior compacta + **barra inferior** de 5 accesos (Inicio, Buscar, Añadir, Colección, Perfil) + menú lateral en *drawer*.
- Guards de Angular: `authGuard`, `permissionGuard(code)`, `entitlementGuard(feature)` (redirige a pantalla de *upgrade*), `moduleGuard(module)` (404 si el hobby no tiene el módulo).

## Mapa de rutas

### Público
| Ruta | Pantalla | Fase |
|---|---|---|
| `/` | Landing (visitante) / redirección a `/home` (autenticado) | 1 |
| `/login`, `/register`, `/verify-email`, `/forgot-password`, `/reset-password` | Autenticación | 2 |
| `/explore` | Explorar hobbies (tarjetas con icono y color) | 3 ✅ |
| `/u/:username` | Perfil público: cabecera y pestañas colección, wishlist y listas (cada una respeta la privacidad; actividad en la Fase 8) | 5 (actividad: 8) |
| `/lists/:id` | Lista (pública, o privada para su dueño, que la edita, reordena arrastrando y borra) | 5 |
| `/d/:id` | Dashboard público | 6 |
| `/legal/privacy`, `/legal/terms`, `/legal/cookies` | Textos legales (borradores pendientes de revisión legal) | 2 |
| `/forbidden`, `/upgrade?feature=` | Sin permiso / función no incluida en el plan | 2 |

### Usuario autenticado
| Ruta | Pantalla | Fase |
|---|---|---|
| `/home` | Dashboard por defecto del usuario | 6 (antes: resumen simple) |
| `/onboarding` | 3 pasos: hobbies que sigo, privacidad, primer item. Se ofrece desde el inicio mientras no sigas ningún hobby | 5 |
| `/search?q=` | Búsqueda global de items (usuarios: Fase 8). En escritorio, buscador con sugerencias en la barra superior | 4 |
| `/h/:hobby` | Inicio del hobby. Fase 3: cabecera con color/icono, tipos de contenido y módulos. Fase 5: resumen de mi colección | 3 / 5 |
| `/h/:hobby/catalog` | Catálogo con filtros generados del schema | 4 |
| `/h/:hobby/catalog/:type` | Catálogo filtrado por content type | 4 |
| `/h/:hobby/items/:id` | Detalle de item (atributos, relaciones, acciones: colección/wishlist/tracking/lista) | 4 |
| `/h/:hobby/items/new` | Proponer item (formulario dinámico; con `content.item.write`, crear publicado). `?type=` preselecciona el tipo | 4 |
| `/h/:hobby/items/:id/edit` | Editar item (autor si no publicado, moderación, administración) | 4 |
| `/proposals` | Mis propuestas y su estado de revisión | 4 |
| `/h/:hobby/collection` | Mi colección: totales (items, unidades, valor, con seguimiento), búsqueda, filtro por estado, orden, export CSV | 5 |
| `/h/:hobby/wishlist` | Mi wishlist (prioridad) | 5 |
| `/h/:hobby/tracking` | Mi seguimiento: kanban por estado, se cambia arrastrando | 5 |
| `/lists` | Mis listas (crear; la edición está en `/lists/:id`) | 5 |
| `/dashboards`, `/dashboards/:id` | Mis dashboards (editor arrastrar y soltar) | 6 |
| `/feed` | Feed de actividad | 8 |
| `/friends` | Amigos, solicitudes, seguidos/seguidores | 8 |
| `/notifications` | Notificaciones | 8 |
| `/h/:hobby/community`, `/c/:slug`, `/c/:slug/f/:forumId`, `/c/:slug/t/:topicId` | Comunidades y foros | 10 |
| `/h/:hobby/news` | Noticias | 11 |
| `/marketplace`, `/marketplace/:listingId`, `/marketplace/sell`, `/marketplace/transactions` | Marketplace | 15 |
| `/premium` | Planes y *upgrade* | 14 |
| `/settings/profile`, `/settings/account`, `/settings/privacy`, `/settings/appearance`, `/settings/data` | Ajustes (data = export y borrado RGPD). `notifications` y `subscription` llegan en sus fases | 2 (se amplía por fase) |

### Administración (`/admin`, requiere rol admin)
| Ruta | Pantalla | Fase |
|---|---|---|
| `/admin` | Panel resumen | 3 |
| `/admin/hobbies`, `/admin/hobbies/:id` | Hobbies: datos, módulos (toggle + config), content types | 3 |
| `/admin/content-types/:id/schema` | **Editor de schema**: atributos (tipo, obligatorio, opciones, validación), vista previa del formulario, publicar versión | 3 |
| `/admin/categories`, `/admin/tags` | Taxonomías | 3 |
| `/admin/navigation` | Editor de menús con condiciones | 3 |
| `/admin/widgets`, `/admin/themes` | Widgets y temas | 6 |
| `/admin/items`, `/admin/items/pending` | Catálogo (tabla con filtros por hobby, estado y texto) y cola de revisión (publicar, rechazar con motivo, fusionar con un duplicado) | 4 |
| `/admin/integrations` | Integraciones y jobs de importación | 7 |
| `/admin/users` | Usuarios: búsqueda, filtro por estado, diálogo con estado, roles y funciones (concesiones) | 2 |
| `/admin/plans` | Planes y features | 2 (solo lectura) / 14 |
| `/admin/reports` | Reportes abiertos y cerrados: enlace al objetivo, resolver o descartar con nota | 5 |
| `/admin/settings` | Ajustes de sistema | 3 |

## Menú por defecto (seed)

```
MAIN (visitante):     Explorar · Iniciar sesión · Registro
MAIN (autenticado):   Inicio · Buscar · [Selector de hobby] · Notificaciones* · Perfil
HOBBY (/h/:hobby):    Inicio del hobby · Catálogo · Mi colección[COLLECTION] · Wishlist[WISHLIST]
                      · Seguimiento[TRACKING] · Comunidad[COMMUNITY]* · Noticias[NEWS]* · Mercado[MARKETPLACE]*
USER (avatar):        Mi perfil · Mis listas[LISTS] · Dashboards · Ajustes · Premium* · Cerrar sesión
ADMIN:                según permisos config.* / content.* / admin.*
```
`[MÓDULO]` = visible solo si el hobby tiene el módulo activo. `*` = aparece en la fase correspondiente.

## Pantallas clave del MVP (descripción funcional)

1. **Detalle de item** — cabecera con portada, título, atributos principales; bloque de acciones del usuario (añadir a colección con cantidad/condición/precio/fecha/puntuación/notas, wishlist con prioridad, selector de estado de seguimiento con progreso, añadir a listas), cada acción visible solo si el hobby tiene su módulo; ficha completa, relaciones y botón «Reportar»; (más adelante) reseñas.
2. **Catálogo** — barra de búsqueda, filtros laterales generados de los atributos `filterable` del schema, ordenación, vista grid/lista, scroll infinito.
3. **Mi colección** — misma rejilla con filtros + totales (nº items, valor estimado), acciones masivas, export CSV.
4. **Seguimiento** — vista kanban por estados configurados y vista lista; cambio de estado arrastrando.
5. **Editor de schema (admin)** — lista ordenable de atributos, panel de propiedades, vista previa en vivo del formulario resultante, aviso de versión al publicar.
6. **Dashboard** — rejilla (Angular CDK drag & drop / gridstack) con widgets del catálogo `widget_definitions`; modo edición/visualización.
7. **Onboarding** — 3 pasos: hobbies → privacidad → primer item (búsqueda rápida).

Los wireframes se añadirán en `Documentacion/pantallas/` al iniciar la fase de cada pantalla.
