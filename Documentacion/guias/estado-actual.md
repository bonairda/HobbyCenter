# Estado actual del proyecto

> Punto de retorno para continuar el trabajo. Actualizar al cerrar cada fase.

**Fecha:** 2026-11-19 · **Última fase implementada: Fase 8 · Social + notificaciones in-app** — staging (Fase 7) sigue sin montar.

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
| 8 · Social + notificaciones in-app | ✅ implementada · **PR pendiente de fusionar** | rama `fase-8-social` |
| 9 · Notificaciones externas y OAuth2 | ⬜ siguiente | — |

Detalle de cada fase en la [bitácora](../09-bitacora-fases.md); plan completo en [07](../07-plan-por-fases.md).

## Para retomar

1. Fusionar el PR de la Fase 8 cuando su CI esté en verde.
2. **Staging** (pendiente desde la Fase 7): seguir la [guía de despliegue](03-despliegue.md) —dominio, VPS de Hetzner, buckets de R2, Resend, aplicación de Twitch, `.env`, environment `staging` en GitHub—; después credenciales de IGDB, «Importar populares», revisar textos legales e invitar a la beta cerrada.
3. `git checkout main && git pull` y rama `fase-9-notificaciones` para la **Fase 9 · Notificaciones externas y OAuth2** ([plan](../07-plan-por-fases.md)): email transaccional y de resumen, Web Push (VAPID), `notification_deliveries` con reintentos y login con Google. Para Google hará falta crear el cliente OAuth en Google Cloud (paso de la persona responsable).

## Decisiones pendientes

| # | Tema | Antes de |
|---|---|---|
| P6b | Features y límites de PREMIUM / PREMIUM_PLUS | Fase 14 |

## Deuda conocida

- Sin pruebas E2E de navegador automatizadas (Playwright).
- Textos legales en borrador (revisión legal antes de la beta).
- `confirm()` / `prompt()` nativos → diálogos de Material.
- Plantillas de email en código.
- Caché, rate limiting, scheduler y jobs de integraciones en memoria (válidos con una sola instancia).
- Content: reindexar la búsqueda al cambiar atributos `searchable`; facetas; filtros del catálogo en la URL; pantalla de relaciones; avisar al autor de la revisión (Fases 8-9).
- Files: miniaturas, ficheros huérfanos (también de importaciones fallidas o portadas sustituidas), límite de subidas por usuario.
- Collection: tablero limitado a 100 items; colección, listas, dashboards y datos sociales fuera de la exportación de datos personales y de la anonimización; `custom_attributes` y fechas de seguimiento sin UI.
- Dashboard: temas solo con color de acento; plantillas de usuarios sin revisión previa; widgets de actividad, noticias y comunidades cuando existan esos módulos.
- Moderation: acciones sobre el objetivo (ocultar, avisar, suspender) desde el reporte; reportar usuarios desde la UI.
- Integration: plataformas y clasificaciones por edad no se importan de IGDB; el workflow solo despliega staging (producción a mano o en un workflow futuro).
- Social: notificaciones sin tiempo real (sondeo cada minuto); reportar comentarios y actividades desde la UI; widget de actividad; datos sociales fuera de la exportación y la anonimización; filtro de privacidad del feed en memoria.

## Entorno local de referencia

- Node 24.22.3 (nvm), JDK 21 Temurin, Docker Desktop.
- Cuentas de prueba: [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md) (admin y ana registradas en la BD local).
- BD local: hobby «Juegos de mesa» (tipo `GAME` con seguimiento, módulos Colección/Wishlist/Seguimiento/Listas activos, schema v3), items «Spirit Island» y «Catan»; ana sigue el hobby, tiene Spirit Island en colección (en curso), Catan en wishlist, la lista pública «Mis favoritos», un reporte abierto sobre Catan y su dashboard «Inicio» público (tema Atardecer, con una nota); admin tiene «Inicio» y «Mi estantería» (desde la plantilla Coleccionista).
- Social: admin sigue a ana y son amigos; ana tiene Portal 2 en colección («Jugando»), con una reacción 🔥 y dos comentarios del admin (uno con @ana).
- Hobby «Videojuegos» (sembrado por V10) con 3 juegos y 1 DLC importados de un IGDB falso. Para probar la integración en local sin credenciales reales: un servidor que imite Twitch e IGDB y arrancar el backend con `HOBBYCENTER_INTEGRATION_IGDB_TOKEN_URL`, `..._API_URL` e `..._IMAGE_URL` apuntando a él (los tests usan `IntegrationFlowTests` como referencia). Con credenciales reales basta con introducirlas en `/admin/integrations`.
