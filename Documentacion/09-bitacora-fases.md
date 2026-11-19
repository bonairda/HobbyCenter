# 09 · Bitácora de fases

Resumen de lo hecho en cada fase y de los cambios decididos. Se añade una entrada al cerrar cada fase (y entradas intermedias si hay cambios de diseño relevantes). La más reciente arriba.

Plantilla:
```
## Fase N · Nombre — AAAA-MM-DD
**Hecho:** …
**Cambios de diseño decididos:** … (enlace a ADR / documento)
**Desviaciones respecto al plan:** …
**Deuda / pendiente para siguientes fases:** …
```

---

## Fase 0 · Cierre de pendientes — 2026-11-19

**Hecho:** revisión de los 7 temas pendientes de la Fase 0.

**Cambios de diseño decididos:**
- Pagos con Stripe; Marketplace v1 sin pagos en plataforma ([ADR-011](08-registro-decisiones.md#adr-011)). Estados de `transactions` ajustados para v1 ([04](04-modelo-datos.md#marketplace)).
- El producto pasa a llamarse **HobbyCenter**: documentación y paquete `com.hobbycenter` renombrados ([ADR-012](08-registro-decisiones.md#adr-012)).
- Email transaccional con Resend ([ADR-013](08-registro-decisiones.md#adr-013)).
- Solo plan FREE con límites generosos hasta después de la beta; tabla de límites iniciales ([ADR-014](08-registro-decisiones.md#adr-014)).
- UI con Angular Material 3 + CDK ([ADR-015](08-registro-decisiones.md#adr-015)).

**Pendiente:** P1 hosting y P8 S3 de producción (antes de Fase 7); P6b planes de pago (antes de Fase 14).

---

## Fase 0 · Diseño y arquitectura — 2026-11-19

**Hecho:**
- Revisión completa del documento v3 ([01](01-revision-documento-v3.md)): 17 huecos y 15 inconsistencias identificados y resueltos o marcados como pendientes.
- Definidos: visión y alcance ([00](00-vision-y-alcance.md)), arquitectura técnica ([02](02-arquitectura.md)), bounded contexts DDD ([03](03-dominios-ddd.md)), modelo de datos completo ([04](04-modelo-datos.md)), API REST ([05](05-api-rest.md)), navegación y pantallas ([06](06-navegacion-y-pantallas.md)), plan por fases ([07](07-plan-por-fases.md)) y registro de decisiones ([08](08-registro-decisiones.md)).
- Repositorio conectado a `github.com/bonairda/HobbyCenter`.

**Cambios de diseño decididos:**
- Stack: Java 21 + Spring Boot 3, PostgreSQL 16, Angular PWA ([ADR-001](08-registro-decisiones.md#adr-001), [003](08-registro-decisiones.md#adr-003), [010](08-registro-decisiones.md#adr-010)).
- Monolito modular con Spring Modulith ([ADR-002](08-registro-decisiones.md#adr-002)).
- `item_attributes` (EAV) sustituido por JSONB ([ADR-004](08-registro-decisiones.md#adr-004)).
- Modelo de suscripciones rehecho: `plans`, `plan_features`, `user_entitlements`; motor de entitlements adelantado a Fase 2 ([ADR-006](08-registro-decisiones.md#adr-006)).
- Tablas renombradas/eliminadas/añadidas: ver [04 · Resumen de cambios](04-modelo-datos.md#resumen-de-cambios-frente-a-la-lista-de-v3).
- Roadmap reordenado con MVP en Fase 7 (Gaming + IGDB) ([ADR-005](08-registro-decisiones.md#adr-005)).
- Nuevos contextos: Entitlements, Integration, Moderation, Files, Audit, Billing.

**Pendiente:** ver [08 · Pendientes](08-registro-decisiones.md#pendientes) (resueltos en la entrada de cierre de pendientes).
