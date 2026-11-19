# Estado actual del proyecto

> Punto de retorno para continuar el trabajo. Actualizar al cerrar cada fase.

**Fecha:** 2026-11-19 · **Última fase implementada: Fase 4 · Content Engine**

## Fases

| Fase | Estado | Dónde |
|---|---|---|
| 0 · Diseño y arquitectura | ✅ en `main` | — |
| 1 · Infraestructura y esqueleto | ✅ en `main` | PR #1 |
| 2 · Identidad y Entitlements | ✅ en `main` | PR #2 |
| 3 · Configuración, Navegación y Admin | ✅ en `main` | PR #3 |
| 4 · Content Engine | ✅ implementada · **PR pendiente de fusionar** | rama `fase-4-content` |
| 5 · Colección, Wishlist, Tracking y Listas | ⬜ **siguiente** | — |

Detalle de cada fase en la [bitácora](../09-bitacora-fases.md); plan completo en [07](../07-plan-por-fases.md).

## Para retomar

1. Fusionar el PR de la Fase 4 cuando su CI esté en verde.
2. `git checkout main && git pull` y crear la rama `fase-5-collection`.
3. Levantar el entorno con la [guía de arranque](01-arranque-local.md).
4. Empezar la **Fase 5 · Colección, Wishlist, Tracking y Listas** ([plan](../07-plan-por-fases.md)):
   - Tablas `user_hobbies`, `user_items`, `user_lists` (modelo en [04](../04-modelo-datos.md#collection)).
   - Estados de tracking configurables por tipo de contenido en `hobby_modules.config` (módulo `TRACKING`).
   - Marcar los módulos `COLLECTION`, `WISHLIST`, `TRACKING`, `LISTS` como `available` en la migración de la fase y añadir sus entradas de menú HOBBY.
   - Content necesitará una API pública de lectura (`ItemCatalog`: existe / resumen de un item) para Collection; escuchar `ItemMerged` para mover las relaciones al item canónico.
   - Acciones en el detalle de item (añadir a colección, wishlist, estado de tracking, lista); límite `collection.max_items`.
   - Perfil público con colección/wishlist/listas según privacidad, onboarding, reportes básicos y export CSV.

## Decisiones pendientes

| # | Tema | Antes de |
|---|---|---|
| P1 | Hosting de staging/prod | Fase 7 |
| P8 | Proveedor S3 de producción | Fase 7 |
| P6b | Features y límites de PREMIUM / PREMIUM_PLUS | Fase 14 |

La estrategia de migración de items al cambiar el schema quedó decidida en la Fase 4 ([ADR-033](../08-registro-decisiones.md#adr-033)).

## Deuda conocida

- Sin pruebas E2E de navegador automatizadas (Playwright).
- Textos legales en borrador (revisión legal antes de la beta).
- `confirm()` nativos en el panel de admin → diálogos de Material.
- Gestión de widgets y temas → Fase 6.
- Plantillas de email en código.
- Caché y rate limiting en memoria (válidos con una sola instancia).
- Content: reindexar la búsqueda al cambiar atributos `searchable`; facetas; filtros del catálogo en la URL; pantalla de relaciones; avisar al autor de la revisión (Fases 8-9).
- Files: miniaturas, ficheros huérfanos, límite de subidas por usuario.

## Entorno local de referencia

- Node 24.22.3 (nvm), JDK 21 Temurin, Docker Desktop.
- Cuentas de prueba: [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md) (admin y ana ya registradas en la BD local).
- La BD local tiene el hobby de prueba «Juegos de mesa» (tipo `GAME`, schema v3 con jugadores, mecánicas y diseñador) y el item publicado «Spirit Island», creados al verificar las Fases 3 y 4.
