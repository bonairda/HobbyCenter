# HobbyCenter — instrucciones del proyecto

- Idioma del proyecto y de la documentación: **español**. Código, identificadores y nombres de tablas en inglés.
- Diseño completo en `Documentacion/` (índice en `Documentacion/README.md`). Leerlo antes de implementar algo de una fase.
- **La documentación debe mantenerse siempre actualizada**, en el mismo commit que el cambio:
  - Decisión nueva o modificada → ADR en `Documentacion/08-registro-decisiones.md`.
  - Tablas → `04-modelo-datos.md`; endpoints → `05-api-rest.md`; rutas/pantallas → `06-navegacion-y-pantallas.md`; dominios → `03-dominios-ddd.md`.
  - Al empezar o cerrar una fase: estado en `07-plan-por-fases.md`, entrada en `09-bitacora-fases.md` (hecho, cambios decididos, desviaciones, deuda) y `Documentacion/guias/estado-actual.md`.
- Para retomar el trabajo, leer primero `Documentacion/guias/estado-actual.md`.
- `Documentacion/HobbyHub_Arquitectura_Empresarial_v3.docx.txt` es histórico: no editar.
- Arquitectura: monolito modular Spring Modulith; un módulo no accede a tablas/repositorios de otro (ver `02-arquitectura.md`).
- Gating de funcionalidades solo por entitlements, nunca comprobando el plan (ADR-006).
- Remoto: `https://github.com/bonairda/HobbyCenter` (rama principal `main`).

## Entorno y comandos

