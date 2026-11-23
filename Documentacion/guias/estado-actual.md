# Estado actual del proyecto

> Punto de retorno para continuar el trabajo. Actualizar al cerrar cada fase.

**Fecha:** 2026-11-23 · **Última fase implementada: Fase 15 · Marketplace** — staging (Fase 7) sigue sin montar.

## Fases

| Fase | Estado | Dónde |
|---|---|---|
| 0 · Diseño y arquitectura | ✅ en `main` | — |
| 1 · Infraestructura y esqueleto | ✅ en `main` | PR #1 |
| 2 · Identidad y Entitlements | ✅ en `main` | PR #2 |
| 3 · Configuración, Navegación y Admin | ✅ en `main` | PR #3 |
| 4 · Content Engine | ✅ en `main` | PR #4 |
| 5 · Colección, Wishlist, Tracking y Listas | ✅ en `main` | PR #5 |
| 6 · Dashboard | ✅ en `main` | PR #6 |
| 7 · Hobby piloto: Gaming + IGDB (MVP) | 🟦 en `main` (PR #7) · staging sin montar | — |
| 8 · Social + notificaciones in-app | ✅ en `main` | PR #8 |
| 9 · Notificaciones externas y OAuth2 | ✅ en `main` | PR #9 |
| 10 · Comunidad | ✅ en `main` | PR #10, PR #11 (deuda) |
| 11 · Noticias | ✅ en `main` | PR #12 |
| 12 · Reseñas, estadísticas y logros | ✅ en `main` | PR #13 |
| 13 · Hobbies adicionales | ✅ en `main` | PR #14 |
| 14 · Premium y pagos | ✅ en `main` | PR #15 |
| 15 · Marketplace | ✅ terminada · **PR pendiente de fusionar** | rama `fase-15-marketplace` |
| 16 · Móvil nativo | ⬜ siguiente | — |

Detalle de cada fase en la [bitácora](../09-bitacora-fases.md); plan completo en [07](../07-plan-por-fases.md).

## Para retomar

1. Fusionar el PR de la Fase 15 (`fase-15-marketplace`) cuando su CI esté en verde.
2. **Staging** (pendiente desde la Fase 7): seguir la [guía de despliegue](03-despliegue.md). Ahora incluye generar las claves VAPID y, si se quiere el botón de Google, crear el cliente OAuth en Google Cloud. En staging, probar con servicios reales: entrar con Google, activar el push en el navegador y recibir un email (Resend).
3. **Stripe** (pendiente de la persona responsable): crear la cuenta, el producto y los dos precios, el webhook y el Customer Portal según la [guía de despliegue](03-despliegue.md) (paso 7), y probar el alta real en modo test.
4. `git checkout main && git pull` y rama `fase-16-movil` para la **Fase 16 · Móvil nativo** ([plan](../07-plan-por-fases.md)): Capacitor (Android primero), FCM, deep links, cámara y publicación en Google Play.

## Decisiones pendientes

Ninguna (P6b quedó resuelta en la Fase 14, [ADR-051](../08-registro-decisiones.md#adr-051)).

## Deuda conocida

- Sin pruebas E2E de navegador automatizadas (Playwright).
- Textos legales en borrador (revisión legal antes de la beta).
- `confirm()` / `prompt()` nativos → diálogos de Material.
- Emails de Identity (verificación, recuperación) con textos en código; los de notificaciones ya son editables en `/admin/notifications`.
- Caché, rate limiting, scheduler y jobs de integraciones en memoria (válidos con una sola instancia).
- Content: reindexar la búsqueda al cambiar atributos `searchable`; facetas; filtros del catálogo en la URL; pantalla de relaciones; avisar al autor de la revisión (Fases 8-9).
- Files: miniaturas, ficheros huérfanos (también de importaciones fallidas o portadas sustituidas), límite de subidas por usuario.
- Collection: tablero limitado a 100 items; colección, listas y dashboards fuera de la exportación de datos personales y de la anonimización (basta con implementar `PersonalDataContributor` y escuchar `UserAnonymized`); `custom_attributes` y fechas de seguimiento sin UI.
- Dashboard: temas solo con color de acento; plantillas de usuarios sin revisión previa.
- Moderation: desde el reporte solo se puede borrar el contenido (actividades, comentarios, posts); faltan avisar y suspender usuarios, ocultar items y listas, y reportar usuarios desde la UI.
- Integration: Rebrickable y TMDB sin probar con claves reales (AniList, Scryfall, Open Library, Pokémon TCG y YGOPRODeck sí); TCG con integración solo para Magic, Pokémon y Yu-Gi-Oh!; descripciones en un solo idioma; plataformas y clasificaciones por edad no se importan de IGDB; el workflow solo despliega staging (producción a mano o en un workflow futuro).
- Social: streams SSE de notificaciones en memoria (una sola instancia del backend); filtro de privacidad del feed en memoria.
- Community: búsqueda con `LIKE` (sin índice de texto completo).
- Marketplace: sin pagos en plataforma (Stripe Connect en v2); contraoferta con `prompt()`; búsqueda solo por título, sin filtros de precio ni orden; mensajes sin tiempo real; la colección no se actualiza al vender.
- Billing: sin probar contra Stripe real (solo un Stripe falso); precios solo en Stripe y por migración; nada usa aún `early_access`.
- Engagement: catálogo sin orden por nota; logros con 5 métricas (los nuevos llegan a cada usuario con su siguiente evento o al consultarlos); sin votos ni respuestas en reseñas; estadísticas por mes según el alta de la entrada.
- News: solo RSS/Atom (sin fuentes `API`); relación con items solo automática y por el título; sin filtro por idioma; programador en memoria y sin peticiones condicionales; la comprobación de direcciones privadas no cubre cambios de DNS entre comprobación y conexión.
- Notification / OAuth: sin probar contra Google ni servicios push reales (solo servidores falsos en los tests); push solo con service worker (producción); resumen por email pensado para una instancia.

## Entorno local de referencia

- Node 24.22.3 (nvm), JDK 21 Temurin, Docker Desktop.
- Cuentas de prueba: [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md) (admin y ana registradas en la BD local).
- BD local: hobby «Juegos de mesa» (tipo `GAME` con seguimiento, módulos Colección/Wishlist/Seguimiento/Listas activos, schema v3), items «Spirit Island» y «Catan»; ana sigue el hobby, tiene Spirit Island en colección (en curso), Catan en wishlist, la lista pública «Mis favoritos», un reporte abierto sobre Catan y su dashboard «Inicio» público (tema Atardecer, con una nota); admin tiene «Inicio» y «Mi estantería» (desde la plantilla Coleccionista).
- Comunidad «Club Retro» (pública, del admin) con ana como miembro y el topic «¿Vuestro juego favorito de la SNES?» (respuesta de ana citando y mencionando al admin).
- Social: admin sigue a ana y son amigos; ana tiene Portal 2 en colección («Jugando»), con una reacción 🔥 y dos comentarios del admin (uno con @ana).
- Premium: admin y ana tienen la promoción de fundador (3 meses de ventajas Premium desde V22) con plan gratuito. Para probar pagos en local: claves de test de Stripe en las variables `STRIPE_*` y la CLI `stripe listen --forward-to localhost:8080/api/v1/webhooks/billing`; también se puede apuntar `HOBBYCENTER_BILLING_API_URL` a un servidor falso (así se probó la fase).
- Reseñas: el admin tiene una reseña 9/10 de Portal 2 (con spoiler) y el logro «Primera reseña»; ana aún no tiene logros (los recibirá con su siguiente evento o al abrir sus estadísticas).
- Noticias: sin fuentes en la BD local. Para probar sin internet, servir un feed RSS con `python -m http.server` y darlo de alta en `/admin/news-sources` (en el perfil local se permiten URLs de `localhost`).
- Hobbies de V20 (Anime y manga, TCG, LEGO, Libros, Series y películas, Warhammer). En la BD local AniList, Scryfall y Open Library están activas (sin credenciales) e importados «Frieren», «Dune» y «Delver of Secrets»; Pokémon TCG y YGOPRODeck también activas, con una carta importada de cada una; Rebrickable y TMDB siguen inactivas (piden su clave gratuita).
- Hobby «Videojuegos» (sembrado por V10) con 3 juegos y 1 DLC importados de un IGDB falso. Para probar la integración en local sin credenciales reales: un servidor que imite Twitch e IGDB y arrancar el backend con `HOBBYCENTER_INTEGRATION_IGDB_TOKEN_URL`, `..._API_URL` e `..._IMAGE_URL` apuntando a él (los tests usan `IntegrationFlowTests` como referencia). Con credenciales reales basta con introducirlas en `/admin/integrations`.
