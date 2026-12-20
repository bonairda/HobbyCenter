# Estado actual del proyecto

> Punto de retorno para continuar el trabajo. Actualizar al cerrar cada fase.

**Fecha:** 2026-12-20 · **Última fase implementada: Fase 28 · Cartas por idioma, Cardmarket y buscador** (0.28.0, PR #70; [ADR-185](../08-registro-decisiones.md#adr-185) a [ADR-191](../08-registro-decisiones.md#adr-191)). Después, la 0.28.1 filtra todo por hobby, también la administración, y añade la flecha de volver ([ADR-192](../08-registro-decisiones.md#adr-192)). Antes, la Fase 27 · Coleccionar sets (0.27.0, en `main` con el PR #31). Después de ella, la 0.27.1: episodios, votos y orden por relevancia en anime y manga, y arreglos de la app móvil ([ADR-120](../08-registro-decisiones.md#adr-120), [ADR-121](../08-registro-decisiones.md#adr-121)), y la 0.27.2: ayuda y sugerencias, activar los avisos del móvil y permiso de ubicación ([ADR-122](../08-registro-decisiones.md#adr-122), [ADR-123](../08-registro-decisiones.md#adr-123)), y la 0.27.3: cartas divididas por juego y APK con un doble clic ([ADR-124](../08-registro-decisiones.md#adr-124), [ADR-125](../08-registro-decisiones.md#adr-125)), y la 0.27.4: permisos, ficheros y compartir en la app Android ([ADR-126](../08-registro-decisiones.md#adr-126)), y la 0.27.5: leer cartas enteras, importar una fuente entera y Google en la app ([ADR-127](../08-registro-decisiones.md#adr-127), [ADR-128](../08-registro-decisiones.md#adr-128), [ADR-129](../08-registro-decisiones.md#adr-129)), y la 0.27.6: HobbyCenter solo se ve con cuenta ([ADR-130](../08-registro-decisiones.md#adr-130)), y la 0.27.7: Pokémon con TCGdex, estados equivalentes y Google sin «Página no encontrada» ([ADR-131](../08-registro-decisiones.md#adr-131), [ADR-132](../08-registro-decisiones.md#adr-132)), y la 0.27.8: juegos, horas y logros de Steam ([ADR-133](../08-registro-decisiones.md#adr-133)) y menú que se pone al día solo ([ADR-134](../08-registro-decisiones.md#adr-134)), y la 0.27.9: traer tu lista de AniList, MyAnimeList, Letterboxd o Trakt ([ADR-135](../08-registro-decisiones.md#adr-135)), importaciones que esperan al límite de la fuente y se reanudan ([ADR-136](../08-registro-decisiones.md#adr-136)) , portadas enteras con visor a pantalla completa ([ADR-137](../08-registro-decisiones.md#adr-137)) y cabecera que no encoge, y la 0.27.10: manga, manhwa y manhua por origen ([ADR-138](../08-registro-decisiones.md#adr-138)), y la 0.27.11: filtros de las cartas por año, edición, Pokémon y más ([ADR-139](../08-registro-decisiones.md#adr-139)), y la 0.27.12: packs y lotes propios en las tiendas ([ADR-140](../08-registro-decisiones.md#adr-140)) y actualizaciones de Steam que ya no se cortan por un juego sin logros, y la 0.27.13: listas compartidas ([ADR-141](../08-registro-decisiones.md#adr-141)), inicio de cada hobby con contenido e importaciones juntas en `/import` ([ADR-142](../08-registro-decisiones.md#adr-142)) y pantalla sin conexión de la app que explica qué falla ([ADR-143](../08-registro-decisiones.md#adr-143); necesita APK nueva). El servidor en casa guarda las copias de 3 días y se puede abrir a internet sin Tailscale ([ADR-144](../08-registro-decisiones.md#adr-144), desactivado de serie). La 0.27.14 decide si hay conexión por si el servidor contesta y no cierra la sesión en un corte ([ADR-145](../08-registro-decisiones.md#adr-145)), crea listas a partir de otras ([ADR-146](../08-registro-decisiones.md#adr-146)) y arregla «Añadir» en el móvil ([ADR-147](../08-registro-decisiones.md#adr-147)). La 0.27.15 distingue items con el mismo título por año y, en cartas, por edición ([ADR-148](../08-registro-decisiones.md#adr-148)), conserva las pantallas al volver atrás ([ADR-149](../08-registro-decisiones.md#adr-149)), da prioridad a lo que falta en el catálogo ([ADR-150](../08-registro-decisiones.md#adr-150)) y rehace el escáner de cartas: botón en la barra del móvil, cámara que se abre sola, aviso de permiso y carta que se encuentra y se lee sola ([ADR-151](../08-registro-decisiones.md#adr-151), [ADR-152](../08-registro-decisiones.md#adr-152); sin probar con cartas reales). La 0.27.16 conserva lo ya cargado al volver de una ficha ([ADR-154](../08-registro-decisiones.md#adr-154)) y reduce los minutos del CI ([ADR-153](../08-registro-decisiones.md#adr-153)). La 0.27.17 hace que el escáner lea una foto de la carta, no el vídeo, y la borre después ([ADR-158](../08-registro-decisiones.md#adr-158); sin probar en un móvil). La 0.27.18 reconoce la carta por su dibujo, con una huella que calcula el móvil y compara el servidor con las portadas, y quita del texto leído lo que Tesseract no lee con seguridad ([ADR-159](../08-registro-decisiones.md#adr-159)). La 0.27.19 recoge la primera prueba con una persona que no conocía la app: listas guardadas y de gente que sigues, enlace de listas públicas, fichero de MyAnimeList completo, botones rápidos de seguimiento, relaciones de AniList, textos sin género, precio de Cardmarket en las cartas y lanzamientos por set ([ADR-160](../08-registro-decisiones.md#adr-160) a [ADR-162](../08-registro-decisiones.md#adr-162)); además, estados por tipo, secciones principales por hobby, buscador de cada hobby, DLC enlazados, aviso de importar y donaciones a listas ([ADR-163](../08-registro-decisiones.md#adr-163) a [ADR-168](../08-registro-decisiones.md#adr-168)), y una interfaz más sencilla con un solo buscador, botones que responden y estados editables por hobby ([ADR-169](../08-registro-decisiones.md#adr-169)), y una identidad visual propia con movimiento y un móvil más ordenado ([ADR-170](../08-registro-decisiones.md#adr-170), [ADR-171](../08-registro-decisiones.md#adr-171)). La 0.27.20 convierte «Mis sets» en «Listas», con todas las listas de cada persona, pone precio y portada SAR a las cartas renueva la ficha y las comunidades, separa los widgets por estado y deja pedir aviso de lo que aún no ha salido ([ADR-172](../08-registro-decisiones.md#adr-172) a [ADR-178](../08-registro-decisiones.md#adr-178)); está en `main` (PR #67) y en el servidor en casa. La 0.27.21 pone en portada de cada expansión su carta más cara ([ADR-173](../08-registro-decisiones.md#adr-173)), cuenta el precio de Cardmarket en el valor de la colección ([ADR-179](../08-registro-decisiones.md#adr-179)) y repasa la aplicación como usuario ([ADR-180](../08-registro-decisiones.md#adr-180)). La 0.27.22 actualiza cada noche los precios de las colecciones, quita los huecos de las listas y añade un dashboard por hobby y el filtro de copias ([ADR-181](../08-registro-decisiones.md#adr-181) a [ADR-184](../08-registro-decisiones.md#adr-184)). El repositorio es público desde el 2026-12-18: el CI vuelve a ejecutarse. También están en `main` la compra directa en tiendas y la revisión general (PR #30). En el servidor en casa, los datos de Docker están en el disco D y las copias en C (2026-12-17). La release pública es la Fase 29, aparcada. Staging (Fase 7) sigue sin montar y la app Android no está publicada.

## Fases

| Fase | Estado | Dónde |
|---|---|---|
| 0 · Diseño y arquitectura | ✅ en `main` | — |
| 1 · Infraestructura y esqueleto | ✅ en `main` | PR #1 |
| 2 · Identidad y Entitlements | ✅ en `main` | PR #2 |
| 3 · Configuración, Navegación y Admin | ✅ en `main` | PR #3 |
| 4 · Content Engine | ✅ en `main` | PR #4 |
| 5 · Colección, Wishlist, Tracking y Listas | ✅ en `main` | PR #5 |
| 6 · Dashboard | ✅ en `main` | PR #6 |
| 7 · Hobby piloto: Gaming + IGDB (MVP) | 🟦 en `main` (PR #7) · staging sin montar | — |
| 8 · Social + notificaciones in-app | ✅ en `main` | PR #8 |
| 9 · Notificaciones externas y OAuth2 | ✅ en `main` | PR #9 |
| 10 · Comunidad | ✅ en `main` | PR #10, PR #11 (deuda) |
| 11 · Noticias | ✅ en `main` | PR #12 |
| 12 · Reseñas, estadísticas y logros | ✅ en `main` | PR #13 |
| 13 · Hobbies adicionales | ✅ en `main` | PR #14 |
| 14 · Premium y pagos | ✅ en `main` | PR #15 |
| 15 · Marketplace | ✅ en `main` | PR #16 |
| Deuda técnica (tras la 15) | ✅ en `main` | PR #17 |
| 16 · Móvil nativo | 🟦 en `main` · publicación pendiente | PR #18 |
| 17 · OCR (+ novedades por versión) | ✅ en `main` | PR #19 |
| 18 · IA (solo Premium) | ✅ en `main` | PR #20 |
| 19 · Tiendas (0.19.0) | ✅ en `main` | PR #22; ADR-075 a ADR-080 (tiendas, Tienda Pro, productos, reservas, eventos, cerca de mí, reseñas, estadísticas; además foros con votos) |
| Mejoras de experiencia (0.18.1) | ✅ en `main` | PR #21; ADR-065 a ADR-073 (menús, filtros, disputas, sistema visual, navegación, resumen y auditoría de administración, buscar personas, deshacer) |
| 20 · Descubrir y empezar (0.20.0) | ✅ en `main` | PR #23; ADR-081 (búsqueda global, primeros pasos con populares, controles de calidad en el CI) |
| 21 · Catálogo y comunicación (0.21.0) | ✅ en `main` | PR #24; ADR-082 y ADR-083 (calidad del catálogo, importación guiada, resumen con lo que sigues, seguir tiendas) |
| 22 · Comunidad segura (0.22.0) | ✅ en `main` | PR #25; ADR-084 y ADR-085 (antispam, revisión preventiva, accesibilidad, E2E de flujos) |
| 23 · Administración (0.23.0) | ✅ en `main` | PR #26; ADR-086 a ADR-091 (panel por áreas y Ctrl+K, centro de trabajo, tablas y acciones en bloque, ficha de persona, roles, ver como, ajustes tipados, anuncios y envíos a grupos) |
| 24 · Cuentas, mensajes y colecciones (0.24.0) | ✅ en `main` | PR #27; rama `fase-24-cuentas-y-mensajes`; ADR-092 a ADR-097 (módulos por hobby, verificación en dos pasos y seguridad, mensajes directos y bandeja, alertas de la lista de deseos, importar la colección, solidez y sin conexión) |
| 25 · Visibilidad y personalización (0.25.0) | ✅ en `main` (PR #29) | rama `fase-25-personalizacion` (sale de la Fase 24); ADR-098 (temas, color por hobby, botones, letra, fondo, tarjetas, accesibilidad, foro en cascada) |
| 26 · Coleccionismo a fondo (0.26.0) | ✅ en `main` (PR #29); compra en tiendas, revisión general, mejoras técnicas, puesta en marcha (ADR-110) y arreglos de concurrencia (ADR-111), CSP, fuentes propias y dependencias vigiladas (ADR-112) estilo coherente con una sola escala de esquinas (ADR-113) y navegación por hobby en pestañas, ajustes agrupados y esquinas vigiladas (ADR-114) y secciones dentro del hobby, avatar en bloques y móvil a lo ancho (ADR-115) en la rama `revision-general` (PR #30) | rama `fase-26-coleccionismo` (sale de la Fase 25); ADR-099 a ADR-106 (ediciones, valor, series, diario y retos, lanzamientos y tu año, intercambios y préstamos, importar de otras apps y en bloque, pago protegido preparado y desactivado) |
| 27 · Coleccionar sets | ✅ en `main` | PR #31 |
| 28 · Cartas por idioma, Cardmarket y buscador | ✅ en `main` | PR #70 |
| 29 · Release pública v1.0 | ⏸️ aparcada hasta que la decida el propietario del producto | — |

Detalle de cada fase en la [bitácora](../09-bitacora-fases.md); plan completo en [07](../07-plan-por-fases.md).

## Para retomar

1. Fusionar el PR de la Fase 24 cuando su CI esté en verde. Antes de desplegarla: cada persona del equipo tendrá que activar la verificación en dos pasos la primera vez que entre al panel, y `INTEGRATION_ENCRYPTION_KEY` es obligatoria ([guía de despliegue](03-despliegue.md)).
2. **IA** (persona responsable): crear la clave de la API de Anthropic, introducirla en `/admin/ai` («Probar conexión») y nombrar al proveedor en la política de privacidad.
3. **Staging** (pendiente desde la Fase 7): seguir la [guía de despliegue](03-despliegue.md). Ahora incluye generar las claves VAPID y, si se quiere el botón de Google, crear el cliente OAuth en Google Cloud. En staging, probar con servicios reales: entrar con Google, activar el push en el navegador y recibir un email (Resend).
4. **Stripe** (pendiente de la persona responsable): crear la cuenta, el producto y los dos precios, el webhook y el Customer Portal según la [guía de despliegue](03-despliegue.md) (paso 7), y probar el alta real en modo test.
5. **App Android** (pendiente de la persona responsable): Firebase, almacén de claves, cuenta de Google Play y publicación según la [guía móvil](04-movil.md) (necesita el dominio desplegado para los App Links).
6. **Tienda Pro en Stripe** (persona responsable): crear sus precios mensual y anual y configurar `STRIPE_SHOP_PRICE_MONTHLY` y `STRIPE_SHOP_PRICE_YEARLY` (como los de Premium).
7. La **release pública es la Fase 29** y sigue aparcada hasta que la decida el propietario del producto.
8. **Pago protegido** (persona responsable, cuando se quiera): está preparado y desactivado. Los pasos para activarlo (Stripe Connect, pasarela, alta de vendedores, webhooks y `PROTECTED_PAYMENTS_ENABLED=true`) están en el [ADR-106](../08-registro-decisiones.md#adr-106).
9. Cada fase nueva sube la versión (`0.N.0`) y publica sus novedades ([guía de desarrollo](02-desarrollo.md#versión-y-novedades)).
10. **Uso diario del propietario desde su móvil**: empieza con su [ordenador como servidor](07-servidor-en-casa.md) (montado el 2026-12-16; se controla con la carpeta `Servidor`); más adelante, si quiere, un [VPS](06-servidor-personal.md). Lo que vaya encontrando marcará las siguientes mejoras.

## Decisiones pendientes

Ninguna (P6b quedó resuelta en la Fase 14, [ADR-051](../08-registro-decisiones.md#adr-051)).

## Deuda conocida

La deuda técnica de las fases 1 a 15 se cerró en la rama `deuda-tecnica` (ver [bitácora](../09-bitacora-fases.md)). Queda solo lo que depende de la persona responsable:

- Textos legales en borrador (revisión legal antes de la beta).
- Probar con servicios reales lo que solo se ha probado con servidores falsos: Stripe (y Stripe Connect para pagos en el mercado, que necesita la cuenta con Connect activado), Google OAuth, push, Resend, Rebrickable y TMDB con sus claves, e IGDB con credenciales (PEGI y web oficial tienen reintento automático si su API rechaza los campos).
- Montar staging y producción (guía de despliegue; el workflow ya despliega en ambos).
- Publicar la app Android y probarla en un móvil real (push, App Links, login con Google y cámara), según la [guía móvil](04-movil.md).

## Entorno local de referencia

- Node 24.22.3 (nvm), JDK 21 Temurin, Docker Desktop. Sin SDK de Android (la app se compila en CI).
- Cuentas de prueba: [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md) (admin y ana registradas en la BD local).
- BD local: hobby «Juegos de mesa» (tipo `GAME` con seguimiento, módulos Colección/Wishlist/Seguimiento/Listas activos, schema v3), items «Spirit Island» y «Catan»; ana sigue el hobby, tiene Spirit Island en colección (en curso), Catan en wishlist, la lista pública «Mis favoritos», un reporte abierto sobre Catan y su dashboard «Inicio» público (tema Atardecer, con una nota); admin tiene «Inicio» y «Mi estantería» (desde la plantilla Coleccionista).
- Comunidad «Club Retro» (pública, del admin) con ana como miembro y el topic «¿Vuestro juego favorito de la SNES?» (respuesta de ana citando y mencionando al admin).
- Social: admin sigue a ana y son amigos; ana tiene Portal 2 en colección («Jugando»), con una reacción 🔥 y dos comentarios del admin (uno con @ana).
- Premium: admin y ana tienen la promoción de fundador (3 meses de ventajas Premium desde V22) con plan gratuito. Para probar pagos en local: claves de test de Stripe en las variables `STRIPE_*` y la CLI `stripe listen --forward-to localhost:8080/api/v1/webhooks/billing`; también se puede apuntar `HOBBYCENTER_BILLING_API_URL` a un servidor falso (así se probó la fase).
- Reseñas: el admin tiene una reseña 9/10 de Portal 2 (con spoiler) y el logro «Primera reseña»; ana aún no tiene logros (los recibirá con su siguiente evento o al abrir sus estadísticas).
- Noticias: sin fuentes en la BD local. Para probar sin internet, servir un feed RSS con `python -m http.server` y darlo de alta en `/admin/news-sources` (en el perfil local se permiten URLs de `localhost`).
- Hobbies de V20 (Anime y manga, TCG, LEGO, Libros, Series y películas, Warhammer). En la BD local AniList, Scryfall y Open Library están activas (sin credenciales) e importados «Frieren», «Dune» y «Delver of Secrets»; Pokémon TCG y YGOPRODeck también activas, con una carta importada de cada una; Rebrickable y TMDB siguen inactivas (piden su clave gratuita).
- Hobby «Videojuegos» (sembrado por V10) con 3 juegos y 1 DLC importados de un IGDB falso. Para probar la integración en local sin credenciales reales: un servidor que imite Twitch e IGDB y arrancar el backend con `HOBBYCENTER_INTEGRATION_IGDB_TOKEN_URL`, `..._API_URL` e `..._IMAGE_URL` apuntando a él (los tests usan `IntegrationFlowTests` como referencia). Con credenciales reales basta con introducirlas en `/admin/integrations`.
