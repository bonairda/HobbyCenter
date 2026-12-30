# Guía · Tu ordenador como servidor

> Decisión: [ADR-119](../08-registro-decisiones.md#adr-119). Si prefieres un servidor de pago siempre encendido: [servidor personal](06-servidor-personal.md).

HobbyCenter corre en tu ordenador y tu móvil llega a él por Tailscale, una red privada: en casa y fuera, con HTTPS y sin abrir puertos. Funciona mientras el ordenador esté encendido.

Las órdenes son para PowerShell, desde la carpeta del proyecto.

## Preparar Tailscale (una vez)

1. Crear la cuenta en [tailscale.com](https://tailscale.com) e instalarlo en el ordenador y en el móvil, con la misma cuenta.
2. En la [consola](https://console.tailscale.com/admin/machines), cambiar el nombre del ordenador a `hobbycenter`. Ese nombre es parte de la dirección y **queda en un registro público** de certificados: que no diga nada personal.
3. En [DNS](https://console.tailscale.com/admin/dns): **MagicDNS** activado y, en *HTTPS Certificates*, **Enable HTTPS**.

## Montar el servidor

1. Abrir Docker Desktop. En sus ajustes, activar que arranque al iniciar sesión.
2. Montarlo con tu email (la primera vez tarda varios minutos):

   ```powershell
   & "C:\Program Files\Git\bin\bash.exe" infra/deploy/home-server.sh install tu@email.com
   ```
3. En Windows, evitar que el ordenador se suspenda mientras está enchufado.

## Primera vez

1. Abrir la dirección que indica el script y **registrarse con ese mismo email** (recibe el papel de administración).
2. El correo de verificación está en http://localhost:8026, en el propio ordenador.
3. Activar la verificación en dos pasos (Ajustes › Seguridad) y guardar los códigos de recuperación.
4. Cargar el catálogo: Administración › Puesta en marcha › **Hacer la carga inicial**.

## La app en el móvil

1. Doble clic en `Servidor\Generar app Android`. La compila en GitHub para tu dirección y en unos minutos deja `HobbyCenter.apk` en Descargas.
2. Pasar ese fichero al móvil (cable, Google Drive o un chat), abrirlo y permitir la instalación. Android 8 o posterior, con Tailscale conectado.

Sin Firebase no llegan avisos con la app cerrada; para tenerlos, instalar también la web desde Chrome y activarlos ahí.

## Que los correos lleguen de verdad

Mientras solo entres tú, basta el buzón de http://localhost:8026. Antes de invitar a alguien conviene que cada persona reciba sus correos (verificar la cuenta, cambiar la contraseña):

1. Crear una [contraseña de aplicación](https://myaccount.google.com/apppasswords) en la cuenta de Gmail que los enviará (pide la verificación en dos pasos de Google). Los demás verán esa dirección como remitente.
2. Doble clic en `Servidor\Configurar correo` y escribir ahí el email y esa contraseña. Se guarda solo en `hobbycenter-home\.env`.
3. Comprobarlo: Administración › Puesta en marcha › **Enviar correo de prueba**.

## Avisos en el móvil <a id="avisos-en-el-movil"></a>

Los avisos de la app Android pasan por Firebase, de Google (gratis). Sin él la app funciona igual, pero no avisa.

1. En la [consola de Firebase](https://console.firebase.google.com), **Crear un proyecto** (Google Analytics no hace falta).
2. En el proyecto, añadir una app **Android** con el paquete `app.hobbycenter` y descargar `google-services.json`. Los pasos siguientes del asistente se pueden saltar.
3. Rueda dentada › **Configuración del proyecto** › **Cuentas de servicio** › **Generar nueva clave privada**. Descarga otro `.json`: es una clave, no la compartas.
4. Doble clic en `Servidor\Avisos del movil`. Encuentra los dos ficheros en Descargas, los comprueba, los guarda y genera la app, que queda en Descargas.
5. Pasar `HobbyCenter.apk` al móvil e instalarlo encima del que hay (no se pierde nada), abrirlo y aceptar los avisos.
6. Comprobarlo en la app: Ajustes › Notificaciones › **Enviarme un aviso de prueba**. Esa pantalla dice también qué falta si no llegan.

## Entrar con Google <a id="entrar-con-google"></a>

Los ficheros de Firebase no sirven para esto: hace falta un cliente de OAuth, que se crea en el mismo proyecto (gratis).

1. En [Google Cloud › Google Auth Platform](https://console.cloud.google.com/auth/overview), elegir el proyecto de Firebase y pulsar **Comenzar**: nombre `HobbyCenter`, tu email y público **Usuarios externos**.
2. **Público** › **Publicar la aplicación**. Solo se piden el nombre y el email, así que Google no exige revisarla. Sin publicar, solo entran los usuarios de prueba que se añadan ahí.
3. **Clientes** › **Crear cliente** › **Aplicación web**. En *URIs de redireccionamiento autorizados*, la que enseña `Servidor\Entrar con Google`: `https://<tu dirección>/api/v1/auth/oauth/google/callback`.
4. **Descargar JSON**. Lleva una clave, no lo compartas.
5. En `Servidor\Entrar con Google`, pulsar Intro: lo encuentra en Descargas, comprueba que es el que toca, lo guarda y reinicia.
6. Una cuenta que ya existe se vincula en Ajustes › Cuenta › **Vincular**.

En la app Android se entra en el navegador y se vuelve a la app. Como Google no puede ver tu servidor, Android no abre la app solo: sale un botón **Abrir la app** (ADR-129). No hace falta un APK nuevo.

## Traer listas de otras webs <a id="listas"></a>

Cada persona puede partir de la lista que ya tiene en otra web: **Seguimiento** › **Traer mi lista de otra web**, elegir la web y escribir su nombre de usuario. La lista tiene que ser pública.

| Web | Qué hace falta en el servidor |
|---|---|
| AniList | Nada, con la integración de AniList activa |
| MyAnimeList | Un *Client ID* gratuito: [myanimelist.net/apiconfig](https://myanimelist.net/apiconfig) › *Create ID* (tipo *other*) |
| Letterboxd (cine) | La integración de TMDB activa, para las fichas |
| Trakt (cine y series) | TMDB activa y un *Client ID* gratuito: [trakt.tv/oauth/applications](https://trakt.tv/oauth/applications) › *New application* |

Los *Client ID* se pegan en Administración › Integraciones › **Listas de otras webs** (ADR-135).

## Traer los juegos de Steam <a id="steam"></a>

Una vez, en el servidor:

1. En [steamcommunity.com/dev/apikey](https://steamcommunity.com/dev/apikey), entrar con tu cuenta de Steam y pedir la clave. Es gratis; como nombre de dominio vale tu dirección de HobbyCenter. Steam solo la da a cuentas que hayan gastado al menos 5 $.
2. Administración › Integraciones › **Steam**: pegarla y guardar. Es una clave: no se la mandes a nadie.
3. Comprobar que IGDB está activado en la misma pantalla: es quien reconoce los juegos.

Cada persona, en la suya:

1. En Steam, *Editar perfil* › *Privacidad* › «Detalles de los juegos» en **Público**.
2. En HobbyCenter, menú del avatar › **Steam** › **Vincular con Steam**. Se entra en la web de Steam; HobbyCenter no ve la contraseña.
3. Esperar a que termine (la primera vez, varios minutos si hay muchos juegos) y elegir en qué juegos se apunta el estado. No entran en la colección, que es para lo físico (ADR-243).

Después se actualiza solo cada 6 horas. Lo pendiente pasa a «Jugando» cuando lo juegas y vuelve a pendiente si pasas dos semanas sin abrirlo; se puede quitar en esa misma página (ADR-382).

## Traer todas las cartas de un juego <a id="importar-todo"></a>

Administración › Integraciones › la fuente (por ejemplo, *TCGdex (Pokémon)*) › **Importar todo** (ADR-128). Vale para cualquier hobby. Trae lo que falta y va en segundo plano: se puede detener y, si el ordenador se apaga, al volver a lanzarlo sigue donde estaba.

- Pokémon, unas 20 000 cartas; Yu-Gi-Oh!, unas 15 000; Magic, unas 100 000 impresiones.
- Disco: unos 2 GB por cada 10 000, y otro tanto en las copias de seguridad si van en el mismo disco. Para Magic, mejor un número de los más populares y el resto según se escanea.

## Invitar a otras personas

Hay dos formas. Con cualquiera, conviene tener el correo configurado para que reciban el suyo de verificación.

| | Sin Tailscale (recomendada) | Con Tailscale |
|---|---|---|
| Qué instalan | Nada: el navegador, o tu APK | Tailscale y una cuenta suya |
| Quién llega a la web | Cualquiera con la dirección llega a la pantalla de entrar | Solo los invitados |
| Coste | Gratis, con el ancho de banda limitado por Tailscale | Gratis |

### Sin Tailscale <a id="sin-tailscale"></a>

1. Doble clic en `Servidor\Acceso por internet` y escribir `si`. La primera vez Tailscale enseña un enlace para activar *Funnel* en tu red: abrirlo, aceptar y repetir.
2. Pasar a tus amigos la dirección (`Servidor\Abrir HobbyCenter` la enseña) y, si usan Android, el mismo APK. Se registran y entran. Tu móvil tampoco necesita ya Tailscale.
3. Cuando todos tengan cuenta, cerrar el registro: Administración › Ajustes del sistema › `registration.open`.

La web queda a la vista de internet (ADR-144): dentro solo se ve algo con cuenta, la administración exige la verificación en dos pasos y los intentos de entrar están limitados. Mantenerlo actualizado. Para cerrarlo, la misma orden y `no`.

### Con Tailscale

1. **Antes de la primera invitación**, limitar lo que ven los invitados. En la consola › *Access controls*, la lista `grants` debe quedar así, **sin** la regla que permite todo a todos (`"src": ["*"]`), porque incluye a los invitados:

   ```json
   "grants": [
     // Tus dispositivos
     {"src": ["autogroup:member"], "dst": ["*"], "ip": ["*"]},
     // Invitados: solo la web de HobbyCenter
     {"src": ["autogroup:shared"], "dst": ["*"], "ip": ["443"]}
   ]
   ```
2. En *Machines*, menú del ordenador › **Share** › *Copy invite link*. Un enlace por persona; con *Reusable link*, el mismo sirve para varias, pero también para quien lo reenvíe. No las invites como usuarios de tu red: verían el resto de tus dispositivos.
3. Cada persona crea su cuenta gratuita de Tailscale, instala la app y acepta la invitación.
4. Se registra en tu dirección de HobbyCenter. Su cuenta es **normal**: solo el email de administración tiene otro papel. Sin correo configurado, su enlace de verificación está en http://localhost:8026 y hay que pasárselo.
5. Si usa Android, le vale el mismo APK. En iPhone, desde el navegador.

Cuando estén todas, se puede cerrar el registro (Administración › Ajustes del sistema › `registration.open`).

Para quitar el acceso a alguien: *Machines* › **Share** › *Revoke invite*. Su cuenta de HobbyCenter se suspende en Administración › Usuarios.

## Día a día

La carpeta `Servidor` del proyecto tiene un acceso de doble clic para cada cosa, y `Panel` las reúne en un menú (ver `Servidor\LEEME.txt`). También desde una terminal:

| Qué | Orden (`infra/deploy/home-server.sh …`) |
|---|---|
| Estado, versión, última copia, disco y errores | `status` |
| Parar o arrancar | `stop` · `start` |
| Registro en directo, errores de 24 horas, consumo | `logs` · `errors` · `usage` |
| Copia ahora, recuperar una (pide confirmación) | `backup` · `restore` |
| Guardar las copias en otro disco o en la nube | `backup-dir` |
| Entrar desde internet, sin Tailscale | `public on` · `public off` |
| Correo de verdad | `mail` |
| Avisos en la app Android | `push` |
| Entrar con Google | `google` |
| Actualizar a lo último de `main`, con copia antes | `update` |

**Copias:** automáticas, en `hobbycenter-home\backups` dentro de tu carpeta de usuario. De la base de datos se guardan las de los **3 últimos días** con copia, la más reciente de cada uno; las demás se borran solas. Arrancan con Docker y, si pasa más de un día sin copia, avisan a administración en la web ([ADR-252](../08-registro-decisiones.md#adr-252)). Si hace falta conservar una, moverla a otra carpeta. Si están en el mismo disco que los datos, una avería se lleva las dos cosas: usar `Servidor\Cambiar carpeta de copias` o mover los datos (abajo). Guardar también `hobbycenter-home\.env` en un sitio seguro: sin sus claves no se descifran algunos datos. Contiene secretos, no lo compartas.

**Dónde están los datos:** dentro de Docker, que por defecto los guarda en C. Para llevarlos a otro disco (todo Docker, también otros proyectos):

1. `backup` y después `stop`.
2. Docker Desktop › engranaje › *Resources* › *Disk image location* › **Browse**, elegir una carpeta del otro disco y **Apply & restart** › *Yes, move it*.
3. Cuando Docker vuelva a estar en marcha, `start`. Las importaciones que se cortaron siguen solas al cabo de unos 35 minutos (ADR-136).

Dejar las copias en un disco distinto al de los datos. No mover a mano los ficheros `.vhdx`.

Quién entra y qué se usa dentro de HobbyCenter está en Administración › Resumen.

## Si algo falla

- **No carga en el móvil:** comprobar que Tailscale está conectado en los dos (en el móvil no hace falta con el acceso por internet) y ejecutar `start`.
- **«Docker no responde»:** abrir Docker Desktop y repetir.
- **No arranca:** el script enseña los últimos mensajes de error.
