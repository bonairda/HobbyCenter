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

## Colocar arrastrando, Steam al día y la cámara en grande (0.40.0) — 2026-12-30

**Hecho** (V176): módulos, menús y hobbies se colocan arrastrando en administración ([ADR-381](08-registro-decisiones.md#adr-381)); con Steam, lo pendiente pasa a «Jugando» al jugarlo y vuelve a pendiente a las dos semanas sin abrirlo ([ADR-382](08-registro-decisiones.md#adr-382)); la cámara del móvil se ve igual de grande sin pantalla completa y, dentro de ella, los controles no se mueven y en horizontal llega a los bordes ([ADR-383](08-registro-decisiones.md#adr-383)).

**Se quita:** el campo «Orden» de la ficha de un hobby y las flechas del menú.

**Pendiente:** verlo con el móvil y las cartas del propietario.

## Compras y ventas en gráficas, y expansiones con sus promos (0.39.0) — 2026-12-30

**Hecho** (V175, tabla `set_edits`): la administración añade y quita cartas de una expansión o una serie ([ADR-379](08-registro-decisiones.md#adr-379)); compras y ventas, intercambios y «Gastos y valor» enseñan el antes y el ahora en gráficas ([ADR-380](08-registro-decisiones.md#adr-380)).

**Se quita:** `trade-chart` (la hace `hc-pair-chart`) y las listas de lo que más y lo que menos ha dejado.

**Límite conocido:** la fuente no dice con qué expansión salió cada promo; se añaden a mano, de una vez con un rango de números. El filtro por expansión del catálogo no enseña las añadidas.

## Todo a pantalla llena (0.38.0) — 2026-12-30

**Hecho** (V174, solo las novedades): en el ordenador, un dashboard que cabe llena justo la pantalla ([ADR-375](08-registro-decisiones.md#adr-375)); con el ordenador delante, la carta que lee el móvil se elige en él ([ADR-377](08-registro-decisiones.md#adr-377)); la cámara a pantalla completa toma los colores de la carta y enseña cómo va la tanda ([ADR-378](08-registro-decisiones.md#adr-378)).

**Arreglado:** abriendo sobres, una carta repetida se leía y no se añadía ([ADR-376](08-registro-decisiones.md#adr-376)). Entre 768 y 900 px, con el menú abierto, el nombre del juego de la barra de arriba no se leía: ahí se quita el logo.

**Pendiente:** verlo con el móvil y las cartas del propietario.

## Dashboards sin huecos y la mesa de escanear (0.37.0) — 2026-12-30

**Hecho** (V173, solo las novedades): los bloques de un dashboard llenan siempre el rectángulo ([ADR-373](08-registro-decisiones.md#adr-373)); la cámara del móvil a pantalla completa va arriba y las cartas debajo, con un marco propio que comparten todas las cámaras, y Escanear se reparte entre lo que enfoca y lo que sale ([ADR-374](08-registro-decisiones.md#adr-374)).

**Arreglado de paso:** a pantalla completa, la primera carta de una tanda echaba de ella en «En directo» y en «Revisar».

**Pendiente:** verlo con el móvil y las cartas del propietario.

## La cámara por el servidor, en su propio hilo (0.36.1) — 2026-12-30

**Hecho** (V172, solo las novedades; [ADR-372](08-registro-decisiones.md#adr-372)): el móvil recorta, comprime y envía la cámara fuera del hilo de la página. En local, frenado hasta dar lo que registró el móvil, pasa de 10 a 30 imágenes por segundo. Se avisa si falta luz.

**Arreglado de paso:** con una cámara lenta, el contorno de la carta no llegaba al ordenador, y «Cámara no conectada» tardaba hasta 16 s en salir. «Hacer foto» antes de la primera imagen de la cámara no hacía nada; ahora la foto sale con ella. Las novedades de la 0.36.0 no enseñaban los controles de la cámara, por un tipo que la pantalla no conoce; ahora una prueba lo vigila.

**Confirmado** por el propietario en su móvil: ya va fluida.

## Dashboards que se ajustan solos y la cámara a tu gusto (0.36.0) — 2026-12-30

**Hecho** (V171): el juego de cartas elegido va en la barra de arriba ([ADR-369](08-registro-decisiones.md#adr-369)); los dashboards se ajustan a los datos, con tope y «Ver más», y los importes nunca se parten ([ADR-370](08-registro-decisiones.md#adr-370)); la cámara del móvil se ve en el ordenador como cada uno quiera ([ADR-371](08-registro-decisiones.md#adr-371)).

**Cambios de diseño decididos:** nadie elige ya el tamaño de un bloque. La V171 borra los que había.

**Pendiente:** ver 1080p con un móvil y una wifi de verdad.

## La cámara del móvil, directa en Android 17 (0.35.6) — 2026-12-29

**Hecho** (V170, solo las novedades; [ADR-368](08-registro-decisiones.md#adr-368)): la app pide el permiso de red local, que Android 17 exige para conectar con el ordenador. El vídeo por el servidor prueba otro códec si uno falla, y cada dispositivo deja en el registro por dónde fue y cómo.

**Pendiente:** instalar la app nueva en el móvil y confirmarlo ahí.

## Vídeo de la cámara por el servidor (0.35.5) — 2026-12-29

**Hecho** (V169, solo las novedades; [ADR-366](08-registro-decisiones.md#adr-366)): vídeo comprimido por el servidor si no hay conexión directa, y el móvil ya no depende del aviso para enviar. Las noticias citan su fuente ([ADR-367](08-registro-decisiones.md#adr-367)).

**Pendiente:** confirmar la fluidez en un móvil de verdad.

## Cámara del móvil más fluida (0.35.4) — 2026-12-29

**Hecho** (V168, solo las novedades; [ADR-365](08-registro-decisiones.md#adr-365)): vídeo nítido desde el principio, H.264 y aviso de «Cámara no conectada».

**Pendiente:** confirmar la fluidez en un móvil de verdad.

## Noticias con foto y el móvil de cámara (0.35.3) — 2026-12-29

**Hecho** (V167; [ADR-363](08-registro-decisiones.md#adr-363) y [ADR-364](08-registro-decisiones.md#adr-364)):

- Todas las noticias con el estilo de las principales, también en el dashboard, y foto para las que llegaban sin ella.
- Vídeo del móvil más fluido: la señal va tal cual y el contorno aparte.
- La cámara del móvil se abre sola al entrar en Escanear en el ordenador.

**Pendiente:** probar la fluidez en un móvil de verdad.

## Elegir la carta escaneada (0.35.2) — 2026-12-29

**Hecho** (V166; [ADR-361](08-registro-decisiones.md#adr-361)):

- Las cartas posibles salen grandes, con nombre, rareza, tipo, ilustrador, precio y lo que se leyó.
- La cámara del móvil pasa a vídeo en tiempo real, con las imágenes de reserva ([ADR-362](08-registro-decisiones.md#adr-362)).
- La cámara del móvil se ve también en Escanear y en Revisar, que se pone al día sola.

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** decidir si se guarda una foto pequeña de las que no se reconocen.

## La cámara del móvil en el ordenador (0.35.1) — 2026-12-28

**Hecho** (V165, sin tablas; [ADR-359](08-registro-decisiones.md#adr-359), [ADR-360](08-registro-decisiones.md#adr-360)):

- Al escanear con el móvil, el ordenador enseña también lo que enfoca, sin guardar nada.
- El QR abre la app si está instalada, y sale también entrando por `localhost`.

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna.

## Abrir sobres con el escáner (0.35.0) — 2026-12-28

**Hecho** (V164, tablas `scan_sessions` y `scan_session_cards`; [ADR-356](08-registro-decisiones.md#adr-356) a [ADR-358](08-registro-decisiones.md#adr-358)):

- Las versiones de One Piece que llevaban el dibujo de la normal usan la foto de TCGplayer, y más de cien promos ya tienen.
- «Abrir sobres»: el escáner lee sin parar, separa por sobre y suma lo que vale.
- Historial de lo escaneado, con lo que valía, lo que vale y lo que costó.
- Lo que se escanea con el móvil se ve al momento en el ordenador, con la misma cuenta.
- Corregido: con mala conexión se entraba con los ajustes de la última vez que se cargó la cuenta, y cambiar la apariencia podía deshacer lo último guardado ([ADR-282](08-registro-decisiones.md#adr-282)).

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna. De One Piece, 18 versiones siguen sin foto propia porque ninguna de las dos webs la tiene.

## Relacionar compras y fotos de las promos (0.34.2) — 2026-12-28

**Hecho** (V163, sin tablas; [ADR-354](08-registro-decisiones.md#adr-354) y [ADR-355](08-registro-decisiones.md#adr-355)):

- Las cartas de Pokémon sin foto en TCGdex ni en pokemontcg.io usan la de TCGplayer. La migración vuelve a pedir solo las que no tienen.
- Las cartas nuevas de Pokémon llegan con la sincronización si se tiene el catálogo entero.
- Lo registrado en compras, ventas e intercambios sin estar en el catálogo se relaciona después con su ficha. También los productos propios de las tiendas.
- Corregido: al encender o apagar un módulo, si algo lo estaba leyendo en ese momento, podía quedarse el estado anterior ([ADR-111](08-registro-decisiones.md#adr-111)).

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna. Unas 40 cartas siguen sin foto porque ninguna de las tres webs la tiene.

## Noticias principales, cabecera compacta y sellados (0.34.1) — 2026-12-27

**Hecho** (V162, tabla `import_answers`; [ADR-349](08-registro-decisiones.md#adr-349) a [ADR-353](08-registro-decisiones.md#adr-353)):

- La cabecera del inicio de un hobby, en una fila.
- El enlace a Cardmarket de los precintados busca por las palabras que tienen los dos nombres. Gundam y Riftbound también enlazan.
- Cada página de noticias destaca cuatro principales, elegidas por lo que cuentan.
- Con más de 99 avisos o mensajes sin leer, la campana y el sobre se leen en voz alta como se ven («99+»).
- La oferta de traer los datos de otra web se quita al traerlos, por tipo de datos y en la cuenta, no en el navegador.
- En Steam se ve y se elige el estado de cada juego antes de ponerlo.
- Importar separa «otra web» de «fichero».

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna.

## Pantalla de inicio a tu gusto (0.34.0) — 2026-12-27

**Hecho** (V161, solo las novedades; [ADR-347](08-registro-decisiones.md#adr-347), [ADR-348](08-registro-decisiones.md#adr-348)):

- «Al abrir la app, ir a…»: Inicio, un hobby o el último que se usó.
- Accesos rápidos en Inicio, hasta 8, que se eligen y se ordenan.
- «Fijar en Inicio» desde cualquier pantalla, en el menú de la foto.
- Los filtros del catálogo, con buscador y orden, dentro de las expansiones y las listas.

**Desviaciones respecto al plan:** «Fijar en Inicio» iba a estar en el ⋮ de cada pantalla; muchas no lo tienen, y en el menú de la foto sirve para todas.

**Deuda / pendiente:** ninguna.

## Animaciones de carga (0.33.5) — 2026-12-27

**Hecho** (V160, solo las novedades; [ADR-346](08-registro-decisiones.md#adr-346)):

- Al entrar, el logo se monta mientras arranca la app.
- Una sola animación para esperar datos, `hc-loading`, en toda la app. 19 pantallas que se quedaban en blanco ya la enseñan.
- Los iconos de los botones redondos, centrados también con la letra del móvil agrandada ([ADR-345](08-registro-decisiones.md#adr-345)): la causa que se dio en la 0.33.4 era otra.

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna.

## Iconos centrados (0.33.4) — 2026-12-27

**Hecho** (V159, solo las novedades; [ADR-345](08-registro-decisiones.md#adr-345)):

- Los iconos de los botones redondos no se apoyan en la línea de texto. No bastaba: se completa en la 0.33.5.

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna.

## Pasar de página (0.33.3) — 2026-12-27

**Hecho** (V158, solo las novedades; [ADR-344](08-registro-decisiones.md#adr-344)):

- Al pasar de página se empieza arriba en noticias, foros, temas, mercado, reseñas, estadísticas y las tablas de administración.
- Un paginador común (`hc-pager`) en lugar de siete copias.
- «Subir arriba» sale también si ya se había bajado cuando se carga.
- Al cerrar la web y reabrirla al momento, los cambios sin enviar salen ya; antes podían esperar a la siguiente vez ([ADR-284](08-registro-decisiones.md#adr-284)).
- También suben de verdad «Crear comunidad», guardar un intercambio y los errores al configurar un hobby.

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna.

## Integraciones de noche (0.33.2) — 2026-12-27

**Hecho** (V157, [ADR-343](08-registro-decisiones.md#adr-343)):

- Todas las integraciones empiezan a las 23:00, hora de España, también en verano. Cada una conserva sus días.
- Scryfall y YGOPRODeck, que no tenían horario, se sincronizan una vez por semana.

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna.

## Todo más rápido (0.33.1) — 2026-12-26

**Hecho** (V156), medido con una copia del catálogo del servidor (175.000 items) y una persona con 4.600 fichas ([ADR-342](08-registro-decisiones.md#adr-342)):

| Petición | Antes | Ahora |
|---|---|---|
| Mi colección por precio (cartas) | 9.000 ms | 185 ms |
| Inventario | 1.343 ms | 272 ms |
| Traer la colección al libro de cuentas | 618 ms | 243 ms |
| Tiendas | 536 ms | 10 ms |
| Estadísticas de una persona | 426 ms | 168 ms |
| Autocompletar «char» | 154 ms | 15 ms |
| Listas de la gente | 46 ms | 12 ms |
| Filtros del mercado | 47 ms | 14 ms |

- Las respuestas son las mismas; solo cambia el orden entre cosas con la misma fecha.
- Arreglado de paso: a igual fecha, la colección y los lanzamientos podían repetir o saltarse algo al pasar de página.

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna.

## Traducir, vender y no perder nada (0.33.0) — 2026-12-26

**Hecho** (V155):
- «Traducir» funciona en el propio dispositivo, del inglés al español ([ADR-334](08-registro-decisiones.md#adr-334)).
- Una pantalla de sin conexión en lugar de la barra ([ADR-335](08-registro-decisiones.md#adr-335)).
- «¿Qué toca ahora?» elige entre todo lo pendiente o en pausa y lo empieza ([ADR-336](08-registro-decisiones.md#adr-336)).
- Aviso cuando el precio de mercado baja hasta el máximo de la lista de deseos ([ADR-337](08-registro-decisiones.md#adr-337)).
- Anunciar varias cosas a la vez ([ADR-338](08-registro-decisiones.md#adr-338)).
- Inventario en PDF ([ADR-339](08-registro-decisiones.md#adr-339)).
- El calendario, en el del móvil ([ADR-340](08-registro-decisiones.md#adr-340)).
- Buscar en los mensajes ([ADR-341](08-registro-decisiones.md#adr-341)).

**Desviaciones respecto al plan:** ninguna.

**Deuda / pendiente:** ninguna. Google Calendar necesita que el servidor se vea desde internet.

## Sobres, listas de la gente y envíos (0.32.0) — 2026-12-26

**Hecho** (V154):
- Productos precintados de doce juegos de cartas, con su precio ([ADR-332](08-registro-decisiones.md#adr-332)).
- Empresa, número de seguimiento y fotos del paquete en ventas e intercambios; también los ve quien revisa la disputa ([ADR-331](08-registro-decisiones.md#adr-331)).
- Pestaña «De la gente» en las listas de cada hobby ([ADR-330](08-registro-decisiones.md#adr-330)).
- «No me interesa» en las recomendaciones, y un ajuste para no quitar de deseados lo que se consigue ([ADR-328](08-registro-decisiones.md#adr-328)).
- Las reseñas a medias se guardan en el dispositivo ([ADR-329](08-registro-decisiones.md#adr-329)).

**Desviaciones respecto al plan:** el precio de las cartas graduadas no se ha hecho, por falta de una fuente que se pueda usar ([ADR-333](08-registro-decisiones.md#adr-333)).

**Deuda / pendiente:** ninguna.

## Quién participa en un sorteo (0.31.1) — 2026-12-26

**Hecho** (V153): un sorteo puede ser para todo el mundo, solo para Premium o para personas elegidas, que reciben un aviso ([ADR-327](08-registro-decisiones.md#adr-327)).

**Deuda / pendiente:** ninguna.

## Sorteos y 20 personas a la vez (0.31.0) — 2026-12-26

**Hecho** (V151, V152):
- Sorteos configurables desde administración, con ventana de entrada ([ADR-323](08-registro-decisiones.md#adr-323)).
- Las tiendas verificadas organizan sus sorteos, y también las personas a las que se les da permiso en su ficha ([ADR-326](08-registro-decisiones.md#adr-326)).
- Anuncios principales y secundarios, actividades iguales, intercambios con dinero, traer toda la colección, rendimiento por zonas, cerrar sesiones desde una alerta y calendario en las fechas ([ADR-324](08-registro-decisiones.md#adr-324)).
- Campo de pruebas con 20 personas ([ADR-325](08-registro-decisiones.md#adr-325)). Sacó un fallo en tres cifras: miembros, votos y nota media.

**Cambios de diseño decididos:** `Audience` pasa de Notification a `shared.audience`, para que la usen los sorteos.

**Deuda / pendiente:** las bases de cada sorteo las escribe quien lo organiza.

## Todo en su sitio (0.30.6) — 2026-12-26

**Hecho** ([ADR-321](08-registro-decisiones.md#adr-321), V150):
- «Personalizar» decide solo qué sale en el inicio; el menú siempre está completo.
- Una sesión por dispositivo; las repetidas se cierran.
- «Gastos y valor» en cualquier hobby y Steam dentro de Videojuegos.
- En el móvil, buscar solo en la barra de abajo ([ADR-322](08-registro-decisiones.md#adr-322)).
- Al pulsar una actividad, el resumen de ese día por tipo de actividad o de elemento. La actividad que junta varias cosas enseña también la portada de la primera.

**Cambios de diseño decididos:** fuera las pestañas propias del [ADR-201](08-registro-decisiones.md#adr-201).

**Deuda / pendiente:** ninguna.

## La app se pone al día sola (0.30.5) — 2026-12-25

**Hecho:**
- La app se actualiza sola cuando no se está a mitad de nada, con la misma animación ([ADR-317](08-registro-decisiones.md#adr-317)).
- El botón del centro del móvil sigue el orden que se pone en administración ([ADR-317](08-registro-decisiones.md#adr-317)).
- Fuera «Qué puedes registrar» del inicio de cada hobby.
- Acciones rápidas en la portada del panel: actualizar fuentes, importar noticias, traer más items y reanudar lo atascado ([ADR-318](08-registro-decisiones.md#adr-318)).
- «Desbloquear todo», para la propia cuenta y para cualquier persona, y se puede deshacer ([ADR-319](08-registro-decisiones.md#adr-319), V149).
- Repaso de pantallas: notificaciones por días y con los mensajes de un chat juntos; opciones de cada reto en su menú; «Mis anuncios y ofertas» se llama igual en el menú y en la página, y sus tres pestañas caben en el móvil; Gastos y valor no compara ceros; Importar enseña primero los hobbies que se siguen; pantallas vacías centradas.
- El inicio de un hobby carga lo de abajo al llegar, buscar sin resultados ofrece las fuentes y proponerlo, Explorar en filas y retos propios sin repetir ([ADR-320](08-registro-decisiones.md#adr-320)). Seis errores que salían con un mensaje genérico ya tienen el suyo.

**Cambios de diseño decididos:** el orden fijo del botón del centro ([ADR-236](08-registro-decisiones.md#adr-236)) deja paso al del menú.

**Deuda / pendiente:** ninguna.

## Cada cosa en su módulo (0.30.4) — 2026-12-25

**Hecho:**
- «Listas» sale con su módulo, y «Diario» e «Importar mis datos» con Colección o Seguimiento ([ADR-312](08-registro-decisiones.md#adr-312)). La V145 lo cambia y trae las novedades.
- Series y listas sin progreso ni marcas en un hobby sin colección.
- «Módulos» y «Menú» de un hobby en administración: qué trae cada módulo, cuál falta y filas más bajas en el móvil.
- Mensajes ([ADR-313](08-registro-decisiones.md#adr-313), V146): escribir a cualquiera desde la bandeja, diseño nuevo, responder a uno concreto, enviar un item y llegada al momento.
- Perfil ([ADR-314](08-registro-decisiones.md#adr-314), V147): foto y banner desde el propio perfil, con encuadre, y 18 marcos que dan los logros. Hasta ahora no había forma de ponerlos.
- Enlaces ([ADR-315](08-registro-decisiones.md#adr-315)): enviar por mensaje cualquier cosa de la app, tarjetas con su título, botón de compartir en cada página y vuelta al enlace tras registrarse o entrar.
- Retos ([ADR-316](08-registro-decisiones.md#adr-316), V148): los de cada hobby y propios contados a mano. Videojuegos distingue «Terminado» de «Completado».
- Directorio de tiendas: una búsqueda ya no la pisa la primera carga si llega tarde.
- El texto escrito por personas ya no sale con un espacio delante (`hc-rich-text`).

**Deuda:** ninguna.

---

## Más rápido y más sencillo (0.30.3) — 2026-12-25

**Hecho:**
- Prueba de carga con 10.000 cuentas y 120.000 items, cada persona abriendo una pantalla cada 8 s, con los avisos en directo abiertos. El servidor (1,4 GB) y el generador, en el mismo ordenador ([ADR-305](08-registro-decisiones.md#adr-305)):

| Personas a la vez | Abrir una pantalla, antes (media / p95) | Después (media / p95) | Fallos |
|---|---|---|---|
| 1.000 | 1,5 s / 8,5 s | 0,03 s / 0,7 s | 0 |
| 2.000 | — | 1,4 s / 6 s | 0 |
| 3.000 | — | 5,8 s / 11,6 s | 0 |

- «Mis sets» de una colección grande pasa de 2.032 consultas a 10.
- Pantallas con menos cosas, sobre todo para quien empieza ([ADR-306](08-registro-decisiones.md#adr-306)).
- Textos más cortos y sin repetir, en español y en inglés; preferencias que se guardan solas y «Mis datos» dentro de «Cuenta y seguridad» ([ADR-307](08-registro-decisiones.md#adr-307)). La V142 lo añade a las novedades.
- Casillas, interruptores, campos, desplegables y listas con aspecto propio y más compactos ([ADR-308](08-registro-decisiones.md#adr-308)), y el botón central ordenado ([ADR-309](08-registro-decisiones.md#adr-309)). La V143 lo añade a las novedades.
- Animación al pasar a la versión nueva, al irse y al volver ([ADR-311](08-registro-decisiones.md#adr-311)). La V144 lo añade a las novedades.
- Categorías de los filtros con su barrita, y fuera más de 20 frases que explicaban lo obvio.
- Los filtros del catálogo ya no se salen de la pantalla del móvil.
- Menos trabajo para el servidor ([ADR-310](08-registro-decisiones.md#adr-310)): en el mismo recorrido de 12 pantallas, con las cachés como en el servidor:

| | Antes | Después, la primera persona | Después, las siguientes |
|---|---|---|---|
| Consultas | 1.353 | 1.175 | 1.085 |

**Límite conocido:** en este ordenador, unas 2.700 peticiones por segundo. A partir de ahí va más lento, pero no falla. Lo siguiente sería el buscador con palabras muy comunes o un segundo servidor.

**Deuda:** ninguna.

---

## Tu progreso, de verdad (0.30.2) — 2026-12-25

**Hecho:**
- El progreso sale de los logros, los episodios o las páginas; donde no hay nada que contar, no aparece ([ADR-303](08-registro-decisiones.md#adr-303)). La V140 rellena lo que ya se sabía de Steam.
- Reseñas y respuestas nuevas, y ver solo las de unas estrellas ([ADR-304](08-registro-decisiones.md#adr-304)). Arregla el reparto roto en el móvil, un fallo de la 0.30.1: ninguna prueba medía sus filas, y ahora sí.

**Deuda:** ninguna.

---

## Todo más a mano (0.30.1) — 2026-12-25

**Hecho:**
- Diseño propio de los campos y su separación ([ADR-298](08-registro-decisiones.md#adr-298)). Un barrido de 45 pantallas a 448 y 360 px mide que no haya campos pegados.
- Reseña, seguimiento, progreso y fechas, de un toque ([ADR-299](08-registro-decisiones.md#adr-299)).
- Las notas, con estrellas en toda la web; lo guardado no cambia ([ADR-302](08-registro-decisiones.md#adr-302)).
- Un solo modo feria ([ADR-300](08-registro-decisiones.md#adr-300)).
- Lo que tiene campanita, en el calendario ([ADR-301](08-registro-decisiones.md#adr-301)).
- «Ver como esta persona» ya no se pierde si la red se corta al recargar: solo si el servidor lo rechaza.
- Las pruebas que comparan «hoy» usan UTC, como el servidor: fallaban de 0 a 1-2 h.

**Deuda:** ninguna.

---

## Vender con porcentaje y siempre un hobby (0.30.0) — 2026-12-24

**Hecho**
- Vender, comprar y tradear con el porcentaje de lo que vale, y con menos toques ([ADR-295](08-registro-decisiones.md#adr-295)).
- Idioma, edición y copias, con botones a la vista ([ADR-296](08-registro-decisiones.md#adr-296)).
- Ninguna pantalla mezcla hobbies salvo Inicio ([ADR-297](08-registro-decisiones.md#adr-297)).

**Deuda:** ninguna.

## Inicio más limpio, noticias en el móvil y diseño propio (0.29.0) — 2026-12-24

**Hecho**
- El inicio enseña solo el dashboard; cambiarlo, su categoría y editarlo van en un menú ([ADR-288](08-registro-decisiones.md#adr-288)).
- El resumen de colección no cuenta hobbies dentro de uno.
- Noticias en el móvil con la foto entera y el titular debajo, y un solo botón de opciones, con compartir ([ADR-289](08-registro-decisiones.md#adr-289)).
- La deuda de la 0.28.25: web comprimida de antemano y búsqueda rápida de lo que nombra una noticia ([ADR-290](08-registro-decisiones.md#adr-290)).
- Campos y botones con diseño propio, y ninguno se aplasta en el móvil ([ADR-291](08-registro-decisiones.md#adr-291)).
- «Ver como usuario» para el equipo ([ADR-292](08-registro-decisiones.md#adr-292)).
- Los juegos de Steam ponen cuándo se empezaron y se completaron ([ADR-293](08-registro-decisiones.md#adr-293)).

**Cambio decidido:** la versión sube según el tamaño del cambio, no por fases ([ADR-294](08-registro-decisiones.md#adr-294)).

**Deuda:** ninguna.

## Imágenes, filtros y base de datos más rápidos (0.28.25) — 2026-12-24

**Hecho**, tras medir el servidor en casa:
- Miniaturas en JPEG e imagen pequeña para listas y avatares ([ADR-285](08-registro-decisiones.md#adr-285)).
- El catálogo pide los filtros una vez, y el servidor recuerda los grandes ([ADR-286](08-registro-decisiones.md#adr-286)).
- PostgreSQL con memoria para varias consultas grandes a la vez: antes algunas daban error 500 ([ADR-287](08-registro-decisiones.md#adr-287)).
- Un trabajo de importación que acababa a la vez que alguien guardaba su fuente fallaba: la fecha de sincronización se pone ahora en una sola orden.
- Contar a quién llega un envío a grupos preguntaba persona por persona (más de 3.400 consultas con 1.700 cuentas); ahora es una consulta por canal.

**Medido:**

| | Antes | Ahora |
|---|---|---|
| Filtros de 21.000 cartas, al repetirlos (base de pruebas) | 546 ms | 21 ms |
| 20 consultas de filtros a la vez en PostgreSQL | falla | sin fallos |
| Miniatura de una carta PNG de muestra, en pequeño | 435 KB | 20-25 KB |
| Contar destinatarios, con 1.857 cuentas | hasta 10 s con el equipo cargado | 15 ms |

**Deuda:** comprimir la web con brotli y buscar más rápido qué items nombra cada noticia: hecho en la 0.29.0.

## La web con internet lento (0.28.24) — 2026-12-24

**Hecho**
- Cambiar copias, estado o notas no bloquea la pantalla: se ve al momento y se guarda por detrás ([ADR-281](08-registro-decisiones.md#adr-281)).
- Al abrir se ve antes lo de la última vez, la fuente de iconos pasa de 1.147 a 104 KB y el código se guarda en el navegador ([ADR-282](08-registro-decisiones.md#adr-282)).
- Ahorro de datos en Ajustes → Apariencia ([ADR-283](08-registro-decisiones.md#adr-283)).
- Las copias de un set se envían juntas, y cerrar la web no pierde lo que faltaba por enviar ([ADR-284](08-registro-decisiones.md#adr-284)).

**Medido** (red de 400 kbit/s con 400 ms de espera, mismo equipo y mismos datos; segundos hasta ver el contenido):

| | Antes | Ahora |
|---|---|---|
| Primera visita, sin nada guardado | 18,2 | 15,5 |
| Inicio | 1,4 | 0,9 |
| Inicio de un hobby | 2,4 | 1,4 |
| Colección | 2,9 | 1,4 |
| Ficha, la primera vez | 3,9 | 3,4 |
| Ficha, al volver | 3,9 | 0,1 |

Salvo la primera, con la web ya instalada en el navegador.

**Deuda:** no se han juntado peticiones en el servidor: se piden menos veces y lo secundario espera. Juntar lo del inicio del hobby en una sola sería el siguiente paso si hiciera falta.

## Más fuentes de noticias y sincronizar a mano (0.28.23) — 2026-12-24

54 fuentes de noticias recomendadas, comprobadas una a una ([ADR-280](08-registro-decisiones.md#adr-280)), y «Sincronizar items» en Integraciones, con la opción de volver a traer todo ([ADR-279](08-registro-decisiones.md#adr-279)). V134 solo lleva las novedades. Sin deuda.

## Venta conjunta y operaciones solo por dinero (0.28.22) — 2026-12-23

Un intercambio puede llevar solo dinero en uno de los lados, también en el modo feria, y «Venta conjunta» registra varias ventas de una vez ([ADR-276](08-registro-decisiones.md#adr-276)). Al registrar se elige antes el hobby y el juego, y el modo feria ya no abre la cámara solo ([ADR-277](08-registro-decisiones.md#adr-277)). En el móvil, el menú del botón central se abre en semicírculo y el botón ya no lleva nombre ([ADR-278](08-registro-decisiones.md#adr-278)). V133 solo lleva las novedades. Sin deuda.

## Noticias: la página, también de portada (0.28.21) — 2026-12-23

La página de noticias usa el mismo estilo que los dashboards ([ADR-275](08-registro-decisiones.md#adr-275)). V132 solo lleva las novedades. Sin deuda.

## Noticias de portada (0.28.20) — 2026-12-23

El widget de noticias enseña la última a lo grande y las demás en titulares ([ADR-274](08-registro-decisiones.md#adr-274)). La «x» de las etiquetas de una noticia, centrada: el icono heredaba el tamaño del botón. V131 solo lleva las novedades. Sin deuda.

## Avisos de cuenta, «Importar» y noticias en bloques (0.28.19) — 2026-12-23

**Hecho:** quien recibe algo del equipo o ve cambiada su cuenta tiene un aviso ([ADR-266](08-registro-decisiones.md#adr-266)). «Importar» está en el menú principal y explica cada opción ([ADR-267](08-registro-decisiones.md#adr-267)). Noticias en bloques, a todo el ancho y con el título entero, también en los dashboards ([ADR-268](08-registro-decisiones.md#adr-268)). Retro, Pastel y Oscuro intenso se ven con cualquier color principal ([ADR-269](08-registro-decisiones.md#adr-269)). Las tarjetas marcan también lo que está en pausa o abandonado, y la importación enseña el estado de cada fila antes de guardar. El mercado se filtra con submenús por hobby y juego ([ADR-270](08-registro-decisiones.md#adr-270)). Comunidades enseña solo las que hay ([ADR-271](08-registro-decisiones.md#adr-271)) y las tarjetas para elegir juego miden todas lo mismo. El servidor ya no recorre el catálogo cada 2 minutos si no ha cambiado, ni apunta en la auditoría cada ficha importada ([ADR-272](08-registro-decisiones.md#adr-272)). La burbuja de avisos cuenta bien los que llegan a la vez, no se congela en el móvil y baja al leer el chat ([ADR-273](08-registro-decisiones.md#adr-273)). Fuera el «cada 60 s» del inicio: el tiempo elegido queda marcado en su menú.

## Borrar dashboards desde la lista (0.28.18) — 2026-12-23

**Hecho:** «Borrar» en cada tarjeta de `/dashboards`, con confirmación, sin pasar por el editor. «Usar este panel» ya no repite copias ([ADR-263](08-registro-decisiones.md#adr-263)). Un panel ajeno se ve con mis datos y se guarda desde ahí ([ADR-264](08-registro-decisiones.md#adr-264)). Icono en la barra cuando hay versión nueva ([ADR-265](08-registro-decisiones.md#adr-265)). Compras y ventas, con iconos propios de comprar y vender y «Registrar» en vez de «Apuntar»; cada apunte dice cuánto ha subido o bajado desde la compra, en importe y porcentaje.

## Dispositivo recordado, contacto y paneles valorados (0.28.17) — 2026-12-23

**Hecho:** la verificación en dos pasos puede recordar un dispositivo 30 días y se gestiona en Ajustes → Seguridad ([ADR-258](08-registro-decisiones.md#adr-258)). Las importaciones que un reinicio corta en la cola ya no gastan intentos. En el resumen de administración, el equipo sin verificación y las cuentas suspendidas abren la lista con esas personas. Barra de desplazamiento propia en toda la app ([ADR-259](08-registro-decisiones.md#adr-259)).
- **Noticias** ([ADR-260](08-registro-decisiones.md#adr-260)): ocho fuentes recomendadas de anime, videojuegos y Pokémon, comprobadas con el lector de la app.
- **Contacto** ([ADR-261](08-registro-decisiones.md#adr-261)): página sin sesión con el correo y el texto de los ajustes.
- **Paneles** ([ADR-262](08-registro-decisiones.md#adr-262)): se valoran, se ordenan por valoración y se filtran por persona y hobby. Los bloques de dinero nacen de una fila y la gráfica de gasto solo sale si hay gasto.

**Pendiente:** poner el correo de contacto en los ajustes y revisar las condiciones de las fuentes de noticias antes de abrir al público.

## Dashboards compactos, copias vigiladas y Cardmarket (0.28.16) — 2026-12-23

**Hecho:**
- **Copias** ([ADR-252](08-registro-decisiones.md#adr-252)): arrancan siempre, no guardan copias vacías y avisan si faltan.
- **Dashboards** ([ADR-253](08-registro-decisiones.md#adr-253)): 1 de alto en todos los bloques, menos espacio en blanco y otro aspecto.
- **Cardmarket** ([ADR-254](08-registro-decisiones.md#adr-254)): las cartas de One Piece se buscan por su número.
- **Calendario** ([ADR-255](08-registro-decisiones.md#adr-255)): se pulsa el día para añadir un recordatorio.
- **Dashboards por juego** ([ADR-256](08-registro-decisiones.md#adr-256)): enseñan solo el juego o la categoría en que se está.
- **Repaso visual** ([ADR-257](08-registro-decisiones.md#adr-257)): selector de hobby en un botón, ficha y Compras y ventas compactas en el móvil, vacíos con salida, búsqueda con portadas y menú lateral en Ajustes. Corregidos: el error al contar la actividad sin seguir a nadie, la marca encima de los botones de estado y el selector del mercado, que desaparecía al elegir.

**Pendiente:** comprobar a mano el enlace a Cardmarket, que no admite accesos automáticos.

## Calendario, paneles, más hobbies y colección a fondo (0.28.13 a 0.28.15) — 2026-12-22

**Hecho:**
- **Calendario propio** ([ADR-244](08-registro-decisiones.md#adr-244)) y **paneles por categoría** con secciones ([ADR-245](08-registro-decisiones.md#adr-245)).
- **Ocho juegos de cartas** ([ADR-246](08-registro-decisiones.md#adr-246)), **cómics** y **juegos de mesa** ([ADR-247](08-registro-decisiones.md#adr-247)).
- **Fichas de copias** graduadas y con fotos ([ADR-248](08-registro-decisiones.md#adr-248)), **sitios** ([ADR-249](08-registro-decisiones.md#adr-249)) y **mazos** ([ADR-250](08-registro-decisiones.md#adr-250)).
- **Cambios sin conexión** ([ADR-251](08-registro-decisiones.md#adr-251)).
- De la 0.28.12: sin menú de arriba en el móvil ([ADR-239](08-registro-decisiones.md#adr-239)), tema claro ([ADR-240](08-registro-decisiones.md#adr-240)), solo desplazamiento vertical ([ADR-241](08-registro-decisiones.md#adr-241)), catálogo por fecha ([ADR-242](08-registro-decisiones.md#adr-242)) y Steam solo con estado ([ADR-243](08-registro-decisiones.md#adr-243)).

**Desviaciones:** el menú rápido y el botón de subir se cargan aparte, porque el arranque de la web pasaba del tope de peso.

**Pendiente:** la clave de BoardGameGeek, que tiene que pedir el propietario. Leer con el escáner cartas reales de los juegos nuevos.

## Libros, música y duplicados (0.28.12) — 2026-12-22

**Hecho:**
- **Libros** ([ADR-233](08-registro-decisiones.md#adr-233)): de mil a unos 26.000, con título en español y más ISBN para el escáner.
- **Música** ([ADR-234](08-registro-decisiones.md#adr-234)): hobby nuevo con ediciones en vinilo, CD y casete.
- **Duplicados** ([ADR-235](08-registro-decisiones.md#adr-235)): se compara todo lo que se sabe de cada item, la portada al final, y se dice por qué.
- **Botón central** ([ADR-236](08-registro-decisiones.md#adr-236)): dentro de un hobby, solo lo suyo.
- **Hobbies ocultos** ([ADR-237](08-registro-decisiones.md#adr-237)): los vacíos no se ofrecen y la administración puede ocultar cualquiera.
- **Aviso de fuentes** ([ADR-238](08-registro-decisiones.md#adr-238)) en la puesta en marcha y [guía 09](guias/09-fuentes-de-datos.md).

**Desviaciones:** MusicBrainz ha limitado las búsquedas a 500 resultados; se vio al importar de verdad.

**Deuda:** ninguna.

## One Piece, filtros completos y vender en ferias (0.28.11) — 2026-12-22

**Hecho:**
- **One Piece** ([ADR-230](08-registro-decisiones.md#adr-230)): conector `OPTCG`, unas 5.600 cartas con precio. Se importa solo al actualizar.
- **Escáner** ([ADR-230](08-registro-decisiones.md#adr-230)): lee el código de las cartas de One Piece. Con 20 cartas reales ante una cámara simulada acertó 12 a la primera, entre ellas todas las normales; las otras 8 son reimpresiones o versiones que comparten dibujo, y quedan por revisar.
- **Vender en modo feria** ([ADR-232](08-registro-decisiones.md#adr-232)): se eligen cartas de la colección y salen lo primero en Compras y ventas; se tocan, se cobra y quedan apuntadas y fuera de la colección.
- **Filtros** ([ADR-231](08-registro-decisiones.md#adr-231)): datos nuevos en todos los hobbies, mínimo y máximo en las cifras, y filtros también en «Todos».

**Pendiente:** probar el escáner de One Piece con cartas y un móvil de verdad.

---

## Modo feria y escáner a pantalla completa (0.28.10) — 2026-12-22

**Hecho:**
- **Modo feria** ([ADR-227](08-registro-decisiones.md#adr-227)): `/h/:hobby/fair`, con acceso desde «Añadir», «Intercambios» y el escáner.
- **Escáner** ([ADR-226](08-registro-decisiones.md#adr-226)): en el móvil solo se ve el escáner desde que se entra, también sin permiso; cerrado, no deja un hueco.
- **Versión nueva** ([ADR-226](08-registro-decisiones.md#adr-226)): se avisa y entra al cambiar de pantalla.
- **Barra de abajo** ([ADR-228](08-registro-decisiones.md#adr-228)): cinco botones fijos; el del centro, lo del hobby o el menú rápido.
- **Entrar con Google desde la app** ([ADR-229](08-registro-decisiones.md#adr-229)): con la verificación en dos pasos ya pide el código. Antes volvía al login sin decir nada.
- **Crear cuenta:** la contraseña se escribe dos veces y se puede ver.
- La cámara de cartas sale de `card-scan.ts` a `shared/scan/card-camera.ts`, que usan las dos pantallas.

**Pendiente:** probar en un móvil de verdad el escáner (medido con una cámara simulada) y la entrada con Google desde la app (comprobada por partes, sin Android).

---

## Lo tuyo, arriba (0.28.9) — 2026-12-22

**Hecho** ([ADR-222](08-registro-decisiones.md#adr-222)), en el móvil:
- **Colección y wishlist:** la primera carta sale a 365 px en vez de a unos 720.
- **Expansiones y listas:** lo que se usa poco, tras «Opciones».
- **Inicio del hobby:** los botones de la cabecera en una fila.
- **Iconos de los hobbies:** los oscuros ya se ven en los menús, también en el ordenador.

**Además**, en todas las pantallas:
- **Precio por idioma sin apuntarlo** ([ADR-223](08-registro-decisiones.md#adr-223)): con lo que apuntan otros o estimado por expansión o juego.
- **«Compras y ventas» en el menú principal** ([ADR-224](08-registro-decisiones.md#adr-224)).
- **Ayuda y chats** ([ADR-225](08-registro-decisiones.md#adr-225)): avisos al abrir, responder y cerrar; burbuja siempre; lo cerrado no admite mensajes; mensajes seguidos agrupados.
- **Arreglado:** los avisos no llegaban en directo con el service worker activo.

**Sin probar:** en un móvil de verdad.

---

## Escáner en directo y ventana para confirmar (0.28.8) — 2026-12-22

**Hecho**, tras la primera prueba del propietario en su móvil:
- **Reconocimiento en directo** y automático que no pide estar quieto ([ADR-218](08-registro-decisiones.md#adr-218)). La 0.28.7 tardaba de 5 a 10 segundos por carta.
- **Ventana en el centro** para elegir y confirmar cada carta ([ADR-216](08-registro-decisiones.md#adr-216)).
- **En el móvil, solo el escáner** con la cámara abierta, y **barra de abajo siempre con cinco botones** ([ADR-217](08-registro-decisiones.md#adr-217)).
- **Expansiones, series y listas:** tocar una carta abre su ficha, que en el móvil no se podía ver ([ADR-219](08-registro-decisiones.md#adr-219)).
- **Menú del móvil:** una cuadrícula de iconos que cabe entera en la pantalla ([ADR-220](08-registro-decisiones.md#adr-220)).
- **Dentro de un hobby, en el móvil:** una sola fila con la sección y el juego, y las secciones en cuadrícula ([ADR-221](08-registro-decisiones.md#adr-221)).

**Limitaciones:** con un brillo fijo y muy fuerte aún hay cartas que necesitan leer el texto o elegirse a mano.

**Sin probar:** esta versión en un móvil de verdad; los tiempos son de una cámara simulada.

---

## Escanear muchas cartas seguidas (0.28.7) — 2026-12-22

**Hecho**, a petición del propietario, porque el escáner fallaba y era lento:
- **Cámara que guía y foto enderezada**, con botón o automática ([ADR-213](08-registro-decisiones.md#adr-213)).
- **Las cartas entran solas** y quedan por revisar, con su pantalla ([ADR-214](08-registro-decisiones.md#adr-214)).
- **Cola en segundo plano** y lectura del idioma ([ADR-215](08-registro-decisiones.md#adr-215)).
- **Arreglo:** al recargar la pantalla de escanear, el navegador podía dejar la cámara en negro.

**Limitaciones:** las cartas que no están en el catálogo no se reconocen por el dibujo (de Magic y Yu-Gi-Oh! hay pocas). El japonés, el coreano y el chino no se detectan. Un brillo fuerte sigue siendo lo que peor va.

**Sin probar:** en un móvil de verdad; las medidas son con fotos simuladas.

---

## Series, anime, manga y videojuegos; hobbies nuevos (0.28.6) — 2026-12-22

**Hecho**, a petición del propietario y mirando las pantallas con 100 fichas reales:
- **Mejoras visuales** en el inicio, el catálogo, la ficha y el tablero ([ADR-209](08-registro-decisiones.md#adr-209)). **Episodios en las series** ([ADR-210](08-registro-decisiones.md#adr-210)).
- **Hobbies nuevos sin programar:** música, plantas, coctelería y podcasts, creados desde la administración con 20 fichas cada uno, y One Piece dentro de las cartas ([ADR-211](08-registro-decisiones.md#adr-211); [guía](guias/08-hobbies-nuevos.md)). Se probaron en una copia: no se han añadido a la aplicación.
- **Arreglos:** varias pestañas a la vez cerraban la sesión y un doble toque podía dar un error 500 ([ADR-212](08-registro-decisiones.md#adr-212)).

**Limitación:** los juegos no tienen una unidad de progreso propia; siguen con porcentaje.

---

## Intercambios, compras conjuntas y repaso de seguridad (0.28.5) — 2026-12-22

**Hecho**, a petición del propietario:
- **Intercambios** con el precio de ese día, la diferencia y cómo evoluciona ([ADR-203](08-registro-decisiones.md#adr-203)).
- **Compras conjuntas** que reparten lo pagado ([ADR-204](08-registro-decisiones.md#adr-204)).
- **Precio por idioma** de las cartas ([ADR-205](08-registro-decisiones.md#adr-205)) y **lo que sale ya puesto al apuntar**, con cambio de moneda oficial ([ADR-206](08-registro-decisiones.md#adr-206)).
- **Seguridad:** revisión y arreglos ([ADR-207](08-registro-decisiones.md#adr-207)). **Rendimiento** medido con muchos datos ([ADR-208](08-registro-decisiones.md#adr-208)).

**Limitación:** ninguna fuente da el precio por idioma; lo apunta cada persona y se mueve con el mercado.

**Sin probar:** que Cardmarket aplique el idioma de los enlaces. No deja entrar a programas.

---

## Probada como varias personas y una tienda (0.28.4) — 2026-12-22

**Hecho**, a petición del propietario, después de usar una copia de la web como siete personas y una tienda:
- **Compras y ventas:** balance del día o de los que se elijan, con descarga; productos precintados; y aviso a quien se queda sin algo por lo que había ofertado ([ADR-199](08-registro-decisiones.md#adr-199)).
- **Paneles** públicos de otras personas, para verlos y copiarlos ([ADR-200](08-registro-decisiones.md#adr-200)).
- **Personalización:** tamaño de las tarjetas, ancho, bloques del inicio y pestañas de cada hobby ([ADR-201](08-registro-decisiones.md#adr-201)).
- **Auditoría, registro y tiempos de respuesta** ([ADR-202](08-registro-decisiones.md#adr-202)).

**Comprobado sin cambios:** tres personas piden a la vez la última unidad de una tienda y solo una se la lleva; las ventas se apuntan solas en las dos partes; comentarios con spoilers, comunidades y conversaciones.

**Sin probar:** enlazar una cuenta real de Steam en la copia, porque hace falta su clave (lo cubre `SteamFlowTests`).

---

## Botones rápidos, y compras y ventas (0.28.3) — 2026-12-22

**Hecho**, a petición del propietario:
- **Añadir, copias, deseos y estados** desde cualquier tarjeta ([ADR-198](08-registro-decisiones.md#adr-198)).
- **Compras y ventas**, para personas y para tiendas, con lo ganado y lo perdido ([ADR-197](08-registro-decisiones.md#adr-197)). Sin fecha de compra, la de hoy.
- **Anime, manga, manhwa, manhua y novelas ligeras** por separado ([ADR-195](08-registro-decisiones.md#adr-195)).
- **Paneles** con tamaño fijo y sin límite de items ([ADR-196](08-registro-decisiones.md#adr-196)).
- **Arreglo:** al abrir el inicio por primera vez desde dos sitios a la vez, uno daba error porque los dos creaban el panel.

**Cambio decidido:** el tamaño fijo de los bloques sustituye a lo que decía el [ADR-114](08-registro-decisiones.md#adr-114), que los encogía si estaban vacíos.

---

## Entre varios, y gastos y valor (0.28.2) — 2026-12-20

**Hecho**, a petición del propietario:
- **Prueba con cuatro personas** (cartas, videojuegos, libros y una tienda) en una copia de la aplicación, y arreglo de lo que encontraron: mercado por unidades, avisos, foro, actividad, expansiones con precio, tiendas, administración, primera visita y móvil ([ADR-193](08-registro-decisiones.md#adr-193)).
- **Gastos y valor** por semanas, meses y años, con su página y dos widgets ([ADR-194](08-registro-decisiones.md#adr-194)).

**Después:** las entradas desde una IPv6 no quedaban en la auditoría, porque el proxy manda la dirección entre corchetes y la columna `inet` no los admite. `ClientInfo.cleanIp` los quita; lo que no es una IP se guarda sin ella, pero se guarda. La sesión también enseña ahora esa IP.

**Decidido:** los idiomas de una carta no viajan con ella en un intercambio. «Tiendas» sigue fuera del menú, como lo dejó el propietario en su servidor.

**Pendiente:** las subidas y bajadas de precio necesitan al menos dos noches de datos en el servidor.

---

## Todo por hobby y volver atrás (0.28.1) — 2026-12-20

**Hecho**, a petición del propietario:
- **Filtro por hobby** en toda la administración y en las pantallas que mezclaban varios ([ADR-192](08-registro-decisiones.md#adr-192)).
- **«Posibles duplicados»** se prepara en segundo plano: la pantalla abre al momento.
- **Comodidades:** flecha para volver en todas las pantallas, botón de subir arriba, pantallas vacías con el siguiente paso y arreglos del móvil en la administración, el buscador y las propuestas.

**Decidido:** `/communities` no se filtra. Es donde se descubren, y cada una enseña su hobby.

---

## Fase 28 · Cartas por idioma, Cardmarket y buscador (0.28.0) — 2026-12-20

**Hecho**, tras un segundo repaso como usuario en los hobbies con datos y a petición del propietario:
- **Cartas por idioma**, con filtro y cambio en bloque ([ADR-189](08-registro-decisiones.md#adr-189)), y **enlace a Cardmarket** en lugar del precio en las de poco valor ([ADR-187](08-registro-decisiones.md#adr-187)).
- **Expansiones** que se mezclaban por compartir código ([ADR-185](08-registro-decisiones.md#adr-185)).
- **Buscador:** otros nombres, expansión y número, errores al teclear y orden por precio ([ADR-186](08-registro-decisiones.md#adr-186)).
- **Imágenes** de unas 600 cartas más ([ADR-188](08-registro-decisiones.md#adr-188)), **fecha de fin** y limpieza de eventos ([ADR-190](08-registro-decisiones.md#adr-190)) y botón **«Traducir»** ([ADR-191](08-registro-decisiones.md#adr-191)).
- **Detalles:** expansión y número en cada tarjeta, año en los libros, el bloque de importar en una línea, el tablero de seguimiento entero en pantalla, el valor de la colección sin cortar en el móvil, la web oficial de un juego se puede abrir y el buscador de arriba dice «Pokémon» y no el hobby.

**Cambio decidido:** el propietario pide que esta versión sea la 0.28.0. Pasa a ser la Fase 28, y la release pública, que sigue aparcada, la Fase 29.

**Pendiente:** los catálogos de Magic y Yu-Gi-Oh! siguen casi vacíos. Solo hay que importarlos enteros desde la administración; el de Magic ocupa unos 20 GB en imágenes y lo decide el propietario.

---

## Precios cada noche, dashboards por hobby y copias (0.27.22) — 2026-12-19

**Hecho**, a petición del propietario:
- **Precios:** las cartas que alguien tiene se actualizan cada noche, en los tres juegos, y el valor se apunta todos los días ([ADR-181](08-registro-decisiones.md#adr-181)).
- **Listas:** tarjetas con la portada a un lado, sin franjas vacías ([ADR-182](08-registro-decisiones.md#adr-182)).
- **Dashboards** por hobby, **copias** en «Mi colección» y el **buscador** de arriba con el catálogo abierto ([ADR-183](08-registro-decisiones.md#adr-183)).
- **Pantallas que no se abrían** tras actualizar el servidor con la web abierta, como «Listas», y textos nuevos sin traducir ([ADR-184](08-registro-decisiones.md#adr-184)).
- **Accesibilidad:** el punto de «sin leer» de avisos, mensajes y foros ya se anuncia bien.

---

## La carta más cara en portada y repaso como usuario (0.27.21) — 2026-12-19

**Hecho** ([ADR-173](08-registro-decisiones.md#adr-173), cambiada), a petición del propietario: la portada de cada expansión es su carta más cara, sin preferir las SAR. La rareza preferida se queda como opción en la administración, vacía de serie. Y el equipo puede elegir la portada de cada expansión desde su página.

**Repaso de la aplicación con una cuenta nueva** ([ADR-179](08-registro-decisiones.md#adr-179), [ADR-180](08-registro-decisiones.md#adr-180)):
- **Arreglado:** la caja de objetivos vacía en las estadísticas, el azul puro del modo oscuro, la raya de los títulos centrados, la fecha del diario en la ficha, «Vender el tuyo» sin tenerlo, los textos del plan gratis, el campo del precio en rojo tras añadir un producto a una tienda y el punto suelto de una tienda sin dirección.
- **Mejorado:** el valor de la colección cuenta el precio de Cardmarket; se elige qué vender de la colección, con precio orientativo; se añade a una lista desde ella; la comunidad enseña sus últimos temas y «Nuevo tema»; «En curso» junta todos los hobbies; el escáner se abre en «Carta»; no se valora lo que no ha salido; «Tu año» avisa de las entradas privadas; y perfil, actividad, avisos y mensajes usan todo el ancho.

**Desviación:** los paneles que ya existían conservan el estado que tenía su widget; el nuevo «Todo lo que tengo en curso» se elige al editarlos.

---

## Listas en cada hobby y cartas con su precio (0.27.20) — 2026-12-19

**Hecho** ([ADR-172](08-registro-decisiones.md#adr-172) a [ADR-178](08-registro-decisiones.md#adr-178)), a petición del propietario:
- Los widgets de estado enseñan solo el suyo («Jugando», «Viendo»…) y se titulan como él; el inicio de un hobby ya no repite el menú de secciones.
- «Mis sets» pasa a «Listas», con todas mis listas dentro; la palabra «set» desaparece de los textos (menos en LEGO).
- La portada de cada expansión de Pokémon es una SAR o, si no tiene, su carta más cara. Filtro nuevo «Rareza exacta».
- El precio de Cardmarket sale en las cartas: lo pendiente de volver a pedir empieza solo y cada carta se pone al día al abrirla.
- La ficha usa el hueco junto a la portada, sus botones principales llevan texto y lo de debajo va en dos columnas.
- Comunidades con cabecera de color y una rejilla que se llena sola: las que hay y las que faltan por abrir.
- Lo que no ha salido solo se deja pendiente o se pide «Avísame cuando salga»; el calendario de lanzamientos se dibuja siempre.

**Corregido:** las migraciones que pedían volver a traer una fuente (0.27.18 y 0.27.19) no hacían nada hasta la siguiente sincronización, que en Scryfall y YGOPRODeck no existe. En el móvil, las pestañas del hobby tapaban el título de la página: otra regla anulaba su `sticky` (ADR-170). El marco del foco de una pestaña se veía como dos barras a los lados.

**Pendiente:** al desplegar, rellenar los precios y las rarezas de todo el catálogo lleva horas; mientras tanto, las portadas cambian poco a poco.

---

## Lo que echó en falta la primera persona que probó la app (0.27.19) — 2026-12-18

**También en esta versión:** identidad visual propia y un móvil con aire ([ADR-170](08-registro-decisiones.md#adr-170)), y movimiento, botones que rebotan al pulsar y cada hobby con su color ([ADR-171](08-registro-decisiones.md#adr-171)). Estaban sin guardar en la copia del PC y se juntaron con esta versión el 2026-12-19.

**Hecho** ([ADR-160](08-registro-decisiones.md#adr-160), [ADR-161](08-registro-decisiones.md#adr-161), [ADR-162](08-registro-decisiones.md#adr-162)):
- Listas: el enlace de una pública se abre aunque el perfil sea privado; las de otras personas se guardan en «Mis listas» («Guardadas»), y ahí salen también las públicas de la gente que sigues.
- El fichero de MyAnimeList busca cada obra en AniList por su número y trae lo que falta, como la lista en línea.
- Botones rápidos en las portadas: en curso, completado y pendiente, con los nombres de cada hobby.
- AniList trae precuelas, secuelas, obra original, adaptaciones y OVA, y se ven en la ficha (relación nueva `SIDE_STORY_OF`). La migración vuelve a pedir todo AniList.
- «Mis sets» se oculta en videojuegos (se puede volver a enseñar en la administración del menú).
- Textos sin género de quien lee («Responsable», «Titular», «Te damos la bienvenida»…) y «Lo tengo» / «Lo quiero» del principio con iconos.
- Cartas: precio en Cardmarket en la ficha (tendencia y desde cuánto) y, en «Lanzamientos», las cartas de un set juntas.
- Búsqueda global: cada resultado lleva el icono de su tipo (mando, televisión, libro…) y el año.
- Segunda tanda, a petición del propietario ([ADR-163](08-registro-decisiones.md#adr-163) a [ADR-168](08-registro-decisiones.md#adr-168)): estados de seguimiento por tipo (un anime no se «juega»), secciones principales de cada hobby elegidas en la administración, buscador de cada hobby en su cabecera, juegos que traen sus DLC enlazados, aviso de importar al entrar en un hobby y donaciones a listas de otras personas.
- Tercera tanda ([ADR-169](08-registro-decisiones.md#adr-169)): menús más cortos con lo técnico en «Más opciones», un solo buscador que se adapta al hobby, botones que responden y barra de «guardando», y editor de los estados de cada hobby en la administración.

**Corregido:** el CI de `main` no fallaba por el código: GitHub no arrancaba los trabajos por el límite de gasto. Con el repositorio público (desde hoy) vuelven a ejecutarse, y `main` pasa.

**Desviaciones:** de lo que pidió, queda para después (ver deuda): el orden de una carta muy conocida al buscarla, los marcos raros del escáner con una foto de internet y los DLC que faltan.

**Deuda:**
- Cartas: un orden que suba las impresiones más conocidas al buscar («Charizard» del set base), quizá con el precio de mercado. Probar el escáner con fotos de internet (salían marcos raros).
- Relaciones de juegos (IGDB) y de sagas de películas (TMDB). Los DLC que faltan dependen de lo que trae IGDB.
- Pronombres opcionales en el perfil, si se quieren (ADR-161).
- Una pantalla con todas mis donaciones (ahora están en cada lista y en los avisos).

---

## El escáner reconoce la carta por su dibujo (0.27.18) — 2026-12-19

**Hecho:** el escáner compara el dibujo de la carta con las portadas del catálogo y, si es seguro, la da por reconocida sin leer el texto ([ADR-159](08-registro-decisiones.md#adr-159)). El servidor calcula en segundo plano la huella de cada portada de carta (`item_pictures`); el móvil manda solo la huella de la foto, nunca la foto. La lectura del texto quita las palabras leídas con poca seguridad, que eran las «palabras raras».

**Cambios de diseño decididos:** se descartaron el OCR nativo de Android (exige APK nueva y no vale en la web), la detección de texto del navegador (experimental) y mandar la foto a una IA (rompe ADR-059).

**Deuda:** medir con fotos reales en un móvil y ajustar los umbrales (`CardPictureMatcher`); el primer cálculo de todas las portadas tarda un rato tras actualizar el servidor.

---

## El escáner lee una foto de la carta (0.27.17) — 2026-12-18

**Hecho:** con el vídeo solo se busca la carta; cuando está quieta se le hace una foto, se lee y se borra ([ADR-158](08-registro-decisiones.md#adr-158)). Tras tres fotos sin reconocerla, se enseña lo que se haya podido saber. Más rápido: primero el fotograma a toda resolución y solo si no basta la foto de la cámara; nombre y pie a la vez con dos lectores; la cámara en pausa bajo la ventana del resultado. El nombre se lee según el color de su letra (oscura, blanca o más abajo): con las 30 cartas de prueba, de 14-18 a 22-25 de 30.

**Corregido:** en las cartas con el dibujo hasta el borde, el escáner tomaba el marco de dentro por la carta y no leía el nombre.

**Desviaciones:** el ajuste fino del recorte, buscando la carta otra vez alrededor de lo encontrado, se probó y se descartó: con las imágenes de prueba recortaba peor.

**Deuda:** probar en un móvil real que la foto (`ImageCapture`) llega rápido y no corta la vista previa; medir la lectura del número con fotos reales de cartas, no con imágenes del catálogo.

---

## Las listas no se pierden al entrar en una ficha (0.27.16) — 2026-12-18

**Hecho:** al volver de una ficha, el catálogo, la colección, la búsqueda, los sets y el escáner siguen con lo que ya estaba cargado y en el mismo sitio ([ADR-154](08-registro-decisiones.md#adr-154)). Lo que entra en la colección sale de la lista de deseos ([ADR-155](08-registro-decisiones.md#adr-155)). Las imágenes de un item se pueden arrastrar y soltar en su ficha y en el formulario ([ADR-156](08-registro-decisiones.md#adr-156)). El escáner termina siempre, con la carta en una ventana o la opción de reintentar o buscarla a mano ([ADR-157](08-registro-decisiones.md#adr-157)).

**Corregido:** al entrar en una pantalla sin filtros, la navegación «omitida» de Angular descuadraba el historial de la app y lo guardado se perdía (`BackService`).

## Menos minutos de GitHub Actions — 2026-12-18

**Hecho:** el CI deja de repetirse al fusionar, no se lanza con cambios solo de documentación, y *Deploy* es manual ([ADR-153](08-registro-decisiones.md#adr-153)).
**Deuda / pendiente:** los minutos de diciembre están agotados. Hasta que se renueven, las pruebas se pasan en local y no se pueden generar APK. Estos cambios de flujo no se han podido ejecutar en GitHub.

## Duplicados por edición, volver atrás y guardar a la vista (0.27.15) — 2026-12-18

**Hecho:**
- Los duplicados y la importación de la colección miran el año y, en las cartas, el juego, la edición y el número ([ADR-148](08-registro-decisiones.md#adr-148)).
- Volver atrás conserva filtros, pestaña y páginas cargadas, y guardar un item vuelve a la lista de la que se venía ([ADR-149](08-registro-decisiones.md#adr-149)).
- Los botones de guardar de los formularios largos flotan al pie ([ADR-149](08-registro-decisiones.md#adr-149)).
- En las cartas, «Escanear» es el botón grande de la barra inferior del móvil y abre la cámara ([ADR-151](08-registro-decisiones.md#adr-151)).
- La carta se encuentra sola en la imagen y se lee sin encajarla ni pulsar nada ([ADR-152](08-registro-decisiones.md#adr-152)). Probado con cartas dibujadas, no con un teléfono y cartas reales.
- Los items incompletos tienen prioridad y filtros con recuento; la descripción ya no cuenta como pendiente ([ADR-150](08-registro-decisiones.md#adr-150)).

**Arreglado:**
- «Sale pronto», en el inicio de un hobby, cortaba la fecha y enseñaba una barra vertical.
- En el móvil, la cámara podía quedarse sin arrancar al escanear una carta hasta cambiar de modo ([ADR-151](08-registro-decisiones.md#adr-151)). Sin comprobar en un teléfono real.
- Los filtros de «Calidad del catálogo» no salían al abrirla desde el menú.

---

## Conexión real, «Añadir» y listas a partir de otras (0.27.14) — 2026-12-18

**Hecho:**
- Crear una lista a partir de otras y volcar una entera en otra ([ADR-146](08-registro-decisiones.md#adr-146)).

**Arreglado:**
- «Añadir» de la barra inferior no hacía nada útil: ahora abre un menú y solo sale donde hay algo que añadir ([ADR-147](08-registro-decisiones.md#adr-147)).
- El aviso «Sin conexión» no se quitaba en el móvil con Tailscale aunque todo funcionase: ahora depende de que el servidor conteste ([ADR-145](08-registro-decisiones.md#adr-145)).
- Un corte o un reinicio del servidor ya no cierra la sesión.
- La pantalla sin conexión de la app no reintentaba sola si Android decía que no había red. **Necesita una APK nueva.**

---

## Servidor en casa: menos copias y acceso sin Tailscale — 2026-12-18

**Hecho:**
- Solo se conservan las copias de la base de datos de los 3 últimos días, la más reciente de cada uno. Se limpia al copiar y al actualizar, nunca al restaurar.
- `Servidor\Acceso por internet`: entrar sin Tailscale, desactivado hasta que lo active el propietario ([ADR-144](08-registro-decisiones.md#adr-144)).
- La pantalla sin conexión de la app ya no da por hecho que se usa Tailscale.

---

## Listas compartidas y hobbies con más vida (0.27.13) — 2026-12-18

**Hecho:**
- Compartir listas y sets propios con personas concretas, para ver o para editar; aviso, «Compartidas conmigo», salir y guardar una copia ([ADR-141](08-registro-decisiones.md#adr-141), V97).
- Inicio de cada hobby con lo mío (cifras, continuar, «¿Qué toca ahora?», sets a medias) y lo que hay (popular, próximos, recién añadido, noticias, comunidades, a la venta); las secciones pasan a una tira compacta ([ADR-142](08-registro-decisiones.md#adr-142)).
- `/import` junta todas las webs y apps de las que se pueden traer datos; entradas en el menú del avatar, en el de cada hobby y en Mi colección.
- Pantalla «Sin conexión» de la app: dice si falta la red, el servidor o Tailscale, se nota que reintenta y entra sola ([ADR-143](08-registro-decisiones.md#adr-143)). **Necesita una APK nueva.**
- Arreglado: en inglés, los textos del formulario de productos propios de las tiendas (0.27.12) salían como claves. `npm run check:i18n` (CI) vigila que los dos idiomas tengan los mismos textos y ninguno repetido.

**Origen del fallo del móvil:** Tailscale estaba apagado en el teléfono; el servidor contestaba bien. La pantalla no lo decía.

---

## Packs y lotes en las tiendas (0.27.12) — 2026-12-17

**Hecho:** las tiendas venden productos propios que no están en el catálogo (packs, lotes, cajas…) con nombre, hobby, juego, descripción y hasta 6 fotos ([ADR-140](08-registro-decisiones.md#adr-140), V96). Se reservan y se compran como los demás, salen en el mercado y abren su ficha en la página de la tienda. Los productos de tiendas del mercado ya se filtran por el juego elegido.

**Arreglado:** tras la primera importación de Steam, las actualizaciones acababan en «Steam no responde». Steam contesta con un error al pedir los logros de algunos juegos sin logros (en la cuenta del propietario, Lethal Company), y ese juego cortaba toda la actualización; como lo anterior quedaba guardado, cada reintento fallaba en el mismo sitio y la cuenta nunca terminaba. Ahora ese juego se salta y se vuelve a pedir en la siguiente ([ADR-133](08-registro-decisiones.md#adr-133); `SteamFlowTests.aGameSteamFailsOnDoesNotStopTheUpdate`).

**Comprobado:** `ShopCustomProductsTests` (crear, validar fotos y sección, editar, mercado por juego, pedido y fotos en uso), `ShopsTests`, `ShopOrdersTests`, `ShopReservationsTests`, `ShopExtrasTests` y los de valoración, listas de deseos, ficheros, módulos y novedades; E2E de tiendas (con uno nuevo del pack), accesibilidad, móvil y estilo. En el navegador: un pack de Pokémon con foto, su ficha en la tienda y que sale en el mercado de Pokémon y no en el de Magic.

**Deuda vista:** ninguna nueva; siguen los avisos de presupuesto de la build de antes.

---

## Filtros para las cartas (0.27.11) — 2026-12-17

**Hecho:** las cartas se filtran por año, edición, ilustrador y categoría; Pokémon, también por Pokémon y tipo de energía, y Yu-Gi-Oh!, por atributo ([ADR-139](08-registro-decisiones.md#adr-139), V95). Los atributos de opciones sin opciones son listas abiertas, con un filtro que se busca escribiendo. En el móvil, los filtros del catálogo van tras el botón «Filtros». Arreglada la tabla de importaciones del panel, que no pasaba axe con una importación en marcha (el botón de cancelar no iba en una celda).

**Comprobado:** `CardTraitsTests`, `TcgdexConnectorTests`, `DefaultAttributeValidatorTests`, `ProvidersFlowTests`, `ConfigurationFlowTests` y los flujos del catálogo y de los sets; E2E de cartas, accesibilidad y móvil. Con TCGdex real en desarrollo: las colecciones nuevas no traen número de la Pokédex, así que el Pokémon se saca de las cartas de categoría Pokémon.

**Deuda vista:** la build avisa de que el paquete inicial (965 kB) y `shell.scss` pasan de su presupuesto; ya pasaba antes de este cambio.

---

## Manga, manhwa y manhua (0.27.10) — 2026-12-17

**Hecho:** filtro por origen en el catálogo de manga y miles de manhwa y manhua más al importar todo AniList ([ADR-138](08-registro-decisiones.md#adr-138), V94). Guía para llevar los datos del servidor en casa a otro disco; los del propietario ya están en D.

**Comprobado:** `AniListConnectorTests` y `ProvidersFlowTests` contra servidores falsos; con el AniList real, el origen llegó a los 146 mangas ya importados en desarrollo y el filtro funciona en el móvil. La importación entera por países, solo con servidores falsos y consultas sueltas al real.

---

## Traer tu lista de AniList y otras webs (0.27.9) — 2026-12-16

**Hecho:**
- Con tu nombre de usuario de AniList, MyAnimeList, Letterboxd o Trakt, traer lo visto y leído como punto de partida ([ADR-135](08-registro-decisiones.md#adr-135), V93).
- Las importaciones del catálogo esperan cuando la fuente lo pide y se reanudan solas ([ADR-136](08-registro-decisiones.md#adr-136)).
- Portadas enteras en todas las pantallas y visor a pantalla completa en la ficha y los anuncios ([ADR-137](08-registro-decisiones.md#adr-137)).

**Arreglado:**
- La cabecera pasaba de 56/64 a 40 px en las pantallas más largas que la ventana: la columna la encogía.
- Importar un fichero con cosas pendientes las quitaba de la colección, y el XML de MyAnimeList dejaba fuera el anime.

**Comprobado:** `MemberListsTests`, `RateLimitTests` y `ResumeImportTests` contra servidores falsos; `header.spec.ts`, `list-import.spec.ts` y pruebas unitarias; y en el navegador, con el AniList real, dos listas públicas enteras (27 y unos 1 400 títulos, esta en 11 minutos) y su límite de peticiones provocado a propósito a media importación. Falta probar MyAnimeList y Trakt con un Client ID de verdad.

---

## Tus juegos de Steam (0.27.8) — 2026-12-16

**Hecho:** vincular la cuenta de Steam y traer juegos, horas, logros y lo jugado cada día, con la lista para revisar antes de pasarlos a la colección ([ADR-133](08-registro-decisiones.md#adr-133), V91).

**Arreglado:** un juego de cartas recién importado no salía hasta recargar la web ([ADR-134](08-registro-decisiones.md#adr-134), V92).

**Comprobado:** `SteamFlowTests` contra un Steam y un IGDB falsos (vincular, respuestas manipuladas, perfil privado, IGDB caído, juegos nuevos, desvincular), pruebas unitarias, `steam.spec.ts`, recorrido de humo y móvil, y el recorrido entero en el navegador con el Steam falso. Las direcciones y los errores de Steam se han contrastado con el Steam real, pero sin clave: falta probar con una clave y una cuenta de verdad, y que IGDB reconozca los juegos por su número.

---

## Pokémon con TCGdex, Google y menú plegado (0.27.7) — 2026-12-16

**Hecho:**
- Las cartas de Pokémon vienen de TCGdex ([ADR-131](08-registro-decisiones.md#adr-131), V90).
- «En curso» reúne los estados equivalentes de cada hobby ([ADR-132](08-registro-decisiones.md#adr-132), V90).
- Los juegos de cartas salen plegados en el menú.

**Arreglado:** entrar o vincular con Google acababa en «Página no encontrada»: el service worker contestaba a las visitas a `/api` con la web. Se excluyen en `navigationUrls` (`ngsw-config.json`).

**Comprobado:** tests del backend de los proveedores y tableros, `service-worker.spec.ts` (falla sin el arreglo), E2E del menú y una importación real de 60 cartas de TCGdex sin errores. Falta vincular con un Google real.

---

## Solo con cuenta (0.27.6) — 2026-12-16

**Hecho:** para ver HobbyCenter hay que entrar con una cuenta, en las pantallas y en la API ([ADR-130](08-registro-decisiones.md#adr-130), V89).

**Comprobado:** `LoginRequiredTests` (401 sin cuenta, y entrar y registrarse abiertos), `login-required.spec.ts` en escritorio y móvil, y los E2E que navegaban sin sesión, adaptados para entrar antes.

**Desviación:** las imágenes públicas siguen abiertas para quien tenga su dirección exacta.

---

## Leer cartas enteras, importar una fuente entera y Google en la app (0.27.5) — 2026-12-16

**Hecho:**
- Escanear una carta lee el nombre y el pie y encuentra la edición exacta ([ADR-127](08-registro-decisiones.md#adr-127), V88).
- «Importar todo» en Integraciones, para cualquier hobby ([ADR-128](08-registro-decisiones.md#adr-128), V88).
- Entrar y vincular con Google desde la app, y `Servidor\Entrar con Google` ([ADR-129](08-registro-decisiones.md#adr-129)).

**Arreglado:** el recuadro de la cámara no marcaba la zona que se leía.

**Comprobado:** tests del backend (pie de las cartas, importación entera, detener, vuelta de Google), E2E `scan-card.spec.ts` con una cámara simulada, lectura de dos imágenes de cartas reales, importación real de YGOPRODeck detenida a medias y tiempos con 20 000 cartas. Falta probarlo con cartas en la mano y Google con un cliente real.

**Pendiente de la persona responsable:** crear el cliente de OAuth en Google Cloud.

---

## App Android completa (0.27.4) — 2026-12-16

**Hecho:** permisos de la app en `/settings/app`, guardar ficheros y compartir dentro de la app ([ADR-126](08-registro-decisiones.md#adr-126), V87).

**Comprobado:** pruebas unitarias con el puente de Capacitor simulado y compilación del APK en el CI. Falta verlo en un móvil.

**Pendiente de la persona responsable:** los dos ficheros de Firebase para «Avisos del movil»; sin ellos no hay avisos.

---

## Cartas por juego y APK con un doble clic (0.27.3) — 2026-12-16

**Hecho:**
- Las cartas se dividen por juego: se elige antes de entrar y dentro solo sale lo suyo, en todo el hobby: también comunidades, noticias, diario, seguimiento, escanear e importar ([ADR-124](08-registro-decisiones.md#adr-124), V86).
- «Generar app Android» compila la app y la deja en Descargas ([ADR-125](08-registro-decisiones.md#adr-125)).

**Cambio decidido:** la primera versión filtraba con botones y una opción «Todo»; se cambió por la pantalla previa a petición de la persona responsable.

**Comprobado:** `SetsTests` (menú, colección, sets, lanzamientos y mercado por sección) y E2E `card-games.spec.ts`; `app` ensayado con un doble de GitHub. La suite E2E completa, en el CI.

---

## Ayuda y sugerencias, avisos del móvil y ubicación (0.27.2) — 2026-12-16

**Hecho:**
- Módulo `support`: ideas con votos, errores y ayuda con conversación, cola en administración ([ADR-122](08-registro-decisiones.md#adr-122)).
- `home-server.sh push` y acceso «Avisos del movil», aviso de prueba y estado de los avisos en la app ([ADR-123](08-registro-decisiones.md#adr-123)).
- «Tiendas cerca de mí» vuelve a funcionar en la web desplegada y, con un APK nuevo, en la app.

**Comprobado:** `SupportTests`, `MobilePushTests`, E2E de ayuda, ideas y ubicación; `push` ensayado con dobles de Docker y GitHub.

**Pendiente de la persona responsable:** crear el proyecto de Firebase e instalar el APK nuevo. La recepción real en un móvil solo se puede comprobar entonces.

---

## Episodios, votos y relevancia — 2026-12-16

Rama `anime-progreso`. Versión **0.27.1** (novedades en V83). [ADR-121](08-registro-decisiones.md#adr-121).

**Hecho:**
- Anime y manga: por qué episodio, capítulo o tomo vas, con «+1» en la ficha y en el tablero de seguimiento.
- Lista de episodios o capítulos con la nota media y el voto propio, por tramos de 50.
- El orden por relevancia usa la popularidad de cada fuente y, al buscar, la mejor coincidencia.
- La importación de MyAnimeList conserva el episodio o capítulo, y el CSV propio lleva la columna `progress`.
- Pruebas: backend `ProgressTests`, unitaria de los tramos y E2E `episodes.spec.ts`.

**Arreglado de paso:**
- En el móvil, la ficha de un item sin portada se cortaba por la derecha.
- El contador de avisos y mensajes sin leer se lee bien con lector de pantalla.

**Pendiente:** nada.

## El ordenador como servidor, con Tailscale — 2026-12-16

**Hecho** ([ADR-119](08-registro-decisiones.md#adr-119)): `home-server.sh` monta, actualiza, copia y restaura el servidor en el ordenador del propietario ([guía](guias/07-servidor-en-casa.md)), con invitados limitados a la web.

**Pruebas:** ensayo completo en Windows con Docker y un Tailscale simulado: instalar, actualizar, dos cuentas, imágenes, copia, restaurar tras borrar datos e imágenes, rechazo de una copia dañada, parar y arrancar. Corregido por el camino: la primera copia salía vacía y restaurar sin imágenes copiadas dejaba el backend parado.

**Estrenado** el mismo día en el ordenador del propietario, con Tailscale real. Además, carpeta `Servidor` con accesos de doble clic, panel de estado, registro y consumo en directo, elección de la copia a restaurar, carpeta de copias configurable y correo por una cuenta propia.

**Corrección:** en la importación guiada, el desplegable «Hobby» espera desactivado a que lleguen los hobbies (vacío no se abría, y el E2E fallaba de forma intermitente).

**Corrección tras probar el APK** ([ADR-120](08-registro-decisiones.md#adr-120)): se cerraba al entrar por registrar avisos sin Firebase, quedaba una franja bajo la barra inferior y había iconos y campos aplastados (aviso de Administración, «Ordenar» del catálogo). También la tabla de Puesta en marcha, el formulario de Comunidades y la cabecera de Actividad en el móvil.

**Pendiente:** confirmar en el móvil que ya no se cierra y probar el correo con una cuenta real (persona responsable).

## Servidor personal para el uso diario — 2026-12-16

**Hecho** ([ADR-118](08-registro-decisiones.md#adr-118)):
- Montaje de un VPS personal con un script ([guía](guias/06-servidor-personal.md)): ficheros y correo en el servidor, HTTPS sin dominio y despliegue automático desde `main`.
- `S3_PUBLIC_ENDPOINT` para firmar las descargas con la dirección pública.
- Clave de depuración fija para que los APK se actualicen sin desinstalar.
- Caddy no arrancaba con `ACME_EMAIL` vacío (afectaba también a staging): corregido.

**Pruebas:** el despliegue completo en Docker local (alta, correo, sesión, subida y descarga firmada, copia de seguridad) y el script de preparación en un Ubuntu 24.04 con `systemctl`, `ufw` y Docker simulados.

**Pendiente:** contratar el VPS (persona responsable), estrenar `personal-server.sh` contra él y probar el APK en el móvil.

## Dependencias al día y Capacitor 9 — 2026-12-16

**Hecho** ([ADR-117](08-registro-decisiones.md#adr-117)):
- Actualizaciones de Dependabot: acciones de GitHub, backend (Spring Boot 4.2, Modulith 2.2), Angular 22.3.3, herramientas del frontend y `qrcode-generator` 2.
- La versión nueva de axe encontró texto atenuado con opacidad en `/admin/navigation`. Corregido ahí y en las otras pantallas de administración con el mismo defecto (menú del hobby, tiendas, auditoría e importación): se atenúa el icono o la imagen, nunca el texto.
- Capacitor 9 completo y agrupado en Dependabot.

**Deuda / pendiente:** probar la app en un móvil real, que ya estaba pendiente de publicarla ([guía móvil](guias/04-movil.md)).

## Secciones dentro del hobby, avatar en bloques y móvil a lo ancho — 2026-12-14

**Hecho** ([ADR-115](08-registro-decisiones.md#adr-115)):
- Pestañas del hobby con las cinco primeras secciones y «Más»; el inicio del hobby lista todas sus secciones y pierde «Ver catálogo».
- Menú del avatar con los submenús «Mi colección» y «Compras y ventas»; «Buscar» fuera del menú lateral (V81).
- Inicio: resumen a cero compacto y bienvenida a todo el ancho. Además: selector de tema ajustado, letra de «sin ediciones» igual al resto, marcador si una portada no carga, y «Cerrar las demás sesiones» arriba con las sesiones viejas plegadas.
- Móvil: catálogo a dos columnas con orden y vista en una fila, accesos del hobby compactos y solo el logo por debajo de 400 px (el avatar se salía de la pantalla a 360 px, lo encontró la prueba nueva).
- `e2e/mobile.spec.ts`: pantallas principales sin desbordamiento horizontal a 320 px. En el CI falló el inicio: un saludo con un nombre de usuario largo no se partía y empujaba los botones; ahora se parte.

**Pruebas:** backend `verify` (176 tests), 25 ficheros de pruebas unitarias, build de producción y 74 E2E (con accesibilidad, estilo y el nuevo de móvil) pasan. Capturas revisadas en escritorio y móvil.

**Desviaciones:**
- Las dos portadas que se veían como un bloque de color no estaban rotas: son imágenes de prueba de un solo color.
- Las sesiones «Navegador» sin más datos vienen de los inicios de sesión de los E2E (no envían un navegador conocido), así que no se cambian los nombres de dispositivo.

**Deuda:** ninguna.

## Pestañas por hobby, ajustes agrupados y esquinas vigiladas — 2026-12-13

**Hecho** ([ADR-114](08-registro-decisiones.md#adr-114)):
- Menú lateral con una entrada por hobby; las secciones del hobby, en pestañas encima de sus pantallas. Idioma y tema, en el menú del avatar.
- Ajustes en cuatro pestañas con una segunda fila dentro de cada grupo.
- Inicio sin huecos por los widgets vacíos y con los botones del tablero junto al saludo.
- Portadas sin imagen con las iniciales y el icono sobre el color del hobby; ficha con la portada más estrecha y el seguimiento en su fila.
- Al crear un hobby se pregunta si sus productos se pueden escanear; si no, «Escanear» queda oculto en su menú.
- `npm run check:radius` en el CI y `e2e/style.spec.ts`. Los últimos 14 valores sueltos (3-4 px) pasan a `--hc-radius-sm`.
- Seis interruptores y casillas sin texto visible ponían su nombre fuera del control: ahora lo reciben los lectores de pantalla.

**Pruebas:**
- 25 ficheros de pruebas unitarias, el build de producción y los 73 E2E pasan; entre ellos la accesibilidad, el de estilo y el nuevo de crear un hobby.
- Capturas revisadas en claro, oscuro, móvil y los temas Pastel, Retro y Oscuro intenso.

**Deuda:** ninguna.

## «Escanear» solo en cartas y dependencias vulnerables — 2026-12-13

**Hecho:**
- «Escanear» se oculta del menú en todos los hobbies salvo los juegos de cartas (migración V80, sin pisar lo decidido a mano). Los botones «Escanear» del catálogo y de la colección vacía siguen al menú (`NavigationService.hobbyHas`). Se puede volver a mostrar en Administración › Hobbies › (hobby) › Menú. Un hobby nuevo lo trae visible: se oculta allí si no tiene sentido.
- El CI volvió a fallar de vez en cuando en `DashboardFlowTests` (404 al usar el item de un hobby recién activado): una lectura de la caché de configuración que cruzaba el commit guardaba lo de antes. Ahora la caché lleva un contador de vaciados y no guarda esas lecturas ([ADR-111](08-registro-decisiones.md#adr-111)).
- El primer análisis de OSV en el CI (ADR-112) encontró BouncyCastle 1.80 (dos críticas) y OpenTelemetry API 1.62 (llega con el SDK de Claude). Suben a 1.87 y 1.69.0.

**Deuda:** ninguna.

## Estilo coherente y más sencillo — 2026-12-13

**Hecho** ([ADR-113](08-registro-decisiones.md#adr-113)):
- Una sola escala de esquinas con tres medidas (contenedores, piezas pequeñas y controles). Se aplica a los componentes de Material y a los estilos de todas las pantallas: unos 190 valores sueltos pasan a las variables.
- Barra superior lisa, sin franja de color en las tarjetas y banda del hobby más suave.
- Catálogo con buscador y orden a lo ancho y sin columna vacía; ficha del item sin recuadro dentro de otro; página del hobby sin códigos internos; inicio sin título repetido; tema con etiquetas cortas; menú lateral con margen.

**Pruebas:** 25 ficheros de pruebas unitarias y 71 E2E (con accesibilidad) pasan. Capturas antes y después de las pantallas principales revisadas.

**Deuda:** ninguna.

## Seguridad del navegador y dependencias — 2026-12-12

Misma rama `revision-general` (PR #30). Seis mejoras aprobadas ([ADR-112](08-registro-decisiones.md#adr-112)):
- fuentes e iconos servidos por la propia app (sin Google Fonts);
- CSP en Caddy, con el E2E del CI sobre la build de producción y esa política;
- URL del proveedor de IA solo pública (salvo `AI_ALLOW_PRIVATE_ADDRESSES`), con una definición común de dirección privada;
- dependencias vigiladas: OSV-Scanner para Maven, `npm audit` y Dependabot;
- correo de prueba en la puesta en marcha;
- prueba fija de la caché de configuración.

**Pruebas sensibles a la hora:** al pasar la medianoche, el E2E de lanzamientos y tres pruebas del backend fallaban: mezclaban la fecha local con la UTC de la app. Ahora usan la misma que el código (local en el navegador, UTC en el servidor).

**Hallazgo:** el OCR no funcionaba en las builds de producción desde la Fase 17: tesseract.js llegaba envuelto en `default`. Se corrigió, con su E2E. Apareció al probar la CSP sobre la build de producción. También el atajo «/» del buscador, que se perdía si se pulsaba antes de que el buscador diferido se cargara (fallaba 4 de cada 15 veces en el E2E; corregido, 15 de 15).

**Desviaciones:** ninguna.

**Deuda:** ninguna nueva.

## Puesta en marcha y búsqueda de fallos — 2026-12-12

Misma rama `revision-general` (PR #30).

**Hecho:**
- **Puesta en marcha** ([ADR-110](08-registro-decisiones.md#adr-110)):
  - pantalla `/admin/setup` con lo que le falta a la instalación, por módulos (`SetupChecks`);
  - carga inicial del catálogo con un botón: activa las fuentes sin clave e importa lo más popular de cada una;
  - aviso en el resumen del panel si falta algo imprescindible;
  - la guía de despliegue se apoya en ella.
- **Búsqueda de vulnerabilidades y fallos** ([ADR-111](08-registro-decisiones.md#adr-111)). Se revisaron:
  - SQL dinámico, permisos de administración y `returnUrl`;
  - conexiones a direcciones internas, HTML sin escapar y cabeceras;
  - cambios de estado concurrentes.
  - Se corrigieron dos carreras: existencias devueltas dos veces al cancelar a la vez una reserva, y dos ventas al aceptar a la vez dos ofertas del mismo anuncio.
  - El CI encontró una tercera: la caché de configuración podía quedarse con un hobby sin activar si otro hilo la leía antes del commit. Ahora se vacía también tras el commit.
- **Pruebas nuevas:**
  - `SetupTests`;
  - la concurrencia de las reservas (falla sin el arreglo);
  - `e2e/admin-setup.spec.ts`, con axe;
  - `/admin/setup` en el recorrido de humo.

**Desviaciones:** ninguna.

**Deuda:** ninguna nueva.

## Revisión general tras la Fase 26 — 2026-12-12

Rama `revision-general`. Lleva también la compra directa en tiendas ([ADR-107](08-registro-decisiones.md#adr-107)): su commit se subió después de fusionar el PR #29 y no llegó a `main`.

**Hecho** ([ADR-108](08-registro-decisiones.md#adr-108)):
- **Compilación de producción con todos los avisos:** frontend y backend quedan sin ninguno. `npm audit` no encuentra vulnerabilidades.
- **Recorrido automático de más de 110 pantallas** (persona, sin sesión y administración): ninguna excepción ni error 500.
  - Se corrigieron el 401 de cada visita anónima y el 403 de las estadísticas de tienda sin Tienda Pro.
  - Pasó de 36 avisos a solo el primer intento de renovar de cada navegador nuevo.
- **Revisión del código de la Fase 26.** Se arreglaron:
  - las ediciones al fusionar items;
  - la revisión preventiva del diario al editar;
  - los textos de los avisos de pedidos.
- **Pruebas:** `mvnw verify` (167), unitarias de frontend (59, con la nueva de la marca de sesión) y E2E (68), todas en verde.

**Desviaciones:** ninguna.

**Deuda:** ninguna nueva.

**Mejoras técnicas aprobadas a continuación** ([ADR-109](08-registro-decisiones.md#adr-109)):
- recálculo de logros y retos agrupado por persona;
- script de limpieza de datos de prueba locales;
- plurales de verdad en los textos;
- buscador de la cabecera diferido (−4 kB comprimidos en el arranque);
- recorrido de humo permanente en los E2E.


## Fase 27 · Coleccionar sets — 2026-12-15

Rama `fase-27-sets`, en `main` con el PR #31 (2026-12-16). Versión **0.27.0** (novedades en V82). [ADR-116](08-registro-decisiones.md#adr-116).

**Hecho:**
- **Sets de cartas** a partir de los atributos del tipo de contenido (`set_grouping`): lista numerada en orden natural, rareza, repetidas y filtros. La administración elige los atributos en el editor de schema.
- **Marcar rápido:** tocar una carta la añade o la quita de la colección; «Marcar por números» («1-20, 35, 10a»); −/+ para las copias; con un filtro de rareza, «Marcar las N que se ven».
- **Explorar** todos los sets del hobby (de cartas, series y sets propios públicos) con buscador y filtro por juego.
- **Sets propios:** listas marcadas como set; se crean desde «Mis sets», se les añade desde el propio set y pueden ser públicos.
- **Sets como objetivo:** seguir, objetivo con fecha, aviso cuando se vende lo que falta y aviso y logro al completar («Primer set completo» y «Completista»).
- **«Mis sets»** sustituye a «Mis series» (`/h/:hobby/series` redirige; se retiran `/me/series` y `SeriesService`).
- **Pruebas:**
  - backend `SetsTests` (sustituye a `SeriesTests`);
  - unitarias de `pickNumbers` y del progreso;
  - E2E `sets.spec.ts` (sustituye a `series.spec.ts`);
  - las pantallas nuevas en el recorrido de humo, en móvil (320 px) y en axe.

**Cambios decididos durante la fase:**
- Las listas públicas pasan por `ContentGuard` (tipo nuevo `LIST`): con los sets, su nombre sale en «Explorar».
- Los sets propios se siguen solos. Para los logros solo cuentan los sets del catálogo, porque uno propio se puede hacer a medida.
- En «Marcar por números», los rangos comparan los dígitos del principio: «10a» entra en 1-20 y «TG01» no.
- «Marcar las N que se ven» solo sale con un filtro de rareza, para no marcar un set entero por error.

**Arreglado de paso:**
- Las pestañas del hobby (`hc-hobby-tabs`) daban un error en la consola en cada página del hobby: faltaba el `mat-tab-nav-panel` que exige Material.
- El E2E del escáner dejaba un hobby `e2e-scan-*` en cada ejecución: ahora lo borra al terminar, y la limpieza local retira los que quedaban.

**Desviaciones:** ninguna.

**Deuda:** ninguna.

## Fase 26 · Coleccionismo a fondo — 2026-11-30

Rama `fase-26-coleccionismo` (sale de la de la Fase 25), PR #29 contra `main`; lleva también la Fase 25, cuyo PR #28 se fusionó en la rama de la Fase 24 cuando esta ya estaba en `main`. Versión **0.26.0** (novedades en V74). ADR-099 a ADR-106.

**Hecho (un commit por parte):**
1. **Ediciones y variantes** ([ADR-099](08-registro-decisiones.md#adr-099)): las de cada item, las de cada copia, las del mercado y las de las tiendas.
2. **Valor de la colección** ([ADR-100](08-registro-decisiones.md#adr-100)): mediana de las ventas propias (o de lo que se pide), histórico semanal y foto diaria del total.
3. **Mis series** ([ADR-101](08-registro-decisiones.md#adr-101)): progreso de series, sagas y juegos con expansiones, y lo que falta a la wishlist.
4. **Diario y retos anuales** ([ADR-102](08-registro-decisiones.md#adr-102)): entradas con duración, personas y ganador; retos con aviso, logros y widget.
5. **Lanzamientos y Tu año** ([ADR-103](08-registro-decisiones.md#adr-103)): calendario del mes, aviso el día de lanzamiento y resumen público del año para compartir.
6. **Intercambios sugeridos y préstamos** ([ADR-104](08-registro-decisiones.md#adr-104)).
7. **Importar desde otras apps y edición en bloque** ([ADR-105](08-registro-decisiones.md#adr-105)): Goodreads, Letterboxd, BoardGameGeek y MyAnimeList.
8. **Pago protegido preparado y desactivado** ([ADR-106](08-registro-decisiones.md#adr-106)).
9. **Revisión final pedida por el propietario del producto** ([ADR-107](08-registro-decisiones.md#adr-107)):
   - compra directa en tiendas, con pago a la tienda (recoger o envío; en tienda, contra reembolso, Bizum o transferencia);
   - espacios de los formularios en toda la app.

**Pruebas:**
- backend: `ShopOrdersTests`, `EditionsTests`, `ValuationTests`, `SeriesTests`, `JournalGoalsTests`, `ReleasesAndYearTests`, `TradesLoansTests`, `ForeignFormatsTests`, `ImportBulkTests`, `ProtectedPaymentsTests` y `ProtectedPaymentsFlowTests`;
- unitarias de frontend de cada pantalla nueva;
- E2E: compra en tienda (con axe en el diálogo), ediciones, precio, series, diario y retos, lanzamientos y año, intercambios y préstamos, importar y en bloque;
- axe en las pantallas nuevas y en la barra de edición en bloque.

**Cambios decididos durante la fase:**
- Un juego base con expansiones es su propio set.
- Los textos con cifras usan «Etiqueta: N», porque Transloco no resuelve plurales sin un complemento.
- Los estados de otras apps (y de los CSV) se adaptan a los de cada hobby.
- «Ubicación» es un dato propio de la copia, no un campo fijo.
- Los intercambios no filtran por cercanía: los perfiles no guardan ubicación, y la cercanía se acuerda en el anuncio.

**Desviaciones:** el pago protegido no se activa, a petición del propietario del producto. Queda preparado, con los pasos para activarlo en el ADR-106.

**Deuda:** ninguna nueva. Activar el pago protegido depende del propietario del producto (Stripe Connect).

## Fase 26 · Coleccionismo a fondo — preparada (2026-11-30)

- Revisión frente a las apps de referencia del sector: BoardGameGeek, Goodreads, Letterboxd, Discogs, Backloggd, MyAnimeList, Cardmarket y Wallapop.
- **Carencias comprobadas en el código:** no hay ediciones ni variantes, ni valor de la colección ni histórico de precio. Tampoco hay diario de actividad, retos, resumen del año, calendario de lanzamientos, intercambios sugeridos, préstamos, importación desde otras apps ni edición en bloque. El pago protegido sigue aparcado desde el ADR-011.
- El propietario del producto aprueba los tres bloques (plan en [07](07-plan-por-fases.md)). La release pública pasa a ser la Fase 27 y sigue aparcada.

## Fase 25 · Visibilidad y personalización — 2026-11-30

Rama `fase-25-personalizacion` (sale de la de la Fase 24, aún sin fusionar). Versión **0.25.0** (novedades en V66). [ADR-098](08-registro-decisiones.md#adr-098).

**Hecho:**
- **Apariencia ampliada:**
  - temas Vivo (nuevo por defecto), Sobrio, Pastel, Retro y Oscuro intenso;
  - color propio de cada hobby;
  - botones con icono y texto, solo icono o solo texto;
  - tamaño y tipo de letra; fondo; vista de las listas y datos de las tarjetas;
  - contraste alto, colores para daltonismo y animaciones.
- **Ajustes → Apariencia renovado:** vista previa en vivo, guardado automático y «Lo de siempre».
- **Foro con respuestas en cascada** y mensajes más claros.
- **Pruebas:**
  - backend `AppearanceTests`;
  - unitarias del servicio de apariencia y del árbol del foro;
  - E2E de apariencia y del foro en cascada;
  - axe con los cinco temas en contraste normal y alto.

**Cambios decididos durante la fase:**
- Los botones solo con icono se resuelven con CSS global (el texto sigue para los lectores de pantalla y como etiqueta), sin tocar las pantallas.
- Los datos de las tarjetas se marcan con clases `card-*`.

**Desviaciones:** ninguna.

**Deuda:** ninguna nueva.

## Fase 25 · Visibilidad y personalización — apuntada (2026-11-30)

- El propietario del producto pide, como siguiente mejora, más control de cada persona sobre cómo ve la app (empezando por botones sin texto, más bonitos) y más color en general.
- Se apunta como Fase 25, con las ideas en [07](07-plan-por-fases.md). La release pública pasa a ser la Fase 26 y sigue aparcada.
- **Alcance acordado (2026-11-30):**
  - botones elegibles, por defecto como ahora;
  - app más viva por defecto, con temas (uno «Sobrio» como el actual);
  - temas y color por hobby, letra y fondo, listas y tarjetas, accesibilidad visual;
  - foro con respuestas en cascada (añadido por el propietario del producto);
  - vista previa en vivo con guardado automático.

## Fase 24 · Cuentas, mensajes y colecciones — 2026-11-30

Rama `fase-24-cuentas-y-mensajes`. Versión **0.24.0** (novedades en V65).

**Hecho:**
1. **Módulos por hobby coherentes** ([ADR-092](08-registro-decisiones.md#adr-092)):
   - con las reseñas apagadas, no hay nota media en las tarjetas ni orden por valoración;
   - con colección, lista de deseos o seguimiento apagados, su parte deja de verse y de contar.
   - Los datos se conservan.
2. **Seguridad de las cuentas** ([ADR-093](08-registro-decisiones.md#adr-093), V62):
   - verificación en dos pasos (TOTP y 10 códigos de recuperación), también al entrar con Google;
   - obligatoria para el panel y los equipos de tienda;
   - Ajustes → Seguridad: sesiones y actividad;
   - aviso por email de un dispositivo nuevo.
   - En el panel: «Quitar la verificación» en la ficha de la persona y la cifra «Equipo sin verificación».
3. **Mensajes directos y bandeja única** ([ADR-094](08-registro-decisiones.md#adr-094), V63):
   - módulo nuevo `messaging`;
   - privacidad «Quién puede escribirme»;
   - bloqueos, antispam, reportes de mensajes;
   - bandeja con los hilos del mercado y de las reservas e icono con contador.
4. **Alertas de la lista de deseos** ([ADR-095](08-registro-decisiones.md#adr-095), V64): mercado, tiendas y bajadas de precio, con precio máximo y como mucho una al día por tipo.
5. **Traer la colección desde un CSV** ([ADR-096](08-registro-decisiones.md#adr-096)): asistente con emparejado por id, código o título y revisión de las dudosas. La exportación lleva `item_id`.
6. **Solidez** ([ADR-097](08-registro-decisiones.md#adr-097)):
   - caché de configuración bien usada (`hobbies` de 3042 a 41 lecturas en la batería E2E);
   - último inicio de sesión sin conflicto de versión;
   - `MarketSearch`, `CommunitySearch` y `shop-more.ts` partido;
   - tests unitarios (frontend de 7 a 14 ficheros; TOTP con vectores del RFC);
   - colección sin conexión que se borra al cerrar sesión.

**Cambios decididos durante la fase:**
- La verificación en dos pasos se exige con un interruptor de configuración (`MFA_REQUIRED`) que solo se apaga en desarrollo, tests y E2E. Quién la necesita lo dice cada módulo con `MfaRequirement`.
- **La bandeja única no unifica las tablas:** cada módulo sigue con sus mensajes y los ofrece con `InboxSource`; Messaging solo lleva lo leído.
- **Alertas de la lista de deseos:** las piden Marketplace y Shops a Collection (API `WishlistAlerts`), porque ya dependían de Collection y escuchar sus eventos habría creado un ciclo.
- **Los nombres de los DTO de la API deben ser únicos:** se renombraron los de mensajes (`ChatPersonView`, `DirectMessageView`…) porque chocaban con otros.

**Desviaciones:**
- No se partieron las vistas del mercado (comparten filas y utilidades con todo el servicio).
- Las preferencias de notificación y los permisos (entitlements) se siguen consultando por petición: son consultas de microsegundos y no compensa cachearlas.

**Deuda:** ninguna nueva.

## Fase 24 · Cuentas, mensajes y colecciones — preparada (2026-11-29)

Rama `fase-24-cuentas-y-mensajes`, creada desde `main` con la Fase 23 ya fusionada (PR #26).

**Cambios decididos:**
- Tras revisar toda la app, el propietario del producto aprueba una última gran actualización en seis partes (plan en [07](07-plan-por-fases.md)).
- La release pública pasa a ser la Fase 25 y sigue aparcada.
- A petición suya, se añade que cada módulo apagado en un hobby (p. ej. reseñas en cartas) desaparezca del todo en ese hobby.

**Punto de partida (revisión):**
- textos completos en los dos idiomas;
- ningún TODO pendiente;
- 54 clases de tests en el backend, pero solo 7 ficheros de tests unitarios en el frontend;
- varios servicios de más de 1000 líneas;
- ni etiquetas para buscadores ni sitemap (van en la release);
- apagar un módulo ya lo quita de la ficha del item y la API lo rechaza, pero quedan restos (p. ej. la nota media en las tarjetas).

## Fase 23 · Administración — 2026-11-29

Rama `fase-23-administracion`, creada sobre `fase-22-comunidad-segura` (el PR #25 se fusionó durante la fase); PR #26.

**Cambios decididos:**
- A petición del propietario del producto, la Fase 23 es una mejora a fondo del panel de administración.
- La release pública pasa a ser la Fase 24 y sigue aparcada hasta que él la decida.
- También a petición suya, entran en la fase las comunicaciones a grupos de personas (bandeja, push y email solo con consentimiento) y «ver como esta persona» para soporte (solo lectura, con caducidad, motivo y registro).

**Punto de partida (auditoría):**
- 24 pantallas como pestañas en una sola barra;
- ajustes del sistema editados como JSON;
- tablas de usuarios e items sin orden, sin selección ni exportación;
- la gestión de personas en un diálogo, sin sesiones ni historial;
- roles fijos;
- el aviso global es un ajuste JSON sin fechas;
- solo una pantalla del panel adaptada al móvil.

El plan, en seis partes, está en [07](07-plan-por-fases.md).

**Hecho (1.ª parte, [ADR-086](08-registro-decisiones.md#adr-086)):**
- áreas en el menú ADMIN (V58) y API que oculta las áreas vacías;
- menú lateral del panel, migas de pan y versión móvil con «Secciones»;
- buscador del panel con `Ctrl+K`;
- el resumen agrupa los accesos por área;
- tests: `NavigationTests` (áreas y áreas según el rol) y E2E «panel: menú por áreas…» y «panel en el móvil».

**Hecho (2.ª parte, [ADR-087](08-registro-decisiones.md#adr-087)):**
- resumen con «Por hacer» (colas con su antigüedad y separando la revisión preventiva);
- estado del sistema: avisos fallidos y atascados, importaciones fallidas y presupuesto de IA;
- tendencias de 30 días frente a los 30 anteriores (contrato `AdminTrends` en seis módulos);
- tests: `AdminOverviewTests` y E2E «resumen: bandeja Por hacer…».

**Hecho (3.ª parte, [ADR-088](08-registro-decisiones.md#adr-088)):**
- tabla común `hc-admin-table` (orden, columnas, selección, CSV) en Personas y Catálogo, con el estado en la URL;
- acciones en bloque de items, personas y reportes;
- orden en la búsqueda de personas;
- tests: `AdminBulkTests` y E2E «tablas: ordenar, columnas, exportar y suspender…».

**Hecho (4.ª parte, [ADR-089](08-registro-decisiones.md#adr-089)):**
- ficha de persona (cifras de siete módulos con `AdminUserFacts`, sesiones, notas, historial);
- roles personalizados con protección contra la escalada de permisos;
- «ver como esta persona» en solo lectura, con caducidad, motivo, auditoría y aviso a la persona;
- V59;
- tests: `AdminPeopleTests` y E2E «ficha de persona…» y «roles…».

**Hecho (5.ª parte, [ADR-090](08-registro-decisiones.md#adr-090) y [ADR-091](08-registro-decisiones.md#adr-091)):**
- ajustes tipados (`SettingDefinitions`), validados, con historial y «volver a este valor»;
- anuncios con fechas, público y nivel, que sustituyen al aviso global;
- comunicaciones a grupos con segmentos de cuatro módulos (`AudienceSegments`), recuento, prueba, programación, envío por lotes y estadísticas; email solo con consentimiento;
- evento genérico de auditoría `AdminActionRecorded`;
- V60;
- tests: `AdminCommsTests` y E2E «ajustes…», «anuncios…» y «envíos a grupos…».

**Hecho (6.ª parte, cierre):**
- accesibilidad con axe en las 24 pantallas del panel;
- arreglos que salieron: tabla de importaciones vacía, etiquetas de los tamaños de widgets y lista de dominios accesible;
- en el CI (con la base vacía) salió además que los estados vacíos de 20 listas de la app no iban dentro de un `<li>`: ahora sí, con el estilo global `li.empty-item`;
- [guía de administración](guias/05-administracion.md);
- V61 (novedades 0.23.0, publicadas) y versión 0.23.0.

**Desviaciones respecto al plan:**
- «ver como esta persona» y las comunicaciones a grupos se añadieron a petición del propietario del producto;
- el diálogo de cuenta se mantiene dentro de la ficha para editar estado, roles y funciones.

**Deuda / pendiente para siguientes fases:** ninguna.

## Fase 22 · Comunidad segura — 2026-11-29

Rama `fase-22-comunidad-segura`, creada sobre `fase-21-catalogo` (el PR #24 se fusionó durante la fase).

**Hecho ([ADR-084](08-registro-decisiones.md#adr-084)):**
- antispam con `ContentGuard`: límites por hora y de enlaces para cuentas nuevas, y dominios bloqueados;
- revisión preventiva con reportes automáticos para enlaces sospechosos y las primeras aportaciones de cuentas nuevas;
- filtro por origen en `/admin/reports`;
- ajustes `moderation.*`.

**Hecho ([ADR-085](08-registro-decisiones.md#adr-085)):**
- E2E de accesibilidad con axe en 16 pantallas, más el teclado;
- enlace «Saltar al contenido» y arreglos de nombres accesibles;
- E2E de compra en el mercado, Premium dado a mano y moderación;
- la suscripción muestra el Premium dado por administración y hasta cuándo dura.

**Versión y pruebas:**
- V56 y V57; versión 0.22.0;
- tests: `ContentGuardTests`; `CommunityFlowTests` y `SocialExtrasTests` filtran ahora los reportes de personas.

**Desviaciones respecto al plan:**
- la revisión del primer contenido es posterior (el contenido se ve y moderación lo revisa) en lugar de aprobación previa;
- «Premium en modo test» se cubre con el Premium dado a mano en E2E y con el Stripe falso de los tests del backend, porque el CI no tiene claves de Stripe.

**Deuda / pendiente para siguientes fases:** ninguna.

## Fase 21 · Catálogo y comunicación — 2026-11-29

Rama `fase-21-catalogo`, creada sobre `fase-20-descubrir` mientras el PR #23 espera a fusionarse.

**Hecho ([ADR-082](08-registro-decisiones.md#adr-082)):**
- `/admin/catalog-quality`: items incompletos (sin portada, descripción o atributos obligatorios) y posibles duplicados en bloque, con fusionar o «no son el mismo»;
- `/admin/import`: importación guiada por hobby con selección múltiple e importación en lote;
- la búsqueda en proveedores avisa de títulos parecidos ya publicados (también al proponer items);
- cifra «Items incompletos» en el resumen de administración.

**Hecho ([ADR-083](08-registro-decisiones.md#adr-083)):**
- contrato `DigestSource` con fuentes de Community (temas nuevos), Social (personas que sigues) y Shops (eventos y productos nuevos);
- seguir tiendas;
- agrupar los avisos en el resumen;
- vista previa del próximo resumen en los ajustes.

**Versión y pruebas:**
- V53, V54 y V55; versión 0.21.0;
- tests: `CatalogQualityTests` (incompletos, duplicados y descartes, importación en lote con un proveedor REST falso) y `DigestTests` (las tres secciones, avisos agrupados, correo solo de novedades);
- E2E: «calidad del catálogo», «importación guiada» y «resumen: seguir una tienda».

**Desviaciones respecto al plan:** ninguna. El resumen ya existía (Fase 9): se amplía en lugar de crear otro.

**Deuda / pendiente para siguientes fases:** ninguna.

## Fase 20 · Descubrir y empezar — 2026-11-29

Rama `fase-20-descubrir`, creada sobre `fase-19-tiendas` mientras el PR #22 espera a fusionarse: sus migraciones van numeradas detrás.
**Cambios decididos:**
- La release pública se aparca: pasa a ser la Fase 23 y solo se hará cuando lo diga el propietario del producto.
- Delante van tres fases de mejoras (20, 21 y 22), con lo propuesto tras la Fase 19.

**Hecho ([ADR-081](08-registro-decisiones.md#adr-081)):**
- búsqueda global `GET /search` con el contrato `SearchProvider` (items, personas, tiendas, comunidades y temas, respetando lo que cada uno puede ver);
- sugerencias agrupadas en la barra superior y `/search` con pestañas por tipo;
- onboarding: último paso «Tu colección» con los populares de cada hobby (`GET /items/popular`) para marcar «Lo tengo» / «Lo quiero»;
- CI: Prettier (`format:check`, aplicado a todo el código), `check:imports` y presupuesto del bundle ajustado;
- el bundle inicial baja de 987 kB a 891 kB al importar las funciones del cliente API desde su fichero en vez del barrel;
- V52 y versión 0.20.0;
- tests: `GlobalSearchTests` (agrupación, visibilidad de comunidades privadas y perfiles privados; populares sin los propios), `ApiSchemaNamesTests`, E2E «búsqueda global» y «onboarding: marcar items populares».

**Desviaciones respecto al plan:**
- arreglado un error previo: leer los hobbies dentro de transacciones de otros módulos provocaba `UPDATE hobbies` con fallo de bloqueo optimista (hint de solo lectura);
- la gráfica de auditoría pasa a su propio componente para respetar el presupuesto de estilos.

**Deuda / pendiente para siguientes fases:** ninguna.

## Fase 19 · Tiendas — 2026-11-28

**Hecho hasta ahora:** rama `fase-19-tiendas` creada desde `main` tras fusionar el PR #21 (0.18.1). Decisiones de alcance tomadas con el propietario del producto: [ADR-075](08-registro-decisiones.md#adr-075).
**Cambios decididos:**
- alta libre con insignia;
- suscripción freemium para tiendas, en vez de la comisión por venta que se pensó primero;
- contacto y reserva en lugar de pagos;
- se suman CSV, eventos, cercanía y reseñas.
**Hecho (1.ª parte, cuenta de tienda, [ADR-076](08-registro-decisiones.md#adr-076)):**
- módulo `shops` con tiendas y equipo (propietario, encargado, dependiente);
- «Actuar como» en el menú del avatar para cambiar entre tu cuenta y tus tiendas;
- menú lateral de tienda (scope `SHOP`);
- pantallas para crear la tienda, su panel, sus datos, su equipo y su página pública;
- V46 y versión 0.19.0;
- tests: `ShopsTests` y E2E «tienda».
**Hecho (2.ª parte, [ADR-077](08-registro-decisiones.md#adr-077)):**
- verificación y suspensión en `/admin/shops`;
- plan «Tienda Pro» (cobro con Stripe por plan) y límite de 20 productos sin él;
- productos de tienda en su página y en la ficha del item;
- V47;
- tests de productos, plan y verificación, y E2E «un producto aparece en la ficha del item».
**Hecho (3.ª parte, [ADR-078](08-registro-decisiones.md#adr-078)):**
- reservas con conversación, avisos y caducidad;
- «En tiendas» en el mercado;
- V48;
- tests: `ShopReservationsTests` y E2E «reservar desde la ficha y la tienda confirma».
**Hecho además (petición durante la fase, [ADR-079](08-registro-decisiones.md#adr-079)):**
- foros con votos en los mensajes, respuesta marcada como solución y orden de temas;
- interfaz más limpia de la lista de temas y del hilo;
- V49;
- tests: `ForumVotesTests` y E2E «foro: votar un mensaje y marcar la solución».
- chats del mercado y de reservas: los mensajes seguidos de la misma persona se agrupan y solo el último muestra quién y la hora.
- el límite de inicios de sesión y altas por IP es configurable (`AUTH_RATE_LIMIT_PER_MINUTE`): 10/min en producción y 120/min en el perfil local, porque los E2E y el CI hacen muchas altas seguidas.
**Hecho (4.ª parte, [ADR-080](08-registro-decisiones.md#adr-080)):**
- importar inventario por CSV;
- eventos y torneos con inscripción;
- tiendas cerca de mí y directorio `/shops`;
- reseñas tras comprar;
- estadísticas de Tienda Pro;
- V50 y V51 (se publican las novedades de 0.19.0);
- tests: `ShopExtrasTests` y E2E «valorar tras comprar y encontrarla en el directorio».

**Desviaciones:**
- las estadísticas no estaban en la lista inicial, pero se prometían en Tienda Pro (ADR-077) y se hicieron;
- los foros (ADR-079) y los chats agrupados se pidieron durante la fase y van en la misma rama, porque sus migraciones van numeradas detrás de las de la fase.
- Los E2E de tiendas dependían de un item importado en local («Portal 2») y fallaban en el CI, con la base vacía. Ahora `e2e/global-setup.ts` publica un item propio con una cuenta de administración de pruebas (`e2e-admin@hobbycenter.test`, en `BOOTSTRAP_ADMIN_EMAILS` del CI y del backend local).
- La fuente de iconos no tenía el eje `FILL`: los iconos «rellenos» (estrellas de las tarjetas del catálogo y de las reseñas) se veían huecos; corregido.

**Deuda / pendiente de la persona responsable:**
- crear en Stripe los precios de Tienda Pro (`STRIPE_SHOP_PRICE_MONTHLY` y `STRIPE_SHOP_PRICE_YEARLY`);
- confirmar el precio (14,99 €/mes · 149,90 €/año, editable en administración).
- Sin deuda técnica.

## Mejoras de experiencia (tras la Fase 18) — 2026-11-25

Rama `mejoras-experiencia`. Versión **0.18.1**. Respuesta a lo visto usando la aplicación.

**Hecho:**
- **Menús** ([ADR-066](08-registro-decisiones.md#adr-066)): menú propio de cada hobby (ocultar, renombrar, ordenar; `hobby_menu_overrides`, V40) en la ficha del hobby; menú lateral plegable (secciones, cada hobby y la barra entera); el anime ya no se colecciona ni se vende.
- **Filtros orgánicos**: catálogo sin opciones ni tipos vacíos (`GET /items/type-counts`); colección solo con los estados que tienes.
- **Disputas** ([ADR-068](08-registro-decisiones.md#adr-068)): cierre por comprador o vendedor y resolución por moderación en `/admin/disputes` (V40).
- **Suscripción editable** por administración: dar, alargar o quitar Premium con fecha; caducidad automática.
- **Importación**: las imágenes ya no se pierden en importaciones grandes (ficheros del sistema), la reimportación recupera portadas que faltaban y Pokémon TCG acepta su CDN nuevo ([ADR-065](08-registro-decisiones.md#adr-065)).
- **Fuentes configurables** ([ADR-065](08-registro-decisiones.md#adr-065)): alta de cualquier API REST con JSON desde `/admin/integrations` (conector `GENERIC_REST`), y elegir fuente antes de buscar cuando hay varias.
- **Apariencia e inicio** ([ADR-067](08-registro-decisiones.md#adr-067)): color, esquinas y densidad por usuario; inicio con pestañas de dashboards, fijar o rotar; diseño más redondeado y widgets más limpios.
- **Qué se puede vender** ([ADR-069](08-registro-decisiones.md#adr-069)): interruptor «Se puede vender» por tipo de contenido (V41); el mercado y la ficha del item lo respetan.
- **Filtros orgánicos del mercado**: chips de hobby y categoría y desplegables solo con las opciones que tienen anuncios, con su número (`GET /marketplace/listings/facets`).
- **Sistema visual** ([ADR-070](08-registro-decisiones.md#adr-070)): campos contorneados y redondeados (buscadores en píldora), títulos con Plus Jakarta Sans, transiciones entre páginas, color del hobby en sus pantallas, tarjetas 3:4 con nota y marca «En tu colección», esqueletos de carga, estados vacíos, vista cuadrícula/lista, ficha de item con portada de fondo y perfil con cabecera (V42: novedades). Después se extendió a toda la app (búsqueda, explorar, listas, propuestas, notificaciones, seguimiento y administración), la marca de colección/wishlist llegó a anuncios y recomendaciones y los títulos por hobby pasaron a un color adaptado al tema (contraste ≥ 6:1 medido con los 8 hobbies, en claro y oscuro).
- **Navegación** ([ADR-071](08-registro-decisiones.md#adr-071)): cada página empieza arriba y al volver atrás se recupera la posición (antes se heredaba el scroll de la anterior, porque el contenido se desplaza dentro del panel lateral); título de pestaña con el nombre de la página; aviso sin conexión; atajo `/` o Ctrl+K al buscador (V43: novedades).
- **Panel de administración** ([ADR-072](08-registro-decisiones.md#adr-072)): portada con lo que hay por atender, señales de seguridad y cifras de actividad (contrato `AdminMetrics` que implementa cada módulo); auditoría consultable en `/admin/audit` con permiso `audit.read` y enlace desde la ficha de usuario (V44). Después se rehízo la vista de la auditoría: gráfica por día, «más repetidos», atajos, chips de filtros, línea de tiempo por días con nombres legibles, filtro por IP y CSV (`/admin/audit/stats`). Tests: `AdminOverviewTests`.
- **Social y deshacer** ([ADR-073](08-registro-decisiones.md#adr-073)): buscar personas, «Personas que quizá conozcas» por amigos en común, «Seguir también» y recuentos en `/friends`; estados vacíos compactos en amigos y perfil; «Deshacer» al quitar de colección o wishlist (V45). Tests: `PeopleTests`.
- **Menú con tus hobbies** ([ADR-074](08-registro-decisiones.md#adr-074)): el menú lateral enseña solo los hobbies que sigues (con «Ver todos») y Explorar tiene una estrella para seguir cada uno. Filtros orgánicos revisados: están en catálogo, colección y mercado, las pantallas con filtros de exploración.
- **Plan**: nueva **Fase 19 · Tiendas** (tiendas pequeñas dentro de HobbyCenter); la release pública pasa a ser la Fase 20.
- El cifrado de secretos se reutiliza (`shared.crypto`); `CatalogConnector` admite conectores configurables.
- Tests: `ExperienceImprovementsTests` (disputas por las partes y por moderación, Premium a mano con caducidad, menú por hobby, fuente REST con servidor falso e imagen del sistema, preferencias y recuentos), tests existentes de novedades independientes de la versión.

**Cambios de diseño decididos:** ADR-065 a ADR-074.

**Desviaciones respecto al plan:** tanda de mejoras entre la Fase 18 y la 19 (`0.18.1`).

**Deuda / pendiente para siguientes fases:** ninguna.

---

## Fase 18 · IA — 2026-11-25

Rama `fase-18-ia`. Versión **0.18.0**. Las ayudas de IA son solo para Premium (decisión de la persona responsable).

**Hecho:**
- **Módulo `ai`** ([ADR-061](08-registro-decisiones.md#adr-061)): `AiAssistant`, proveedores `ANTHROPIC` (SDK oficial `anthropic-java` 3.3.0, Claude Haiku 5.5 por defecto) y `OPENAI_COMPATIBLE`; configuración, prueba de conexión y uso del mes en `/admin/ai`; permiso `ai.assist` y límite `ai.daily_requests` (100) solo en Premium; presupuesto mensual; registro de uso (`ai_settings`, `ai_usage`, V39). El cifrado de secretos pasa a `shared.crypto.SecretCipher` (lo usan Integration y AI).
- **Rellenar con IA** al proponer un item ([ADR-062](08-registro-decisiones.md#adr-062)): `POST /items/ai/suggest`, validación de cada valor, solo campos vacíos.
- **Resumir con IA** cada noticia ([ADR-063](08-registro-decisiones.md#adr-063)): `POST /news/{id}/summary`, guardado por idioma.
- **Te puede interesar** y **posibles duplicados** sin IA ([ADR-064](08-registro-decisiones.md#adr-064)): `GET /me/recommendations` (portada del hobby), aviso al escribir el título de una propuesta y duplicados en la revisión con «Fusionar aquí».
- Premium muestra las nuevas ventajas; menú ADMIN «Inteligencia artificial»; novedades 0.18.0.
- Tests: `AiAssistTests` (proveedor falso de Claude y compatible con OpenAI: solo Premium, validación de valores, cambio de proveedor por configuración, límite diario, presupuesto, resúmenes guardados por idioma), `RecommendationTests` (umbral de dos usuarios, duplicados); E2E de novedades independiente de la versión.

**Cambios de diseño decididos:** ADR-061 a ADR-064.

**Desviaciones respecto al plan:** de los cuatro candidatos, recomendaciones y duplicados se hacen sin modelos de lenguaje (mejor resultado, sin coste por petición y sin enviar datos personales).

**Deuda / pendiente para siguientes fases:** solo de la persona responsable: clave de Anthropic en `/admin/ai` y mención del proveedor en la política de privacidad.

---

## Fase 17 · OCR — 2026-11-24

Rama `fase-17-ocr` (sale de `main` con la Fase 16 fusionada, PR #18). Versión **0.17.0**.

**Hecho:**
- **Escanear para añadir** ([ADR-059](08-registro-decisiones.md#adr-059)): pantalla `/h/:hobby/scan` («Escanear» en el menú de cada hobby con colección y botón en el catálogo) con dos modos: código de barras (cámara con lectura continua, foto o código escrito) y carta (OCR del recuadro superior, texto corregible). Resultados con «Añadir» a la colección; si el código no está, buscar el item y «Es este».
- **Backend** (Content): `GET /items/scan/code` (códigos aprendidos y atributos de texto, con equivalencias UPC/EAN e ISBN-10/13), `POST /items/scan/text` (trigramas y contención por línea), códigos aprendidos (`item_codes`, V38) con alta, listado y borrado.
- **Lectura en el dispositivo**: BarcodeDetector o ZXing; Tesseract.js con motor e idioma en `/ocr` (sin CDNs externos), cargados al usarlos; grupo `ocr` perezoso en el service worker.
- **Ficha del item**: «Códigos de barras» para quien edita el catálogo, con quitar.
- **Novedades por versión** ([ADR-060](08-registro-decisiones.md#adr-060)): tabla `releases` (V38) con el historial 0.1.0-0.17.0, `/changelog` (última por defecto, selector de versión en la URL), `/admin/releases` (editor con borradores) y permiso `system.release.manage`. Versión del backend `0.17.0`.
- Caddy: `Permissions-Policy` permite la cámara a la propia web.
- Tests: `ScanTests` (ISBN y equivalentes, códigos aprendidos y moderación, texto con ruido y con una letra mal leída), `ReleaseNotesTests` (orden semántico, idioma, borrador, validación); unitarios de los códigos; E2E de novedades (también en móvil) y de escaneo.

**Cambios de diseño decididos:** ADR-059 y ADR-060.

**Desviaciones respecto al plan:** se añade la página de novedades por versión (petición durante la fase). El OCR solo carga el idioma inglés (los nombres de las cartas se comparan sin acentos).

**Deuda / pendiente para siguientes fases:** probar la cámara en vivo en un móvil real (con la app o en staging).

---

## Fase 16 · Móvil nativo — 2026-11-24

Rama `fase-16-movil`. App Android con Capacitor ([ADR-058](08-registro-decisiones.md#adr-058)).

**Hecho:**
- **Proyecto Android** (`frontend/android`, Capacitor 8 con App, Browser, Camera y Push Notifications): carga la web desplegada (`HOBBYCENTER_APP_URL`), página sin conexión, App Links, permisos de cámara y avisos, icono de los avisos, versión y firma de release por variables.
- **Icono propio** de HobbyCenter (`frontend/mobile/assets`, `npm run mobile:icons`): sustituye también los iconos de la PWA, que eran el logo de Angular; color de tema en el manifest.
- **Push móvil** (Notification): `FcmSender` (FCM HTTP v1 con cuenta de servicio), canal `MOBILE_PUSH` activado (V37), alta y baja de móviles (`/me/devices/mobile`), borrado de tokens caducados.
- **Login con Google desde la app** (Identity): navegador del sistema y código de un solo uso (`app_login_codes`, `/auth/oauth/app-exchange`, pantalla `/auth/app-callback`); los errores vuelven a la app.
- **App Links**: `/.well-known/assetlinks.json` (también a través de Caddy).
- **Frontend**: `NativeApp` (enlaces, botón atrás, registro de push, aviso pulsado → ruta), directiva `hcNativePhoto` (cámara en las fotos de items, anuncios y comunidades); el código nativo no entra en el bundle de la web.
- **CI**: job `android` (APK de depuración en cada PR; AAB firmado en `main` con los secretos).
- Tests: `MobilePushTests` (FCM falso que comprueba la firma del JWT, tokens caducados, admin, `assetlinks.json`) y login desde la app (con éxito y con error) en `GoogleLoginTests`; test de rutas de enlaces en el frontend.

**Cambios de diseño decididos:** ADR-058.

**Desviaciones respecto al plan:** la app no lleva la SPA dentro sino que carga la web desplegada (actualizaciones sin pasar por Google Play). iOS queda para más adelante.

**Deuda / pendiente para siguientes fases:** solo lo que depende de la persona responsable: crear el proyecto de Firebase, el almacén de claves de subida y la cuenta de Google Play, desplegar el dominio y publicar (pasos en la [guía móvil](guias/04-movil.md)); probar en un móvil real.

---

## Deuda técnica (tras la Fase 15) — 2026-11-23

Rama `deuda-tecnica` (sale de `fase-15-marketplace`, ya en `main`), PR #17. Se cierra la deuda acumulada de las fases anteriores salvo lo que depende de la persona responsable (ver «Pendiente»).

**Hecho:**
- **RGPD**: colección, wishlist, seguimiento, listas, hobbies seguidos y dashboards entran en la exportación (con el título de cada item) y se borran al anonimizar; las plantillas compartidas quedan sin autor.
- **Moderación** ([ADR-055](08-registro-decisiones.md#adr-055)): avisar y suspender al autor, ocultar items y listas, reportar perfiles; avisos obligatorios.
- **Emails de cuenta editables** (V27, `/admin/notifications` › «Emails de cuenta»).
- **Catálogo** ([ADR-057](08-registro-decisiones.md#adr-057)): facetas, filtros en la URL, orden por nota (V28), reindexado al publicar un schema, editor de relaciones, descripción por idioma (V36). Ya existía: el aviso al autor de una propuesta revisada (Fase 8).
- **Files** ([ADR-056](08-registro-decisiones.md#adr-056)): cuota del plan, 60 subidas por hora, miniaturas (V29) en tarjetas, listados y avatares, y borrado nocturno de huérfanos con `FileReferences`.
- **Colección**: tablero de seguimiento sin límite de 100, fechas de inicio y fin, atributos propios validados y editables.
- **Comunidad**: búsqueda de texto completo (V30). **Reseñas**: votos «útil» y respuestas con aviso (V31).
- **Noticias**: peticiones condicionales (V32), filtro por idioma, relación manual con items, menciones también en el resumen y protección contra DNS rebinding.
- **Varias instancias** ([ADR-054](08-registro-decisiones.md#adr-054)): candados de tareas y límites en base de datos (V33), SSE y cachés por LISTEN/NOTIFY; programador de integraciones sin estado en memoria; Bucket4j eliminado.
- **Dashboard**: temas con superficie, esquinas y cabecera; revisión previa de plantillas de usuarios (V34).
- **IGDB**: PEGI y web oficial (con el modelo antiguo y el nuevo de IGDB y reintento sin esos campos si la API los rechaza) y plataformas como items (V35). **TMDB**: sinopsis en español e inglés.
- **E2E con Playwright** (`frontend/e2e`, `npm run e2e`): registro con verificación por Mailpit, inicio de sesión (también en móvil), listas con diálogos, filtros del mercado y del catálogo, preferencias de avisos; job `e2e` en CI que levanta infraestructura, backend y frontend.
- **Despliegue a producción**: el workflow *Deploy* tiene un job `production` (manual, con copia de seguridad previa y el environment `production`).
- **Corregido por el camino**: el `PUT` de un item de la colección borraba los datos propios (no se reenviaban).
- **Tests**: backend 79/79, con clases nuevas o ampliadas (`CollectionPersonalDataTests`, `ModerationActionsTests`, `AccountEmailsTests`, `CatalogExtrasTests`, `FilesMaintenanceTests`, `ReviewInteractionsTests`, `ClusterTests`, `PublicOnlyResolverProviderTests`, `IgdbMappingTests` y ampliaciones de News, Integration, Providers y Dashboard); frontend 9/9; E2E 5/5.
- **Verificado en el navegador**: facetas y filtros restaurados desde la URL, orden por nota, votos y respuestas en reseñas, cola de reportes con autor y acciones nuevas.

**Desviaciones / decisiones:**
- Los emails de cuenta tienen sus propias plantillas en Identity (no en Notification, que depende de Identity).
- El filtro de privacidad del feed se mantiene en Java ([ADR-054](08-registro-decisiones.md#adr-054)).
- Otros TCG (Lorcana, One Piece…) siguen sin conector: se añaden a mano en el tipo `CARD` (atributo `game`), como prevé [ADR-050](08-registro-decisiones.md#adr-050); un conector nuevo es una mejora de producto, no deuda.
- Fuentes de noticias de tipo `API`: no hay ninguna fuente concreta que lo pida; RSS/Atom cubre las previstas.

**Pendiente (depende de la persona responsable):**
- Revisión legal de los textos legales.
- Probar con servicios reales: Stripe (cuenta y Connect), Google OAuth, push, Resend, claves de Rebrickable y TMDB, IGDB (los campos de PEGI y web se comprobaron con su modelo documentado y tienen reintento automático).
- Montar staging y producción (guía de despliegue).

---

## Fase 15 · Marketplace — 2026-11-23

**Hecho:**
- **Reglas de la v1** ([ADR-053](08-registro-decisiones.md#adr-053)): anuncios desde la colección, ofertas y contraofertas, transacción sin pagos con mensajes, reputación.
- **Migración** `V24__marketplace.sql`: tablas `marketplace_listings`, `marketplace_offers`, `marketplace_transactions`, `marketplace_messages` y `marketplace_feedback`; módulo `MARKETPLACE` activo en todos los hobbies; 5 textos de avisos; menús «Mercado» (principal y de cada hobby) y «Mis compras y ventas».
- **Módulo `marketplace`**: anuncios (explorar con filtros, crear, editar, retirar, caducar), ofertas (hacer, aceptar, rechazar, contraofertar, retirar), transacciones (enviar, completar, cancelar, disputar), mensajes, valoraciones y reputación; `MarketplaceCatalog` para Moderation; exportación y anonimización.
- **Otros módulos**: `CollectionInsights.owned` (Collection); fotos `LISTING_PHOTO` (Files); reportes `LISTING` con retirada del anuncio (Moderation); 5 avisos `MARKETPLACE_*` con enlace al anuncio o a la transacción (Notification).
- **Frontend**: mercado general y por hobby, anuncio con oferta y gestión de ofertas, formulario de venta con fotos, mis compras y ventas, transacción con pasos, mensajes y valoración, reputación; bloque «En el mercado» en la ficha del item («N a la venta» · «Vender el tuyo»), enlace a la reputación en el perfil, iconos y enlaces de los avisos, reportes de anuncios en administración; textos es/en y 10 errores nuevos.
- **Tests**: backend 66/66 (nuevo `MarketplaceFlowTests`: anuncio solo de la colección y uno vivo por item, validación, explorar y buscar, oferta propia rechazada, oferta y contraoferta, aceptación que reserva, envío, mensajes, recepción, valoraciones y reputación, transiciones inválidas, terceros sin acceso, intercambio con items propios y cancelación que reactiva el anuncio, reporte y retirada desde moderación, avisos y RGPD); `ModularityTests` sin ciclos; frontend 8/8.
- **Verificado en el navegador** con dos cuentas locales: «Vender el tuyo» desde la ficha de Portal 2 → anuncio de 15 € → ana lo ve en el mercado y ofrece 12 € → el admin recibe la oferta, la acepta y pasa a la transacción → mensaje y «Marcar como enviado» → ana recibe los avisos (aceptada, enviada, mensaje), confirma la recepción y valora con 5 ★ → reputación del admin (5, 1 venta) y mis compras y ventas en móvil (375 px) sin desbordes. Corregido en la prueba: tras valorar ya no se pide valorar.

**Cierre de pendientes (2026-11-23, misma rama):**
- **Diálogos de Material** en toda la aplicación (`shared/dialogs.ts`, servicio `Dialogs` con `confirm` y `prompt`): sustituyen los 23 `confirm()` y 3 `prompt()` del navegador (borrados, bloqueos, publicar schema, fusionar, nueva lista, renombrar topic, contraoferta con importe y moneda); los destructivos con el botón en color de error.
- **Mercado**: orden (recientes, precio ascendente o descendente) y filtros de precio mínimo y máximo, condición, entrega y ubicación (sin acentos ni mayúsculas) en `GET /marketplace/listings` y en la pantalla.
- **Transacción en tiempo real**: se recarga al llegar un aviso por el stream de notificaciones y cada 15 s con la página visible (mensajes y estado).
- **Traspaso a la colección** (`V25`, `POST /marketplace/transactions/{id}/collection`, API pública `CollectionTransfers` de Collection): cada parte lo aplica una vez al completar.
- **Corregido**: con una negociación abierta ya no se ofrece el formulario de oferta (`canOffer` falso); los códigos de error añadidos desde la Fase 11 (fuentes de noticias, Premium y mercado) mostraban el texto genérico porque faltaban en la lista de la UI: la lista se ha sincronizado con los textos, un test lo comprueba en los dos idiomas, y se han traducido 11 códigos del backend que no tenían texto.
- **Tests**: `MarketplaceFlowTests` añade filtros y orden (con errores 400), `canOffer` con negociación abierta y el traspaso (422 antes de completar, 409 la segunda vez, precio guardado al comprador y salida de la colección del vendedor); backend 66/66, frontend 9/9.
- **Verificado en el navegador**: «Actualizar mi colección» como compradora (Portal 2 pasa a «En tu colección»), nuevo anuncio desde él, filtros de precio máximo (sin resultados) y de ubicación «barcel» (lo encuentra), diálogo de confirmación al retirar el anuncio y diálogo de texto de «Nueva lista…»; sin errores en consola.

**Cambios de diseño decididos:** ADR-053.

**Desviaciones respecto al plan:**
- Sin estado `DRAFT` en los anuncios (se publican directamente); `shipping_options` pasa a `shipping` y se añaden `hobby_id` y `photo_file_ids`.
- Tabla de ofertas y transacciones con prefijo `marketplace_` y `author_id` en las ofertas para las contraofertas; mensajes de la transacción (tabla nueva).
- La disputa no tiene flujo propio de moderación: queda marcada y se resuelve con los reportes.

**Deuda / pendiente para siguientes fases:**
- Stripe Connect (v2 del mercado, [ADR-011](08-registro-decisiones.md#adr-011)): pago retenido hasta la entrega, comisión y reembolsos. Necesita una cuenta de Stripe con Connect activado y la verificación de identidad de la empresa, así que no se puede hacer hasta que la persona responsable cree la cuenta (ver estado actual).

---

## Fase 14 · Premium y pagos — 2026-11-23

**Hecho:**
- **Decisión P6b** ([ADR-051](08-registro-decisiones.md#adr-051)): una sola suscripción, Premium a 4,99 €/mes o 49,99 €/año; plan gratuito sin cambios; prueba de 14 días; 3 meses de Premium para los fundadores de la beta.
- **Migración** `V22__premium_billing.sql`: PREMIUM activo con sus límites, 4 features nuevas, 3 temas premium, promoción de fundadores (concesiones `PROMOTION`), tablas `billing_customers`, `billing_subscriptions` y `billing_events`, menú USER «Premium».
- **Módulo `billing`** ([ADR-052](08-registro-decisiones.md#adr-052)): cliente HTTP de Stripe sin SDK, Checkout (precio mensual/anual, prueba una vez, Stripe Tax, códigos promocionales), Customer Portal, webhooks con firma, tolerancia de tiempo e idempotencia; estados de Stripe → plan.
- **Entitlements**: `changePlan` (cierra la suscripción activa y abre la nueva) y `GET /plans` público.
- **Ventajas**: insignia en el perfil público (`supporter`), estadísticas avanzadas (gasto por mes y valor por hobby y moneda; `CollectionInsights.stats` lo calcula), temas premium (ya se filtraban por `required_feature`) y `early_access` como feature para módulos o menús.
- **Frontend**: `/premium`, pestaña «Suscripción» en ajustes (espera al webhook al volver de Checkout), insignia, sección de estadísticas avanzadas o aviso para hazte Premium, enlace a Premium desde «Función no incluida»; textos es/en y 3 errores nuevos.
- **Tests**: backend 65/65 (nuevo `BillingFlowTests` con un Stripe falso: planes públicos, estado sin suscripción, portal sin cliente, validación y formulario de Checkout —precio, prueba, email, usuario, IVA—, firma inválida y caducada, evento repetido, Premium en prueba con sus ventajas e insignia, estadísticas avanzadas solo para el dueño, doble alta rechazada, portal, cancelación al final del periodo, baja que devuelve al gratuito sin repetir la prueba y con el cliente guardado, e historial de suscripciones); `ModularityTests` sin ciclos; frontend 8/8.
- **Verificado en el navegador** con un Stripe falso local y un webhook firmado: página Premium (anual con −17 %, aviso de fundador), «Probar 14 días gratis» → vuelta con «Estamos activando tu suscripción…» → «¡Bienvenido a Premium!» y «En periodo de prueba hasta…»; insignia en `/u/admin`; estadísticas avanzadas solo en las propias; Premium en móvil (375 px) sin desbordes. Después se devolvió la cuenta local al plan gratuito.

**Cierre de pendientes (2026-11-23, misma rama):**
- **Avisos propios de Premium**: `BillingEvents` (`PremiumStarted`, `PremiumTrialEnding`, `PremiumPaymentFailed`, `PremiumEnded`) publicados por Billing al cambiar el estado (y con `customer.subscription.trial_will_end`); Notification los convierte en avisos `PREMIUM_*` (bandeja, email y push; textos en `V23`, marcador `{date}` con la fecha en el idioma del usuario) que enlazan a Ajustes › Suscripción.
- **Administración** (`/admin/billing`): tabla feature × plan editable (`PUT /admin/plans/{code}/features/{key}`, permiso nuevo `admin.billing.write`), catálogo de features y listado de suscripciones con recuento por estado (`GET /admin/subscriptions`).
- **Tests**: `BillingFlowTests` añade fin de prueba y cobro fallido (Premium se mantiene en `past_due`), los cuatro avisos sin repetir el de alta, permisos y validación de la edición de planes (con el límite restaurado al terminar) y el listado de suscripciones; backend 65/65, frontend 8/8.
- **Verificado en el navegador** con el Stripe falso: aviso «¡Bienvenido a Premium!» en la bandeja con enlace a la suscripción; `/admin/billing` con FREE, PREMIUM y PREMIUM_PLUS (inactivo, al final), límite de dashboards cambiado de 3 a 4 y vuelta a 3; suscripción «En prueba» en el listado. Después se devolvió la cuenta local al plan gratuito.

**Cambios de diseño decididos:** ADR-051 y ADR-052.

**Desviaciones respecto al plan:**
- Una sola suscripción (PREMIUM_PLUS queda inactivo).
- Sin SDK de Stripe; sin estado `PAST_DUE` en `user_subscriptions` (Premium se mantiene mientras Stripe reintenta; el estado real está en `billing_subscriptions`).
- La facturación (facturas, IVA, recibos) la hace Stripe; no hay pantalla propia de facturas (están en el Customer Portal).

**Deuda / pendiente para siguientes fases:**
- Crear en Stripe (modo test y después real) el producto, los dos precios, el endpoint de webhook y la configuración del Customer Portal; probar el flujo real con tarjetas de prueba (ver guía de despliegue).
- Precios editables desde la web (hoy van con los precios de Stripe y una migración).
- Aún no hay nada marcado con `early_access`.

---

## Fase 13 · Hobbies adicionales — 2026-11-23

**Hecho:**
- **Migración** `V20__additional_hobbies.sql` (solo datos, generada con un script): hobbies Anime y manga, TCG, LEGO, Libros, Series y películas y Warhammer, con tipos, schemas v1 publicados, opciones es/en, estados de seguimiento propios, módulos, integraciones inactivas y un logro por hobby.
- **Integration** ([ADR-050](08-registro-decisiones.md#adr-050)): conectores `AniListConnector`, `ScryfallConnector`, `RebrickableConnector`, `OpenLibraryConnector` y `TmdbConnector` sobre `ConnectorHttp`; propiedades por proveedor; integraciones sin credenciales que se activan, prueban y programan sin guardarlas.
- **Frontend**: «No necesita credenciales» en `/admin/integrations` y textos de importación neutros («Items populares», «cualquier título»); el resto (catálogo, fichas, búsqueda e importación, seguimiento) funciona sin cambios con la configuración nueva.
- **Tests**: backend 64/64 (nuevo `ProvidersFlowTests` con un servidor falso de los cinco proveedores: hobbies y tipos, activar sin credenciales, claves de Rebrickable y TMDB con prueba fallida y correcta, búsqueda e importación de anime y manga, carta de dos caras, set con tema padre, libro con ISBN-13 y sinopsis, serie y película con ids prefijados, persona rechazada, estados de seguimiento por hobby); `IntegrationFlowTests` ya no depende del orden de las integraciones; `ModularityTests` sin ciclos; frontend 8/8.

- **Verificado en el navegador contra los servicios reales** (los que no piden clave): AniList activada y probada desde `/admin/integrations`, búsqueda «Frieren» e importación del anime (formato, episodios, estado, géneros, estudio, título original, puntuación, portada y banner); Open Library «Dune» (autores, año, páginas, ISBN-13, editorial, sinopsis y portada); Scryfall «Delver of Secrets» (carta de dos caras con ambos textos, edición, rareza, color y coste). Página de inicio del hobby en móvil (375 px) sin desbordes. Rebrickable y TMDB no se han probado con servicios reales (piden clave).

**Cierre de pendientes (2026-11-23, misma rama):**
- **Títulos localizados**: `titleI18n` en `ExternalRecord` e `ItemImporter`; TMDB los saca de sus traducciones (es de España, en de Estados Unidos o el original si la obra es inglesa) y AniList da el inglés. La huella incluye los títulos: la primera sincronización reescribe una vez lo importado.
- **Pokémon TCG API** (`PokemonTcgConnector`) y **YGOPRODeck** (`YgoProDeckConnector`), sin credenciales, al tipo `CARD`; `V21__tcg_integrations.sql` (solo datos) las da de alta inactivas.
- **Tests**: `ProvidersFlowTests` cubre títulos localizados (petición en inglés y título español guardado), búsqueda e importación de Pokémon (rareza «Rare Holo» → `RARE`, edición y fecha) y de Yu-Gi-Oh! (tipo con nivel, atributo y ATK/DEF; búsqueda sin resultados con 400 del proveedor).
- **Reintentos**: `ConnectorHttp` reintenta hasta 4 veces, con espera creciente, los 429 y 5xx (la Pokémon TCG API devolvió 500/502 en cerca de la mitad de las peticiones durante la prueba).
- **Fallo corregido en `hc-external-import`**: con varios proveedores en un hobby (TCG), el texto, los resultados y el «sin resultados» se compartían entre todos; ahora cada proveedor tiene su estado y, en administración, cada tarjeta muestra solo el suyo (`provider`).
- **Verificado contra los servicios reales**: búsqueda e importación de «Pikachu & Zekrom-GX» (Pokémon TCG API: edición, código, número, rareza, tipo e ilustrador) y «Dark Magician» (YGOPRODeck: tipo con nivel, atributo y ATK/DEF, texto e imagen) desde `/admin/integrations`; en `/h/tcg/catalog` los tres buscadores son independientes.

**Cambios de diseño decididos:** ADR-050.

**Desviaciones respecto al plan:**
- TCG: integración para Magic (Scryfall), Pokémon (Pokémon TCG API) y Yu-Gi-Oh! (YGOPRODeck); el resto de juegos, a mano con el atributo `game`.
- Scryfall y Open Library no tienen sincronización incremental (no publican fechas de cambio); TMDB refresca todo lo importado.
- LEGO y Libros guardan el año como atributo (`year`), sin fecha de lanzamiento.

**Deuda / pendiente para siguientes fases:**
- Conectores de Lorcana, One Piece y de pinturas/miniaturas si aparece una fuente fiable.
- Descripciones localizadas (solo se guarda una descripción por item).
- Probar Rebrickable y TMDB con sus claves reales (AniList, Scryfall y Open Library ya se probaron en local).

---

## Fase 12 · Reseñas, estadísticas y logros — 2026-11-22

**Hecho:**
- **Migración** `V19__engagement.sql`: `item_reviews`, `achievements` y `user_achievements`; 9 logros iniciales; módulos `REVIEWS`, `STATISTICS` y `ACHIEVEMENTS` disponibles (activos en Videojuegos); permiso `achievement.manage`; reportes `REVIEW`; aviso `ACHIEVEMENT_UNLOCKED`; widget `ACHIEVEMENTS`; menús USER «Estadísticas y logros» y ADMIN «Logros».
- **Módulo `engagement`** ([ADR-049](08-registro-decisiones.md#adr-049)): reseñas (crear/editar, borrar, por item con resumen y reparto, por usuario; bloqueos respetados); logros con reglas métrica + umbral, evaluados por eventos (colección, wishlist, seguimiento, reseñas, topics y respuestas) y al consultar los propios; estadísticas como proyección de Collection con la privacidad del dueño; `EngagementCatalog`, 3 eventos, exportación y anonimización.
- **Collection**: `CollectionInsights.stats` (por hobby, por mes, por año y puntuaciones). **Community**: `CommunityCatalog.postCount`.
- **Social**: verbo `REVIEWED` (solo la reseña nueva; se borra con ella). **Notification**: tipo `ACHIEVEMENT_UNLOCKED` con marcador `{achievement}` y enlace a las estadísticas. **Moderation**: reportes de reseñas con enlace y «Resolver y borrar». **Dashboard**: widget «Logros».
- **Frontend**: reseñas en la ficha del item (`hc-item-reviews`), `/u/:username/stats` (tarjetas, gráficas de barras en CSS, tabla por hobby, logros con progreso, reseñas), enlace desde el perfil, `/admin/achievements`, widget «Logros», aviso y verbo nuevos, reportes de reseñas; textos es/en.
- **Tests**: backend 63/63 (nuevo `EngagementFlowTests`: logro por evento con aviso, reseñas sin sesión, validación, crear y editar, resumen y reparto, reseñas de un usuario, actividad `REVIEWED` una vez, estadísticas propias y ajenas con la colección oculta, logros ajenos y propios con progreso, alta de logros con validación y concesión al consultar, widget, reporte propio rechazado y resolución borrando la reseña y su actividad, borrar la propia y exportación); `ModularityTests` sin ciclos; frontend 8/8.
- **Verificado en el navegador**: como admin, reseña 9/10 de Portal 2 con spoiler (nota media 9,0, reparto, «Mostrar (contiene spoilers)»); aviso «Logro desbloqueado: Primera reseña» en la bandeja; `/u/admin/stats` con el logro y los pendientes con progreso; `/u/ana/stats` visto por el admin (colección por mes y por hobby); `/admin/achievements`; vista móvil (375 px) sin desbordes.

**Cambios de diseño decididos:** ADR-049.

**Desviaciones respecto al plan:**
- Reglas de logro por métrica + umbral (no por conteo de eventos como sugería el modelo).
- Nota media calculada al pedir las reseñas, no guardada en `items`.
- `item_reviews.hobby_id` (desnormalizado), `achievements.active`, `sort_order` y `version`.
- Rutas: `/users/{username}/reviews` y `/users/{username}/achievements` en lugar de `/me/reviews` y `/me/achievements` (sirven para el propio usuario y para otros).
- Un error detectado al compilar el frontend: el nombre `CollectionStatsView` ya existía en Collection y en el OpenAPI se pisaban; el de Engagement pasó a `UserCollectionStatsView`.

**Deuda / pendiente para siguientes fases:**
- Ordenar y filtrar el catálogo por nota media.
- Logros: más métricas (amigos, listas, seguidores), logros por evento puntual, actividad «logro desbloqueado», y usuarios anteriores a un logro que solo lo reciben con su siguiente evento o al consultarlos.
- Estadísticas: el mes de alta es el de la entrada (no el de compra); sin valor de la colección en el tiempo.
- Reseñas: votos de utilidad, respuestas y orden por nota.

---

## Fase 11 · Noticias — 2026-11-21

**Hecho:**
- **Migración** `V18__news.sql`: `news_sources`, `news` y `news_items`; permiso `news.manage`; módulo `NEWS` disponible (activo en Videojuegos); widget `NEWS`; menús HOBBY «Noticias» y ADMIN «Fuentes de noticias».
- **Módulo `news`** ([ADR-048](08-registro-decisiones.md#adr-048)): lector propio de RSS 2.0, RSS 1.0 y Atom (sin DTD ni entidades externas; texto sin HTML; imagen de enclosure, `media:*` o la primera `<img>`); descarga con límites de tiempo y tamaño, redirecciones comprobadas y bloqueo de direcciones privadas; importación programada por intervalo y «Importar ahora»; deduplicación por entrada y por URL en el hobby; relación con los items que nombra el título; ocultar noticias; retención de 365 días; API `NewsCatalog`.
- **Content**: `ItemCatalog.mentionedIn` (items publicados de un hobby nombrados en un texto, por palabras completas y sin acentos).
- **Dashboard**: widget `NEWS` (hobby del dashboard o hobbies que sigue el dueño).
- **Frontend**: `/h/:hobby/news` (tarjeta `hc-news-card`, ocultar con `news.manage`), sección «Noticias» en la ficha del item, widget «Noticias» con enlace a más, `/admin/news-sources`; textos en es/en y error `source-exists`.
- **Tests**: backend 62/62 (nuevos `NewsFlowTests` —alta y validación de fuentes y permisos, RSS e importación repetida, Atom tras una redirección con la URL repetida de otra fuente, lectura pública con resumen limpio, imagen e item relacionado, filtro por item, fuentes que fallan (HTTP 500 y HTML), widget, ocultar sin reimportar y borrar fuente— y `FeedParserTests` —RSS 1.0 con `dc:date`, enlaces no http y límite de entradas, DTD/XXE rechazado, direcciones privadas bloqueadas); `ModularityTests` sin ciclos; frontend 8/8.
- **Verificado en el navegador** con un feed local de prueba: alta de «Pixel Diario» en Videojuegos («Leídas 3, nuevas 3»); `/h/gaming/news` muestra las tres con imagen, resumen y etiquetas «Portal 2» y «The Witcher 3: Wild Hunt»; la ficha de Portal 2 enseña su noticia; el widget en el editor del dashboard lista las tres con «Más noticias»; ocultar quita la noticia; vista móvil (375 px) correcta y sin errores de consola. La fuente de prueba se borró después de la BD local.

**Cambios de diseño decididos:** ADR-048.

**Desviaciones respecto al plan:**
- Solo fuentes RSS/Atom: el tipo `API` queda previsto en el modelo, sin conector.
- Columnas añadidas: `news_sources.last_error` y `version`, `news.hidden_at`; unicidad (`hobby_id`, `url`) en fuentes y noticias.
- Las imágenes se enlazan desde la fuente (no se guardan en Files).

**Deuda / pendiente para siguientes fases:**
- Relacionar o desrelacionar items a mano desde administración; la relación automática solo mira el título.
- Filtrar las noticias por idioma (ahora salen todas, con la etiqueta del idioma si no es el del usuario).
- Programador en memoria (una instancia) y sin peticiones condicionales (`ETag` / `If-Modified-Since`).
- La comprobación de direcciones privadas no cubre un DNS que cambie entre la comprobación y la conexión.

---

## Fase 10 · Comunidad — 2026-11-20

**Hecho:**
- **Migración** `V15__community.sql`: `communities`, `community_members`, `forums`, `topics`, `posts`; features `community.create` y `community.max_owned` (FREE: 3); módulo `COMMUNITY` disponible (activo en Videojuegos); textos de los 4 avisos nuevos; menú MAIN «Comunidades» y HOBBY «Comunidad».
- **Módulo `community`** ([ADR-047](08-registro-decisiones.md#adr-047)): comunidades públicas o privadas, libres o de un hobby, con slug único; membresía (unirse, solicitud y aprobación en las privadas, abandonar, expulsar, banear y readmitir); roles propietario / moderador / miembro con moderadores de plataforma como moderadores de todas; foros (el «General» por defecto); topics fijados y bloqueados; posts paginados (20, abre en la última página) con cita, menciones, edición y borrado lógico; posts de usuarios bloqueados ocultos; API `CommunityCatalog` y 5 eventos; exportación y anonimización (traspaso de la propiedad).
- **Notification**: tipos `COMMUNITY_REPLY` (al autor del topic y al citado), `COMMUNITY_MENTION`, `COMMUNITY_JOIN_REQUEST` (a los moderadores) y `COMMUNITY_JOIN_APPROVED`, con enlace al post o a la comunidad; marcador `{community}`; los ámbitos de administración salen del enum.
- **Social**: actividad `POSTED_TOPIC` solo para comunidades públicas, oculta si el topic deja de ser visible; la tarjeta muestra el topic y la comunidad.
- **Moderation**: reportes de tipo `POST` (no de los propios) y `targetPath` en la vista de administración para abrir el objetivo.
- **Frontend**: `/communities`, `/h/:hobby/community`, `/c/:slug`, `/c/:slug/members`, `/c/:slug/f/:forumId` y `/c/:slug/t/:topicId`; avisos nuevos en la bandeja y en los ajustes; reportar posts; 6 códigos de error nuevos.
- **Tests**: backend 56/56 (nuevo `CommunityFlowTests`: comunidad pública y privada, unirse y escribir, respuesta con cita y mención y sus avisos, `POSTED_TOPIC` en el feed, fijar y bloquear, roles, edición y borrado, reporte de un post con `targetPath`, ban, solicitud y aprobación, límite de 3 comunidades propias, exportación); `ModularityTests` sin ciclos.
- **Verificado en el navegador**: como admin, alta de «Club Retro» (foro «General») y topic «¿Vuestro juego favorito de la SNES?». Ana (por la API) se unió y respondió citando el primer post y mencionando @admin: la campana del admin subió de 6 a 8 (respuesta y mención) y el topic muestra la respuesta con «En respuesta a @admin».

**Cambios de diseño decididos:** ADR-047.

**Desviaciones respecto al plan:**
- `topics.community_id` (desnormalizado), `posts.deleted_at` (borrado lógico) y `communities.version`.
- La comunidad del hobby se lista en `/h/:hobby/community` (no hay una «comunidad oficial» por hobby).
- Avatar de comunidad en el modelo, sin UI aún (añadida en la ampliación).

**Deuda / pendiente para siguientes fases:** cerrada en la ampliación de abajo.

**Ampliación tras fusionar (deuda cerrada, 2026-11-21, rama `fase-10-deuda`):**
- **Migración** `V16__community_extras.sql`: `community_topic_reads` y widget `MY_COMMUNITIES`.
- **Imagen de la comunidad**: se sube con `purpose=AVATAR` y se elige al editar (solo una imagen propia; también quitarla); se ve en la cabecera, en las tarjetas y en el widget.
- **Foros ordenables** (`PUT /communities/{slug}/forums/order`, flechas arriba/abajo) y **mover topics** a otro foro de la misma comunidad (menú de moderación del topic).
- **Búsqueda en los foros** (`GET /communities/{slug}/search`): un resultado por topic con fragmento del texto; sin sesión también en las públicas.
- **Marcas de leído**: punto y título en negrita en los topics con novedades; al abrir, salta al primer post nuevo marcado «Nuevos desde tu última visita». Lo propio cuenta como leído; se borran al anonimizar.
- **Widget «Mis comunidades»** (en vista pública, solo las públicas).
- **Moderación desde el reporte**: «Resolver y borrar» en actividades, comentarios y posts (`removeContent`, acción `HIDE` registrada). `ActivityCatalog` y `CommunityCatalog` exponen el borrado.
- **Tests**: backend 57/57 con el nuevo `CommunityExtrasTests` (imagen válida e inválida, orden de foros y permisos, leído y `firstUnreadPostId`, búsqueda por texto y por título, mover topic, widget con privadas, resolver borrando y registro `HIDE`/`RESOLVE`); frontend 8/8.
- **Verificado en el navegador**: búsqueda «metroid» (sin sesión) encuentra la respuesta de ana; como admin, foro «Off-topic» creado y subido sobre «General»; topic movido a Off-topic; tras una respuesta nueva de ana, el foro marca el topic sin leer y el topic resalta el post nuevo; imagen subida y mostrada en la cabecera; en `/admin/reports` aparece «Resolver y borrar» en el comentario y el post, no en el item.
- **Imagen de cabecera**: `V17__community_banner.sql` (`communities.banner_file_id` y propósito de fichero `BANNER`); se sube y quita al editar y se muestra a todo el ancho encima del título (también en móvil). El test comprueba que una imagen `AVATAR` no vale como cabecera y que quitarla no toca el avatar; verificado en el navegador (vista previa, guardado y recarga, y en 375 px).
- Incidencia: PostgreSQL no tiene `min(uuid)`; la búsqueda usa una subconsulta ordenada (lo detectó la prueba en el navegador).

---

## Fase 9 · Notificaciones externas y OAuth2 — 2026-11-20

**Hecho:**
- **Migración** `V13__external_notifications_oauth.sql`: `oauth_accounts` (Identity); `notification_channels`, `device_tokens`, `notification_deliveries` y `notification_settings` (Notification).
- **Notification** (ADR-045): preferencias por tipo y canal (bandeja, email, push) con valores por defecto por tipo; entregas en segundo plano con reintentos y espera creciente; email con enlace al destino y a los ajustes; Web Push con cifrado RFC 8291 y VAPID propios (sin dependencias), borrado de suscripciones caducadas; resumen por email diario o semanal de lo no leído (desactivado por defecto); configuración pública de push y alta/baja de la suscripción del navegador; exportación y anonimización de dispositivos, ajustes y entregas.
- **Identity** (ADR-046): login con Google (OIDC + PKCE en el backend, estado en cookie firmada, validación del ID token con las claves de Google), alta de cuentas nuevas, vinculación por email verificado (quitando la contraseña a cuentas sin verificar), vinculación desde la cuenta con token de corta duración, desvinculación protegida, cuentas sin contraseña (crear una sin la actual, borrarse sin contraseña), `hasPassword` en `/me`, API pública `UserContacts`.
- `EmailSender.deliver` (lanza al fallar) para las entregas con reintento.
- **Frontend**: «Continuar con Google» en login y registro, página `/auth/callback`, errores de OAuth; ajustes de cuenta con crear contraseña y cuentas vinculadas; ajustes de notificaciones con tabla tipo × canal, resumen por email y activar avisos push en este navegador (`SwPush`); borrar cuenta sin contraseña si no la tiene.
- **Despliegue**: variables `VAPID_*` y `GOOGLE_*` en `.env.example` y pasos en la guía.
- **Tests**: backend 55/55 (nuevos `ExternalNotificationsTests`: preferencias por canal, push contra un servicio falso descifrando el mensaje como un navegador y verificando la firma VAPID, suscripción caducada, email de mención, preferencia desactivada, reintento con espera ante un 500, resumen diario y sin repetición; `GoogleLoginTests` contra un proveedor OIDC falso con PKCE: alta, reentrada, cuenta existente, cuenta sin verificar que pierde la contraseña, email no verificado, vinculación, cuenta ya vinculada a otro, desvinculación, estado manipulado y `returnUrl` externa); frontend 8/8.
- **Verificado en el navegador**: ajustes de notificaciones con la tabla tipo × canal y sus valores por defecto y el resumen; cuenta del admin sin la sección de Google (no configurado en local). Con la app en marcha, una mención de ana al admin generó el email «ana te mencionó en un comentario», recibido en Mailpit por el proceso de entregas.

**Cambios de diseño decididos:** ADR-045 (entregas con reintentos, Web Push propio, valores por defecto por tipo, resumen opcional), ADR-046 (Google OIDC en el backend con PKCE y correspondencia de cuentas).

**Desviaciones respecto al plan:**
- `device_tokens` con `keys jsonb` y `user_agent`; `notification_deliveries` con `recipient_id`, `next_attempt_at`, estado `SKIPPED`; tabla nueva `notification_settings`; `oauth_accounts` con `email` y `last_login_at`.
- Baja de la suscripción con `POST /me/devices/remove` (cuerpo con el endpoint) en lugar de `DELETE /me/devices`.
- El resumen por email está desactivado por defecto (opt-in).

**Ampliación antes de fusionar (deuda cerrada en la misma fase):**
- **Textos configurables**: `V14__notification_templates.sql` con los 9 textos (es/en) y marcadores; editor en `/admin/notifications` (pestaña «Textos»), caché en memoria invalidada al guardar.
- **Baja en un clic**: cabeceras `List-Unsubscribe` y `List-Unsubscribe-Post` (RFC 8058) y enlace en el pie a `/unsubscribe?token=`, que pide confirmación; token HMAC sin caducidad que solo desactiva ese email (o el resumen). `EmailMessage` admite cabeceras.
- **Administración de canales**: interruptor global (la bandeja no se puede apagar), aviso si el canal no está configurado en el servidor y entregas de los últimos 7 días.
- Tests: `ExternalNotificationsTests` ampliado (cabeceras y enlace de baja, token manipulado, baja de un tipo y del resumen, permisos, canal apagado sin entregas, texto editado usado en el siguiente email). Verificado en el navegador: el email real en Mailpit lleva las cabeceras; desde su enlace, la página de baja confirmó «Menciones»; `/admin/notifications` muestra canales, estadísticas y textos.
- Incidencia: el DTO `TemplateView` chocaba con el de plantillas de dashboard en el esquema OpenAPI (el cliente generado mezclaba ambos); renombrado a `NotificationTemplateView` / `NotificationChannelView`.

**Deuda / pendiente para siguientes fases:**
- No probado contra Google ni contra servicios push reales (no hay credenciales en local; los tests usan servidores falsos). Comprobarlo en staging.
- El push solo funciona con el service worker (build de producción con HTTPS): en `npm start` el ajuste aparece como no disponible.
- Emails de Identity (verificación y recuperación de contraseña) con textos en código.
- Entregas y resumen pensados para una instancia (el reparto con `SKIP LOCKED` ya permite varias para las entregas, no para el resumen).

---

## Fase 8 · Social + notificaciones in-app — 2026-11-19

**Hecho:**
- **Migración** `V11__social.sql`: `follows`, `friendships` y `user_blocks` (Identity); `activities`, `activity_comments`, `activity_reactions` y `mentions` (Social); `notifications` y `notification_preferences` (Notification); menú MAIN «Actividad» y USER «Amigos» y «Notificaciones».
- **Identity**: grafo social con API pública `SocialGraph` y `SocialService` (seguir, solicitudes de amistad con aceptación automática si el otro ya la había enviado, aceptar, rechazar, cancelar, eliminar, bloquear y desbloquear) y sus eventos; `UserDirectory` decide la visibilidad del perfil con amistades y bloqueos (`canViewProfile` / `canSee`) y expone avatar y `showActivity`; perfil público con contadores y relación del visitante. Collection y Dashboard usan `canSee`: la visibilidad «solo amigos» funciona en colección, wishlist, listas y dashboards.
- **Collection**: sus eventos incluyen si el item es privado y la etiqueta del estado de seguimiento.
- **Módulo `social`**: actividad generada desde eventos (colección, wishlist, estado, lista pública, seguir) sin duplicados en 12 h; feed por cursor; actividad de un usuario; reacciones; comentarios con menciones `@usuario`; borrado de actividad y comentarios; visibilidad decidida al leer.
- **Módulo `notification`**: bandeja in-app con 8 tipos, contador de no leídas, marcar como leídas, preferencias por tipo, purga de leídas a los 90 días. `EmailSender` movido a `shared.mail`.
- **Frontend**: `/feed`, `/activity/:id`, `/friends` (amigos, solicitudes, siguiendo, seguidores, bloqueados), `/notifications` (con aceptar o rechazar amistad en línea), `/settings/notifications`; campana con contador en la cabecera (sondeo cada minuto); perfil con contadores, botones de seguir / amistad / bloquear y pestaña «Actividad»; tarjeta de actividad con reacciones y comentarios; 4 códigos de error nuevos.
- **Tests**: backend 53/53 (nuevos `SocialFlowTests` y `SocialExtrasTests`; seguir, contadores, feed desde eventos con lo privado oculto, cursor, reacciones, comentarios, menciones, preferencias, perfil «solo amigos» en perfil, colección y actividad, solicitudes y aceptación, notificaciones y marcar como leídas, bloqueo y sus efectos, aviso de propuesta rechazada); `ModularityTests` sin ciclos; frontend 8/8.
- **Verificado en el navegador**: como admin, en el perfil de ana: seguir y añadir amigo (pasan a «Siguiendo» y «Solicitud enviada»). Ana (por la API) recibe las notificaciones de seguidor y de solicitud, acepta y añade Portal 2 a su colección como «Jugando». En el feed del admin aparecen «añadió a su colección» y «cambió el estado a «Jugando»» con la portada; reacción 🔥 y dos comentarios (uno con @ana). La campana mostró 1 sin leer («ana aceptó tu solicitud de amistad») y se puso a 0 al abrir la bandeja; ana recibió los avisos de reacción, comentarios y mención. El perfil de ana muestra 1 seguidor y 1 amigo, «Siguiendo» y «Amigos», y su actividad.

**Cambios de diseño decididos:** ADR-044 (grafo social en Identity, `EmailSender` en `shared.mail`, actividad desde eventos con visibilidad al leer, bandeja in-app).

**Desviaciones respecto al plan:**
- `follows`, `friendships` y `user_blocks` son de Identity, no de Social (ADR-044); `friendships` sin estado `BLOCKED` (el bloqueo es `user_blocks`).
- Rutas por `username` en lugar de `userId`; añadidos `GET /me/friends/requests`, cancelar solicitud, `GET /me/blocks`, `GET/DELETE /activities/{id}`, `DELETE /activity-comments/{id}`, `GET /me/notifications/unread-count`.
- Notificaciones de propuesta publicada o rechazada (deuda de la Fase 4) incluidas.
- `/activity/:id` añadida como destino de las notificaciones.

**Incidencias encontradas y corregidas durante la fase:**
- El comentario no se enviaba con Enter: con detección de cambios sin zone.js, el botón «Enviar» deshabilitado según el texto podía seguir deshabilitado al pulsar Enter y el navegador no envía un formulario así. El botón ya no se deshabilita (el envío ignora el texto vacío).
- El servidor de desarrollo mezcló dos versiones de dependencias precompiladas tras añadir `MatBadge` (error NG0203 en consola): se resolvió borrando `.angular/cache`. No afecta al build.

**Ampliación antes de fusionar (deuda cerrada en la misma fase):**
- **Tiempo real**: stream SSE `GET /me/notifications/stream` con el contador de no leídas (aviso nuevo y marcar como leídas); el frontend lo lee con `fetch`, reconecta y renueva el token; la bandeja se recarga sola. Sondeo de respaldo cada 5 minutos.
- **Listas privadas**: una lista que pasa a privada deja de verse en la actividad (solo su dueño la sigue viendo).
- **Reportes**: actividades y comentarios se pueden reportar (menú de la tarjeta y botón en cada comentario); la cola de admin enlaza a `/activity/:id`, donde moderación ve y borra aunque no sea visible para el resto. Migración `V12__social_extras.sql` (`COMMENT` en `reports`).
- **Widget «Mi actividad»** (`MY_ACTIVITY`) para el dashboard, con la misma privacidad que el feed para quien mira.
- **RGPD**: la exportación incluye grafo social, actividad y notificaciones (`PersonalDataContributor`); al anonimizar una cuenta se borran (`UserAnonymized`).
- Test nuevo `SocialExtrasTests` (stream SSE, lista privada, reportes y moderación, widget, exportación y anonimización).

**Deuda / pendiente para siguientes fases:**
- Email y push en la Fase 9; streams SSE en memoria (una instancia).
- El feed filtra la privacidad en memoria (hasta 5 lotes por página): revisar rendimiento con muchos seguidos.
- Colección, listas y dashboards siguen fuera de la exportación y la anonimización: basta con implementar `PersonalDataContributor` y escuchar `UserAnonymized` en esos módulos.

---

## Fase 7 · Hobby piloto: Gaming + IGDB — 2026-11-19

**Hecho:**
- **Decisiones previas**: hosting en VPS Hetzner + Docker Compose + Caddy (ADR-041) y Cloudflare R2 como S3 de producción (ADR-042), cerrando P1 y P8.
- **Migración** `V10__gaming_integration.sql`: hobby Gaming activo (módulos Colección, Wishlist, Listas y Seguimiento con estados `PLAYING, BACKLOG, ON_HOLD, COMPLETED, DROPPED`), tipos `GAME`, `DLC` y `PLATFORM` con schema v1 publicado (plataformas, géneros, modos, desarrolladora, editora, PEGI, valoración, web; fabricante, tipo y generación para plataformas); tablas `integrations`, `integration_jobs` y `external_references`; integración `IGDB` inactiva con su mapping; permiso `integration.manage`; menú ADMIN «Integraciones».
- **Content**: API pública `ItemImporter` (alta/actualización publicada con origen `INTEGRATION`, descartando atributos que no pasan el schema, y relaciones). **Files**: API pública `ImageStore`.
- **Módulo `integration`** (ADR-043): credenciales cifradas con AES-256-GCM; conector IGDB (token de Twitch en memoria, peticiones espaciadas, reintento ante 401/429, solo campos estables, descarga de imágenes solo desde su CDN); motor común con huella, reutilización de imágenes y DLC relacionado con su juego base; jobs `FULL` (populares), `INCREMENTAL` (programable por cron) y `SINGLE`; búsqueda e importación a petición de los usuarios con límite diario y por minuto; jobs interrumpidos marcados como fallidos al arrancar.
- **Frontend**: `/admin/integrations` (credenciales, activar, cron, mapping JSON, probar conexión, importar populares, sincronizar, jobs con estadísticas y refresco automático, búsqueda e importación); panel «¿No lo encuentras? Búscalo en IGDB» en el catálogo de cada hobby con integración activa; 9 códigos de error nuevos.
- **Despliegue**: `backend/Dockerfile` (capas de Spring Boot, JRE 21, usuario sin privilegios), `frontend/Dockerfile` + `Caddyfile` (SPA, proxy de `/api`, cabeceras de seguridad, caché de ficheros con hash), `infra/deploy/docker-compose.yml`, `.env.example`, `backup.sh` (pg_dump a R2) y workflow `deploy.yml` (imágenes en GHCR y despliegue por SSH si existe `STAGING_HOST`); SMTP con STARTTLS en el perfil `prod` para Resend. [Guía de despliegue](guias/03-despliegue.md).
- **Tests**: backend 51/51 (nuevo `IntegrationFlowTests` contra un servidor falso de Twitch + IGDB: hobby sembrado y sus estados, credenciales cifradas y su prueba, permisos, búsqueda, importación de un DLC con su juego base y atributos traducidos, reimportación, item inexistente, filtro por plataforma, job completo e incremental, reutilización del token); frontend 8/8.
- **Verificado en el navegador** (backend local apuntando a un IGDB falso): como admin se guardaron las credenciales, se activó la integración y «Importar populares» creó 3 juegos con portada, visibles en el catálogo de Videojuegos con sus filtros de plataforma y género; desde el panel del catálogo se buscó «hearts» y se importó el DLC, que abre su ficha con la relación «Expansión de» The Witcher 3.

**Cambios de diseño decididos:** ADR-041 (hosting), ADR-042 (R2), ADR-043 (integraciones: conector + motor común, `ItemImporter`, mapping como dato, credenciales cifradas, jobs).

**Desviaciones respecto al plan:**
- Gaming se siembra por migración (ids fijos) en lugar de configurarse a mano, para que staging y producción tengan la misma configuración; después se administra como cualquier hobby.
- `FULL` importa los N juegos más populares (no el catálogo entero de IGDB, que son cientos de miles).
- Los usuarios también importan desde IGDB (no solo administración), con `content.propose` y el límite diario de propuestas: sin eso la beta tendría un catálogo vacío.
- Tablas: `integrations` con `last_sync_at` y `version`; `integration_jobs` con `params`, `requested_by` y `created_at`; `external_references` con `external_updated_at` y `media`, y unicidad por item.
- Rutas: `/admin/integrations/{code}/...` por código en vez de id; añadidos `test`, `/integrations?hobby=` y `/integrations/{code}/search`.
- PEGI y web oficial no se rellenan desde IGDB (su modelo de clasificaciones cambió y la documentación no era accesible para comprobarlo): quedan para edición manual.
- El despliegue real en staging no está hecho: requiere comprar el dominio y crear el VPS, los buckets y las cuentas (pasos de la guía).

**Incidencias encontradas y corregidas durante la fase:**
- Las búsquedas devolvían los códigos de plataforma (`XBOX_ONE`): ahora se traducen a las etiquetas del schema en el idioma de la petición.

**Deuda / pendiente para siguientes fases:**
- Poner en marcha staging y la beta cerrada (dominio, VPS, R2, Resend, credenciales de Twitch); revisar los textos legales antes de invitar a usuarios.
- Ficheros huérfanos si una importación falla tras descargar imágenes; las portadas antiguas no se borran al cambiar.
- Scheduler y jobs pensados para una instancia (sin bloqueo distribuido tipo ShedLock).
- Importar plataformas (`PLATFORM`) desde IGDB; clasificaciones por edad.
- Pasar a producción desde el workflow (solo despliega staging).
- Pulido de accesibilidad WCAG AA y rendimiento: revisado en las pantallas nuevas (etiquetas, roles, `alt`), sin auditoría completa con herramientas.

---

## Fase 6 · Dashboard — 2026-11-19

**Hecho:**
- **Migración** `V9__dashboard.sql`: `dashboards`, `dashboard_widgets`, `dashboard_templates`; siembra de los 7 widgets en `widget_definitions`, 5 temas, plantillas `HOME` y `COLLECTOR`; menú USER «Dashboards» y ADMIN «Widgets y temas».
- **Configuration**: API pública `WidgetCatalog` (widgets y temas, cacheados) y administración (`/admin/widget-definitions`, `/admin/themes`).
- **Collection**: API pública `CollectionInsights` (resumen, items en seguimiento / wishlist / recientes, recuento por estado, estados de seguimiento, hobbies seguidos) con modo público sin importes ni items privados.
- **Módulo `dashboard`**: alta (vacío o desde plantilla, copiando solo los widgets disponibles), dashboard por defecto creado desde `HOME`, guardado completo con `version` y colocación en el servidor (`GridLayout`, ADR-039), reglas de widgets (activo, módulo del hobby, feature) y limpieza de la config contra su `config_schema`, temas con feature, límite `dashboard.max_dashboards`, dashboards públicos y lista en el perfil, datos por widget y vista previa (ADR-040), plantillas compartidas (`dashboard.share_template`, sin el texto de las notas) y su moderación en admin.
- **Frontend**: el inicio muestra el dashboard por defecto (sustituye a «Mis hobbies», que pasa a ser un widget); «Mis dashboards» con alta desde plantilla; editor con añadir widget (los no disponibles, deshabilitados con el motivo), ordenar arrastrando, tamaño, opciones (número de items, estado, texto) con vista previa, tema, público, por defecto, compartir como plantilla y borrar; vista pública `/d/:id`; pestaña «Dashboards» en el perfil; administración de widgets, temas y plantillas.
- **Tests**: backend 50/50 (nuevo `DashboardFlowTests`: criterio de aceptación con colocación, datos del dueño y de otro usuario, privacidad, dashboard privado; límites, tamaños mínimos, config inválida, conflicto de versión, módulo desactivado y temas con feature; plantillas compartidas, copia y moderación); frontend 8/8.
- **Criterio de aceptación verificado en el navegador**: «ana» abrió el inicio y obtuvo su dashboard desde la plantilla «Inicio» con sus datos (109,80 €, Spirit Island en curso, Catan en la wishlist); en el editor añadió una nota con texto, la arrastró delante de «Últimos añadidos» (el resto se recolocó en los huecos), eligió el tema «Atardecer», lo hizo público y guardó. Sin sesión, `/d/:id` muestra el mismo dashboard sin el valor de compra, y aparece en la pestaña «Dashboards» de `/u/ana`. Como admin: pantalla de widgets, temas y plantillas, y alta de un dashboard desde «Coleccionista».

**Cambios de diseño decididos:** ADR-039 (orden + colocación en el servidor en lugar de gridstack), ADR-040 (datos por widget, vista previa y reglas de privacidad de los dashboards públicos).

**Desviaciones respecto al plan:**
- `dashboard_widgets.widget_code` y `dashboards.theme_code` por código, sin FK a Configuration (ADR-032); `dashboard_widgets.position` y `dashboard_templates.code` añadidos.
- El inicio sigue en `/` (no hay `/home`).
- Datos de widget en `/dashboards/{id}/widgets/{widgetId}/data` (sirve al dueño y a visitantes) en lugar de `/me/...`; endpoints añadidos: `GET /me/dashboards/default`, `POST /me/widgets/preview`, `GET /widgets/tracking-states`, `GET /users/{username}/dashboards`, administración de plantillas.
- `/admin/widgets` reúne widgets, temas y plantillas en pestañas (no hay `/admin/themes`).
- Widgets añadidos al plan: «Mis hobbies» (lo que antes mostraba el inicio) y «Nota».

**Incidencias encontradas y corregidas durante la fase:**
- `mat-select` no muestra la opción con valor `null` («Todos los hobbies», «En blanco»): se usa `''`.

**Deuda / pendiente para siguientes fases:**
- Los temas solo cambian el color de acento; tipografía y fondos cuando haya diseño de temas Premium (Fase 14).
- Las plantillas de usuarios se publican sin revisión previa (admin puede ocultarlas o borrarlas).
- Dashboards fuera de la exportación de datos personales y de la anonimización (como la colección).
- Si dos peticiones crean a la vez el dashboard por defecto de un usuario nuevo, una falla por el índice único (el inicio hace una sola).
- Widgets de otros módulos (actividad, noticias, comunidades) cuando existan.

---

## Fase 5 · Colección, Wishlist, Tracking y Listas — 2026-11-19

**Hecho:**
- **Migración** `V8__collection.sql`: `user_hobbies`, `user_items`, `user_lists`, `user_list_items`, `reports`, `moderation_actions`; permiso `moderation.report.manage`; módulos `COLLECTION`, `WISHLIST`, `TRACKING`, `LISTS` disponibles; menú HOBBY (Mi colección, Wishlist, Seguimiento), USER (Mis listas) y ADMIN (Reportes).
- **Módulo `collection`**: seguir hobbies; relación con cada item (colección con cantidad, estado, precio, fecha, puntuación, notas y visibilidad; wishlist con prioridad; estado de seguimiento con progreso) con PUT/PATCH y `If-Match`; reglas por módulo del hobby y tipo de contenido; límite `collection.max_items`; listados con búsqueda, filtros y orden; estadísticas (items, unidades, valor por moneda, por estado); export CSV (`collection.export_csv`); colección y wishlist públicas; listas (alta, edición, items con nota, reordenación, límites `lists.*`, vista pública); al fusionar items en Content, mueve relaciones y listas al canónico.
- **Módulo `moderation`**: reportes de items, usuarios y listas (uno abierto por persona y objetivo), cola para moderación con etiqueta del objetivo, resolver/descartar con nota y registro en `moderation_actions`.
- **APIs públicas nuevas** para respetar los límites entre módulos: `UserDirectory` (Identity), `ItemCatalog` (Content), `ListCatalog` (Collection).
- **Frontend**: acciones en el detalle de item (colección y «mi ejemplar», wishlist con prioridad, seguimiento con progreso, listas) según los módulos del hobby; «Mi colección» y «Mi wishlist» con totales, filtros y CSV; tablero de seguimiento arrastrable; «Mis listas» y vista/edición de lista con reordenación arrastrando; perfil público con pestañas; onboarding en 3 pasos ofrecido desde el inicio; inicio con mis hobbies; botón Seguir en el hobby; botón Reportar en items y listas; administración de reportes.
- **Tests**: backend 47/47 (nuevo `CollectionFlowTests`: criterio de aceptación, límites y módulos, fusión de items, reportes); frontend 8/8.
- **Criterio de aceptación verificado en el navegador** con «ana»: onboarding siguiendo «Juegos de mesa»; «Spirit Island» a la colección (2 unidades, 54,90 €) y en curso; «Catan» a la wishlist como imprescindible; lista pública «Mis favoritos» con los dos, visible en `/u/ana` y sin sesión; colección (109,80 € de valor), wishlist y tablero muestran los datos; reporte de un item que aparece en la cola de moderación. El límite `collection.max_items` se comprobó en los tests.

**Cambios de diseño decididos:** ADR-036 (estados de seguimiento en la config del módulo TRACKING), ADR-037 (Collection denormaliza hobby/tipo y filtra en memoria), ADR-038 (reglas de privacidad de colección, wishlist y listas).

**Desviaciones respecto al plan:**
- Endpoints añadidos: `GET /me/items/{itemId}`, `GET /me/items/export`, `GET /hobbies/{slug}/tracking-states`, `GET /users/{username}/lists`, `GET/POST /admin/reports…`.
- La edición de listas está en `/lists/:id` (no hay `/lists/:id/edit`).
- Reportar usuarios solo por API (el perfil público no expone el id); la UI reporta items y listas.
- `user_items.currency` es `varchar(3)` (Hibernate valida `char` como otro tipo).

**Incidencias encontradas y corregidas durante la fase:**
- Un ternario `Short`/`short` desempaquetaba null (NPE al guardar sin prioridad): se usa `Short.valueOf`.

**Deuda / pendiente para siguientes fases:**
- El tablero de seguimiento carga hasta 100 items y el arrastre no se probó en el navegador (sí el cambio de estado por API y en la ficha).
- Incluir colección y listas en la exportación de datos personales (Fase 2) y borrarlas al anonimizar una cuenta.
- `custom_attributes` sin UI; `started_at`/`finished_at` sin UI (solo API).
- Acciones de moderación sobre el objetivo (ocultar, avisar, suspender) desde el reporte: hoy se resuelve y se actúa a mano.
- Notificar al autor del reporte cuando se cierra (Fases 8-9).

---

## Fase 4 · Content Engine — 2026-11-19

**Hecho:**
- **Migraciones** `V6__files.sql` (metadatos de ficheros) y `V7__content.sql` (items, categorías, tags, imágenes y relaciones de items; extensión `unaccent` y función `hc_unaccent`; índices GIN de atributos, texto completo y trigram; permisos `content.item.write` / `content.item.moderate`; entradas de menú Buscar, Catálogo, Proponer item, Mis propuestas, Catálogo y Revisión de items en admin).
- **Módulo `files`**: subida de imágenes a S3 (SeaweedFS en local; AWS SDK v2) con detección del tipo por contenido, límite de 5 MB, dimensiones y checksum; redirección a URL firmada.
- **Módulo `content`**: propuesta de items por usuarios (feature `content.propose` y límite diario), alta publicada por administración, edición parcial con `If-Match`, retirada de propuestas, cola de moderación (publicar, rechazar con motivo, fusionar duplicados), relaciones entre items, búsqueda pública (texto completo por prefijos, trigram, categoría con subcategorías, tag, filtros por atributos `filterable`, ordenación, paginación) y autocompletado. Validación de atributos con el `AttributeValidator` de Configuration más comprobación de `ITEM_REF`. Eventos de dominio y auditoría de la moderación.
- **Configuration**: `HobbyCatalog` amplía su API (tipos de contenido cacheados, categorías y tags) para Content.
- **Frontend**: catálogo `/h/:hobby/catalog[/:type]` con filtros generados del schema (opciones, rangos, sí/no, texto), ordenación y «cargar más»; detalle de item (portada, galería, ficha formateada según el schema, categorías, tags, relaciones, aviso de estado y moderación en la propia ficha); formulario dinámico de alta y edición con `hc-attribute-form`, subida de portada y galería y errores por atributo; «Mis propuestas»; búsqueda global `/search` y buscador con sugerencias en la barra superior; administración de catálogo y cola de revisión. El inicio del hobby enlaza al catálogo.
- **Tests**: backend 43/43 (nuevo `ContentFlowTests`: criterio de aceptación de punta a punta, rechazo y reenvío, duplicados y fusión, relaciones, auditoría, subida de ficheros); frontend 8/8.
- **Criterio de aceptación verificado en el navegador**: «ana» propuso «Spirit Island» desde el formulario; quedó pendiente (404 público, fuera de la búsqueda); el admin lo publicó desde la cola de revisión; se encontró en el catálogo por título («spir», «island») y por los filtros de mecánica (Cooperativo) y jugadores (desde 3). Subida real a SeaweedFS y descarga por URL firmada comprobadas.

**Cambios de diseño decididos:** ADR-032 a ADR-035 ([08](08-registro-decisiones.md)): Content sin FKs hacia otros módulos; migración perezosa de items al cambiar el schema (cierra el pendiente de la Fase 3); búsqueda en PostgreSQL con `search_vector` calculado por la aplicación y sintaxis `attr=clave:v1|v2` / `clave:min..max`; ficheros detectados por contenido y servidos con URL firmada.

**Desviaciones respecto al plan:**
- Sintaxis de filtros `attr=clave:...` en lugar de `attr.clave=...` (ADR-034).
- Endpoints añadidos: `DELETE /items/{id}`, `GET /me/proposals`, `GET /admin/items`, relaciones en admin; pantallas añadidas: edición de item y «Mis propuestas».
- La búsqueda global es solo de items: usuarios cuando exista Social (Fase 8).
- La gestión de relaciones solo tiene API (sin pantalla).

**Incidencias encontradas y corregidas durante la fase:**
- Fase 3: guardar un borrador de schema conservando una clave existente (lo normal, porque el borrador copia la versión publicada) daba 500 por el único `(schema_id, key)`: Hibernate inserta antes de borrar. Se vacía y se hace flush antes de insertar; test de regresión.
- Las listas en query params se parten por comas: el separador de valores de un filtro pasa a ser `|`.
- Las URLs firmadas no se pueden generar con credenciales anónimas: en local se usan credenciales fijas de desarrollo.
- `PageResponse` no marcaba sus campos como obligatorios en OpenAPI (el cliente los tipaba opcionales).

**Deuda / pendiente para siguientes fases:**
- Reindexar `search_vector` al cambiar los atributos `searchable` de un schema; facetas con recuentos.
- Notificar al autor cuando se publica o rechaza su propuesta (Fase 8-9: notificaciones).
- Al fusionar, mover colecciones y relaciones al item canónico (Collection, Fase 5, escuchará `ItemMerged`).
- Ficheros: miniaturas, limpieza de huérfanos, límite de subidas por usuario, bucket privado en producción.
- Pantalla para gestionar relaciones y crear items en hobbies aún no activos (hoy solo por API).
- Los filtros del catálogo no se reflejan en la URL (no se pueden compartir).

---

## Fase 3 · Configuración, Navegación y Admin — 2026-11-19

**Hecho:**
- **Migración** `V5__configuration.sql`: hobbies, módulos (catálogo con disponibilidad), módulos por hobby, tipos de contenido, schemas versionados, definiciones de atributos, categorías, tags, menús, widgets, temas y ajustes del sistema; seed del menú por defecto, ajustes (`registration.open`, `platform.announcement`) y permisos `config.*`.
- **Módulo `configuration`**: administración completa de hobbies (activar/archivar/borrar), módulos por hobby, tipos de contenido, schemas (borrador → publicado → obsoleto, inmutables al publicar), categorías en árbol sin ciclos, tags, menús con condiciones y reordenación, ajustes del sistema; endpoints públicos con textos resueltos por `Accept-Language`; **validador de atributos dinámicos** (11 tipos) listo para Content; caché de configuración.
- **Módulo `navigation`**: `/navigation/public` y `/me/navigation` componen el menú por audiencia, permisos, entitlements y módulos de cada hobby.
- Identity respeta `registration.open` (403 `registration-closed`).
- **Frontend**: menú lateral y de usuario dinámicos (sección de hobbies con su icono y color), aviso global, `/explore`, `/h/:hobby`, panel de administración con pestañas desde el menú ADMIN: hobbies (lista, alta, detalle con general / módulos / tipos / categorías / tags), **editor de schema** (atributos ordenables con arrastrar y soltar, panel de propiedades, opciones y reglas, vista previa en vivo del formulario, validación en el servidor, publicación), editor de navegación y ajustes del sistema. Componentes reutilizables `hc-i18n-input` y `hc-attribute-form` (formulario dinámico que usará Content). Cabecera `Accept-Language` en todas las llamadas.
- **Tests**: backend 40/40 (criterio de aceptación de punta a punta, validaciones de schema, árbol de categorías, permisos, registro cerrado, composición del menú por audiencia/permiso/feature, validador con todos los tipos); frontend 8/8.
- **Criterio de aceptación verificado en el navegador**: desde el panel se creó «Juegos de mesa», su tipo «Juego» con schema (atributo «Jugadores» entero 1-12 obligatorio), se publicó v1, se activó el hobby y apareció en Explorar, en el menú lateral y en `/h/juegos-de-mesa` sin tocar código.

**Cambios de diseño decididos:** ADR-027 a ADR-031 ([08](08-registro-decisiones.md)): referencias entre módulos por código; primitivos ausentes en JSON permitidos (Jackson 3); caché de configuración con invalidación total; formato de valores de atributos; audiencia y plantillas de ruta en el menú.

**Desviaciones respecto al plan:**
- La gestión de **widgets y temas** pasa a la Fase 6 (donde se usan); en esta fase solo se crean sus tablas.
- La caché del menú es de definiciones (global), no por usuario: la composición es barata.
- `modules.available` se añade al modelo para poder preparar módulos antes de que existan en código.

**Incidencias encontradas y corregidas durante la fase:**
- Jackson 3 rechazaba peticiones sin campos primitivos opcionales (400 "Failed to read request") → ADR-028.
- Hibernate trataba la lista de opciones (array de records) como binario serializable en vez de JSON → se guarda como texto JSON y se convierte en la entidad.
- En la prueba en el navegador, con el panel oculto la animación de pestañas no terminaba y el contenido quedaba desplazado; se desactiva la animación de pestañas en administración.

**Deuda / pendiente para siguientes fases:**
- Al publicar una versión de schema no se migran items existentes (no hay items hasta la Fase 4): definir allí la estrategia (`schema_version` por item + job de migración).
- Los confirm() nativos del panel de admin se sustituirán por diálogos de Material.
- Edición de tags existentes (solo alta/baja) y tags globales sin UI.

---

## Fase 2 · Identidad y Entitlements — 2026-11-19

**Hecho:**
- **Migraciones** `V2__identity.sql` (usuarios, perfiles, ajustes, roles, permisos, refresh/email tokens + seed RBAC), `V3__entitlements.sql` (planes, features, suscripciones, concesiones + seed FREE de ADR-014) y `V4__audit.sql`.
- **Módulo `identity`**: registro con verificación por email, login por email o username, refresh rotativo con detección de reutilización, logout, recuperación de contraseña, perfil, ajustes, cambio de contraseña, perfil público, export RGPD, baja de cuenta con anonimización diferida, administración de usuarios (búsqueda, estado, roles) y primer admin por configuración. Seguridad (JWT HS256 + Argon2id) y rate limiting movidos aquí desde `shared`.
- **Módulo `entitlements`**: `EntitlementService`, anotación `@RequiresFeature`, `/me/entitlements`, concesiones manuales y listado de planes para admin.
- **Módulos nuevos** `notification` (envío de email SMTP: Mailpit/Resend) y `audit` (registro de acciones sensibles vía eventos).
- **Frontend**: login, registro, verificación, recuperación y reset de contraseña; ajustes (perfil, cuenta, privacidad, apariencia, mis datos); perfil público `/u/:username`; panel de administración con usuarios y diálogo de estado/roles/funciones; textos legales (borrador); interceptor con refresh automático, recuperación de sesión al arrancar, guards `auth`/`guest`/`permission`/`entitlement`; idioma y tema sincronizados con `user_settings`.
- **Tests**: backend 25/25 (flujo completo de autenticación, admin, entitlements con 403 `entitlement-required`, rate limiting, auditoría, modularidad); frontend 8/8 (interceptor, errores, tema). Probado en navegador con Mailpit: registro → verificación → login → sesión tras recarga → admin → ajustes → logout.

**Cambios de diseño decididos:** ADR-020 a ADR-026 ([08](08-registro-decisiones.md)). En resumen: JWT HS256 + refresh en cookie; login solo con email verificado; entitlements calculados (sin proyección, `user_entitlements` solo concesiones); Identity → Entitlements sin evento para evitar ciclo; rate limiting en memoria; RGPD mínimo; primer admin por variable de entorno.

**Desviaciones respecto al plan:**
- `/me/export` es síncrono (el plan hablaba de notificar al terminar): suficiente con los datos actuales.
- Los perfiles con visibilidad `FRIENDS` se tratan como privados hasta que exista Social (Fase 8).
- No hay prueba E2E automatizada de navegador (Playwright): el flujo se cubre con tests de integración del backend + prueba manual. Se añadirá Playwright cuando haya más pantallas.

**Incidencias encontradas y corregidas durante la fase:**
- La búsqueda de usuarios sin filtros daba 500 (PostgreSQL no puede tipar un parámetro nulo en `:q is null`). Reescrita con `Specification`; añadido test.
- La exportación RGPD fallaba al registrar el evento de auditoría dentro de una transacción de solo lectura.
- En la CI, `/actuator/health` daba 503 porque el indicador de salud del correo no encontraba servidor SMTP. Se desactiva (`management.health.mail.enabled: false`): el email es una dependencia degradable y su caída no debe marcar la API como caída.

**Deuda / pendiente para siguientes fases:**
- Login con Google (OAuth2) en la Fase 9.
- Plantillas de email en código; pasar a plantillas (Thymeleaf o similar) cuando haya más tipos.
- Textos legales: revisión legal antes de la beta (Fase 7).
- Caché de entitlements y rate limiting distribuido cuando haya varias instancias.

---

## Fase 1 · Infraestructura y esqueleto — 2026-11-19

**Hecho:**
- Monorepo con `backend/`, `frontend/`, `infra/` y `.github/workflows/`.
- **Backend** Spring Boot 4.1 + Java 21: Spring Modulith 2.1 (módulos `shared` abierto y `system`), Flyway (`V1__shared_baseline.sql`: extensiones `citext`, `pg_trgm` y tabla `event_publication`), springdoc (`/v3/api-docs`, `/swagger-ui.html`), Actuator (health, info, prometheus, modulith), Problem Details, seguridad base stateless (401 sin credenciales), CORS para `localhost:4200`, endpoint público `GET /api/v1/system/info`.
- Tests backend: `ModularityTests` (verificación de límites + documentación PlantUML) e integración con PostgreSQL real vía Testcontainers (health, system info, 401, OpenAPI). 6/6 en verde.
- **Infra local** `infra/docker-compose.yml`: PostgreSQL 16, SeaweedFS (S3) y Mailpit.
- **Frontend** Angular 22 PWA (zoneless): shell responsive (toolbar + menú lateral en escritorio; drawer + barra inferior de 5 accesos en móvil), Angular Material 3, tema sistema/claro/oscuro, i18n `es`/`en` con cambio en caliente, cliente API generado con `ng-openapi-gen`, proxy `/api` → backend, páginas de inicio (estado de la API) y 404. Tests Vitest en verde.
- **CI** GitHub Actions: build + tests de backend (con Testcontainers) y frontend en cada push a `main` y en cada PR.
- Comprobado en navegador: conexión con la API, layout móvil, modo oscuro y cambio de idioma.

**Cambios de diseño decididos:**
- Spring Boot 4.1 en lugar de 3.x ([ADR-016](08-registro-decisiones.md#adr-016)).
- i18n de la UI con Transloco en lugar del i18n nativo de Angular ([ADR-017](08-registro-decisiones.md#adr-017)).
- SeaweedFS en lugar de MinIO para S3 local ([ADR-018](08-registro-decisiones.md#adr-018)).
- Angular 22 + Node 24 LTS ([ADR-019](08-registro-decisiones.md#adr-019)).
- Módulo técnico `system` añadido para endpoints de plataforma.

**Desviaciones respecto al plan:**
- No se ha añadido formateo automático (Spotless) en el backend; el frontend usa Prettier (config generada). Se añadirá cuando haya más código.
- El presupuesto de bundle inicial del frontend se sube a 700 kB de aviso (la shell con Material ocupa ~580 kB sin comprimir, ~140 kB transferidos).

**Deuda / pendiente para siguientes fases:**
- La configuración de seguridad base vive en `shared`; en la Fase 2 pasará al módulo `identity` con JWT.
- El menú lateral es provisional y estático; en la Fase 3 vendrá de `GET /me/navigation`.
- Idioma y tema se guardan en `localStorage`; en la Fase 2 se sincronizarán con `user_settings`.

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
