# HobbyCenter — instrucciones del proyecto

- Idioma del proyecto y de la documentación: **español**. Código, identificadores y nombres de tablas en inglés.
- Diseño completo en `Documentacion/` (índice en `Documentacion/README.md`). Leerlo antes de implementar algo de una fase.
- **La documentación debe mantenerse siempre actualizada**, en el mismo commit que el cambio:
  - Decisión nueva o modificada → ADR en `Documentacion/08-registro-decisiones.md`.
  - Tablas → `04-modelo-datos.md`; endpoints → `05-api-rest.md`; rutas/pantallas → `06-navegacion-y-pantallas.md`; dominios → `03-dominios-ddd.md`.
  - Al empezar o cerrar una fase: estado en `07-plan-por-fases.md` y entrada en `09-bitacora-fases.md` (hecho, cambios decididos, desviaciones, deuda).
- `Documentacion/HobbyHub_Arquitectura_Empresarial_v3.docx.txt` es histórico: no editar.
- Arquitectura: monolito modular Spring Modulith; un módulo no accede a tablas/repositorios de otro (ver `02-arquitectura.md`).
- Gating de funcionalidades solo por entitlements, nunca comprobando el plan (ADR-006).
- Remoto: `https://github.com/bonairda/HobbyCenter` (rama principal `main`).
