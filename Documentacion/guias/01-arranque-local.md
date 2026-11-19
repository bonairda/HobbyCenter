# Guía · Levantar HobbyCenter en local

Paso a paso para tener la app funcionando en tu máquina (Windows; los comandos sirven igual en macOS/Linux).

## 1. Requisitos (una sola vez)

| Herramienta | Versión | Comprobar | Instalar (Windows) |
|---|---|---|---|
| JDK | 21 (Temurin) | `java -version` | `winget install EclipseAdoptium.Temurin.21.JDK` |
| Node.js | **24 LTS** (Angular 22 no funciona con Node 22.14) | `node -v` | `nvm install 24.22.3` y `nvm use 24.22.3` |
| Docker Desktop | reciente | `docker info` | docker.com |
| Git | reciente | `git --version` | `winget install Git.Git` |
| GitHub CLI (opcional, para PRs) | reciente | `gh auth status` | `winget install GitHub.cli` y `gh auth login` |

> Si usas **nvm-windows**, la versión activa es global: tras `nvm use 24.22.3` abre una terminal nueva.

## 2. Clonar

```bash
git clone https://github.com/bonairda/HobbyCenter.git
```

```bash
cd HobbyCenter
```

## 3. Arrancar la infraestructura (PostgreSQL, S3 local, Mailpit)

Abre **Docker Desktop** y espera a que diga que está en marcha. Después:

```bash
docker compose -f infra/docker-compose.yml up -d
```

Comprueba que los tres servicios están arriba:

```bash
docker compose -f infra/docker-compose.yml ps
```

| Servicio | Para qué | URL |
|---|---|---|
| postgres | Base de datos `hobbycenter` (usuario y contraseña `hobbycenter`) | `localhost:5432` |
| s3 (SeaweedFS) | Imágenes de los items (el bucket `hobbycenter` se crea solo) | http://localhost:8333 |
| mailpit | Bandeja de los emails que envía la app | http://localhost:8025 |

## 4. Arrancar el backend

En una terminal (Git Bash o similar):

```bash
cd backend && BOOTSTRAP_ADMIN_EMAILS=admin@hobbycenter.local ./mvnw spring-boot:run
```

En PowerShell:

```bash
cd backend; $env:BOOTSTRAP_ADMIN_EMAILS="admin@hobbycenter.local"; .\mvnw.cmd spring-boot:run
```

- La primera vez descarga dependencias (unos minutos).
- Flyway crea las tablas automáticamente al arrancar.
- Está listo cuando responde: http://localhost:8080/actuator/health → `{"status":"UP"}`.
- Documentación de la API: http://localhost:8080/swagger-ui.html

`BOOTSTRAP_ADMIN_EMAILS` hace que esa cuenta reciba el rol SUPER_ADMIN al verificar su email (ADR-026).

## 5. Arrancar el frontend

En otra terminal:

```bash
cd frontend && npm install && npm start
```

Abre http://localhost:4200. Las llamadas a `/api` se redirigen al backend (`proxy.conf.json`).

## 6. Primer uso

1. Ve a **Crear cuenta** y regístrate con `admin@hobbycenter.local` (las cuentas de prueba están en [`infra/local-test-accounts.md`](../../infra/local-test-accounts.md)).
2. Abre Mailpit (http://localhost:8025), abre el email «Confirma tu cuenta» y pulsa **Confirmar email**.
3. Inicia sesión. Tendrás el menú **Administración** (avatar → Administración).
4. Para ver la app como usuario normal, registra otra cuenta (p.ej. `ana@hobbycenter.local`).

### Probar la configuración (Fase 3)

1. Administración → **Hobbies** → *Nuevo hobby* (slug `juegos-de-mesa`, nombre).
2. Pestaña **Tipos de contenido** → *Nuevo tipo* (código `GAME`) → **Schema** → *Nuevo borrador* → añade atributos → *Guardar* → *Publicar v1*.
3. Vuelve al hobby → **Activar**.
4. El hobby aparece en **Explorar**, en el menú lateral y en `/h/juegos-de-mesa`.

### Probar el catálogo (Fase 4)

1. Con una cuenta normal, entra en el hobby → **Proponer item** (o `/h/<hobby>/items/new`): rellena título, atributos y, si quieres, portada. Queda **Pendiente de revisión** (solo lo ves tú y moderación; lo tienes en avatar → **Mis propuestas**).
2. Con el admin: Administración → **Revisión de items** → *Publicar* (o *Rechazar* con motivo, o *Fusionar con…* un duplicado).
3. El item aparece en **Catálogo** (`/h/<hobby>/catalog`), en la búsqueda global y en las sugerencias del buscador de la barra superior. Para tener filtros, marca atributos como *filtrable* en el schema y publica la versión.

### Probar la colección (Fase 5)

1. Como admin, en el hobby → pestaña **Módulos**, activa Colección, Wishlist, Seguimiento y Listas; marca el tipo de contenido como *con seguimiento* si quieres el tablero. (Opcional: estados propios en la config de Seguimiento, `{"states": [{"code": "PLAYING", "label": {"es": "Jugando"}}]}`.)
2. Con una cuenta normal: **Inicio → Empezar** (onboarding) o **Seguir** en el hobby.
3. En la ficha de un item publicado: *Añadir a mi colección*, *Lo quiero*, estado de seguimiento y *Listas*.
4. Revisa **Mi colección**, **Wishlist** y **Seguimiento** en el menú del hobby, **Mis listas** en el avatar y tu perfil público `/u/<usuario>`.
5. *Reportar* en una ficha → como admin, **Administración → Reportes**.

## 7. Parar

- Backend y frontend: `Ctrl+C` en sus terminales.
- Infraestructura (conserva los datos):

```bash
docker compose -f infra/docker-compose.yml stop
```

## 8. Problemas frecuentes

| Síntoma | Causa / solución |
|---|---|
| `failed to connect to the docker API` | Docker Desktop no está arrancado. Ábrelo y espera. |
| `ng` falla con un error de versión de Node | Estás en Node 22.14: `nvm use 24.22.3` y abre una terminal nueva. |
| `Port 8080 was already in use` | Hay otro backend arrancado. En PowerShell: `Get-NetTCPConnection -LocalPort 8080` y cierra ese proceso. |
| `.\mvnw.cmd` da «La sintaxis del comando no es correcta» | Usa `./mvnw` desde Git Bash, o comprueba que `JAVA_HOME` apunta al JDK 21. |
| El login dice «Confirma tu email» | Abre Mailpit y pulsa el enlace del email (caduca en 24 h; desde el login puedes reenviarlo). |
| No veo el menú de Administración | La cuenta no es admin: arranca el backend con `BOOTSTRAP_ADMIN_EMAILS=<tu email>` y vuelve a iniciar sesión. |
| «Demasiados intentos» al iniciar sesión | Límite de 10 intentos/minuto por IP: espera un minuto. |
| Quiero empezar con la base de datos vacía | `docker compose -f infra/docker-compose.yml down -v` (**borra todos los datos locales**) y vuelve al paso 3. |
| El frontend no ve un endpoint nuevo del backend | Regenera el cliente con el backend arrancado: `cd frontend && npm run api:generate`. |