- Node: usar Node 24 LTS (`C:/Users/adria/AppData/Local/nvm/v24.22.3`); Angular 22 no funciona con Node 22.14.
- Java: JDK 21 Temurin. En bash: `export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-21.0.13.9-hotspot"`.
- Infra local: `docker compose -f infra/docker-compose.yml up -d` (Docker Desktop debe estar arrancado).
- Backend: `cd backend && ./mvnw verify` (tests con Testcontainers) · `./mvnw spring-boot:run`.
- Frontend: `cd frontend && npm start` · `npm run test:ci` (dobles comunes en `src/testing/fakes.ts`) · `npm run api:generate` (cliente desde OpenAPI; el código de `src/app/api` es generado, no editar a mano) · `npm run e2e` (Playwright, con backend e infra en marcha; incluye la accesibilidad con axe en `e2e/a11y.spec.ts`). Tras `npm run api:generate` con `npm start` en marcha, reiniciar el servidor de desarrollo (se queda con errores de la carpeta temporal del generador).
- Antes de commitear el frontend: `npm run format` (el CI comprueba Prettier) e importar cada función del cliente desde `api/fn/...`, nunca desde el barrel `api/functions` (`npm run check:imports`; ADR-081). Un módulo con contenido buscable implementa `SearchProvider`; uno con novedades de algo que se pueda seguir, `DigestSource` (ADR-083). Todo texto público de usuarios pasa por `ContentGuard.check` antes de guardar y `published` después (ADR-084).
- Tareas programadas con `ClusterLock`, límites con `RateLimiter`, cachés/SSE entre instancias con `ClusterEvents` (ADR-054). Si un módulo guarda ids de ficheros, implementar `FileReferences` (ADR-056). Cifras o trabajo pendiente para el resumen de administración: implementar `AdminMetrics` (ADR-072; en las colas, con `oldest`); series diarias: `AdminTrends` (ADR-087); cifras de una persona para su ficha: `AdminUserFacts` (ADR-089). Un ajuste nuevo se declara con `SettingDefinitions` (ADR-090); un grupo de personas para anuncios o envíos, con `AudienceSegments` (ADR-091); una acción de administración sin evento propio se audita con `AdminActionRecorded`.
- Fase 24: quien necesite la verificación en dos pasos por su papel en un módulo, `MfaRequirement` (y la gestión, `MfaGuard.require()`, ADR-093); un módulo con conversaciones, `InboxSource` (ADR-094); algo que se pone a la venta, `WishlistAlerts.itemAvailable` (ADR-095). Un método que busca en una lista `@Cacheable` del mismo servicio la pide a través del proxy (`@Lazy` a sí mismo), nunca directamente (ADR-097). Los nombres de los DTO de la API son únicos en todo el backend (`ApiSchemaNamesTests`).
- Fase 26: precios para el valor de la colección, con `shared.pricing.PriceSource` (ADR-100). Las series y lo que sale cada día se piden a `ItemCatalog` (`seriesOf`, `seriesMembers`, `releasedOn`). Lo hecho en un año, a `CollectionInsights.yearCounts`/`yearReview`. Un estado de otra app pasa por `CollectionImportService.adaptStatus` (ADR-105). El pago protegido está **desactivado** (`PROTECTED_PAYMENTS_ENABLED=false`, ADR-106): no activarlo sin la pasarela de Stripe Connect.
- Formularios: los campos dejan 12 px debajo solos (styles.scss). En barras en línea, marca el campo con `subscriptSizing="dynamic"` (o ponlo junto a un botón en el mismo contenedor) para que no lleve margen. Nunca `<label mat-stroked-button>` para subir ficheros: un `<button>` que abre un `<input type="file" hidden>`. Compra en tiendas: pedido = reserva `ORDER`, pago siempre a la tienda (ADR-107).
- Textos con cifras: plural ICU `{count, plural, one {…} other {…}}` (`PluralTranspiler`, ADR-109). Recálculo de logros y retos desde eventos de la colección: por `EvaluationQueue`, nunca directo. Datos de prueba locales: `bash infra/scripts/clean-e2e-data.sh`. Una pantalla nueva importante, al recorrido de `e2e/smoke.spec.ts`.
- Apariencia (ADR-098): nada de comprobarla en las pantallas; los estilos van en `src/styles/appearance.scss` con las clases de `<html>`, los datos de una tarjeta se marcan con `card-rating|card-price|card-owned|card-type|card-date` y el color de un hobby se pide a `AppearanceService.hobbyColor`. Los botones con icono y texto ya funcionan en «Solo icono» sin hacer nada.
- Confirmaciones y textos al usuario con `shared/dialogs.ts` (diálogos de Material), nunca `confirm()`/`prompt()`.
- Tras cambiar un endpoint: regenerar el cliente API y commitearlo junto al cambio. Los nombres de método de los controllers son los operationId del cliente: que sean únicos y descriptivos.
- Backend local con admin: `BOOTSTRAP_ADMIN_EMAILS=admin@hobbycenter.local,e2e-admin@hobbycenter.test` (la segunda es la cuenta con la que los E2E publican su item de pruebas) y, para los E2E, `MFA_REQUIRED=false` (el panel y las tiendas exigen la verificación en dos pasos, ADR-093). Cuentas de prueba en `infra/local-test-accounts.md`; emails en Mailpit (http://localhost:8025).
- JPQL: no usar `:param is null` con parámetros opcionales (PostgreSQL falla al tipar el null); usar `Specification`.
- Hibernate + JSON: records y Map van bien con `@JdbcTypeCode(SqlTypes.JSON)`; listas/arrays de records NO (las trata como binario): guardarlas como `String` JSON y convertir en la entidad.
- Textos configurables: campos `*_i18n` (`{"es","en"}`); en la API pública se resuelven con `I18n.resolve` según `Accept-Language`; en admin se devuelven completos. En el frontend usar `hc-i18n-input`.
- App móvil (Capacitor, `frontend/android`, ADR-058): carga la web desplegada; lo nativo va en `core/native` (importado de forma diferida, nunca `@capacitor/*` en el bundle inicial). Sin SDK de Android en local: compila el job `android` del CI. `npm run mobile:sync` · `npm run mobile:icons`. Guía en `Documentacion/guias/04-movil.md`.
- Versión: Fase N = `0.N.0` en `backend/pom.xml`; cada fase añade sus novedades (tabla `releases`, es/en, para usuarios) en su migración (ADR-060).
- Escaneo/OCR (ADR-059): todo se lee en el dispositivo; Tesseract y su idioma se sirven desde `/ocr` (assets de `angular.json`), nunca desde un CDN.
- IA (ADR-061): siempre a través de `ai.AiAssistant` (nunca un SDK desde otro módulo); el proveedor y el modelo son configuración (`/admin/ai`), no código; las ayudas exigen `ai.assist` (solo Premium). Valida siempre lo que devuelve la IA.
- Menú: no se programa en el frontend; se añaden entradas en `menu_items` (migración de la fase), con `:hobby` para las de cada hobby.
