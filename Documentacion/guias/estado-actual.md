# Estado actual del proyecto

> Punto de retorno para continuar el trabajo. Actualizar al cerrar cada fase.

**Fecha:** 2026-11-19 · **Última fase implementada: Fase 5 · Colección, Wishlist, Tracking y Listas**

## Fases

| Fase | Estado | Dónde |
|---|---|---|
| 0 · Diseño y arquitectura | ✅ en `main` | — |
| 1 · Infraestructura y esqueleto | ✅ en `main` | PR #1 |
| 2 · Identidad y Entitlements | ✅ en `main` | PR #2 |
| 3 · Configuración, Navegación y Admin | ✅ en `main` | PR #3 |
| 4 · Content Engine | ✅ en `main` | PR #4 |
| 5 · Colección, Wishlist, Tracking y Listas | ✅ implementada · **PR pendiente de fusionar** | rama `fase-5-collection` |
| 6 · Dashboard | ⬜ **siguiente** | — |

Detalle de cada fase en la [bitácora](../09-bitacora-fases.md); plan completo en [07](../07-plan-por-fases.md).

## Para retomar

1. Fusionar el PR de la Fase 5 cuando su CI esté en verde.
2. `git checkout main && git pull` y crear la rama `fase-6-dashboard`.
3. Levantar el entorno con la [guía de arranque](01-arranque-local.md).
4. Empezar la **Fase 6 · Dashboard** ([plan](../07-plan-por-fases.md)):
   - Tablas `dashboards`, `dashboard_widgets`, `dashboard_templates` ([04](../04-modelo-datos.md#dashboard)); `widget_definitions` y `themes` ya existen (V5) y aquí se gestionan desde admin.
   - Widgets iniciales con los datos de Collection: resumen de colección (`/me/items/stats`), jugando ahora (estado en curso), wishlist top (prioridad), últimos añadidos, estadísticas simples.
   - Editor drag & drop (Angular CDK, ya usado en el tablero de seguimiento), dashboard por defecto en `/home` (sustituye al inicio actual con «Mis hobbies»), dashboards públicos con la misma regla de privacidad ([ADR-038](../08-registro-decisiones.md#adr-038)), plantillas (`dashboard.share_template`), límite `dashboard.max_dashboards`.

## Decisiones pendientes

| # | Tema | Antes de |
|---|---|---|
| P1 | Hosting de staging/prod | Fase 7 |
| P8 | Proveedor S3 de producción | Fase 7 |
| P6b | Features y límites de PREMIUM / PREMIUM_PLUS | Fase 14 |

## Deuda conocida

- Sin pruebas E2E de navegador automatizadas (Playwright).
- Textos legales en borrador (revisión legal antes de la beta).
- `confirm()` / `prompt()` nativos → diálogos de Material.
- Plantillas de email en código.
- Caché y rate limiting en memoria (válidos con una sola instancia).
- Content: reindexar la búsqueda al cambiar atributos `searchable`; facetas; filtros del catálogo en la URL; pantalla de relaciones; avisar al autor de la revisión (Fases 8-9).
- Files: miniaturas, ficheros huérfanos, límite de subidas por usuario.
- Collection: tablero limitado a 100 items; colección y listas fuera de la exportación de datos personales y de la anonimización; `custom_attributes` y fechas de seguimiento sin UI.
- Moderation: acciones sobre el objetivo (ocultar, avisar, suspender) desde el reporte; reportar usuarios desde la UI.

## Entorno local de referencia

- Node 24.22.3 (nvm), JDK 21 Temurin, Docker Desktop.
- Cuentas de prueba: [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md) (admin y ana registradas en la BD local).
- BD local: hobby «Juegos de mesa» (tipo `GAME` con seguimiento, módulos Colección/Wishlist/Seguimiento/Listas activos, schema v3), items «Spirit Island» y «Catan»; ana sigue el hobby, tiene Spirit Island en colección (en curso), Catan en wishlist, la lista pública «Mis favoritos» y un reporte abierto sobre Catan.
