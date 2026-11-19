# Estado actual del proyecto

> Punto de retorno para continuar el trabajo. Actualizar al cerrar cada fase.

**Fecha:** 2026-11-19 · **Última fase implementada: Fase 3 · Configuración, Navegación y Admin**

## Fases

| Fase | Estado | Dónde |
|---|---|---|
| 0 · Diseño y arquitectura | ✅ en `main` | — |
| 1 · Infraestructura y esqueleto | ✅ en `main` | PR #1 |
| 2 · Identidad y Entitlements | ✅ en `main` | PR #2 |
| 3 · Configuración, Navegación y Admin | ✅ implementada · **PR #3 pendiente de fusionar** | rama `fase-3-configuracion` |
| 4 · Content Engine | ⬜ **siguiente** | — |

Detalle de cada fase en la [bitácora](../09-bitacora-fases.md); plan completo en [07](../07-plan-por-fases.md).

## Para retomar

1. Fusionar el PR #3 cuando su CI esté en verde (`https://github.com/bonairda/HobbyCenter/pull/3`).
2. `git checkout main && git pull` y crear la rama `fase-4-content`.
3. Levantar el entorno con la [guía de arranque](01-arranque-local.md).
4. Empezar la **Fase 4 · Content Engine** ([plan](../07-plan-por-fases.md)):
   - Tablas `items`, `item_categories`, `item_tags`, `item_images`, `item_relations`, `files` (modelo en [04](../04-modelo-datos.md#content)).
   - Validar `items.attributes` con `AttributeValidator` del módulo `configuration` (ya existe) y guardar `schema_version`.
   - Módulo `files` con SeaweedFS (S3) del docker-compose.
   - Búsqueda FTS + trigram, filtros por atributos `filterable`.
   - Propuesta de items por usuarios + cola de moderación.
   - Frontend: catálogo `/h/:hobby/catalog` con filtros generados del schema, detalle de item, formulario dinámico (reutilizar `hc-attribute-form`), búsqueda global.
   - Añadir la entrada de menú HOBBY «Catálogo» (`/h/:hobby/catalog`) en la migración de la fase.

## Decisiones pendientes

| # | Tema | Antes de |
|---|---|---|
| P1 | Hosting de staging/prod | Fase 7 |
| P8 | Proveedor S3 de producción | Fase 7 |
| P6b | Features y límites de PREMIUM / PREMIUM_PLUS | Fase 14 |
| — | Estrategia de migración de items al publicar una versión nueva de schema | Fase 4 |

## Deuda conocida

- Sin pruebas E2E de navegador automatizadas (Playwright).
- Textos legales en borrador (revisión legal antes de la beta).
- `confirm()` nativos en el panel de admin → diálogos de Material.
- Gestión de widgets y temas → Fase 6.
- Plantillas de email en código.
- Caché y rate limiting en memoria (válidos con una sola instancia).

## Entorno local de referencia

- Node 24.22.3 (nvm), JDK 21 Temurin, Docker Desktop.
- Cuentas de prueba: [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md).
- La BD local tiene un hobby de prueba «Juegos de mesa» creado al verificar la Fase 3 (se puede archivar o borrar).
