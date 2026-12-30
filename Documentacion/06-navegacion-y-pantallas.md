# 06 · Navegación y pantallas

## Principios de navegación

- El menú **no está en código**: lo devuelve `GET /me/navigation` (o `/navigation/public`) a partir de `menu_items` filtrados por hobbies del usuario, módulos activos, permisos y entitlements ([03 · Navigation](03-dominios-ddd.md#navigation)).
- Los componentes de pantalla **sí** están en código; los menús solo apuntan a rutas existentes. Las rutas por hobby son genéricas (`/h/:hobby/...`) y se pintan con el schema del ContentType, así un hobby nuevo no necesita pantallas nuevas.
- **Selector de hobby** global: cambia el contexto (`/h/:hobby`) y el menú lateral.
- Layout responsive:
  - **Escritorio**: barra superior (logo, buscador global, selector de hobby, notificaciones, avatar) + menú lateral contextual.
  - **Móvil**: barra superior compacta + **barra inferior** (Inicio, Buscar, Añadir, Explorar, Perfil); siempre cinco botones en el mismo sitio ([ADR-217](08-registro-decisiones.md#adr-217)); «Añadir» abre un menú ([ADR-147](08-registro-decisiones.md#adr-147)); en las cartas, un botón grande de «Escanear» en lugar de «Explorar» ([ADR-151](08-registro-decisiones.md#adr-151)). El enlace de vuelta de una ficha lleva a la pantalla de la que se vino ([ADR-154](08-registro-decisiones.md#adr-154)). En la ficha (quien puede editarla) y en su formulario se sueltan imágenes arrastradas ([ADR-156](08-registro-decisiones.md#adr-156)) + menú lateral en *drawer*. El menú de las tres rayas es una cuadrícula de iconos que cabe en la pantalla, sin nada plegado ([ADR-220](08-registro-decisiones.md#adr-220)). Dentro de un hobby, una fila con la sección actual, que abre las demás en cuadrícula, y el juego ([ADR-221](08-registro-decisiones.md#adr-221)).
- Guards de Angular: `memberGuard` (todas las rutas exigen cuenta salvo las marcadas con `data: OPEN`, [ADR-130](08-registro-decisiones.md#adr-130)), `authGuard`, `permissionGuard(code)`, `entitlementGuard(feature)` (redirige a pantalla de *upgrade*), `moduleGuard(module)` (404 si el hobby no tiene el módulo).

## Mapa de rutas

### Público

Sin sesión solo se ven `/login`, `/register`, `/verify-email`, `/forgot-password`, `/reset-password`, `/auth/*`, `/unsubscribe`, `/contact` y `/legal/:doc`. El resto de esta tabla lo ve cualquiera con cuenta; sin ella lleva a `/login` y, al entrar, a donde se iba (ADR-130).

| Ruta | Pantalla | Fase |
|---|---|---|
| `/` | Inicio; sin sesión lleva a `/login` | 1 |
| `/login`, `/register`, `/verify-email`, `/forgot-password`, `/reset-password` | Autenticación; se vuelve al enlace con el que se llegó ([ADR-315](08-registro-decisiones.md#adr-315)); «Continuar con Google» si está configurado (Fase 9) | 2 / 9 |
| `/auth/callback` | Vuelta del login con Google: recupera la sesión y va a `returnUrl` | 9 ✅ |
| `/changelog?v=` | Novedades: cambios de la versión agrupados por tipo (Nuevo, Mejoras, Correcciones, Seguridad); sin `v`, la última; selector de versión | 17 ✅ |
| `/h/:hobby/scan` | Escanear (en un hobby con cartas se abre en «Carta», ADR-180; en un móvil la cámara se abre sola, y sin permiso avisa y lo vuelve a pedir, ADR-151): código de barras (cámara con lectura continua, foto o escrito) o cartas, una detrás de otra (contorno en vivo, botón o «Automático», y lo escaneado debajo; ADR-213 a ADR-215); resultados con «Añadir»; si el código no está, buscar el item y «Es este»; ISBN sin resultado → búsqueda en Open Library. Reconocer cartas y añadir exigen sesión. En el menú solo sale de serie en los juegos de cartas (V80) y en los hobbies nuevos que se marcan como escaneables al crearlos (ADR-114); la administración lo muestra u oculta por hobby en Hobbies › Menú, y los botones «Escanear» del catálogo y de la colección siguen al menú | 17 ✅ |
| `/auth/app-callback?code=` | Vuelta a la app móvil del login con Google: canjea el código y va a `returnUrl`; también la de vincular la cuenta (`?linked=`, `?linkError=`); abierta en un navegador, botón «Abrir la app» (ADR-129); con `?error=`, va a `/login` con el error | 16 🟦 |
| `/unsubscribe?token=` | Baja de un tipo de email desde el enlace del email (sin sesión; pide confirmación) | 9 ✅ |
| `/explore` | Explorar hobbies (tarjetas con icono y color) | 3 ✅ |
| `/u/:username` | Perfil público: banner y foto con su marco (en el propio se cambian tocándolos, con encuadre, y «Marco» abre el selector; [ADR-314](08-registro-decisiones.md#adr-314)); cabecera con seguidores, seguidos y amigos; botones seguir, amistad (añadir, solicitud enviada, aceptar, eliminar) y bloquear; enlace «Estadísticas y logros»; pestañas actividad, colección, wishlist, listas y dashboards (cada una respeta la privacidad) | 5 / 6 / 8 / 12 ✅ |
| `/u/:username/stats` | Estadísticas y logros: tarjetas (colección, wishlist, completados, reseñas, nota media, puntos); pestañas Colección (añadidos por mes, puntuaciones personales, completados por año, tabla por hobby; candado si no la muestra), Logros (desbloqueados y, para el dueño, pendientes con barra de progreso) y Reseñas | 12 ✅ |
| `/lists/:id` | Lista (pública, o privada para su dueño y con quien la comparte). El dueño la edita, comparte y borra; con permiso, los demás añaden, quitan y ordenan. Un buscador añade items sin salir de la lista ([ADR-180](08-registro-decisiones.md#adr-180)). «Guardar una copia» ([ADR-141](08-registro-decisiones.md#adr-141)) y «Guardar en Mis listas»; con cuenta, el enlace de una pública se abre aunque el perfil sea privado ([ADR-160](08-registro-decisiones.md#adr-160)). Quien no es su dueño puede donar lo que tiene en su colección; las donaciones se confirman o cancelan en la propia lista ([ADR-168](08-registro-decisiones.md#adr-168)). «Usar en otra lista» y «Añadir desde otra lista» ([ADR-146](08-registro-decisiones.md#adr-146)); buscador, orden y filtros del catálogo ([ADR-348](08-registro-decisiones.md#adr-348)) | 5 |
| `/d/:id` | Dashboard público (o propio) en modo vista, con enlace al perfil del dueño | 6 ✅ |
| `/legal/privacy`, `/legal/terms`, `/legal/cookies` | Textos legales (borradores pendientes de revisión legal) | 2 |
| `/forbidden`, `/upgrade?feature=` | Sin permiso / función no incluida en el plan (con enlace a `/premium` desde la Fase 14) | 2 / 14 |

### Usuario autenticado
| Ruta | Pantalla | Fase |
|---|---|---|
| `/` (inicio) | Accesos rápidos de cada uno ([ADR-347](08-registro-decisiones.md#adr-347)); si se eligió otra cosa en «Al abrir la app, ir a», la primera vez lleva allí. Dashboard por defecto del usuario (se crea desde la plantilla «Inicio» la primera vez), y nada más: su nombre, junto al saludo, abre un menú para cambiar a otro, elegir categoría, editarlo o ir a «Mis dashboards» ([ADR-288](08-registro-decisiones.md#adr-288)); invitación al onboarding si no sigue hobbies. No hay ruta `/home` aparte | 6 ✅ |
| `/onboarding` | 3 pasos: hobbies que sigo, privacidad y «Tu colección» (los populares de cada hobby para marcar «Lo tengo» / «Lo quiero», o escanear y buscar; Fase 20). Se ofrece desde el inicio mientras no sigas ningún hobby | 5 · 20 |
| `/search?q=&type=` | Búsqueda global (Fase 20): pestaña «Todo» con los mejores resultados de items, personas, tiendas, comunidades y temas, y una pestaña por tipo (items en tarjetas con paginación). En la barra superior, sugerencias agrupadas por tipo y «Ver todos los resultados» | 4 · 20 |
| `/h/:hobby` | Inicio del hobby. Fase 3: cabecera con color/icono y tipos de contenido, cada uno con enlace a su catálogo (ADR-113). Fase 5: resumen de mi colección. Desde la 0.27.13: lo mío, lo que hay en el hobby y sus secciones ([ADR-142](08-registro-decisiones.md#adr-142)). Desde la 0.27.19: las secciones principales primero y destacadas ([ADR-164](08-registro-decisiones.md#adr-164)), «¿Ya lo llevas en otra web?» y «Importar» ([ADR-167](08-registro-decisiones.md#adr-167)). En la cabecera de todas sus pantallas, un buscador del hobby ([ADR-165](08-registro-decisiones.md#adr-165)) Arriba, el dashboard elegido para ese hobby ([ADR-183](08-registro-decisiones.md#adr-183)) | 3 / 5 |
| `/h/:hobby/choose` | Elegir la sección antes de entrar en un hobby que se divide (en las cartas, el juego), con portadas y cuántas hay; `?next=` es la página a la que se iba ([ADR-124](08-registro-decisiones.md#adr-124)) | 27 |
| `/h/:hobby/catalog` | Catálogo con filtros generados del schema. Buscador y orden en una barra a lo ancho; la columna de filtros solo sale si el hobby tiene filtros (ADR-113). Con un solo tipo con items, se elige solo y no salen las pestañas de tipo. Sin resultados, «¿Buscabas…?» ([ADR-186](08-registro-decisiones.md#adr-186)) | 4 |
| `/h/:hobby/catalog/:type` | Catálogo filtrado por content type | 4 |
| `/h/:hobby/items/:id` | Detalle de item (atributos, relaciones, acciones: colección/wishlist/tracking/lista; en anime y manga, por dónde vas y votos por episodio; en las cartas, idioma de mis copias y enlace a Cardmarket; «Traducir» la descripción, [ADR-191](08-registro-decisiones.md#adr-191)) | 4 |
| `/h/:hobby/items/new` | Proponer item (formulario dinámico; con `content.item.write`, crear publicado). `?type=` preselecciona el tipo | 4 |
| `/h/:hobby/items/:id/edit` | Editar item (autor si no publicado, moderación, administración) | 4 |
| `/proposals` | Mis propuestas y su estado de revisión | 4 |
| `/h/:hobby/collection` | Mi colección: totales (items, unidades, valor, con seguimiento), búsqueda, filtro por estado y por copias ([ADR-183](08-registro-decisiones.md#adr-183)) y, en las cartas, por idioma ([ADR-189](08-registro-decisiones.md#adr-189)), orden, export CSV | 5 |
| `/h/:hobby/wishlist` | Mi lista de deseos (prioridad) | 5 |
| `/h/:hobby/tracking` | Mi seguimiento: kanban por estado, se cambia arrastrando; «+» suma un episodio o capítulo | 5 |
| `/lists` | Mis listas (crear, también a partir de otras; la edición está en `/lists/:id`), las compartidas conmigo, las guardadas y las de gente que sigues ([ADR-160](08-registro-decisiones.md#adr-160)) | 5 |
| `/import` | Importar (`?hobby=`, `?from=`): se elige el hobby (primero los que se siguen) y de dónde vienen los datos, y se cuenta qué se trae y qué hace falta ([ADR-267](08-registro-decisiones.md#adr-267)) | — |
| `/dashboards`, `/dashboards/:id` | Mis dashboards (alta en blanco o desde plantilla) y editor: nombre, hobby, tema, público, por defecto; añadir widgets, ordenar arrastrando y opciones de cada uno con vista previa; compartir como plantilla; borrar | 6 ✅ |
| `/feed` | Feed de actividad (propia, seguidos y amigos): tarjetas con reacciones y comentarios con menciones, «Ver más» por cursor; menú para borrar (autor o moderación) o reportar la actividad y botón para reportar comentarios | 8 ✅ |
| `/activity/:id` | Una actividad con sus comentarios (destino de las notificaciones y de los reportes; moderación la ve y la borra aunque no sea visible) | 8 ✅ |
| `/shop/new` | Crear una tienda (nombre, logo, descripción, ubicación, contacto, horario); al crearla pasas a ella (ADR-076) | 0.19.0 |
| `/shop/:slug` | Panel de la tienda: estado de verificación, tu papel y accesos | 0.19.0 |
| `/shop/:slug/profile` | Datos de la tienda (propietario o encargado) | 0.19.0 |
| `/shop/:slug/products` | Productos: buscar un item del catálogo, precio, existencias y estado; editar en la lista, ocultar o quitar; uso del plan (ADR-077). «Producto propio»: pack o lote fuera del catálogo con nombre, hobby, juego, descripción y fotos, que se edita con el lápiz (ADR-140) | 0.19.0 · 0.27.12 |
| `/reservations` · `/reservations/:id` | Mis reservas y cada reserva: estado, plazo, datos de recogida, acciones y conversación (ADR-078) | 0.19.0 |
| `/shop/:slug/reservations` | Reservas de la tienda: abiertas o todas; en cada una, confirmar y apartar, marcar como vendida con su importe o cancelar | 0.19.0 |
| `/shops` | Tiendas: buscar por nombre o ciudad, «Cerca de mí» (posición del navegador, no se guarda) y próximos eventos con «Apuntarme» (ADR-080) | 0.19.0 |
| `/shop/:slug/events` | Eventos de la tienda: crear (Tienda Pro), ver apuntados y cancelar | 0.19.0 |
| `/shop/:slug/stats` | Estadísticas de 30 días (Tienda Pro): visitas, reservas, ventas, ingresos, lo más vendido y apuntados | 0.19.0 |
| `/shops/pro` | Tienda Pro: comparativa con Gratis y suscripción mensual o anual | 0.19.0 |
| `/admin/shops` | Tiendas: por verificar, verificadas o todas; dar o quitar la insignia y suspender o reactivar | 0.19.0 |
| `/shop/:slug/team` | Equipo: añadir por usuario, cambiar papel, quitar o salir | 0.19.0 |
| `/s/:slug` | Página pública de la tienda (insignia de verificada, ubicación, horario, contacto; «Seguir» y número de seguidores desde la Fase 21). Un producto propio abre su ficha con fotos, descripción y «Comprar»; `?product=` la abre al llegar desde el mercado (ADR-140) | 0.19.0 · 21 · 0.27.12 |
| `/friends` | Pestañas: amigos, solicitudes (recibidas y enviadas), siguiendo, seguidores y bloqueados | 8 ✅ |
| `/messages` (Fase 24) | Bandeja única ([ADR-094](08-registro-decisiones.md#adr-094)): conversaciones, compras del mercado y reservas, con filtro (Todos, Personas, Mercado, Reservas), no leídos marcados y el último mensaje. Icono con contador en la cabecera; entrada «Mensajes» en el menú de la persona. «Nuevo mensaje» elige a la persona ahí mismo. En el ordenador, la lista queda al lado del chat ([ADR-313](08-registro-decisiones.md#adr-313)) | 24 |
| `/messages/:id` (Fase 24) | Conversación: burbujas, «Ver mensajes anteriores», escribir (Intro envía, Mayús + Intro nueva línea), borrar los propios y reportar los de la otra persona; lo nuevo llega al momento; los enlaces de la app salen con su título y su imagen, y «Enviar algo de la app» ofrece cualquier cosa ([ADR-315](08-registro-decisiones.md#adr-315)); se responde a uno concreto y se envían items ([ADR-313](08-registro-decisiones.md#adr-313)). Sin poder responder (bloqueo), lo explica. En el perfil público, «Enviar mensaje» (desactivado con el motivo si su privacidad no lo permite) y en Ajustes → Privacidad, «Quién puede escribirme» | 24 |
| `/messages/to/:username` (0.30.4) | El mismo chat con alguien a quien aún no se ha escrito; si ya hay conversación, la abre ([ADR-313](08-registro-decisiones.md#adr-313)) | 24 |
| Ficha del item (Fase 24) | Con el item en la lista de deseos: «Avisarme cuando esté a la venta» y «Precio máximo» ([ADR-095](08-registro-decisiones.md#adr-095)). El aviso dice dónde y a qué precio y lleva al anuncio o a la tienda | 24 |
| `/h/:hobby/collection/import` (Fase 24) | Traer mi colección ([ADR-096](08-registro-decisiones.md#adr-096)): subir un CSV o descargar la plantilla; revisar cada fila (encontrada, por confirmar —«¿Es…?»— o sin encontrar, con «Proponerlo»); importar lo marcado y ver el resumen. Botón «Importar» en Mi colección | 24 |
| Sin conexión (Fase 24) | La colección, las listas y la cuenta se ven con lo último que se cargó ([ADR-097](08-registro-decisiones.md#adr-097)), con el aviso «Sin conexión»; al cerrar sesión se borra esa copia del dispositivo | 24 |
| `/settings/appearance` (Fase 25) | «Al abrir la app, ir a» ([ADR-347](08-registro-decisiones.md#adr-347)). «Tu estilo» ([ADR-098](08-registro-decisiones.md#adr-098)): vista previa, tema de color (Vivo, Sobrio, Pastel, Retro, Oscuro intenso), color principal, color de cada hobby, botones, letra, fondo, esquinas, densidad, vista de listas, datos de las tarjetas y accesibilidad (contraste, colores, animaciones). Se aplica al momento y se guarda solo; «Lo de siempre» lo deshace todo | 25 |
| Temas de un foro (Fase 25) | Respuestas en cascada bajo el mensaje al que contestan (hasta 3 niveles, con línea de unión); mensaje inicial destacado | 25 |
| Ficha del item: ediciones (Fase 26) | Sección «Ediciones» con «Añadir edición»; en «Detalles de mi ejemplar», qué edición es mi copia (o «Añadir otra edición…»). Al vender en el mercado y al añadir un producto de tienda se elige la edición, y se ve en el anuncio y en la lista ([ADR-099](08-registro-decisiones.md#adr-099)) | 26 |
| Valor (Fase 26) | Ficha del item: «Valor estimado» con su base y la gráfica de precio por semana; Mi colección: valor estimado junto al de compra ([ADR-100](08-registro-decisiones.md#adr-100)) | 26 |
| `/h/:hobby/lists` | «Listas» del hobby, en tarjetas horizontales ([ADR-182](08-registro-decisiones.md#adr-182)) ([ADR-177](08-registro-decisiones.md#adr-177), antes «Mis sets», [ADR-116](08-registro-decisiones.md#adr-116)). Con sesión, pestañas «Lo mío» (objetivos, mis listas —también las vacías y las normales con algo del hobby— y expansiones y series; «Crear lista») y «Explorar» (`?tab=explore`: buscador, filtro por juego y «Ver más»). Sin sesión, solo «Explorar». Cada una es una ficha con portada (en las cartas, la más cara o la que elija el equipo, [ADR-173](08-registro-decisiones.md#adr-173)), clase, progreso y «Objetivo» o «Completa». `/h/:hobby/sets` y `/h/:hobby/series` redirigen aquí | 27 |
| `/h/:hobby/lists/:key` | Una expansión, una serie o una lista para completar: progreso y repetidas; «Seguir» o «Ponerlo como objetivo» (fecha y aviso de venta); «Lo que falta, a la wishlist»; filtros (todas, me faltan, las tengo, repetidas, rareza); «Marcar por números» («1-20, 35»); la lista en cuadrícula: tocar una carta abre su ficha; debajo, «Añadir» o −/+ para las copias ([ADR-219](08-registro-decisiones.md#adr-219)). En una lista propia: «Añadir a la lista», pública o privada, renombrar, borrar y quitar cartas. Sin sesión, las cartas abren su ficha; buscador, orden y filtros del catálogo ([ADR-348](08-registro-decisiones.md#adr-348)) | 27 |
| `/h/:hobby/journal` | Diario del hobby: entradas del año por meses, con su total; se corrigen o se borran. En la ficha del item, «Mi diario» y «Anotar» ([ADR-102](08-registro-decisiones.md#adr-102)) | 26 |
| `/goals` | Mis retos del año: crear uno de los de ese hobby o uno propio con su nombre (se cuenta con + y −); cambiar la meta y borrar, en el menú de cada uno ([ADR-316](08-registro-decisiones.md#adr-316)); también en las estadísticas del perfil y en el widget «Mis retos del año» | 26 |
| `/h/:hobby/releases` | Calendario de lanzamientos del mes, en calendario (se dibuja siempre) o en lista, con lo tuyo marcado y «Avísame cuando salga» ([ADR-103](08-registro-decisiones.md#adr-103), [ADR-178](08-registro-decisiones.md#adr-178)) | 26 |
| `/u/:username/year` · `/u/:username/year/:year` | Tu año en HobbyCenter: cifras, por hobby, terminados, lo más anotado, mejor valorados, logros y retos; para compartir | 26 |
| `/trades` | Intercambios sugeridos: con quién, qué tiene y qué quiere; escribirle o publicar el intercambio ([ADR-104](08-registro-decisiones.md#adr-104)) | 26 |
| `/loans` | Préstamos: lo que he prestado y lo que me han prestado. En la ficha del item, «Préstamo» y «Prestar»; en «Detalles de mi ejemplar», «Para intercambiar» | 26 |
| Importar y en bloque (Fase 26) | `/h/:hobby/collection/import` reconoce Goodreads, Letterboxd, BoardGameGeek y MyAnimeList; en Mi colección y la wishlist, «Seleccionar» y la barra «Cambiar» ([ADR-105](08-registro-decisiones.md#adr-105)) | 26 |
| Pago protegido (Fase 26) | En la transacción, sección «Pago protegido», oculta mientras esté desactivado ([ADR-106](08-registro-decisiones.md#adr-106)) | 26 |
| Compra en tiendas (Fase 26) | «Comprar» en la ficha del item y en la página de la tienda (diálogo con entrega, pago y total); `/reservations` pasa a ser «Mis pedidos y reservas»; «Venta directa» en Datos de la tienda ([ADR-107](08-registro-decisiones.md#adr-107)) | 26 |
| `/notifications` | Bandeja por días, con los mensajes de un mismo chat en una línea: icono y texto por tipo, enlace al destino, aceptar o rechazar amistad en línea; se marcan como leídas al abrir y se recarga sola al llegar un aviso. Campana con contador en tiempo real (SSE) en la cabecera | 8 ✅ |
| `/communities`, `/h/:hobby/community` | Comunidades (todas o de un hobby), [ADR-176](08-registro-decisiones.md#adr-176): cabecera de color con búsqueda; una rejilla con las mías, las demás y una tarjeta para abrir otra ([ADR-271](08-registro-decisiones.md#adr-271)) (miembros, temas y última actividad); «De qué se habla» si hay temas, y formulario de alta si se tiene `community.create` | 10 ✅ |
| `/c/:slug` | Comunidad: cabecera con su imagen o el color del hobby, descripción, «Nuevo tema», buscador en los foros, los últimos temas y los foros al lado ([ADR-180](08-registro-decisiones.md#adr-180)), unirse / solicitar / abandonar; para quien modera, editar (con imagen y cabecera), crear, ordenar y borrar foros, y borrar la comunidad | 10 ✅ |
| `/c/:slug/members` | Miembros en pestañas (activos; solicitudes y baneados para quien modera): aprobar, nombrar moderador, expulsar, banear | 10 ✅ |
| `/c/:slug/f/:forumId` | Foro: topics (fijados, bloqueados y sin leer marcados), abrir topic (`?new=1` abre el formulario), paginación | 10 ✅ |
| `/c/:slug/t/:topicId` | Topic: posts paginados (abre en la última página y salta al primero sin leer, marcado «Nuevos»), citar, editar, borrar, reportar; responder; menú de moderación (fijar, bloquear, mover a otro foro, borrar) | 10 ✅ |
| `/h/:hobby/news` | Noticias del hobby: imagen, título (abre la web original), fuente, fecha, idioma si no es el del usuario, resumen y etiquetas de los items relacionados; y un menú para compartir o resumir con IA; con `news.manage`, también relacionar y ocultar. En el móvil, foto entera y titular debajo ([ADR-289](08-registro-decisiones.md#adr-289)). También salen las 5 últimas en la ficha de cada item que mencionan y en el widget «Noticias» | 11 ✅ |
| `/marketplace`, `/h/:hobby/marketplace` | Mercado (de un hobby; en el general se elige en un menú con submenús, hobby › juego o tipo, [ADR-270](08-registro-decisiones.md#adr-270)): buscador, filtro venta / intercambio, orden (recientes, precio ascendente o descendente), panel «Filtros» (precio mínimo y máximo, condición, entrega, ubicación; el botón muestra cuántos hay activos), tarjetas con foto, precio, ubicación y vendedor; `?seller=` muestra los de un usuario y `?item=` los de un item. Aviso de que la plataforma no interviene en el pago | 15 ✅ |
| `/marketplace/:id` | Anuncio: fotos, precio, condición, cantidad, entrega, ubicación, descripción, vendedor con reputación. El comprador hace una oferta (importe y/o items de su colección, según el tipo) y, con una negociación abierta, la sigue (retirar, aceptar o rechazar una contraoferta) en lugar de ofertar otra vez; el vendedor ve las ofertas recibidas (aceptar, contraofertar en un diálogo con el importe, rechazar), edita o retira. Reportar | 15 ✅ |
| `/marketplace/sell?item=`, `/marketplace/:id/edit` | Vender o intercambiar un item de mi colección (desde «Vender el tuyo» en su ficha, si se tiene; sin `item`, se elige de la colección), con el precio orientativo ([ADR-179](08-registro-decisiones.md#adr-179)): tipo, precio y moneda, condición, cantidad, entrega, ubicación, descripción y hasta 6 fotos | 15 ✅ |
| `/marketplace/me` | Mis anuncios y ofertas, con «Anunciar algo», en pestañas: transacciones, ofertas (las que esperan mi respuesta destacadas) y anuncios con su estado | 15 ✅ |
| `/marketplace/transactions/:id` | Transacción: pasos Acordada → Enviada → Recibida, acciones según el rol (marcar enviado, confirmar recepción, cancelar, abrir disputa), mensajes entre las partes y, al terminar, valoración y «Actualizar mi colección» (explica qué se resta y se suma). Se actualiza sola al llegar un aviso y cada 15 s con la página visible | 15 ✅ |
| `/u/:username/feedback` | Reputación en el mercado: media, ventas, compras y valoraciones recibidas; enlace a sus anuncios. La ficha de cada item muestra cuántos lo venden y «Vender el tuyo»; el perfil público enlaza a la reputación | 15 ✅ |
| `/premium` | Planes: gratuito frente a Premium con sus límites y ventajas, precio mensual o anual (con el ahorro), «Probar 14 días gratis» / «Suscribirme» (Stripe Checkout) o «Gestionar suscripción» si ya es Premium; aviso de la promoción de fundador | 14 ✅ |
| `/settings/security` (Fase 24) | Seguridad ([ADR-093](08-registro-decisiones.md#adr-093)): verificación en dos pasos (QR y clave, código, 10 códigos de recuperación para copiar o descargar, regenerarlos, desactivarla), sesiones abiertas (este dispositivo, con verificación, cerrar una o las demás) e historial de seguridad. Con `?required=1&returnUrl=` viene del panel o de una tienda que la exige y, al activarla, vuelve allí. `/login` añade el paso del código (de la app o de recuperación), también al volver de Google (`?mfa=`) | 24 |
| `/settings/profile`, `/settings/account`, `/settings/privacy`, `/settings/notifications`, `/settings/appearance`, `/settings/data` | Ajustes (profile = foto, banner, marco y datos; account = contraseña —crearla si la cuenta es solo de Google— y cuentas vinculadas, Fase 9; notifications = tabla tipo × canal —bandeja, email, push—, resumen por email (Fase 21: «Recibir los avisos solo en el resumen» y vista previa del próximo) y avisos push en este navegador, Fases 8-9; data = export y borrado RGPD, sin contraseña si la cuenta no tiene). `subscription` (Fase 14) = plan, estado (prueba hasta, renovación, cancelación al final del periodo, pago pendiente), promoción y «Gestionar en Stripe» (Customer Portal); al volver de Checkout espera a que se active | 2 (se amplía por fase) |

### Administración (`/admin`, requiere rol admin)
| Ruta | Pantalla | Fase |
|---|---|---|
| `/admin` | Panel resumen | 3 |
| `/admin/hobbies`, `/admin/hobbies/:id` | Hobbies: datos, módulos (toggle + config), content types | 3 |
| `/admin/content-types/:id/schema` | **Editor de schema**: atributos (tipo, obligatorio, opciones, validación), vista previa del formulario, publicar versión. Debajo, «Expansiones»: qué atributos del esquema publicado hacen de código, nombre, número, rareza y grupo ([ADR-116](08-registro-decisiones.md#adr-116)), y cuáles deciden la portada ([ADR-173](08-registro-decisiones.md#adr-173)) | 3 |
| `/admin/categories`, `/admin/tags` | Taxonomías | 3 |
| `/admin/navigation` | Editor de menús con condiciones | 3 |
| `/admin/widgets` | Widgets y temas, en pestañas: catálogo de widgets, temas (alta y edición) y plantillas (ocultar o borrar las compartidas) | 6 ✅ |
| `/admin/items`, `/admin/items/pending` | Catálogo (tabla con filtros por hobby, estado y texto) y cola de revisión (publicar, rechazar con motivo, fusionar con un duplicado) | 4 |
| `/admin/reports` | Cola de moderación; desde la Fase 22 filtra por origen (todos, de personas, revisión preventiva) y marca los reportes automáticos | 5 · 22 |
| `/admin/catalog-quality?tab=&hobby=` | Calidad del catálogo (Fase 21): «Incompletos» (qué falta a cada item, con su prioridad, filtros por prioridad y por lo que falta con recuentos ([ADR-150](08-registro-decisiones.md#adr-150)) y «Completar», que al guardar vuelve a la lista) y «Posibles duplicados» (parejas con «Quedarme con este» y «No son el mismo») | 21 |
| `/admin/import?hobby=` | Importación guiada (Fase 21): hobby y fuente, búsqueda con selección múltiple (avisa de lo ya importado y de títulos parecidos) e importación en lote con su resultado | 21 |
| `/admin/billing` | Planes y suscripciones: tabla feature × plan (interruptor y límite; vacío = sin límite; editable con `admin.billing.write`, precios solo de lectura; los planes inactivos al final) y suscripciones de Stripe con filtro por estado y recuentos | 14 ✅ |
| `/admin/achievements` | Logros: alta (código, icono, hobby o todos, nombre y descripción es/en, métrica, valor, puntos, orden, activo), editar, borrar; cuántos lo tienen | 12 ✅ |
| `/friends` | Amigos: buscador de personas, «Personas que quizá conozcas» con amigos en común, pestañas con recuento (amigos, solicitudes, siguiendo, seguidores con «Seguir también», bloqueados) (ADR-073) | 0.18.1 |
| `/admin` | Resumen: por atender, seguridad y actividad (cada cifra lleva a su pantalla), «Todo al día» si no hay nada, y las secciones (ADR-072) | 0.18.1 |
| `/admin/audit` | Auditoría:<br>• gráfica por día y familia, que filtra el día al pulsar una barra;<br>• acciones, personas e IPs más repetidas;<br>• atajos (accesos fallidos, sesiones reutilizadas…) y periodos (hoy, 7 y 30 días);<br>• filtros en la URL como chips que se quitan uno a uno;<br>• línea de tiempo por días con nombres legibles, en la que persona, objeto e IP filtran al pulsarlos;<br>• detalle desplegable y exportación a CSV.<br>La ficha de usuario enlaza a «Ver su actividad» | 0.18.1 |
| `/admin/disputes` | Disputas del mercado: abiertas (o también resueltas), conversación y resolución a favor del vendedor o del comprador con nota | 0.18.1 |
| `/admin/ai` | Inteligencia artificial: proveedor (Claude o compatible con OpenAI), modelo, URL, clave (solo escritura, «Quitar la clave»), precios, presupuesto mensual, funciones activas, «Probar conexión» y uso del mes por función con coste estimado (permiso `ai.manage`) | 18 ✅ |
| `/admin/releases` | Novedades: versiones con fecha, título y cambios (es/en), borrador o publicada; editar y borrar (permiso `system.release.manage`) | 17 ✅ |
| `/admin/news-sources` | Fuentes de noticias: alta (nombre, hobby, URL del feed, idioma, intervalo, importación automática) que importa al momento, editar, pausar, «Importar ahora» con el resultado, último error y borrar (con sus noticias) | 11 ✅ |
| `/admin/integrations` | Integraciones: credenciales (cifradas, nunca se muestran), activar, cron, mapping de ids (JSON), probar conexión, importar populares / importar todo (con avance y «Detener», ADR-128) / sincronizar ahora, últimos jobs con estadísticas y búsqueda para importar items; las que no piden claves muestran «No necesita credenciales»; el buscador de importación de cada tarjeta es solo de su proveedor (en el catálogo de un hobby con varios, como TCG, hay uno por proveedor, independientes) | 7 / 13 ✅ |
| `/admin/notifications` | Notificaciones en pestañas: canales (interruptor global, aviso si no está configurado, entregas de 7 días) y textos de email y push por tipo | 9 ✅ |
| `/admin/users` | Usuarios: búsqueda, filtro por estado, diálogo con estado, roles y funciones (concesiones) | 2 |
| `/admin/plans` | Planes y features | 2 (solo lectura) / 14 |
| `/admin/reports` | Reportes abiertos y cerrados: enlace al objetivo, resolver o descartar con nota y, en actividades, comentarios y posts, «Resolver y borrar» | 5 (ampliada en 8 y 10) |
| `/admin/settings` | Ajustes de sistema | 3 |

## Menú por defecto (seed)

```
MAIN (visitante):     (no hay menú: solo entrar y crear cuenta, ADR-130)
MAIN (autenticado):   Inicio · Mis listas · Importar · Actividad · Explorar · Comunidades · Mercado · Tiendas (Buscar, en la barra superior, que dentro de un hobby busca en él, y en la inferior del móvil; ADR-169) · [Selector de hobby]   (mensajes y notificaciones en la cabecera)
HOBBY (/h/:hobby):    Inicio del hobby · Catálogo · Mi colección[COLLECTION] · Escanear[COLLECTION] · Wishlist[WISHLIST]
                      · Seguimiento[TRACKING] · Comunidad[COMMUNITY]* · Noticias[NEWS]* · Mercado[MARKETPLACE]*
USER (avatar):        [Actuar como, solo con tiendas] · Mi perfil · Amigos · Mi colección ▸ (Estadísticas y logros · Mi año · Mis listas · Mis retos · Préstamos) · Compras y ventas ▸ (… · Crear una tienda) · Premium · Ajustes · Más opciones ▸ (Dashboards · Mis propuestas · Administración · Novedades) · Idioma y aspecto ▸ · [Ver como usuario, solo el equipo, ADR-292] · Cerrar sesión (ADR-169)
ADMIN:                según permisos config.* / content.* / admin.*
```
`[MÓDULO]` = visible solo si el hobby tiene el módulo activo. `*` = aparece en la fase correspondiente.

Cómo se ve ([ADR-114](08-registro-decisiones.md#adr-114)):
- En el menú lateral cada hobby es una sola entrada. Un hobby con secciones (los juegos de cartas) las lleva plegadas; se abren con su flecha y se recuerda en el navegador. Sus secciones (HOBBY) salen como pestañas encima de cada pantalla del hobby. En la barra van las cinco primeras del orden del menú y el resto en «Más»; el inicio del hobby las muestra todas como accesos ([ADR-115](08-registro-decisiones.md#adr-115)).
- Con sesión iniciada, idioma y tema están en el menú del avatar; sin sesión, en la barra superior.
- Ajustes: pestañas Perfil · Cuenta y seguridad (Cuenta, Seguridad, Suscripción) · Preferencias (Apariencia, Notificaciones, Privacidad) · Mis datos; dentro de un grupo, una segunda fila elige la página. Las rutas `/settings/*` no cambian.
- Inicio: los widgets vacíos ocupan una fila; con un solo tablero, editar y ver tableros van junto al saludo.
- Un item sin imagen muestra sus iniciales y el icono del hobby sobre su color.
- Al crear un hobby en `/admin/hobbies` se pregunta si sus productos se pueden escanear; si no, «Escanear» sale oculto en su menú.

## Panel de administración (Fase 23, [ADR-086](08-registro-decisiones.md#adr-086))

- Menú lateral por áreas: Resumen; Catálogo; Comunidad; Personas; Contenido editorial; Configuración; Sistema. Cada quien ve solo las áreas con alguna pantalla que puede abrir.
- Migas de pan sobre cada pantalla y, en el móvil, el menú detrás del botón «Secciones».
- Buscador del panel con `Ctrl+K`: pantallas, personas, items, tiendas y comunidades.
- `/admin/users?q=` abre la lista de personas ya filtrada; `/admin/reports?origin=people|automatic`, los reportes de personas o la revisión preventiva.
- Tablas del panel ([ADR-088](08-registro-decisiones.md#adr-088)): orden por columna, columnas a elegir, exportar CSV y acciones en bloque. `/admin/users` y `/admin/items` guardan filtros, orden y página en la URL; la cola de reportes tiene casillas y barra de acciones en bloque.
- Personas ([ADR-089](08-registro-decisiones.md#adr-089)):
  - `/admin/users/:id` es la ficha: cifras, sesiones (cerrarlas), notas internas, historial, «Cuenta y funciones» y «Ver como esta persona»;
  - `/admin/roles`: roles del sistema y personalizados, con editor de permisos agrupados.
- `/admin/settings`: ajustes agrupados con un control por tipo, último cambio, historial y «Volver a este valor» ([ADR-090](08-registro-decisiones.md#adr-090)).
- Comunicación ([ADR-091](08-registro-decisiones.md#adr-091)):
  - `/admin/announcements`: anuncios con vista previa, nivel, público y fechas;
  - `/admin/broadcasts`: envíos a grupos (editor con segmentos y recuento, prueba, enviar o programar, estadísticas);
  - la cabecera de la app muestra los anuncios vigentes, que se pueden cerrar.
- Mientras se ve como otra persona, una franja fija en toda la app dice a quién se ve, que es solo lectura y cuánto queda, y tiene «Salir».
- Resumen (`/admin`, [ADR-087](08-registro-decisiones.md#adr-087)):
  - «Por hacer», lo más antiguo primero y con «Atender»;
  - seguridad;
  - estado del sistema;
  - tendencias de 30 días con minigráfica y variación;
  - actividad;
  - accesos por área.

## Accesibilidad (Fase 22, [ADR-085](08-registro-decisiones.md#adr-085))

- Enlace «Saltar al contenido», lo primero con el teclado, que lleva el foco al contenido (`main#contenido`).
- Cada pantalla principal se comprueba con axe (WCAG 2.1 AA) en los E2E. Iconos sueltos con nombre accesible y grupos de filtros con etiqueta.

## Pantallas clave del MVP (descripción funcional)

1. **Detalle de item** — cabecera con portada, título, atributos principales; bloque de acciones del usuario (añadir a colección con cantidad/condición/precio/fecha/puntuación/notas, wishlist con prioridad, selector de estado de seguimiento con progreso, añadir a listas), cada acción visible solo si el hobby tiene su módulo; ficha completa, relaciones y botón «Reportar»; reseñas (Fase 12: nota media y reparto, la propia con nota 1-10, título, texto y spoilers, las demás con los spoilers ocultos y botón reportar) y noticias relacionadas (Fase 11).
2. **Catálogo** — barra de búsqueda, filtros laterales generados de los atributos `filterable` del schema, ordenación, vista grid/lista, scroll infinito.
3. **Mi colección** — misma rejilla con filtros + totales (nº items, valor estimado), acciones masivas, export CSV.
4. **Seguimiento** — vista kanban por estados configurados y vista lista; cambio de estado arrastrando.
5. **Editor de schema (admin)** — lista ordenable de atributos, panel de propiedades, vista previa en vivo del formulario resultante, aviso de versión al publicar.
6. **Dashboard** — widgets del catálogo `widget_definitions`, en una a cuatro columnas según el ancho. Cada uno mide lo que piden sus datos, con un tope y «Ver más» ([ADR-370](08-registro-decisiones.md#adr-370)), y entre todos no dejan huecos ([ADR-373](08-registro-decisiones.md#adr-373)); en edición se ordenan arrastrando (Angular CDK).
7. **Onboarding** — 3 pasos: hobbies → privacidad → «Tu colección»: por cada hobby seguido, sus items populares con «Lo tengo» y «Lo quiero»; el botón final cuenta los añadidos (Fase 20).

Los wireframes se añadirán en `Documentacion/pantallas/` al iniciar la fase de cada pantalla.

## Mejoras 0.18.1 <a id="mejoras-0181"></a>

- **Menú lateral plegable** (en el ordenador): «Principal», «Hobbies», cada hobby (se despliega al entrar en él) y la barra entera con el botón de menú; se recuerda.
- **Ficha del hobby en administración**: pestaña «Menú» para ocultar, renombrar y ordenar las entradas solo en ese hobby.
- **Catálogo y colección**: filtros orgánicos (sin opciones ni tipos vacíos; solo los estados que tienes).
- **Búsqueda externa**: con varias fuentes, «Elige la fuente» primero. En `/admin/integrations`, «Añadir una fuente desde una API» y borrar las propias.
- **Transacción en disputa**: «Lo he recibido: cerrar la disputa» (comprador) y «Acepto la devolución: anular» (vendedor).
- **Diálogo de usuario (admin)**: «Suscripción» con Premium hasta una fecha, +30 días, +1 año o quitarlo.
- **Ajustes › Apariencia**: «Tu estilo» con color principal, esquinas y densidad. Y «Ahorro de datos» (automático, siempre o nunca), que es de cada dispositivo (ADR-283).
- **Mercado**: chips de hobby y de categoría con su número de anuncios (solo los que tienen) y desplegables de estado, modalidad y entrega solo con opciones que tienen anuncios. «Vender el tuyo» solo en los tipos que se pueden vender; en administración, «Se puede vender» en cada tipo de contenido.
- **Chats entre usuarios** (transacción del mercado y reservas): los mensajes seguidos de la misma persona con menos de 5 minutos entre ellos se muestran juntos, y quién y la hora solo aparecen en el último del bloque; al pasar el ratón por un mensaje se ve su hora exacta (`shared/chat-groups.ts`).
- **Foros** ([ADR-079](08-registro-decisiones.md#adr-079)): la lista de temas muestra tarjetas con la puntuación, un extracto, el autor con avatar, la hora relativa, las respuestas y las insignias (fijado, cerrado, resuelto), y se ordena por activos, más votados, nuevos o sin respuesta. En el hilo, cada mensaje se vota (píldora ↑ puntuación ↓); el autor marca la solución, que se resalta y aparece bajo la pregunta. El cuadro de respuesta queda fijo al pie.
- **Tiendas (cierre de la Fase 19)** ([ADR-080](08-registro-decisiones.md#adr-080)):
  - la página pública de la tienda muestra la valoración, los próximos eventos y las opiniones;
  - el formulario de la tienda permite fijar su ubicación con «Usar mi ubicación actual»;
  - los productos se pueden importar por CSV (Tienda Pro), con el informe de las filas que no casan;
  - en una reserva vendida, el comprador valora la tienda con estrellas.
- **Reservar** ([ADR-078](08-registro-decisiones.md#adr-078)): en «En tiendas» de la ficha, «Reservar» con cantidad y mensaje. El mercado muestra también un bloque «En tiendas» con los productos de tiendas que cumplen los filtros.
- **En tiendas** ([ADR-077](08-registro-decisiones.md#adr-077)): la ficha de cada item lista las tiendas que lo venden, con precio, estado y existencias. La página pública de la tienda muestra sus productos y el panel de la tienda, su plan.
- **Actuar como tienda** ([ADR-076](08-registro-decisiones.md#adr-076)): en el menú del avatar, «Actuar como» cambia entre tu cuenta y tus tiendas. En modo tienda, el avatar es su logo y el menú lateral empieza por el bloque de la tienda (scope `SHOP`) con «Volver a mi cuenta».
- **Menú con tus hobbies** ([ADR-074](08-registro-decisiones.md#adr-074)): con hobbies seguidos, el menú lateral muestra solo esos (y el que visitas) con «Ver todos los hobbies (N más)»; en Explorar, estrella para seguir o dejar de seguir cada hobby.
- **Deshacer** ([ADR-073](08-registro-decisiones.md#adr-073)): al quitar un item de la colección o la wishlist, el aviso ofrece «Deshacer» y lo restaura con sus datos.
- **Navegación** ([ADR-071](08-registro-decisiones.md#adr-071)): cada página nueva empieza arriba y al volver atrás se recupera la posición; la pestaña del navegador lleva el título de la página («Portal 2 · HobbyCenter»); aviso «Sin conexión» bajo la barra superior; `/` o Ctrl+K enfocan el buscador global.
- **Sistema visual** ([ADR-070](08-registro-decisiones.md#adr-070)): campos contorneados y redondeados (buscadores en píldora); en las pantallas de un hobby, banda y títulos con su color; catálogo y colección con conmutador cuadrícula/lista, tarjetas con nota y marca «En tu colección»/«En tu wishlist», siluetas mientras cargan y estados vacíos con acción (p. ej. «Ir al catálogo» y «Escanear» en una colección vacía); ficha de item con la portada difuminada de fondo; perfil con portada y avatar grande. Lo mismo en búsqueda (sin resultados), explorar, listas, propuestas, notificaciones, seguimiento y administración; anuncios del mercado y recomendaciones con la marca de colección/wishlist.
- **Inicio**: un menú con el nombre del dashboard para cambiar a otro, fijar uno o rotarlos cada 15 s, 30 s, 1 min o 5 min, editar y ver todos ([ADR-288](08-registro-decisiones.md#adr-288)).

## IA, recomendaciones y duplicados (Fase 18) <a id="ia"></a>

- **Proponer item**: al escribir el título, «Ya hay items parecidos…» con enlaces; «Rellenar con IA» (Premium) rellena los atributos y la descripción vacíos y avisa de revisarlos; sin Premium, «Rellenar con IA (Premium)» lleva a `/upgrade?feature=ai.assist`. Solo aparece si la función está disponible (`/ai/status`).
- **Noticias**: «Resumir con IA» (Premium) muestra 2-3 puntos en el idioma del usuario bajo «Resumen automático (IA)»; sin Premium, enlace a Premium.
- **Portada del hobby**: «Te puede interesar» con hasta 8 items.
- **Revisión de propuestas** (`/admin/items/pending`): «Posibles duplicados» de cada propuesta con «Fusionar aquí».
- **Premium**: la comparativa incluye las ayudas de IA y las peticiones al día.

## Escanear (Fase 17) <a id="escanear"></a>

- El catálogo de cada hobby tiene el botón «Escanear». En la ficha de un item, quien edita el catálogo ve sus «Códigos de barras» aprendidos y puede quitarlos.
- La cámara se apaga al leer un código o salir. La primera vez que hace falta leer texto se descarga el lector (unos segundos).

## App móvil (Fase 16) <a id="app-movil"></a>

La app Android muestra la misma web (mismas rutas y pantallas, [ADR-058](08-registro-decisiones.md#adr-058)) con estos añadidos nativos:

- **Enlaces**: un enlace `https://<dominio>/<ruta>` abre la app en esa ruta (App Links); el botón atrás vuelve atrás o, en la raíz, cierra la app.
- **Avisos push**: al iniciar sesión pide permiso de avisos (Android 13+) y registra el móvil; al pulsar un aviso se abre su enlace; al cerrar sesión se da de baja.
- **Fotos**: los botones de subir foto (items, anuncios, comunidades) ofrecen cámara o galería.
- **Login con Google**: se abre en el navegador del sistema y vuelve a la app (`/auth/app-callback`).
- **Sin conexión**: página propia que dice qué falla, reintenta a la vista y entra sola ([ADR-143](08-registro-decisiones.md#adr-143)).

## Cambios de la deuda técnica (tras la Fase 15) <a id="deuda-tecnica"></a>

- **Diálogos**: todas las confirmaciones y peticiones de texto usan diálogos de Material (`shared/dialogs.ts`), nunca `confirm()` / `prompt()` del navegador.
- **Catálogo** (`/h/:hobby/catalog/:type`): número de items junto a cada opción de los filtros (facetas; una lista abierta larga se busca escribiendo y en el móvil van tras el botón «Filtros», [ADR-139](08-registro-decisiones.md#adr-139)), orden «Mejor valorados» y búsqueda, categoría, orden y filtros en la URL. En la ficha, editor de relaciones con otros items (con `content.item.write`) y descripción en el idioma del usuario; el formulario tiene «Descripción traducida».
- **Reseñas**: «Útil (n)», respuestas desplegables con formulario y borrado, y orden «Más recientes / Más útiles».
- **Colección**: en el seguimiento, fechas de inicio y fin; en «Detalles de mi ejemplar», «Datos propios» (pares nombre-valor). El tablero de seguimiento carga todo (antes, 100 items).
- **Noticias** (`/h/:hobby/news`): filtro por idioma; con `news.manage`, «Relacionar con un item» (diálogo con búsqueda) y quitar relaciones.
- **Perfil público**: «Reportar» en el menú.
- **Administración**: `/admin/reports` con el autor del contenido, «Avisar al autor», «Suspender su cuenta» (con `admin.user.write`) y «Resolver y retirar del catálogo» / «Resolver y hacer privada» para items y listas; `/admin/notifications` con la pestaña «Emails de cuenta»; `/admin/widgets` con superficie, esquinas y cabecera de color en los temas y «Pendiente de revisión · Aprobar» en las plantillas compartidas.
- **Bandeja**: avisos de moderación (enlazan a las condiciones) y de respuestas a reseñas.

### Puesta en marcha `/admin/setup` (ADR-110)

- Menú de administración, justo después del resumen («Puesta en marcha», icono `rocket_launch`, permiso `admin.access`).
- **Carga inicial del catálogo** (con `integration.manage`): campo «Items por fuente», botón «Hacer la carga inicial» y tabla de fuentes (hobby, fuente, estado, importados, última importación). Las que piden clave enlazan a Integraciones. Mientras alguna importa, barra de progreso y actualización cada 3 s.
- **Lo que falta**: lista de comprobaciones con su nivel, si están hechas y un botón «Ir» a la pantalla donde se arreglan. La del correo lleva además «Enviar correo de prueba», que dice a quién se envió o el error del servidor de correo (ADR-112).
- El resumen del panel (`/admin`) muestra un aviso si falta algún paso imprescindible.

### Ayuda y sugerencias (ADR-122)

- `/support` («Ayuda y sugerencias», menú del avatar): ideas con votos, búsqueda y orden, y «Mis solicitudes» (`?tab=mine`).
- `/support/new?kind=`: tipo, título, explicación, hasta 3 capturas y, en errores y ayuda, desde dónde se escribe (se puede quitar).
- `/support/:id`: estado, respuesta del equipo, voto o «Ya está solucionado» y conversación. Cerrada, solo se lee, con «Abrir otra» ([ADR-225](08-registro-decisiones.md#adr-225)). También se llega desde Mensajes (filtro «Ayuda») y desde los avisos.
- `/admin/support` y `/admin/support/:id` (Personas, permiso `support.manage`): cola con lo que espera respuesta primero; estado, tipo, respuesta visible y conversación.
- `/settings/app`: solo en la app Android; permisos de avisos, cámara y ubicación, con un botón para darlos ([ADR-126](08-registro-decisiones.md#adr-126)).
- `/settings/notifications`: «Enviarme un aviso de prueba» y, en la app Android, qué falta para recibir avisos ([ADR-123](08-registro-decisiones.md#adr-123)).

### Imágenes (ADR-137)

- Las portadas se ven enteras en todas las tarjetas y listas. En `/h/:hobby/items/:id` y en un anuncio del mercado, tocar la imagen la abre a pantalla completa, con ampliación y paso de una a otra.

### Listas de otras webs (ADR-135)

- `/h/:hobby/collection/import`: «Desde otra web», con la web y tu usuario, si ese hobby tiene alguna (anime y manga; cine y series). La revisión dice qué se añadirá al catálogo y ofrece ponerlo también en la colección. Con listas largas, las dudosas primero y «Mostrar más». Se importa por tandas, con avance, y se puede seguir si se corta.
- `/h/:hobby/tracking`: botón «Traer mi lista de otra web».
- `/admin/integrations`: tarjeta «Listas de otras webs» con las claves de MyAnimeList y Trakt; las importaciones dicen si la fuente ha pedido una pausa y si se han reanudado (ADR-136).

### Steam (ADR-133)

- `/h/gaming/steam` (en el menú de Videojuegos, [ADR-321](08-registro-decisiones.md#adr-321); `/steam` redirige; también desde «Importar» en Videojuegos): vincular la cuenta; después, totales, barras de los últimos 30 días y la lista de juegos con búsqueda, filtro y orden. Los que faltan en la colección se marcan y se añaden. Los logros de cada juego se despliegan en su fila. Mientras se actualiza, enseña por dónde va.
- Ficha de un videojuego: «En tu Steam», con el tiempo jugado y los logros, solo si se tiene allí.
- `/admin/integrations`: tarjeta «Steam» con la clave del servidor.
- `/auth/app-callback` reenvía a `/h/gaming/steam` la vuelta de Steam dentro de la app.

## 0.28.1 · Todo por hobby y volver atrás ([ADR-192](08-registro-decisiones.md#adr-192))

- **Filtro por hobby** (`hc-hobby-chips`), siempre con uno elegido y en la dirección (`?hobby=&section=`): `/admin/items`, `/admin/items/pending`, `/admin/catalog-quality`, `/admin/import`, `/admin/integrations`, `/admin/news-sources`, `/admin/achievements`, `/admin/reports`, `/admin/disputes`, `/lists`, `/trades`, `/loans`, `/marketplace`, `/marketplace/me`, `/proposals`, `/feed`, `/search` (solo los items) y las pestañas de listas, colección y lista de deseos de `/u/:username`.
- **Barra superior:** flecha «Atrás» en todas las pantallas menos el inicio. En el móvil ocupa el sitio del logo.
- **Subir arriba:** botón en las pantallas largas.
- **Pantallas vacías** con un botón para el siguiente paso (explorar, ver el mercado, proponer algo).
- **Móvil:** resultados de búsqueda y propuestas en dos columnas, entradas del menú de administración sin pisarse y conmutadores que no cortan el texto. Los formularios de noticias y logros se abren con un botón.

## 0.28.2 · Entre varios y gastos ([ADR-193](08-registro-decisiones.md#adr-193), [ADR-194](08-registro-decisiones.md#adr-194))

- **`/money` «Gastos y valor»** (menú del avatar, «Mi colección»; también desde las estadísticas): semana, mes o año, con flechas para ir atrás y filtro por hobby. Lo gastado frente a antes, valor, barras, línea, compras más caras y lo que sube y baja, con los números en una tabla. Dos widgets con lo mismo en pequeño.
- **Expansiones:** precio de cada carta, valor de lo que se tiene y coste de acabarla. En la ficha de una carta, la expansión es un enlace.
- **Mercado:** elegir unidades; las ofertas enseñan imagen, edición y valor de cada cosa.
- **Actividad:** «Amigos» o «Lo mío», con lo añadido de golpe en una sola tarjeta.
- **Perfil y ficha:** lo que se tiene en común, y qué amistades tienen ese item. Se puede recomendar algo a una amistad.
- **Primera visita:** `/login` explica qué es HobbyCenter; en la bienvenida, tres portadas por fila en el móvil y el botón de terminar siempre a la vista.
- **Administración:** el número de tareas pendientes junto a su entrada del menú; las propuestas con autor y descripción; los recuentos de calidad por hobby.
- **Móvil:** las pestañas se arrastran con el dedo, sin flechas. En el tablero de seguimiento hay que mantener pulsada una tarjeta para moverla, y se puede deshacer. La lista de lanzamientos se abre por hoy.

## 0.28.3 · Compras y ventas, y botones rápidos ([ADR-195](08-registro-decisiones.md#adr-195) a [ADR-198](08-registro-decisiones.md#adr-198))

- **`/ledger` «Compras y ventas»** (menú principal) y **`/shop/:slug/ledger`** (menú de la tienda): ganado o perdido, comprado, vendido y sin vender; barras por mes; lo que más y lo que menos ha dejado; y la lista, con «Vender» en cada fila. Filtros por hobby, año y moneda, en la dirección. `?sell=<item>` abre la venta de ese item.
- **Tarjetas de item:** añadir, copias, deseos y todos los estados sin entrar en la ficha, en cuadrícula y en lista. También en las listas, los paneles y el inicio del hobby.
- **Anime y manga** se abre eligiendo Anime, Manga, Manhwa, Manhua o Novelas ligeras (`/h/anime-manga/choose`).
- **Paneles:** el editor tiene «Sin límite».

## 0.28.4 · Balance, paneles y personalización ([ADR-199](08-registro-decisiones.md#adr-199) a [ADR-202](08-registro-decisiones.md#adr-202))

- **`/ledger` y `/shop/:slug/ledger`:** bloque «Balance» con hoy, ayer, esta semana, este mes u otros días, sus movimientos y «Descargar».
- **`/dashboards`:** cada panel propio se ve, se edita o se borra (con confirmación) desde su tarjeta. «De otras personas», con «Usar este panel» (o «Abrir mi copia» si ya se usa, [ADR-263](08-registro-decisiones.md#adr-263)), que también está en `/d/:id`. Se ordenan por valoración o fecha y se filtran por persona y hobby; en `/d/:id` se ve con mis datos o con los de su dueño ([ADR-264](08-registro-decisiones.md#adr-264)), se guarda y se valora ([ADR-262](08-registro-decisiones.md#adr-262)).
- **`/contact`** (menú del avatar, `/login` y `/support`): el correo y el texto de `/admin/settings`, con «Escribir un correo» y «Copiar la dirección» ([ADR-261](08-registro-decisiones.md#adr-261)).
- **`/admin/news-sources`:** «Fuentes recomendadas» del hobby elegido, con «Añadir e importar» ([ADR-260](08-registro-decisiones.md#adr-260), [ADR-280](08-registro-decisiones.md#adr-280)).
- **`/admin/integrations`:** «Sincronizar items» para todas las fuentes del hobby elegido, y «Volver a traer todo» en cada una ([ADR-279](08-registro-decisiones.md#adr-279)).
- **Inicio de un hobby:** «Personalizar» elige qué bloques salen; el menú es el de la administración ([ADR-321](08-registro-decisiones.md#adr-321)). En Ajustes → Apariencia, el tamaño de las tarjetas y el ancho de la pantalla.
- **`/admin/performance` «Rendimiento»**, en Sistema, junto a la auditoría.

## 0.28.12

- **Barra de abajo** ([ADR-236](08-registro-decisiones.md#adr-236)): dentro de un hobby, el botón del centro abre lo rápido de ese hobby; al elegir juego, los juegos.
- **Hobbies vacíos u ocultos** ([ADR-237](08-registro-decisiones.md#adr-237)): no salen en menús, filtros, Explorar ni primeros pasos. Se cambia en `/admin/hobbies/:id`, General.
- **Posibles duplicados** ([ADR-235](08-registro-decisiones.md#adr-235)): cada pareja dice en qué coincide y en qué no.
- **Puesta en marcha** ([ADR-238](08-registro-decisiones.md#adr-238)): paso «Revisar las fuentes de datos antes de abrir».

## 0.28.11 · Filtros completos ([ADR-231](08-registro-decisiones.md#adr-231))
- **Catálogo:** solo salen los filtros que sirven, con «N filtros más» si son muchos y el mínimo y el máximo en las cifras. En «Todos», los del tipo con más items: al usar uno se pasa a ese tipo.
- *(Sustituido en la 0.30.1 por [ADR-300](08-registro-decisiones.md#adr-300))* **`/ledger`, «Modo feria»** ([ADR-232](08-registro-decisiones.md#adr-232)): «Elegir de mi colección» y «Las que llevo»; al tocar una carta se suma a la venta, y abajo quedan el total y «Cobrar». `?fair=1` lo activa (enlace desde `/h/:hobby/fair`). También se elige desde la colección, en «Cambiar».
- **Ficha de una carta de One Piece:** «Precio de mercado (TCGplayer)».

## 0.28.10 · Modo feria ([ADR-227](08-registro-decisiones.md#adr-227))
- **`/h/:hobby/fair` «Modo feria»** (juegos de cartas): cámara con «Doy» y «Recibo», la última carta con su precio y su aviso, y la diferencia. «Ver» cierra la cámara y enseña la mesa: lo que queda por aclarar, los dos lados, el dinero, el sitio, la persona y «Registrar intercambio». Arriba, los intercambios de hoy.
- **Escanear** en un móvil o tableta ocupa toda la pantalla desde que se entra ([ADR-226](08-registro-decisiones.md#adr-226)).
- **Barra de abajo** ([ADR-228](08-registro-decisiones.md#adr-228)): Inicio, Buscar, el botón grande (Escanear, las secciones del hobby o el menú rápido), Añadir y Perfil, en todas las pantallas.
- **`/register`:** contraseña repetida, con botón para verla.
- **`/auth/app-callback?state=`:** la app pregunta cómo acabó lo que empezó en el navegador ([ADR-229](08-registro-decisiones.md#adr-229)).

## 0.28.9 · Lo tuyo, arriba ([ADR-222](08-registro-decisiones.md#adr-222) a [ADR-224](08-registro-decisiones.md#adr-224))

- **Menú principal:** «Compras y ventas» (`/ledger`). En el del avatar, «Mercado y pedidos» con «Mis anuncios y ofertas».
- **Chats** (directos, mercado, reservas y ayuda): los mensajes seguidos van en un bloque, con la hora una vez y sin «Tú» ([ADR-225](08-registro-decisiones.md#adr-225)).
- **Ficha de una carta:** el precio por idioma sale solo y dice si lo apuntaron otros o es estimado.

Solo en el móvil:
- **`/h/:hobby/collection` y `/wishlist`:** cifras en una línea, filtros tras un botón junto al buscador, e importar y exportar en «⋮».
- **`/h/:hobby/lists/:key`:** progreso y qué falta a la vista; seguir, objetivo, rareza, marcar por números y lo de la lista propia, en «Opciones».
- **`/h/:hobby`:** los botones de la cabecera, en una fila.

## 0.28.8 · Escáner en directo ([ADR-216](08-registro-decisiones.md#adr-216) a [ADR-218](08-registro-decisiones.md#adr-218))

- **`/h/:hobby/scan`:** reconoce la carta mientras se enseña y pone su nombre encima de la imagen. Al cogerla sale una ventana en el centro para elegir cuál es, su idioma y su estado, y confirmarla; «Confirmar cada carta» la quita.
- **En el móvil, con la cámara abierta**, solo se ve el escáner.

## 0.28.7 · Escanear muchas cartas ([ADR-213](08-registro-decisiones.md#adr-213) a [ADR-215](08-registro-decisiones.md#adr-215))

- **`/h/:hobby/scan`:** idioma y estado para todas; el contorno de la carta, verde cuando está bien; «Hacer foto» y «Automático»; linterna si el móvil la deja usar. Debajo, cada carta con su idioma, «+1», cambiarla o quitarla, y las dudosas con sus opciones para tocar la buena. «Varias fotos» lee las de la galería.
- **`/h/:hobby/scan/review` «Revisar lo escaneado»:** por elegir, sin idioma o con varias ediciones; idioma y estado de una o de muchas; «Todas están bien».
- **Tarjetas:** «Escaneada, por revisar». **Ficha:** el aviso con «Está bien». **Mi colección:** cuántas faltan.

## 0.28.6 · Series, anime, manga y videojuegos ([ADR-209](08-registro-decisiones.md#adr-209))

- **`/h/:hobby`:** cifras, «Continúa donde lo dejaste» con portadas grandes, «Tu cola» y, después, las invitaciones a importar o a poner un panel; tras lo más popular, «Explora por género».
- **`/h/:hobby/tracking`:** portadas, progreso y color por estado.
- **Ficha:** géneros y plataformas llevan al catálogo filtrado; la nota de la fuente, en un anillo.

## 0.28.5 · Intercambios, compras conjuntas y precio por idioma ([ADR-203](08-registro-decisiones.md#adr-203) a [ADR-206](08-registro-decisiones.md#adr-206))

- **`/ledger/trades` y `/shop/:slug/ledger/trades` «Intercambios»**, pestaña de «Compras y ventas»: cada uno con lo dado y lo recibido, la diferencia de ese día y la de hoy, y su gráfica. `?new=1` abre la ventana y `?give=` la abre con esa carta. Un lado puede ser solo dinero: sale como «Venta» o «Compra» ([ADR-276](08-registro-decisiones.md#adr-276)).
- **`/ledger`:** «Compra conjunta», que reparte el total según se escribe. `?buy=1` la abre. «Venta conjunta»: varias cosas vendidas por un importe. Al registrar, primero el hobby y el juego ([ADR-277](08-registro-decisiones.md#adr-277)).
- **«Añadir»** y el menú de cada carta («Lo he cambiado») llevan a las dos.
- **Ficha de una carta:** precio por idioma, con su enlace a Cardmarket.
- **`/settings/record` «Al apuntar»:** moneda, idioma, colección, cuentas y reparto.

## 0.28.13 a 0.28.15

- **Móvil** ([ADR-239](08-registro-decisiones.md#adr-239)): sin menú de secciones arriba; todo está en el botón central, sin nombre y con el menú en semicírculo a su alrededor ([ADR-278](08-registro-decisiones.md#adr-278)).
- **Catálogo** ([ADR-242](08-registro-decisiones.md#adr-242)): filtro «Cuándo salió».
- **`/h/:hobby/releases`** ([ADR-244](08-registro-decisiones.md#adr-244)): se llama «Calendario»; al tocar un día se apunta algo.
- **Paneles** ([ADR-245](08-registro-decisiones.md#adr-245)): uno por categoría del hobby y secciones de dos niveles.
- **Ficha del item**: fichas de las copias ([ADR-248](08-registro-decisiones.md#adr-248)) y «Dónde está» en los detalles ([ADR-249](08-registro-decisiones.md#adr-249)).
- **`/h/:hobby/collection`** ([ADR-249](08-registro-decisiones.md#adr-249)): filtro por sitio, y cambiarlo en bloque.
- **`/h/:hobby/decks`** y **`/h/:hobby/decks/:id`** ([ADR-250](08-registro-decisiones.md#adr-250)): mis mazos y cada uno, solo en juegos de cartas.
- **Sin conexión** ([ADR-251](08-registro-decisiones.md#adr-251)): la barra de aviso dice cuántos cambios faltan por enviar.

## 0.28.16

- **Dashboards** ([ADR-253](08-registro-decisiones.md#adr-253)): cualquier bloque puede medir 1 de alto, con su versión compacta; portadas grandes a partir de 2.
- **Resumen de administración** ([ADR-252](08-registro-decisiones.md#adr-252)): copias de seguridad atrasadas.
- **`/h/:hobby/releases`** ([ADR-255](08-registro-decisiones.md#adr-255)): pulsar un día añade un recordatorio, también en la lista, que lleva el mes encima. Sin botón «Apuntar».
- **Dashboards y `/money`** ([ADR-256](08-registro-decisiones.md#adr-256)): siguen el juego en el que se está; fuera, se elige con las categorías del hobby.
- **Repaso visual** ([ADR-257](08-registro-decisiones.md#adr-257)): `hc-pick-one` para elegir hobby, juego o tipo; `/marketplace/sell` por hobby; `/search` con portadas; `/settings` con menú lateral en el ordenador.

## 0.28.17

- **`/login`** ([ADR-258](08-registro-decisiones.md#adr-258)): en el paso del código, «Recordar este dispositivo 30 días».
- **`/settings/security`**: dispositivos recordados y «Olvidar todos».
- **`/admin`**: «Equipo sin verificación» y «Cuentas suspendidas» abren `/admin/users` ya filtrada (`?staffWithoutMfa=true`, `?status=SUSPENDED`); lo primero es también una casilla de la lista.

## 0.30.0

- **«Vender»** en la tarjeta, la ficha y la barra de varias elegidas en la colección: una ventana con el precio, su porcentaje y el idioma ([ADR-295](08-registro-decisiones.md#adr-295)). `/ledger?sell=<item>` abre la misma.
- **`/ledger`, `/ledger/trades` y el modo feria:** a qué porcentaje salió cada cosa y el total.
- **Ficha:** copias con − y +; idioma y edición con botones ([ADR-296](08-registro-decisiones.md#adr-296)).
- **Siempre un hobby elegido** ([ADR-297](08-registro-decisiones.md#adr-297)) en `/ledger`, `/ledger/trades`, `/money`, `/goals`, `/communities`, `/dashboards`, `/u/:username/stats` y `/u/:username/year`. Desaparecen «Todo junto», las tablas por hobby y «Todos los hobbies».

## 0.30.3

Menos cosas en cada pantalla ([ADR-306](08-registro-decisiones.md#adr-306)):

- Ajustes, en tres grupos: Perfil, Cuenta y seguridad (Cuenta, Seguridad, Suscripción, Mis datos) y Preferencias (Apariencia, Al registrar, Avisos, Privacidad), que se guardan solas ([ADR-307](08-registro-decisiones.md#adr-307)).
- Sin frase bajo el título cuando repetía el título o el estado vacío.
- **`/h/:hobby/catalog`:** «Proponer algo que falta» en el «⋮» del título. En el móvil, buscador y filtros en una fila, orden y fecha en otra, y la cuenta con la vista.
- **`/h/:hobby`:** «Importar» y «Personalizar» en el «⋮». Sin nada apuntado no sale el hueco del dashboard ni la invitación a importar repetida.
- **`/`:** sin hobbies ni nada guardado, solo «Empieza por tus hobbies».
- **`/h/:hobby/collection`, `/wishlist` y `/tracking` vacías:** solo qué hacer. En el móvil, un estado sin nada del tablero ocupa una línea.
- **`/settings`:** la barra de guardar sale al cambiar algo; tema, idioma y zona horaria se guardan solos.
- **`/lists`:** una sola tarjeta con una fila por lista ([ADR-308](08-registro-decisiones.md#adr-308)).
- **Botón central del móvil:** hasta cuatro opciones en semicírculo; si hay más, tres y el resto en una tarjeta de cuatro columnas ([ADR-309](08-registro-decisiones.md#adr-309)). En el orden del menú de administración; las tres del arco son las principales ([ADR-317](08-registro-decisiones.md#adr-317)).
- **Versión nueva:** la app se actualiza sola cuando no se está a mitad de nada; el icono de la barra es para no esperar ([ADR-317](08-registro-decisiones.md#adr-317)).
- **Portada del panel (`/admin`):** «Acciones rápidas» arriba: actualizar fuentes, importar noticias, traer más items, reanudar lo atascado y desbloquear todo en la propia cuenta ([ADR-318](08-registro-decisiones.md#adr-318), [ADR-319](08-registro-decisiones.md#adr-319)). En la ficha de una persona, «Desbloquear todo».
- **Inicio de un hobby:** sin «Qué puedes registrar»; lo de abajo se carga al llegar ([ADR-320](08-registro-decisiones.md#adr-320)).
- **`/search` sin resultados:** se elige el hobby y se busca en su fuente, o se propone ([ADR-320](08-registro-decisiones.md#adr-320)). **`/explore`:** una fila por hobby.
- **Menú del avatar:** «Contacto» en «Más opciones» (y dentro de Ayuda).

## 0.30.2

- **Ficha, inicio del hobby y tablero de seguimiento:** el progreso son los logros en los juegos, los episodios o capítulos en series, anime y manga, y la página en libros y cómics; si no hay nada que contar, no sale ([ADR-303](08-registro-decisiones.md#adr-303)).
- **Reseñas de la ficha:** media, reparto por estrellas que se toca para ver solo esas, y respuestas con el campo a todo el ancho ([ADR-304](08-registro-decisiones.md#adr-304)).

## 0.30.1

- **Campos** de toda la web, con su diseño propio ([ADR-298](08-registro-decisiones.md#adr-298)).
- **Ficha:** seguimiento con botones, progreso que se arrastra, fechas de un toque y la reseña empezando por la nota ([ADR-299](08-registro-decisiones.md#adr-299)).
- **Notas** de toda la web, con cinco estrellas y medias ([ADR-302](08-registro-decisiones.md#adr-302)).
- **`/h/:hobby/fair`:** una sola mesa para cambiar, vender o comprar, en cualquier hobby. Ya no hay modo feria en `/ledger`: su botón lleva aquí ([ADR-300](08-registro-decisiones.md#adr-300)).
- **`/h/:hobby/releases`:** «Pendientes de salir» arriba, y lo que tiene campanita, marcado en su día ([ADR-301](08-registro-decisiones.md#adr-301)).

## 0.30.6 ([ADR-321](08-registro-decisiones.md#adr-321))

- **`/activity/:id`:** debajo de la actividad, todo lo que hizo esa persona ese día en el mismo hobby, «Por actividad» o «Por elemento». Se abre pulsando la tarjeta en cualquier sitio libre.
- **`/money`:** se puede elegir cualquier hobby, aunque no tenga nada.
- **Móvil:** «Buscar», solo en la barra inferior; dentro de un hobby abre su catálogo ([ADR-322](08-registro-decisiones.md#adr-322)).

## 0.31.0 ([ADR-323](08-registro-decisiones.md#adr-323), [ADR-324](08-registro-decisiones.md#adr-324))

- `/raffles`: los sorteos para mí. La entrada del menú solo sale cuando hay alguno. La ventana de entrada sale una vez por persona.
- `/shop/:slug/raffles` y `/raffles/mine`: los que organiza una tienda verificada o una persona con permiso, que se da en su ficha de administración.
- `/admin/raffles`: preparar, publicar y sortear, con la misma elección de personas que los envíos.
- `/admin/announcements`: principal o secundario, «No se puede cerrar» y vista previa. Los secundarios salen en Inicio.
- `/admin/performance`: «Web» o «Administración».
- `/admin/audit`: en una alerta de sesión, las que siguen abiertas, para cerrar una o todas.
- `/admin/shops`: en el móvil, los botones debajo del nombre.
- `/shop/:slug` de una tienda ajena ofrece ir a su página pública.

### 0.32.0

- **`/h/:hobby/lists`**: tercera pestaña, «De la gente» (`?tab=people`, [ADR-330](08-registro-decisiones.md#adr-330)).
- **`/h/:hobby/catalog`**: con sección y más de un tipo, «Carta» y «Precintado» ([ADR-332](08-registro-decisiones.md#adr-332)).
- **`/h/:hobby`**: cada recomendación se puede quitar, con «Deshacer» ([ADR-328](08-registro-decisiones.md#adr-328)).
- **`/marketplace/transactions/:id`**: datos del envío de cada parte y botón para ponerlos; en `/admin/disputes` también se ven ([ADR-331](08-registro-decisiones.md#adr-331)).
- **`/settings/record`**: mantener en deseados lo que se consigue.

### 0.33.0

- **Sin conexión**: una pantalla que lo tapa todo, dice si es el servidor o la red y se quita sola; ya no hay barra ([ADR-335](08-registro-decisiones.md#adr-335)).
- **`/h/:hobby/items/:id`**: «Traducir» lo hace la propia ficha, del inglés al español ([ADR-334](08-registro-decisiones.md#adr-334)).
- **`/h/:hobby`**: «¿Qué toca ahora?» abre una ventana para empezarlo o pedir otra cosa ([ADR-336](08-registro-decisiones.md#adr-336)).
- **`/h/:hobby/collection`**: «Inventario en PDF» ([ADR-339](08-registro-decisiones.md#adr-339)) y, al seleccionar, «Anunciar en el mercado» ([ADR-338](08-registro-decisiones.md#adr-338)).
- **`/h/:hobby/releases`**: enlace para verlo en el calendario del móvil ([ADR-340](08-registro-decisiones.md#adr-340)).
- **`/messages`**: buscar por persona o por lo dicho; `/messages/:id?m=` abre el chat en ese mensaje ([ADR-341](08-registro-decisiones.md#adr-341)).

### 0.40.0

- **`/admin/hobbies`**, **`/admin/hobbies/:id`** (Módulos y Menú) y **`/admin/navigation`**: se colocan arrastrando por el asa, o con las flechas del teclado sobre ella ([ADR-381](08-registro-decisiones.md#adr-381)).
- **`/h/:hobby/scan/history/live`** y **`/h/:hobby/scan`**: la cámara del móvil ocupa todo el ancho, con la última carta y el total a los lados y los controles debajo, en el centro. A pantalla completa y en horizontal, llega a los bordes ([ADR-383](08-registro-decisiones.md#adr-383)).
- **`/h/gaming/steam`**: que el estado siga a lo que se juega, de serie puesto ([ADR-382](08-registro-decisiones.md#adr-382)).

### 0.39.0

- **`/ledger`** (y las cuentas de una tienda): «Antes y ahora», «Mes a mes» y «Lo que más ha cambiado»; cada apunte, con su antes y su ahora ([ADR-380](08-registro-decisiones.md#adr-380)).
- **`/ledger/trades`**: lo dado y lo recibido enfrentados, ese día y hoy. **`/money`**: lo que sube y lo que baja, en la misma escala.
- **`/h/:hobby/lists/:key`**, para el equipo: «Editar lista» en una expansión o una serie ([ADR-379](08-registro-decisiones.md#adr-379)).

### 0.38.0

- **Dashboards** en el ordenador: si caben, llenan justo la pantalla ([ADR-375](08-registro-decisiones.md#adr-375)).
- **`/h/:hobby/scan`**, **`/h/:hobby/scan/history/live`** y la cámara a pantalla completa: con el móvil escaneando, «¿Cuál es la tuya?» se contesta aquí y no en el móvil ([ADR-377](08-registro-decisiones.md#adr-377)).
- **Cámara a pantalla completa**: los colores de la última carta en vez de negro, la carta en grande a un lado y cómo va la tanda al otro ([ADR-378](08-registro-decisiones.md#adr-378)).
- **`/h/:hobby/scan`** en el móvil: encima de la cámara, cuántas copias van de la última carta y «+1» ([ADR-376](08-registro-decisiones.md#adr-376)).

### 0.37.0

- **Dashboards** en el ordenador: los bloques llenan siempre todo el rectángulo, sin huecos ([ADR-373](08-registro-decisiones.md#adr-373)).
- **Cámara del móvil a pantalla completa**: la cámara arriba, casi toda la pantalla, y debajo las cartas según salen ([ADR-374](08-registro-decisiones.md#adr-374)).
- **`/h/:hobby/scan`**: la cámara en su marco a un lado y las cartas al otro; en estrecho, debajo. Con el móvil enlazado, también las suyas. «Modo feria», arriba junto al historial.
- **`/h/:hobby/scan/history/live`**: igual, con la cámara siempre a la vista mientras se bajan las cartas.

### 0.36.1

- **Donde se ve la cámara del móvil**: si da pocas imágenes por falta de luz, se dice debajo ([ADR-372](08-registro-decisiones.md#adr-372)).

### 0.36.0

- **Barra de arriba**, en un hobby que se divide: el juego elegido, con un menú para cambiarlo sin salir del apartado ([ADR-369](08-registro-decisiones.md#adr-369)). En el móvil ya no hay una fila aparte para eso.
- **Dashboards** (`/d/:id`, inicio e inicio de un hobby): los bloques miden lo que piden sus datos; los largos se recogen con «Ver más» ([ADR-370](08-registro-decisiones.md#adr-370)). El editor ya no tiene tamaños.
- **Donde se ve la cámara del móvil**: tamaño, girar, invertir, acercar, resolución y pantalla completa ([ADR-371](08-registro-decisiones.md#adr-371)).

### 0.35.6

- **`/settings/app`**: permiso «Red local» ([ADR-368](08-registro-decisiones.md#adr-368)). Android lo pide solo la primera vez que el ordenador mira la cámara.
- Donde se ve la cámara del móvil: si va por el servidor porque la app es antigua o no tiene ese permiso, se dice debajo.

### 0.35.5

- La cámara del móvil se ve en vídeo aunque los dos no estén en la misma red ([ADR-366](08-registro-decisiones.md#adr-366)).
- Las noticias dicen «Fuente: …» en todos los sitios ([ADR-367](08-registro-decisiones.md#adr-367)).

### 0.35.4

- Donde se veía la cámara del móvil, «Cámara no conectada» si se para ([ADR-365](08-registro-decisiones.md#adr-365)).

### 0.35.3

- **`/h/:hobby/news`** y el widget de noticias: todas con el titular sobre su foto ([ADR-363](08-registro-decisiones.md#adr-363)).
- **`/h/:hobby/scan`**: al abrirla en el ordenador, el móvil enlazado abre su cámara. Interruptor en Escanear y en `/settings/app` ([ADR-364](08-registro-decisiones.md#adr-364)).

### 0.35.2

- La cámara del móvil se ve en vídeo en todas las pantallas de escanear del ordenador ([ADR-362](08-registro-decisiones.md#adr-362)).
- **`/h/:hobby/scan/review`**: las cartas por elegir, grandes y con sus datos; al lado, la cámara del móvil. En `/h/:hobby/scan` también se ve ([ADR-361](08-registro-decisiones.md#adr-361)).

### 0.35.1

- **`/h/:hobby/scan/history/live`** y la tanda en marcha: lo que ve la cámara del móvil ([ADR-359](08-registro-decisiones.md#adr-359)). En el móvil, un ojo sobre la cámara mientras se ve en otra pantalla.
- **`/open?to=`** (sin sesión): lo que abre un QR; en Android ofrece abrir la app ([ADR-360](08-registro-decisiones.md#adr-360)).

### 0.35.0

- **`/h/:hobby/scan`**: «Abrir sobres», con el sobre en el que se va, cuántas cartas y lo que valen; «Otro sobre» y «Terminar» ([ADR-357](08-registro-decisiones.md#adr-357)).
- **`/h/:hobby/scan/history`**: las tandas escaneadas, con la mejor carta de cada una.
- **`/h/:hobby/scan/history/:id`**: las cartas por sobre, lo que valían y valen, lo que costaron, cambiar el nombre y borrarla. Se pone al día sola. Con `live`, espera a la que se haga con otro dispositivo y enseña el QR ([ADR-358](08-registro-decisiones.md#adr-358)).

### 0.34.2

- **`/ledger`** y **`/shop/:slug/ledger`**: «Relacionar con el catálogo» en lo que no está enlazado, «Ya está en el catálogo» si hay algo con ese nombre, y la vista «Sin relacionar». También en las líneas de `/ledger/trades` y en los productos propios de `/shop/:slug/products` ([ADR-355](08-registro-decisiones.md#adr-355)).

### 0.34.1

- **`/h/:hobby`**: cabecera en una fila; «Seguir» solo a quien no lo sigue, y «Dejar de seguir» en el «⋮» ([ADR-349](08-registro-decisiones.md#adr-349)).
- **`/h/:hobby/news`**: cuatro noticias principales arriba y el resto debajo ([ADR-351](08-registro-decisiones.md#adr-351)).
- **`/h/:hobby`**: la oferta de traer los datos de otra web, solo a quien no los ha traído ([ADR-352](08-registro-decisiones.md#adr-352)).
- **`/h/:hobby/collection/import`**: «Desde otra web» y «Desde un fichero», cada uno en su recuadro con una «o» en medio.
- **`/h/gaming/steam`**: el estado que tendrá cada juego, y elegir otro para uno o para todos ([ADR-353](08-registro-decisiones.md#adr-353)).
