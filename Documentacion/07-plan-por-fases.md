# 07 · Plan por fases

Sustituye al roadmap de la v3 (ver motivos en [01 · I6–I8](01-revision-documento-v3.md)). Cada fase termina con:
1. Código en `main` con CI en verde.
2. Documentación actualizada (los documentos afectados + entrada en la [bitácora](09-bitacora-fases.md)).
3. Criterios de aceptación de la fase cumplidos.

Estado: ⬜ pendiente · 🟦 en curso · ✅ terminada

| Fase | Nombre | Estado | Hito |
|---|---|---|---|
| 0 | Diseño y arquitectura | ✅ | |
| 1 | Infraestructura y esqueleto | ✅ | |
| 2 | Identidad y Entitlements | ✅ | |
| 3 | Configuración, Navegación y Admin | ✅ | |
| 4 | Content Engine | ✅ | |
| 5 | Colección, Wishlist, Tracking y Listas | ✅ | |
| 6 | Dashboard | ✅ | |
| 7 | Hobby piloto: Gaming + IGDB | 🟦 código terminado · falta poner en marcha staging | **MVP · beta cerrada** |
| 8 | Social + notificaciones in-app | ✅ | |
| 9 | Notificaciones externas y OAuth2 | ✅ | |
| 10 | Comunidad | ✅ | |
| 11 | Noticias | ✅ | |
| 12 | Reseñas, estadísticas y logros | ✅ | **Beta abierta** |
| 13 | Hobbies adicionales | ✅ | |
| 14 | Premium y pagos | ✅ | |
| 15 | Marketplace | ✅ | |
| 16 | Móvil nativo | 🟦 | publicación pendiente |
| 17 | OCR | ✅ | |
| 18 | IA | ✅ | |
| 19 | Tiendas | ✅ | rama `fase-19-tiendas`, ADR-075 a ADR-080 |
| 20 | Descubrir y empezar | ✅ | rama `fase-20-descubrir`, ADR-081 |
| 21 | Catálogo y comunicación | ✅ | rama `fase-21-catalogo`, ADR-082 y ADR-083 |
| 22 | Comunidad segura | ✅ | rama `fase-22-comunidad-segura`, ADR-084 y ADR-085 |
| 23 | Administración | ✅ | rama `fase-23-administracion`, ADR-086 a ADR-091 |
| 24 | Cuentas, mensajes y colecciones | ✅ terminada (0.24.0) | verificación en dos pasos, seguridad de la cuenta, mensajes directos, alertas de la lista de deseos, importar colección, módulos por hobby coherentes, solidez técnica |
| 25 | Visibilidad y personalización | ✅ terminada (0.25.0) | más color por defecto y temas, color por hobby, botones a elegir, letra y fondo, listas y tarjetas, accesibilidad visual, foro en cascada, Apariencia con vista previa |
| 26 | Coleccionismo a fondo | 🔄 preparada | ediciones y variantes, valor de la colección, completar series; diario, retos, resumen del año, calendario de lanzamientos; intercambios sugeridos, préstamos, importar desde otras apps, edición en bloque, pago protegido en el mercado |
| 27 | Release pública | ⏸️ aparcada | **v1.0**, solo cuando lo decida el propietario del producto |

---

## Fase 0 · Diseño y arquitectura ✅
**Objetivo:** cerrar las definiciones que faltaban en la v3.
**Entregables:** documentos 00–09 de esta carpeta, repositorio conectado.

## Fase 1 · Infraestructura y esqueleto ✅
**Objetivo:** que cualquier desarrollador levante el proyecto con un comando.
- Monorepo `backend/`, `frontend/`, `infra/`.
- Backend Spring Boot 4.1 + Java 21 + Maven: Spring Modulith, Flyway, springdoc, Actuator, Problem Details, módulo `shared`, test `ApplicationModules.verify()`.
- Frontend Angular PWA: shell responsive (barra superior, lateral, barra inferior móvil), i18n `es`/`en`, tema claro/oscuro, cliente API generado desde OpenAPI.
- `infra/docker-compose.yml`: PostgreSQL 16, SeaweedFS (S3), Mailpit (Redis cuando haga falta).
- GitHub Actions: build + tests backend (Testcontainers) y frontend en cada PR.
- Convenciones: formateo (Spotless / Prettier), ramas y commits ([CLAUDE.md](../CLAUDE.md)).

**Aceptación:** `docker compose up` + `./mvnw spring-boot:run` + `npm start` muestran la shell con `/actuator/health` en verde; CI pasa.

