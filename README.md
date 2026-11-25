# HobbyCenter

Plataforma extensible para gestionar hobbies, colecciones y comunidades (Gaming, Anime, Manga, TCG, LEGO, Warhammer, Libros, Series, Películas…). Los hobbies, tipos de contenido, atributos, módulos y menús se configuran desde administración, sin cambios de código.

**Estado:** versión 0.18.1 (mejoras de experiencia tras la Fase 18). Fase 18 (ayudas de IA para Premium con Claude Haiku 5.5 y proveedor intercambiable, recomendaciones y aviso de duplicados) terminada; la app Android (Fase 16) está lista para publicar. Publicarla, montar staging y poner la clave de la IA dependen de la persona responsable ([guía móvil](Documentacion/guias/04-movil.md), [guía de despliegue](Documentacion/guias/03-despliegue.md)). Siguiente: Fase 19 · Release pública v1.0. Ver [estado actual](Documentacion/guias/estado-actual.md).

Guías: [arranque local](Documentacion/guias/01-arranque-local.md) · [desarrollo](Documentacion/guias/02-desarrollo.md) · [app móvil](Documentacion/guias/04-movil.md).

## Stack

Java 21 · Spring Boot 4.1 · Spring Modulith · PostgreSQL 16 · Angular 22 PWA · Angular Material · Capacitor

## Arranque en local

Requisitos: JDK 21, Node 24 LTS, Docker Desktop.

1. Infraestructura (PostgreSQL, S3 local, Mailpit):
   ```bash
   docker compose -f infra/docker-compose.yml up -d
   ```
2. Backend (http://localhost:8080 · Swagger en `/swagger-ui.html`). `BOOTSTRAP_ADMIN_EMAILS` da SUPER_ADMIN a esa cuenta al verificarla:
   ```bash
   cd backend && BOOTSTRAP_ADMIN_EMAILS=admin@hobbycenter.local ./mvnw spring-boot:run
   ```
3. Frontend (http://localhost:4200, con proxy de `/api` al backend):
   ```bash
   cd frontend && npm install && npm start
   ```

| Servicio | URL |
|---|---|
| App | http://localhost:4200 |
| API / OpenAPI | http://localhost:8080/v3/api-docs |
| Health | http://localhost:8080/actuator/health |
| Mailpit (emails) | http://localhost:8025 |
| S3 (SeaweedFS) | http://localhost:8333 |

Cuentas de prueba locales: [`infra/local-test-accounts.md`](infra/local-test-accounts.md).

## Comandos habituales

| Qué | Comando |
|---|---|
| Tests backend (requiere Docker) | `cd backend && ./mvnw verify` |
| Tests frontend | `cd frontend && npm run test:ci` |
| Regenerar cliente API (con el backend arrancado) | `cd frontend && npm run api:generate` |
| App Android (sincronizar y compilar; ver guía móvil) | `cd frontend && npm run mobile:sync && cd android && ./gradlew assembleDebug` |

## Documentación

Toda la documentación de diseño está en [`Documentacion/`](Documentacion/README.md). Empieza por:
- [Visión y alcance](Documentacion/00-vision-y-alcance.md)
- [Plan por fases](Documentacion/07-plan-por-fases.md)
- [Bitácora de fases](Documentacion/09-bitacora-fases.md)
