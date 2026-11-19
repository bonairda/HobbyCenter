# Estado actual del proyecto

> Punto de retorno para continuar el trabajo. Actualizar al cerrar cada fase.

**Fecha:** 2026-11-19 · **Última fase implementada: Fase 6 · Dashboard**

## Fases

| Fase | Estado | Dónde |
|---|---|---|
| 0 · Diseño y arquitectura | ✅ en `main` | — |
| 1 · Infraestructura y esqueleto | ✅ en `main` | PR #1 |
| 2 · Identidad y Entitlements | ✅ en `main` | PR #2 |
| 3 · Configuración, Navegación y Admin | ✅ en `main` | PR #3 |
| 4 · Content Engine | ✅ en `main` | PR #4 |
| 5 · Colección, Wishlist, Tracking y Listas | ✅ en `main` | PR #5 |
| 6 · Dashboard | ✅ implementada · **PR pendiente de fusionar** | rama `fase-6-dashboard` |
| 7 · Hobby piloto: Gaming + IGDB (MVP) | ⬜ **siguiente** | — |

Detalle de cada fase en la [bitácora](../09-bitacora-fases.md); plan completo en [07](../07-plan-por-fases.md).

## Para retomar

1. Fusionar el PR de la Fase 6 cuando su CI esté en verde.
2. `git checkout main && git pull` y crear la rama `fase-7-gaming`.
3. Levantar el entorno con la [guía de arranque](01-arranque-local.md).
4. Antes de empezar, decidir **P1 (hosting de staging)** y **P8 (S3 de producción)**: la Fase 7 cierra el MVP y despliega la beta cerrada.
5. Empezar la **Fase 7 · Hobby piloto: Gaming + IGDB** ([plan](../07-plan-por-fases.md)): hobby Gaming configurado desde admin (tipos, schema, módulos, estados de seguimiento propios), módulo `integration` con IGDB (credenciales de Twitch, importación y actualización de juegos con portadas, jobs en `/admin/integrations`), y despliegue en staging.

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
- Collection: tablero limitado a 100 items; colección, listas y dashboards fuera de la exportación de datos personales y de la anonimización; `custom_attributes` y fechas de seguimiento sin UI.
- Dashboard: temas solo con color de acento; plantillas de usuarios sin revisión previa; widgets de actividad, noticias y comunidades cuando existan esos módulos.
- Moderation: acciones sobre el objetivo (ocultar, avisar, suspender) desde el reporte; reportar usuarios desde la UI.

## Entorno local de referencia

- Node 24.22.3 (nvm), JDK 21 Temurin, Docker Desktop.
- Cuentas de prueba: [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md) (admin y ana registradas en la BD local).
- BD local: hobby «Juegos de mesa» (tipo `GAME` con seguimiento, módulos Colección/Wishlist/Seguimiento/Listas activos, schema v3), items «Spirit Island» y «Catan»; ana sigue el hobby, tiene Spirit Island en colección (en curso), Catan en wishlist, la lista pública «Mis favoritos», un reporte abierto sobre Catan y su dashboard «Inicio» público (tema Atardecer, con una nota); admin tiene «Inicio» y «Mi estantería» (desde la plantilla Coleccionista).
