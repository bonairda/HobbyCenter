# Documentación de HobbyCenter

**Estado:** versión 0.28.12 — Fases 0-28 en `main`, con la compra directa en tiendas y la revisión general. La app Android (Fase 16) está en `main`, pendiente de publicar ([guía móvil](guias/04-movil.md)). Staging sin montar ([guía de despliegue](guias/03-despliegue.md)). El pago protegido del mercado está preparado y desactivado. La release pública (Fase 29) está aparcada. Ver [estado actual](guias/estado-actual.md).

## Guías

| Guía | Contenido |
|---|---|
| [Arranque local](guias/01-arranque-local.md) | Requisitos, levantar infraestructura, backend y frontend, primer uso y problemas frecuentes |
| [Desarrollo](guias/02-desarrollo.md) | Estructura, tests, cambios de API y BD, flujo de ramas y reglas de documentación |
| [Despliegue](guias/03-despliegue.md) | Staging y producción: VPS, Compose, Caddy, R2, workflow, copias y operación |
| [Administración](guias/05-administracion.md) | El panel para quien administra: resumen, tablas y acciones en bloque, personas y roles, ver como, anuncios, envíos a grupos y ajustes |
| [App móvil](guias/04-movil.md) | App Android con Capacitor: compilar, probar en el emulador, icono, Firebase, firma y Google Play |
| [Servidor personal](guias/06-servidor-personal.md) | Uso diario desde el móvil: un VPS, un script y la app Android |
| [Tu ordenador como servidor](guias/07-servidor-en-casa.md) | Uso diario sin pagar servidor: Docker, Tailscale, invitar a alguien y copias |
| [Fuentes de datos](guias/09-fuentes-de-datos.md) | **Pendiente antes de abrir al público:** qué revisar de cada una |
| [Hobbies nuevos](guias/08-hobbies-nuevos.md) | Cómo añadir un hobby desde la administración, con las fuentes probadas |
| [Estado actual](guias/estado-actual.md) | Hasta dónde llega lo implementado y cómo retomar |

## Diseño

| Documento | Contenido |
|---|---|
| [00 · Visión y alcance](00-vision-y-alcance.md) | Qué es HobbyCenter, principios, usuarios, alcance del MVP, glosario |
| [01 · Revisión v3](01-revision-documento-v3.md) | Huecos e inconsistencias del documento v3 y su resolución |
| [02 · Arquitectura](02-arquitectura.md) | Stack, monolito modular, estructura del repo, aspectos transversales |
| [03 · Dominios DDD](03-dominios-ddd.md) | Bounded contexts, agregados, invariantes, eventos |
| [04 · Modelo de datos](04-modelo-datos.md) | Tablas, columnas, índices y fase en la que se crean |
| [05 · API REST](05-api-rest.md) | Convenciones y catálogo de endpoints |
| [06 · Navegación y pantallas](06-navegacion-y-pantallas.md) | Mapa de rutas, menú dinámico, pantallas clave |
| [07 · Plan por fases](07-plan-por-fases.md) | Roadmap con entregables y criterios de aceptación |
| [08 · Decisiones (ADR)](08-registro-decisiones.md) | Decisiones tomadas y pendientes |
| [09 · Bitácora de fases](09-bitacora-fases.md) | Resumen de lo hecho en cada fase y cambios decididos |
| [Documento original v3](HobbyHub_Arquitectura_Empresarial_v3.docx.txt) | Histórico, no se edita |

## Regla de mantenimiento

La documentación se actualiza **en el mismo commit** que el cambio que la afecta:
- Nueva decisión o cambio de una existente → ADR en [08](08-registro-decisiones.md).
- Cambio de tabla/columna → [04](04-modelo-datos.md). Cambio de endpoint → [05](05-api-rest.md). Nueva pantalla o ruta → [06](06-navegacion-y-pantallas.md).
- Inicio/cierre de fase → estado en [07](07-plan-por-fases.md) y entrada en [09](09-bitacora-fases.md).
