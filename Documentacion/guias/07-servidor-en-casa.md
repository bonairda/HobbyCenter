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

## Invitar a otra persona

1. **Antes de la primera invitación**, limitar lo que ven los invitados. En la consola › *Access controls*, la lista `grants` debe quedar así, **sin** la regla que permite todo a todos (`"src": ["*"]`), porque incluye a los invitados:

   ```json
   "grants": [
     // Tus dispositivos
     {"src": ["autogroup:member"], "dst": ["*"], "ip": ["*"]},
     // Invitados: solo la web de HobbyCenter
     {"src": ["autogroup:shared"], "dst": ["*"], "ip": ["443"]}
   ]
   ```
2. En *Machines*, menú del ordenador › **Share** › *Copy invite link*, y mandarle el enlace.
3. Esa persona crea su cuenta gratuita de Tailscale, instala la app y acepta la invitación.
4. Se registra en tu dirección de HobbyCenter. El correo de verificación queda en http://localhost:8026: **pásale tú el enlace**. Igual si olvida la contraseña.
5. Si usa Android, le vale el mismo APK. En iPhone, desde el navegador.

Para quitarle el acceso: *Machines* › **Share** › *Revoke invite*. Su cuenta de HobbyCenter se suspende en Administración › Usuarios.

## Día a día

| Qué | Orden (`infra/deploy/home-server.sh …`) |
|---|---|
| Actualizar a lo último de `main`, con copia antes | `update` |
| Ver si funciona y las últimas copias | `status` |
| Parar o arrancar | `stop` · `start` |
| Copia ahora mismo | `backup` |
| Recuperar una copia (pide confirmación) | `restore <copia.sql.gz>` |

**Copias:** en `hobbycenter-home\backups`, dentro de tu carpeta de usuario. Están en el mismo disco: para no perderlo todo si se estropea, cambiar `BACKUP_DIR` en `hobbycenter-home\.env` a otro disco o a una carpeta sincronizada con la nube y ejecutar `start`. Guardar también ese `.env` en un sitio seguro: sin sus claves no se descifran algunos datos. Contiene secretos, no lo compartas.

## Si algo falla

- **No carga en el móvil:** comprobar que Tailscale está conectado en los dos y ejecutar `start`.
- **«Docker no responde»:** abrir Docker Desktop y repetir.
- **No arranca:** el script enseña los últimos mensajes de error.
