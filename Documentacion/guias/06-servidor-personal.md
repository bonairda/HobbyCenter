# Guía · Servidor personal (uso diario desde el móvil)

> Decisión: [ADR-118](../08-registro-decisiones.md#adr-118). ¿Sin pagar nada? [Tu ordenador como servidor](07-servidor-en-casa.md). Para staging o producción con todos los servicios, la [guía de despliegue](03-despliegue.md).

Un VPS solo para ti, con HTTPS, y la app Android apuntando a él. Los ficheros y el correo se quedan dentro del servidor, así que la única cuenta nueva es la del proveedor.

## Montarlo

En PowerShell, desde la carpeta del proyecto:

1. Ver la clave que te pedirá el proveedor:

   ```powershell
   & "C:\Program Files\Git\bin\bash.exe" infra/deploy/personal-server.sh
   ```
2. Crear el servidor en [Hetzner Cloud](https://console.hetzner.cloud) (cuenta y pago, a cargo de la persona responsable):
   - Ubuntu 24.04, **arquitectura x86** (las imágenes no valen para Arm), 2 vCPU y 4 GB de memoria.
   - En *SSH keys*, pegar la clave del paso 1.
   - Con IPv4 pública y con **Backups** activado.
3. Montarlo todo, con la IP del servidor y tu email:

   ```powershell
   & "C:\Program Files\Git\bin\bash.exe" infra/deploy/personal-server.sh 1.2.3.4 tu@email.com
   ```

   Con dominio propio: crear antes su registro `A` hacia la IP y añadirlo como tercer dato.

Tarda unos 10 minutos. Si algo falla a medias, se puede repetir: conserva las claves y los datos.

## Primera vez

1. Abrir la web que indica el script y **registrarse con ese mismo email** (recibe el papel de administración).
2. El correo de verificación está en el buzón del servidor. Dejar esto abierto en una terminal y entrar en http://localhost:8026:

   ```powershell
   ssh -i $HOME\.ssh\hobbycenter_admin -N -L 8026:localhost:8025 root@1.2.3.4
   ```
3. Activar la verificación en dos pasos (Ajustes › Seguridad) y guardar los códigos de recuperación.
4. **Cerrar el registro**: Administración › Ajustes del sistema › `registration.open`. Hasta entonces cualquiera que conozca la dirección puede crear una cuenta.
5. Cargar el catálogo: Administración › Puesta en marcha › **Hacer la carga inicial**.

## La app en el móvil

1. En GitHub › Actions › *App Android* › *Run workflow*; al terminar, descargar el artefacto `hobbycenter-android` y descomprimirlo.
2. Pasar `app-debug.apk` al móvil, abrirlo y permitir la instalación desde esa aplicación. Android 8 o posterior.

La app carga la web del servidor: se actualiza sola. Solo hay que reinstalarla si cambia algo nativo. Sin Firebase no llegan avisos con la app cerrada; para tenerlos, instalar la web desde Chrome (menú › *Añadir a pantalla de inicio*) y activar los avisos, o configurar Firebase ([guía móvil](04-movil.md)).

## Día a día

| Qué | Cómo |
|---|---|
| Actualizar | Fusionar en `main` y lanzar Actions › *Deploy* (ADR-153) |
| Ver errores | `ssh -i $HOME\.ssh\hobbycenter_admin root@<IP>` y `cd /opt/hobbycenter && docker compose logs --tail 200 backend` |
| Copias | Base de datos, cada noche en `/opt/hobbycenter/backups` (14 días). Ficheros e imágenes, en los *Backups* de Hetzner |
| Cambiar los ficheros de `infra/deploy` | Repetir el script |
| Dejar de usarlo | Borrar el servidor en Hetzner y la variable `STAGING_HOST` en GitHub |