## Fase 2 · Identidad y Entitlements ✅
- Tablas Identity + Entitlements + `audit_logs` ([04](04-modelo-datos.md#identity)).
- Registro, verificación de email (Mailpit en local), login, refresh rotativo, logout, reset de contraseña, rate limiting en auth.
- Perfil, ajustes, cambio de contraseña, export y borrado RGPD (versión mínima).
- RBAC con seed de roles/permisos; motor de entitlements con plan FREE y los límites de [ADR-014](08-registro-decisiones.md#adr-014) (PREMIUM y PREMIUM_PLUS inactivos).
- Frontend: pantallas de auth, ajustes, guards (`auth`, `permission`, `entitlement`), interceptor de refresh.
- Admin: listado de usuarios, cambio de rol y estado.

**Aceptación:** flujo completo registro→verificación→login→refresh→logout probado E2E; un endpoint protegido por entitlement devuelve 403 `entitlement-required`.

## Fase 3 · Configuración, Navegación y Admin ✅
- CRUD de hobbies, módulos por hobby, content types, schemas versionados con atributos, categorías, tags, menús y ajustes de sistema (widgets y temas: tablas creadas; gestión en Fase 6).
- Validador de atributos dinámicos (librería interna usada luego por Content).
- `GET /me/navigation` con composición y caché.
- Frontend admin: gestión de hobbies y **editor de schema** con vista previa; menú dinámico en la shell; `/explore`.

**Aceptación:** desde el panel se crea un hobby con un content type y schema publicado, se activa, y aparece en `/explore` y en el menú sin tocar código.

## Fase 4 · Content Engine ✅
- Items con atributos JSONB validados, relaciones, categorías, tags, imágenes (módulo `files` + S3; SeaweedFS en local).
- Búsqueda FTS + autocompletado trigram, filtros por atributos.
- Propuesta de items por usuarios y cola de moderación.
- Frontend: catálogo con filtros generados del schema, detalle de item, formulario dinámico, búsqueda global.

**Aceptación:** un item propuesto pasa por revisión, se publica y se encuentra por título y por filtro de atributo.

## Fase 5 · Colección, Wishlist, Tracking y Listas ✅
- `user_hobbies`, `user_items`, `user_lists`; estados de tracking configurables por hobby_module.
- Perfil público con colección/wishlist/listas según privacidad; onboarding.
- Reportes y acciones de moderación básicas.
- Export CSV de la colección.

**Aceptación:** un usuario sigue un hobby, añade items a colección y wishlist, cambia estados en el kanban, crea una lista pública visible en su perfil; el límite `collection.max_items` se respeta.

## Fase 6 · Dashboard ✅
- `dashboards`, `dashboard_widgets`, `dashboard_templates`; widgets iniciales: resumen de colección, jugando ahora, wishlist top, últimos añadidos, estadísticas simples.
- Editor drag & drop, dashboard por defecto en `/home`, dashboards públicos, plantillas.

**Aceptación:** el usuario compone y guarda un dashboard, lo hace público y otro usuario lo ve.

## Fase 7 · Hobby piloto: Gaming + IGDB → **MVP** 🟦
- Configuración seed de Gaming: content types `GAME`, `DLC`, `PLATFORM`; atributos (plataformas, géneros, desarrolladora, editora, fecha, PEGI, modos); estados de tracking `PLAYING, COMPLETED, BACKLOG, DROPPED, ON_HOLD`.
- Módulo `integration` con conector IGDB (Twitch OAuth client credentials): import bajo demanda y sincronización incremental, `external_references`.
- Pulido de UX, rendimiento, accesibilidad básica (WCAG AA), textos legales, despliegue en staging.
- Hosting decidido ([ADR-041](08-registro-decisiones.md#adr-041): VPS Hetzner + Compose + Caddy) y S3 ([ADR-042](08-registro-decisiones.md#adr-042): Cloudflare R2). Pendiente de la persona responsable: comprar el dominio, crear VPS, buckets y cuentas, verificar el dominio en Resend (SPF, DKIM, DMARC) y seguir la [guía de despliegue](guias/03-despliegue.md).

**Aceptación:** beta cerrada con usuarios reales gestionando su biblioteca de juegos.

## Fase 8 · Social + notificaciones in-app ✅
Follow, amistades, bloqueos, activity feed (generado desde eventos), comentarios, reacciones, menciones; notificaciones in-app y preferencias.

**Aceptación:** un usuario sigue a otro y ve su actividad en el feed; reacciona y comenta con mención y el otro recibe las notificaciones; un perfil «solo amigos» solo lo ven los amigos; un bloqueo oculta perfil y actividad en ambos sentidos.

## Fase 9 · Notificaciones externas y OAuth2 ✅
Email transaccional y de resumen, Web Push (VAPID), `notification_deliveries` con reintentos; login con Google (OAuth2/OIDC) y vinculación de cuentas.

**Aceptación:** un aviso llega por email y push según las preferencias del usuario, con reintentos si el proveedor falla; un usuario entra con Google (cuenta nueva o existente) y vincula o desvincula Google desde su cuenta.

## Fase 10 · Comunidad ✅
Comunidades (por hobby o libres), miembros y roles, foros, topics, posts, moderación de comunidad.

**Aceptación:** un usuario crea una comunidad, otro se une y responde en un topic citando y mencionando, y el autor recibe los avisos; un topic de una comunidad pública aparece en el feed; en una privada solo leen los miembros y las solicitudes se aprueban; un moderador fija, bloquea, expulsa y banea; un post se puede reportar.

## Fase 11 · Noticias ✅
Fuentes RSS/API por hobby, importación programada, deduplicación, relación con items, widget de noticias.

**Aceptación:** la administración da de alta un feed RSS o Atom de un hobby y se importa solo cada cierto tiempo; la misma noticia no aparece dos veces; una noticia que nombra un juego sale en su ficha; los usuarios ven las noticias del hobby y el widget en su dashboard; una noticia se puede ocultar.

## Fase 12 · Reseñas, estadísticas y logros → **Beta abierta** ✅
`item_reviews` con nota media en items, estadísticas personales (proyecciones), logros configurables por reglas sobre eventos.

**Aceptación:** un usuario reseña un juego y su ficha muestra la nota media y el reparto; la reseña sale en su actividad y se puede reportar y borrar; al añadir su primer item o escribir su primera reseña desbloquea un logro y recibe el aviso; sus estadísticas muestran su colección por hobby y por mes, y otro usuario solo las ve si su privacidad lo permite; la administración crea un logro nuevo y se concede a quien ya cumple la regla.

## Fase 13 · Hobbies adicionales ✅
Por orden propuesto (cada uno = configuración + integración):
1. Anime / Manga — AniList
2. TCG — Scryfall (Magic), otras APIs según juego
3. LEGO — Rebrickable
4. Libros — Open Library
5. Series / Películas — TMDB
6. Warhammer — catálogo manual (sin API pública fiable)

**Aceptación:** cada hobby se añade **sin cambios de esquema** de BD; si alguno los requiere, se documenta como deuda del modelo. Cumplida: `V20` y `V21` solo insertan datos ([ADR-050](08-registro-decisiones.md#adr-050)); TCG con integración para Magic, Pokémon y Yu-Gi-Oh! (otros juegos, a mano).

## Fase 14 · Premium y pagos ✅
Planes PREMIUM / PREMIUM_PLUS con features concretas, Stripe Checkout, Customer Portal y webhooks ([ADR-011](08-registro-decisiones.md#adr-011)); antes de empezar, definir PREMIUM/PREMIUM_PLUS con datos de la beta (P6b), gestión de suscripción, facturación.

**Decidido:** una sola suscripción Premium a 4,99 €/mes o 49,99 €/año ([ADR-051](08-registro-decisiones.md#adr-051)); integración con Stripe en [ADR-052](08-registro-decisiones.md#adr-052).

**Aceptación:** un usuario ve los planes, empieza la prueba de 14 días con Stripe Checkout y, al llegar el webhook, tiene las ventajas de Premium (límites, temas, insignia, estadísticas avanzadas); gestiona o cancela en el Customer Portal y, al terminar la suscripción, vuelve al gratuito sin perder datos.

## Fase 15 · Marketplace ✅
Listings desde la colección, ofertas y contraofertas, transacciones con estados, feedback/reputación, reportes. **v1 sin pagos en plataforma**: los usuarios acuerdan pago y envío; la plataforma registra el acuerdo y el feedback ([ADR-011](08-registro-decisiones.md#adr-011)). Stripe Connect (pago con comisión y retención hasta la entrega) queda para una v2.

**Decidido:** reglas de la v1 en [ADR-053](08-registro-decisiones.md#adr-053).

**Aceptación:** un usuario anuncia un item de su colección; otro le hace una oferta (o contraoferta) y, al aceptarla, ambos acuerdan pago y envío por mensajes, el vendedor lo marca como enviado, el comprador confirma la recepción y los dos se valoran; la reputación aparece en el perfil; los anuncios se pueden reportar y retirar desde moderación. Cumplida (test de integración y prueba en el navegador).

> **Deuda técnica cerrada tras la Fase 15** (rama `deuda-tecnica`, ver [bitácora](09-bitacora-fases.md)): RGPD de colección y dashboards, moderación, emails editables, catálogo, ficheros, varias instancias, E2E y despliegue a producción.

## Fase 16 · Móvil nativo 🟦
Capacitor (Android primero), FCM, deep links, cámara, publicación en Google Play.

**Decidido:** la app carga la web desplegada; push por FCM HTTP v1; App Links con `assetlinks.json`; login con Google en el navegador del sistema con código de un solo uso; compilación en CI ([ADR-058](08-registro-decisiones.md#adr-058)).

**Aceptación:** en la app Android, un usuario entra (también con Google), recibe en el móvil el aviso de un nuevo seguidor y al pulsarlo abre su ruta; un enlace de HobbyCenter abre la app; puede subir una foto con la cámara; el CI genera el APK y el AAB firmado para Google Play. Cumplida en código y tests (envío a FCM, registro y baja de móviles, login desde la app y `assetlinks.json` con servidores falsos; build en CI). **Falta** lo que depende de la persona responsable: proyecto de Firebase, almacén de claves, cuenta de Google Play y dominio desplegado ([guía móvil](guias/04-movil.md)); con ellos, probar en un móvil real y publicar.

## Fase 17 · OCR ✅
Añadir items a la colección escaneando: código de barras (EAN/UPC) de juegos, LEGO y libros; texto/nombre de cartas TCG. Resultado = búsqueda de candidatos en el catálogo + confirmación del usuario.

**Decidido:** lectura en el dispositivo (BarcodeDetector/ZXing y Tesseract servido desde el propio dominio), candidatos del catálogo por código y por texto, y códigos aprendidos al confirmar ([ADR-059](08-registro-decisiones.md#adr-059)). Además, versión de la plataforma por fase y página de novedades por versión ([ADR-060](08-registro-decisiones.md#adr-060)).

**Aceptación:** en `/h/:hobby/scan` un usuario escanea (o escribe, o elige una foto de) el código de un libro y le aparece en el catálogo, también con el ISBN-10 equivalente; con un código desconocido busca el item, confirma «Es este» y el siguiente que lo escanee lo encuentra; con la foto del nombre de una carta obtiene la carta como candidata (aunque el OCR falle una letra) y la añade a su colección. `/changelog` muestra la última versión por defecto y cualquier otra con el selector. Cumplida: tests de integración (`ScanTests`, `ReleaseNotesTests`), E2E y prueba en el navegador (código EAN-13 leído de una imagen con ZXing y texto reconocido con Tesseract). La cámara en vivo comparte el mismo lector, pero no se ha probado con una cámara real.

## Fase 18 · IA ✅
Exploratoria. Candidatos: recomendaciones personalizadas, autocompletado de atributos al proponer items, resúmenes de noticias, detección de duplicados. Cada caso requiere ADR propio antes de implementarse.

**Decidido:** ayudas de IA solo para Premium con Claude Haiku 5.5 por defecto y proveedor intercambiable desde administración ([ADR-061](08-registro-decisiones.md#adr-061)); autocompletar fichas ([ADR-062](08-registro-decisiones.md#adr-062)) y resumir noticias ([ADR-063](08-registro-decisiones.md#adr-063)) con IA; recomendaciones y duplicados sin modelos de lenguaje ([ADR-064](08-registro-decisiones.md#adr-064)).

**Aceptación:** un usuario Premium rellena con IA la ficha de un juego que propone (valores no válidos descartados) y resume una noticia en su idioma, que se guarda para los siguientes; un usuario gratuito ve la oferta de Premium; la administración cambia de Claude a un proveedor compatible con OpenAI sin tocar código, ve el uso y el coste del mes, y al pasar el presupuesto las ayudas se apagan; la portada de un hobby muestra «Te puede interesar»; al proponer un item y al revisarlo se ven los posibles duplicados. Cumplida: tests de integración con proveedores falsos (`AiAssistTests`, `RecommendationTests`) y prueba en el navegador con un servidor falso de Claude. **Falta** (persona responsable): crear la clave de la API de Anthropic e introducirla en `/admin/ai`, y nombrar al proveedor en la política de privacidad.

> **Mejoras de experiencia tras la Fase 18** (versión 0.18.1, ver [bitácora](09-bitacora-fases.md)): menú propio por hobby y plegable, filtros orgánicos, disputas que se cierran, suscripción editable por administración, fuentes externas configurables sin código, apariencia personal e inicio con dashboards rotando, qué tipos se pueden vender, filtros orgánicos del mercado y nuevo sistema visual, mejoras de navegación y resumen y auditoría en administración, encontrar personas y menú con tus hobbies (ADR-065 a ADR-074).

## Fase 19 · Tiendas
Que las tiendas pequeñas (de juegos, cartas, LEGO, libros…) estén dentro de HobbyCenter: cuenta de tienda verificada con su página (logo, ubicación, horario, enlaces), catálogo de productos a la venta enlazado a los items del catálogo (precio, estado, existencias), visibles en el mercado y en la ficha de cada item junto a los anuncios de particulares, y contacto o reserva con la tienda. **Decidido ([ADR-075](08-registro-decisiones.md#adr-075))**:
- alta libre con insignia «verificada» que concede moderación;
- suscripción freemium para tiendas: gratis con productos limitados, y «Tienda Pro» con productos ilimitados, CSV, eventos, destacado y estadísticas (sin comisión por venta);
- compra por contacto y reserva;
- incluye importar inventario por CSV, eventos y torneos, tiendas cerca de mí y reseñas de tiendas. Las categorías ya indican si se pueden vender ([ADR-069](08-registro-decisiones.md#adr-069)).

## Fase 20 · Descubrir y empezar
- **Búsqueda global unificada**: un solo buscador que encuentra items, personas, tiendas, comunidades y temas del foro, con resultados agrupados y sugerencias mientras se escribe.
- **Primera experiencia**: que una cuenta nueva arranque su colección en minutos. Tras elegir hobbies, se ofrecen sus items más populares para marcar de golpe («¿Tienes alguno de estos?») y accesos a escanear e importar.
- **Controles de calidad en el CI**: formato del código, nombres de DTO únicos en la API y presupuesto del bundle.

## Fase 21 · Catálogo y comunicación
- Importaciones guiadas por hobby y detección de duplicados en bloque.
- Pantalla de items incompletos (sin portada o con datos a medias) para moderación.
- **Resumen por email** diario o semanal (comunidades, tiendas y personas seguidas) en lugar de un correo por aviso.

## Fase 22 · Comunidad segura
- Antispam y moderación preventiva: límites para cuentas nuevas, enlaces sospechosos y revisión del primer contenido de las cuentas nuevas.
- Pasada de accesibilidad (teclado y lector de pantalla) en los flujos principales.
- Más E2E: compra en el mercado, Premium en modo test y moderación.

## Fase 23 · Administración
Mejora de todo el panel de administración (`/admin`). Hoy tiene 24 pantallas como pestañas en una sola barra, ajustes en JSON, tablas sin orden ni acciones en bloque y la gestión de usuarios en un diálogo. Se hace en seis partes, cada una con su commit y sus pruebas:

1. **Estructura y navegación**
   - Menú lateral del panel agrupado por áreas: Resumen, Catálogo, Comunidad, Personas, Comercio, Contenido editorial, Configuración y Sistema. Los grupos viven en `menu_items`, como el resto del menú.
   - Buscador del panel (`Ctrl+K`): pantallas y entidades (personas por usuario o email, items, tiendas, comunidades).
   - Migas de pan.
   - El panel usable en el móvil.
2. **Resumen como centro de trabajo**
   - Una bandeja «Por hacer» que junta todas las colas (propuestas, reportes y revisión preventiva, disputas, tiendas sin verificar, items incompletos) con su antigüedad y acceso directo.
   - Tendencias de 30 días: altas, actividad, contenido publicado y suscripciones.
   - Estado del sistema: trabajos programados, integraciones con error, entregas de avisos fallidas y uso de la IA.
3. **Tablas y acciones en bloque**
   - Una tabla común del panel: ordenar por columna, filtros guardados en la URL, columnas a elegir, selección múltiple y exportar a CSV.
   - Acciones en bloque, con confirmación y registro en la auditoría:
     - items: publicar, rechazar, retirar;
     - propuestas;
     - reportes: resolver o descartar varios;
     - personas: suspender o reactivar.
4. **Personas y permisos**
   - Ficha completa de cada persona (`/admin/users/:id`) en lugar del diálogo:
     - perfil, suscripción y funciones;
     - sesiones abiertas, que se pueden cerrar;
     - lo que ha publicado;
     - reportes recibidos y hechos;
     - su historial en la auditoría;
     - notas internas de moderación.
   - Roles personalizados: crear roles con un conjunto de permisos y asignarlos. Los roles del sistema no se pueden borrar. El acceso sigue siendo por permisos y entitlements (ADR-006).
   - **Ver como esta persona** (soporte), con estas salvaguardas:
     - solo con el permiso `admin.impersonate` (por defecto, solo SUPER_ADMIN) y escribiendo el motivo;
     - nunca sobre otra cuenta con acceso al panel;
     - sesión aparte de solo lectura, que caduca a los 30 minutos;
     - franja fija en pantalla con «Estás viendo HobbyCenter como @usuario» y un botón para salir;
     - todo lo que intente cambiar algo se rechaza (publicar, comprar, pagar, cambiar contraseña o email, borrar);
     - queda en la auditoría (inicio, fin, motivo) y la persona lo ve en su historial de seguridad.
5. **Configuración sin JSON y comunicaciones**
   - Ajustes del sistema con formularios tipados y agrupados: interruptores, números con límites, listas como chips y textos en dos idiomas con `hc-i18n-input`. El backend valida cada ajuste.
   - Historial de cambios de configuración con quién y cuándo, y la posibilidad de volver al valor anterior.
   - Anuncios: avisos en la cabecera con fechas de inicio y fin, audiencia (todas las personas, con sesión, Premium o tiendas) y nivel (información o aviso). Sustituyen al ajuste `platform.announcement`.
   - **Comunicaciones a grupos de personas** (permiso `notification.broadcast`):
     - Destinatarios: por segmentos que se combinan (seguidores de un hobby, Premium, dueños de tiendas, cuentas nuevas, sin actividad en 30 días, idioma). Antes de enviar se ve cuántas personas lo recibirán.
     - Canales: bandeja, push y email. Por email solo a quien lo haya aceptado, con un tipo nuevo «Novedades y anuncios por email», desactivado por defecto (RGPD). Cada correo lleva baja en un clic.
     - Texto en español e inglés.
     - Antes de enviar:
       - vista previa;
       - «Enviarme una prueba»;
       - confirmación con el número de destinatarios;
       - se puede programar para una fecha.
     - Envío por lotes con la cola de entregas y sus reintentos, para no saturar el proveedor de email.
     - Historial de cada envío (quién, cuándo, a cuántas personas, entregados y fallidos) y registro en la auditoría.
6. **Calidad y cierre**
   - Accesibilidad con axe en todas las pantallas del panel.
   - E2E de los flujos de administración.
   - Guía de administración para quien administra (`Documentacion/guias/05-administracion.md`).
   - Versión 0.23.0 y documentación.

**Pedido además por el propietario del producto:** las comunicaciones a grupos de personas y «ver como esta persona» para soporte, las dos con las salvaguardas de arriba.

## Fase 24 · Cuentas, mensajes y colecciones ✅
La última gran actualización antes de la release. En seis partes, cada una con su commit y sus pruebas:

1. **Seguridad de las cuentas**
   - Verificación en dos pasos (TOTP con app de códigos y códigos de recuperación). Obligatoria para el equipo (`admin.access`) y para los equipos de tienda; opcional para el resto.
   - Pantalla «Seguridad» en los ajustes:
     - sesiones abiertas, que se pueden cerrar;
     - historial de inicios de sesión, cambios de contraseña y email, y veces que el equipo vio la cuenta.
   - Aviso por email al entrar desde un dispositivo nuevo.
2. **Mensajes directos entre personas**
   - Conversaciones privadas entre dos personas.
   - Con antispam (`ContentGuard`), bloqueos, reportes y límites para cuentas nuevas.
   - Una sola bandeja de mensajes que junta también los chats del mercado y de las reservas.
3. **Alertas de la lista de deseos**
   - Aviso cuando un item de la lista de deseos aparece en el mercado o en una tienda, si se quiere solo por debajo de un precio máximo.
   - Aviso cuando baja el precio de un producto de tienda que interesa.
4. **Traer tu colección**
   - Importar la colección desde un CSV, con un asistente que empareja cada fila con el catálogo (código de barras, ISBN o título parecido) y deja revisar las dudosas antes de guardar.
   - Exportar la colección en un formato abierto.
5. **Módulos por hobby coherentes**
   - Al apagar un módulo en un hobby (reseñas, mercado, seguimiento, noticias…), desaparece todo lo suyo en ese hobby: notas medias en las tarjetas, ordenar por valoración, secciones del perfil, estadísticas, widgets, avisos y búsquedas.
   - Una prueba recorre cada módulo para comprobarlo.
6. **Solidez técnica y cierre**
   - Tests unitarios del frontend en la sesión, el panel y las piezas compartidas (hoy hay 7 ficheros para 151 componentes).
   - Partir los servicios y pantallas más grandes (`MarketplaceService`, `CommunityService`, extras de tienda).
   - Revisión de rendimiento: consultas lentas, consultas repetidas e índices.
   - La colección consultable sin conexión.
   - Versión 0.24.0 y documentación.

**Fuera de esta fase (van en la release):** etiquetas para buscadores y redes sociales, sitemap, pruebas de carga y monitorización.

## Fase 25 · Visibilidad y personalización ✅
Pedida por el propietario del producto tras la Fase 24: una app con **más color** y en la que **cada persona decide cómo la ve**. Alcance acordado el 2026-11-30.

1. **Más color por defecto.**
   - Nueva paleta por defecto más viva: degradados suaves en cabeceras y tarjetas, y el **color de cada hobby** en su menú, sus cabeceras y sus tarjetas.
   - **Temas completos** para elegir en Ajustes → Apariencia (vivo —el nuevo por defecto—, pastel, retro, oscuro intenso y **«Sobrio»**, parecido al aspecto actual).
   - Cada persona puede **cambiar el color de cada hobby** para ella.
2. **Botones a elegir:** «Icono y texto» (por defecto, como ahora), «Solo icono» o «Solo texto».
   - Con «Solo icono», el texto sale en una etiqueta flotante y lo siguen leyendo los lectores de pantalla.
   - Se aplica a los botones de acción de toda la app con un único componente o directiva, no pantalla a pantalla.
3. **Letra y fondo:**
   - tamaño de letra (pequeña, normal, grande, muy grande) y tipo (normal o más legible);
   - fondo liso, degradado o con un patrón suave.
4. **Listas y tarjetas:**
   - vista por defecto de las listas (cuadrícula, lista o compacta);
   - qué datos salen en las tarjetas de items (nota, precio, estado en mi colección, tipo y fecha).
5. **Accesibilidad visual:**
   - modo de alto contraste;
   - paletas pensadas para el daltonismo;
   - animaciones normales o reducidas (y respetar la preferencia del sistema);
   - la prueba de accesibilidad (axe) se pasa con cada tema.
6. **Foro más claro.**
   - Las respuestas caen **en cascada**: la respuesta a un mensaje va debajo de él, sangrada y unida por una línea, hasta unos pocos niveles; más allá se muestra «en respuesta a @persona».
   - Mejor aspecto general de los temas: cabecera de cada mensaje, autor y fecha, votos y «solución» más visibles.
7. **Ajustes → Apariencia renovado.**
   - Vista previa en vivo: cada cambio se ve al momento y **se guarda solo** en la cuenta, así que el móvil y la web se ven igual.
   - Un botón **«Lo de siempre»** lo deja todo como venía.

**Fuera de esta fase:** temas creados por la persona con colores libres en todos los elementos, y personalizar la página de inicio (los paneles ya se pueden personalizar).

## Fase 26 · Coleccionismo a fondo ✅
Tras comparar HobbyCenter con las apps de referencia (BoardGameGeek, Goodreads, Letterboxd, Discogs, Backloggd, MyAnimeList, Cardmarket y Wallapop), el propietario del producto aprueba los tres bloques que faltan (2026-11-30). Cada parte lleva su commit y sus pruebas.

**Bloque 1 · Valor y ediciones**
1. **Ediciones y variantes.** Un item puede tener ediciones: año, idioma, formato o tirada, impresión y acabado (p. ej. foil). Cada copia de la colección puede indicar cuál es, y en el mercado y en las tiendas se dice qué edición se vende. Los campos de cada hobby se configuran desde administración, como los atributos.
2. **Valor de la colección.**
   - Valor estimado de cada item a partir de lo que se vende en el mercado y en las tiendas: mediana de los últimos 90 días, por edición y estado si hay datos.
   - Histórico de precio en la ficha del item.
   - Valor total de la colección y cómo ha cambiado, en las estadísticas de cada persona.
3. **Completar series y sets.** Vista «Mis series»: cuántos items de cada serie o expansión tienes («te faltan 12 de 180»), con barra de progreso y botón para añadir los que faltan a la lista de deseos. Usa las relaciones entre items que ya existen y una relación nueva «forma parte de».

**Bloque 2 · Registrar y motivar**
4. **Diario de actividad.** Anotar cada vez: una partida (con quién y quién ganó), una lectura, una sesión o un visionado, con fecha, duración y notas. El seguimiento y las estadísticas lo usan, y la actividad de amigos lo muestra si la persona quiere.
5. **Retos anuales.**
   - «Leer 30 libros en 2027», «jugar 50 partidas», «terminar 10 juegos».
   - Con su progreso en el inicio y en el perfil, y un aviso y un logro al cumplirlos.
6. **Tu año en HobbyCenter.** En diciembre, un resumen de lo añadido, terminado, jugado y valorado, por hobby, con una página bonita para compartir (sin datos privados).
7. **Calendario de lanzamientos.** Qué sale cada mes en tus hobbies (por la fecha de lanzamiento del catálogo), con aviso el día que sale algo de tu lista de deseos y vista de calendario o de lista.

**Bloque 3 · Comunidad y mercado**
8. **Intercambios sugeridos.** «Tú tienes lo que ella quiere y ella lo que tú quieres». Se cruzan las colecciones marcadas como «para intercambiar» con las listas de deseos, cerca o con envío. Desde la sugerencia se escribe un mensaje o se hace una oferta de intercambio en el mercado.
9. **Préstamos.** Apuntar a quién has dejado algo (persona de HobbyCenter o un nombre) y desde cuándo, con recordatorio opcional para pedirlo de vuelta. La otra persona, si está en la app, lo ve en «Me han prestado».
10. **Importar desde otras apps.** El importador de la colección reconoce los ficheros que exportan Goodreads, Letterboxd, BoardGameGeek y MyAnimeList, con sus columnas, valoraciones, fechas y estados.
11. **Edición en bloque de la colección.** Seleccionar varios items para cambiar el estado, la lista, la visibilidad, la ubicación o quitarlos de una vez.
12. **Pago protegido en el mercado** (Stripe Connect, ADR-011).
    - El comprador paga en HobbyCenter y el dinero se retiene hasta que confirma que lo ha recibido (o pasa el plazo).
    - Las disputas usan la retención.
    - Se implementa y se prueba en modo de pruebas; activarlo con dinero real necesita que el propietario del producto active Connect en su cuenta de Stripe.
    - **Hecho así (2026-11-30):** el propietario del producto pide dejarlo preparado pero sin aplicar. Hay modelo, estados, servicio y pruebas con una pasarela falsa, pero está desactivado y la web no lo muestra. Los pasos para activarlo están en el [ADR-106](08-registro-decisiones.md#adr-106).

**Cierre:** versión 0.26.0, novedades, pruebas E2E y de accesibilidad de las pantallas nuevas, y documentación.

## Fase 27 · Coleccionar sets ✅
El propietario del producto pide (2026-12-14) llevar «Mis series» ([ADR-101](08-registro-decisiones.md#adr-101)) a lo que hace quien colecciona sets, sobre todo de cartas. Diseño en el [ADR-116](08-registro-decisiones.md#adr-116).

1. **Sets de cartas a fondo.**
   - Cada set de cartas se forma solo con las cartas del catálogo que comparten edición (`setCode`). No hay que relacionarlas a mano.
   - La lista del set va por número de coleccionista y muestra la rareza de cada carta.
   - Filtros: todas, me faltan, las tengo, repetidas, y por rareza.
   - Cuenta las repetidas (las copias de más de una carta).
2. **Marcar rápido.**
   - Un toque en una carta la pone o la quita de la colección.
   - «Marcar por números» acepta «1-20, 35, 40» para marcar varias de golpe.
   - Se puede cambiar cuántas copias tienes sin salir del set.
3. **Explorar sets enteros.**
   - Todos los sets de un hobby, no solo en los que ya tienes algo, con buscador y filtro por juego.
   - Se puede seguir un set para empezar a completarlo.
4. **Sets propios.**
   - Una lista se puede marcar como set: eliges las cartas que quieras y vas marcando las que tienes, igual que en un set oficial.
   - Si es pública, otras personas pueden verla y seguirla para completarla con su propia colección.
5. **Sets como objetivo.**
   - Al seguir un set se puede marcar como objetivo (con fecha si se quiere) y pedir aviso cuando alguien venda lo que te falta.
   - Al completarlo hay aviso y logro.
6. **«Mis sets»** sustituye a «Mis series»: lo que sigues, tus sets propios y los que has empezado, primero los objetivos.

**Cierre:** versión 0.27.0, novedades, pruebas (backend `SetsTests`, unitarias, E2E `sets.spec.ts`, recorrido de humo, móvil y accesibilidad) y documentación. Hecho el 2026-12-15 (bitácora en [09](09-bitacora-fases.md)).

**Cierre:** versión 0.27.0, novedades, pruebas (backend, E2E, accesibilidad y móvil) y documentación.

## Fase 28 · Cartas por idioma, Cardmarket y buscador ✅
Segundo repaso como usuario de los hobbies con datos, más lo que pidió el propietario del producto (2026-12-19). Diseño en los [ADR-185](08-registro-decisiones.md#adr-185) a [ADR-191](08-registro-decisiones.md#adr-191).

1. **Cartas por idioma**, con filtro en «Mi colección» y cambio en bloque.
2. **Enlace a Cardmarket** en lugar del precio en las cartas de poco valor.
3. **Buscador** con otros nombres, expansión, número, errores al teclear y orden por precio.
4. **Arreglos del repaso:** expansiones mezcladas, imágenes que faltaban, fecha de fin, traducción de descripciones y detalles visuales.

**Cierre:** versión 0.28.0, novedades, pruebas y documentación. Hecho el 2026-12-20 (bitácora en [09](09-bitacora-fases.md)).

## Lanzamiento · Release pública v1.0 (aparcada)
**No se empieza hasta que lo decida el propietario del producto.** Contenido:
- staging;
- carga inicial del catálogo;
- SEO de las páginas públicas (renderizado en servidor o prerender, sitemap);
- auditoría de seguridad;
- pruebas de carga;
- copias de seguridad y su restauración;
- monitorización y alertas;
- textos legales;
- lanzamiento.
