# 01 · Revisión del documento de arquitectura v3

Fuente revisada: [`HobbyHub_Arquitectura_Empresarial_v3.docx.txt`](HobbyHub_Arquitectura_Empresarial_v3.docx.txt) (se conserva como histórico, **no se edita**).

Este documento lista lo que faltaba o parecía incorrecto en la v3 y cómo se ha resuelto. Cada resolución remite al documento donde queda definida.

## Huecos (falta por definir)

| # | Hueco | Resolución | Dónde |
|---|-------|-----------|-------|
| H1 | No hay stack de backend ni base de datos | Java 21 + Spring Boot 4, PostgreSQL 16 | [ADR-001](08-registro-decisiones.md#adr-001), [ADR-016](08-registro-decisiones.md#adr-016), [ADR-003](08-registro-decisiones.md#adr-003) |
| H2 | No se define estilo de arquitectura | Monolito modular con Spring Modulith | [ADR-002](08-registro-decisiones.md#adr-002), [02](02-arquitectura.md) |
| H3 | Modelo de datos: solo lista de tablas, sin columnas, claves ni relaciones | Modelo completo | [04](04-modelo-datos.md) |
| H4 | Dominios DDD sin agregados, invariantes ni eventos | Bounded contexts completos | [03](03-dominios-ddd.md) |
| H5 | APIs REST sin definir | Convenciones + catálogo de endpoints | [05](05-api-rest.md) |
| H6 | Navegación y pantallas sin definir | Mapa de rutas y pantallas | [06](06-navegacion-y-pantallas.md) |
| H7 | No existe MVP: el primer valor llega en Fase 10+ | MVP = usuarios + config + contenido + colección + hobby piloto | [ADR-005](08-registro-decisiones.md#adr-005), [07](07-plan-por-fases.md) |
| H8 | ¿Quién crea los Items? (catálogo global vs. usuario) | Catálogo global curado + items propuestos por usuarios con moderación | [03](03-dominios-ddd.md#content) |
| H9 | Sin internacionalización del contenido configurable (nombres de hobbies, etiquetas de atributos) | Campos `*_i18n` JSONB con claves por idioma (`es`, `en`) | [ADR-007](08-registro-decisiones.md#adr-007) |
| H10 | Sin RGPD: exportación y borrado de cuenta | Endpoints de export y borrado con anonimización | [05](05-api-rest.md#identity) |
| H11 | Sin moderación ni reportes | Contexto Moderation (`reports`, `moderation_actions`) | [03](03-dominios-ddd.md), [04](04-modelo-datos.md) |
| H12 | Sin búsqueda | PostgreSQL Full Text Search + `pg_trgm` al inicio; motor dedicado solo si hace falta | [ADR-008](08-registro-decisiones.md#adr-008) |
| H13 | Almacenamiento de ficheros (`files`) sin proveedor | Almacenamiento compatible S3 (SeaweedFS en local) | [ADR-009](08-registro-decisiones.md#adr-009), [ADR-018](08-registro-decisiones.md#adr-018) |
| H14 | Integraciones (`integrations`) sin fuentes concretas | IGDB (Gaming) para el piloto; AniList, Scryfall, Rebrickable, Open Library, TMDB después | [07](07-plan-por-fases.md) |
| H15 | Pagos del marketplace y del premium sin definir | Stripe Billing para Premium; Marketplace v1 sin pagos en plataforma | [ADR-011](08-registro-decisiones.md#adr-011) |
| H16 | No hay entidad Dashboard (solo widgets y plantillas) | Tabla `dashboards`; un usuario puede tener varios | [04](04-modelo-datos.md#dashboard) |
| H17 | Falta membresía de comunidades | `community_members` con rol | [04](04-modelo-datos.md#community) |

## Inconsistencias (parece estar mal)

| # | Problema en v3 | Corrección |
|---|----------------|-----------|
| I1 | `subscriptions`, `features` y `user_subscriptions` mezclan *plan* y *suscripción del usuario*. Además el Premium Engine dice validar por *Entitlements*, pero no hay tabla de entitlements. | `plans`, `features`, `plan_features`, `user_subscriptions`, `user_entitlements`. El código **solo** consulta entitlements. |
| I2 | `item_attributes` (EAV) es costoso de consultar y validar | Atributos en `items.attributes` JSONB validados contra `attribute_definitions` ([ADR-004](08-registro-decisiones.md#adr-004)). |
| I3 | Solapamiento entre `user_items`, `user_lists`, módulo Collection, Wishlist y Tracking | `user_items` = relación usuario↔item con estado por módulo (colección, wishlist, tracking). `user_lists` = listas personalizadas libres. |
| I4 | Dos sistemas de comentarios (`activity_comments` y `comments`) sin relación | Se mantienen separados a propósito: `activity_comments` (feed) y `posts` (foros). La tabla genérica `comments` se elimina; sus casos los cubren `posts` y `activity_comments`. |
| I5 | `reviews` aparece como módulo de contenido y en marketplace (reputación) | `item_reviews` (reseñas de items) y `marketplace_feedback` (reputación entre usuarios). |
| I6 | Premium en Fase 14 pero el gating por features se necesita desde el inicio | El motor de entitlements se crea en Fase 2 (todos FREE); planes y pagos en la fase Premium. |
| I7 | Notifications (Fase 8) después de Social (Fase 6), que las necesita | Notificaciones in-app mínimas junto a Social; canales externos después. |
| I8 | Móvil en Fase 15, pero la PWA es la base del frontend | PWA desde Fase 1 (responsive, instalable). Capacitor/FCM/Google Play en su fase. |
| I9 | Seguridad lista OAuth2 como hecho; User Domain dice "OAuth2 futuro" | JWT + refresh desde Fase 2; OAuth2 (Google) como fase posterior. |
| I10 | "Dashboard Engine", "Premium Engine" y "Module Domain" se presentan al mismo nivel que los dominios | Se normalizan como bounded contexts; "Module" es un concepto de Configuration, y cada módulo funcional (Collection, Tracking…) vive en su contexto. |
| I11 | Navigation Domain y Configuration Domain duplican "menús" | Navigation es un contexto pequeño que **lee** Configuration + Entitlements + Permisos y compone el menú. Los menús se definen en Configuration. |
| I12 | `settings` es un nombre genérico | `user_settings` (usuario) y `system_settings` (plataforma). |
| I13 | Faltan `role_permissions` y la relación hobby↔contenido (`content_types` sin hobby) | Añadidas. |
| I14 | El repositorio se llama **HobbyCenter** y el producto **HobbyHub** | El producto pasa a llamarse **HobbyCenter** ([ADR-012](08-registro-decisiones.md#adr-012)). |
| I15 | OCR e IA sin descripción | Definidos como fases exploratorias con objetivo concreto en [07](07-plan-por-fases.md). |
