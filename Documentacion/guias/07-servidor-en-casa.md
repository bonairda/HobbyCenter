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

1. Compilarla para tu dirección (unos 10 minutos en GitHub):

   ```powershell
   & "C:\Program Files\Git\bin\bash.exe" infra/deploy/home-server.sh app
   ```
2. En GitHub › Actions › ese *CI*, descargar el artefacto `hobbycenter-android` y descomprimirlo.
3. Pasar `app-debug.apk` al móvil, abrirlo y permitir la instalación. Android 8 o posterior, con Tailscale conectado.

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
4. Doble clic en `Servidor\Avisos del movil`. Encuentra los dos ficheros en Descargas, los comprueba, los guarda y compila la app en GitHub.
5. A los 10 minutos, en GitHub › Actions › último **CI** › artefacto `hobbycenter-android`: instalar el APK encima del que hay (no se pierde nada), abrirlo y aceptar los avisos.
6. Comprobarlo en la app: Ajustes › Notificaciones › **Enviarme un aviso de prueba**. Esa pantalla dice también qué falta si no llegan.

## Invitar a otras personas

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
| Correo de verdad | `mail` |
| Avisos en la app Android | `push` |
| Actualizar a lo último de `main`, con copia antes | `update` |

**Copias:** automáticas, en `hobbycenter-home\backups` dentro de tu carpeta de usuario. Están en el mismo disco: para no perderlo todo si se estropea, usar `Servidor\Cambiar carpeta de copias`. Guardar también `hobbycenter-home\.env` en un sitio seguro: sin sus claves no se descifran algunos datos. Contiene secretos, no lo compartas.

Quién entra y qué se usa dentro de HobbyCenter está en Administración › Resumen.

## Si algo falla

- **No carga en el móvil:** comprobar que Tailscale está conectado en los dos y ejecutar `start`.
- **«Docker no responde»:** abrir Docker Desktop y repetir.
- **No arranca:** el script enseña los últimos mensajes de error.
