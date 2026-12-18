# Guía de despliegue (staging y producción)

> Decisiones: [ADR-041](../08-registro-decisiones.md#adr-041) (VPS Hetzner + Docker Compose + Caddy) y [ADR-042](../08-registro-decisiones.md#adr-042) (Cloudflare R2).

> ¿Solo para ti y con lo mínimo? [Servidor personal](06-servidor-personal.md): un VPS y un script, sin dominio, R2 ni Resend.

## Arquitectura

```
Internet ──HTTPS──► Caddy (imagen web: SPA + proxy /api)  ──►  backend (Spring Boot, perfil prod)
                                                                  │            │
                                                             PostgreSQL 16   Cloudflare R2 (S3)
                                                             (volumen local)  ficheros y copias
```

- **Un VPS** por entorno (staging primero; producción igual con otro `.env`). Todo corre con `infra/deploy/docker-compose.yml`.
- **Caddy** permite la cámara solo a la propia web (`Permissions-Policy: camera=(self)`, para escanear, ADR-059) y sirve el frontend compilado, hace de proxy inverso de `/api/*` y `/actuator/health*` hacia el backend, y obtiene el certificado TLS de Let's Encrypt solo con que el DNS apunte al servidor. El resto de `/actuator` no se expone.
- **Imágenes** `ghcr.io/<owner>/hobbycenter-backend` y `hobbycenter-web`, construidas por el workflow [`deploy.yml`](../../.github/workflows/deploy.yml) a mano (Actions › *Deploy* › *Run workflow*; [ADR-153](../08-registro-decisiones.md#adr-153)).
- **Ficheros** de usuarios e imágenes importadas en un bucket de R2; **copias de PostgreSQL** diarias con [`backup.sh`](../../infra/deploy/backup.sh) a otro bucket de R2.

## Puesta en marcha (una vez por entorno)

Estos pasos crean cuentas y recursos de pago: los hace la persona responsable del proyecto.

1. **Dominio**: comprar el dominio de HobbyCenter. Crear el registro `A` (y `AAAA`) de `staging.<dominio>` apuntando a la IP del VPS.
2. **Servidor**: crear en Hetzner Cloud un VPS (p.ej. CX22/CPX21: 2 vCPU, 4 GB, Ubuntu 24.04) con una clave SSH.
   - Instalar Docker: `curl -fsSL https://get.docker.com | sh`.
   - Crear el usuario `deploy` en el grupo `docker` y la carpeta `/opt/hobbycenter` (propiedad de `deploy`).
   - Cortafuegos (Hetzner Firewall o `ufw`): abrir solo 22, 80 y 443 (TCP) y 443 (UDP).
3. **Cloudflare R2**: crear los buckets `hobbycenter-staging` (ficheros) y `hobbycenter-backups`, y un token de API (S3) para cada uno con permiso de lectura y escritura solo sobre su bucket. Anotar el *Account ID* (endpoint `https://<account-id>.r2.cloudflarestorage.com`).
4. **Resend**: verificar el dominio (registros SPF, DKIM y DMARC) y crear una API key de envío.
5. **Web Push**: generar un par de claves VAPID una vez (por ejemplo con `npx web-push generate-vapid-keys`, que da ambas en Base64url) y ponerlas en `VAPID_PUBLIC_KEY` / `VAPID_PRIVATE_KEY`. No cambiarlas después: las suscripciones de los navegadores dejarían de valer.
6. **Google** (opcional): en Google Cloud Console crear un cliente OAuth de tipo «Aplicación web» con la URI de redirección `https://<SITE_ADDRESS>/api/v1/auth/oauth/google/callback` y poner `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`. Sin ellas el botón «Continuar con Google» no aparece.
7. **Stripe** (pagos de Premium, [ADR-052](../08-registro-decisiones.md#adr-052)); primero en modo de pruebas:
   - Crear el producto «HobbyCenter Premium» con dos precios recurrentes: 4,99 € al mes y 49,99 € al año, **IVA incluido** (*tax behavior: inclusive*). Anotar los ids `price_…` en `STRIPE_PRICE_MONTHLY` / `STRIPE_PRICE_YEARLY`.
   - Activar **Stripe Tax** (registro de IVA en España y ventanilla única de la UE si se vende a otros países).
   - Configurar el **Customer Portal**: permitir cambiar el método de pago, cambiar entre los dos precios, ver facturas y cancelar al final del periodo.
   - Crear el **webhook** a `https://<SITE_ADDRESS>/api/v1/webhooks/billing` con los eventos `checkout.session.completed` y `customer.subscription.created`, `.updated`, `.deleted`, `.paused`, `.resumed` y `.trial_will_end`; anotar el secreto `whsec_…` en `STRIPE_WEBHOOK_SECRET`.
   - La clave secreta (`sk_test_…`, y en producción `sk_live_…` o una *restricted key*) va en `STRIPE_SECRET_KEY`. Sin ella, Premium aparece como no disponible.
   - Probar con la tarjeta `4242 4242 4242 4242`. En local se puede usar la CLI: `stripe listen --forward-to localhost:8080/api/v1/webhooks/billing`.
8. **App móvil** (opcional, [guía móvil](04-movil.md)): `FCM_SERVICE_ACCOUNT` (cuenta de servicio de Firebase, JSON en Base64) para el push en móviles; `ANDROID_CERT_SHA256` (huellas de la clave de subida y de firma de Google Play, separadas por comas) para que los enlaces abran la app. `ANDROID_PACKAGE` solo si se cambia el id de la app.
9. **IA** (opcional, solo para Premium, [ADR-061](../08-registro-decisiones.md#adr-061)): crear una clave de API en la consola de Anthropic (con un límite de gasto en la propia consola) e introducirla en `/admin/ai`, con «Probar conexión». El modelo por defecto es `claude-haiku-5-5`; para otro proveedor basta con elegir «Compatible con OpenAI», su URL, modelo y clave. Revisar el presupuesto mensual y nombrar al proveedor en la política de privacidad antes de activarlo.
10. **IGDB**: registrar una aplicación en [dev.twitch.tv](https://dev.twitch.tv/console) (tipo *Confidential*) y anotar el *Client ID* y el *Client Secret*. Se introducen después en `/admin/integrations`, no en el `.env`.
11. **Ficheros en el servidor**: copiar `infra/deploy/docker-compose.yml`, `infra/deploy/backup.sh` y `infra/deploy/.env.example` a `/opt/hobbycenter`, renombrar este último a `.env` y rellenarlo:
   - `openssl rand -base64 48` para `JWT_SECRET` y `openssl rand -base64 32` para `INTEGRATION_ENCRYPTION_KEY`. **No cambiar la clave de cifrado** después: con otra clave, las credenciales guardadas dejan de poder descifrarse y hay que volver a introducirlas.
   - Opcional: `AUTH_RATE_LIMIT_PER_MINUTE` (intentos de inicio de sesión y altas por IP y minuto; por defecto 10). En producción no hace falta subirlo.
   - `BOOTSTRAP_ADMIN_EMAILS` con el email de la primera cuenta de administración.
12. **GHCR**: los paquetes son privados. En staging el workflow ya da acceso al servidor con un token temporal ([ADR-118](../08-registro-decisiones.md#adr-118)); para producción, o para descargar imágenes a mano, `docker login ghcr.io` con un token de GitHub con permiso `read:packages`.
13. **GitHub**: en *Settings → Environments* crear `staging`, con la variable `STAGING_HOST` (IP o nombre del VPS), opcionalmente `STAGING_USER` (por defecto `deploy`) y el secreto `STAGING_SSH_KEY` (clave privada de un par cuya pública esté en `~deploy/.ssh/authorized_keys`).
14. **Primer arranque**: lanzar el workflow *Deploy* a mano (o fusionar en `main`). Comprobar `https://staging.<dominio>/actuator/health`.
15. **Copias**: `chmod +x backup.sh` y añadir al `crontab` de `deploy`:
    `15 3 * * * cd /opt/hobbycenter && ./backup.sh >> backups/backup.log 2>&1`.

## Tras el primer arranque

1. Registrar la cuenta del email de `BOOTSTRAP_ADMIN_EMAILS` (recibe el rol de administración) y activar la verificación en dos pasos (Ajustes › Seguridad).
2. Abrir **Administración › Puesta en marcha** (`/admin/setup`, [ADR-110](../08-registro-decisiones.md#adr-110)):
   - pulsar **Hacer la carga inicial**: activa las fuentes que no piden clave e importa lo más popular de cada una (200 por fuente por defecto), en segundo plano;
   - para IGDB, TMDB y Rebrickable, poner su clave en `/admin/integrations` y volver a pulsar la carga;
   - revisar **Lo que falta** (correo real, avisos, Google, pagos, IA): cada punto lleva a donde se arregla;
   - pulsar **Enviar correo de prueba** y comprobar que llega (si no, la pantalla muestra el error del servidor de correo).
3. Revisar los textos legales (`/legal/terms`, `/legal/privacy`) antes de invitar a la beta.
4. Para una beta cerrada: desactivar `registration.open` en *Ajustes del sistema* y crear las cuentas o reabrir el registro solo durante las invitaciones.

## Operación

| Tarea | Cómo |
|---|---|
| Desplegar | Lanzar a mano el workflow *Deploy*; fija `IMAGE_TAG` al commit desplegado |
| Volver a una versión anterior | En el servidor, `IMAGE_TAG=<sha>` en `.env` y `docker compose up -d` (las migraciones de Flyway no se deshacen: revisar antes) |
| Logs | `docker compose logs -f backend` (rotación de 5×20 MB) |
| Restaurar una copia | `gunzip -c backups/<fichero>.sql.gz \| docker compose exec -T postgres psql -U hobbycenter -d hobbycenter` |
| Actualizar el sistema | `apt upgrade` y reiniciar; los contenedores tienen `restart: unless-stopped` |

## Producción

Igual que staging con su propio VPS, su `.env` (otro bucket de R2, `SITE_ADDRESS` del dominio principal) y un environment `production` en GitHub **con revisores obligatorios** (Settings › Environments › production › Required reviewers).

1. Variables del repositorio: `PRODUCTION_HOST` (y `PRODUCTION_USER` si no es `deploy`); secreto `PRODUCTION_SSH_KEY`.
2. Para desplegar: Actions › *Deploy* › *Run workflow* con `target = production`. Construye las imágenes, despliega en staging y, tras la aprobación del environment, hace una copia (`pg_dump` en `backups/pre-deploy-*.dump`) y actualiza producción al mismo commit.
3. Volver atrás: como en staging (`IMAGE_TAG=<sha>`), restaurando la copia previa si una migración lo exige.

**Varias instancias** ([ADR-054](../08-registro-decisiones.md#adr-054)): el backend se puede ejecutar en más de una instancia sin cambios (candados, límites y avisos van por PostgreSQL); basta con añadir réplicas del servicio `backend` y repartirlas en Caddy (`reverse_proxy backend-1:8080 backend-2:8080`).

## Verificación en dos pasos (Fase 24)

- `INTEGRATION_ENCRYPTION_KEY` es **obligatoria** en producción: además de las credenciales de integraciones, cifra los secretos de la verificación en dos pasos (sin ella, nadie puede activarla y el equipo no podrá entrar en el panel).
- `MFA_REQUIRED` no se define en producción (vale `true`): el panel y la gestión de tiendas exigen la verificación en dos pasos ([ADR-093](../08-registro-decisiones.md#adr-093)). Solo los E2E y el desarrollo local la ponen a `false`.
- Antes de desplegar la Fase 24, cada persona del equipo debe tener a mano el móvil con una app de códigos: la primera vez que entre en el panel se le pedirá activarla.

## Política de contenido y fuentes (ADR-112)

- Caddy envía una CSP estricta (ver `frontend/Caddyfile`). Si se añade un recurso de otro dominio que no sea una imagen o una conexión https (un script, un marco, una hoja de estilos), hay que añadirlo ahí. El E2E del CI prueba la build de producción con esa política y falla si algo queda bloqueado.
- Las fuentes y los iconos se sirven desde la propia app: no hace falta permitir Google Fonts.
- Proveedor de IA propio en la red interna (p. ej., un modelo en el mismo servidor): `AI_ALLOW_PRIVATE_ADDRESSES=true` en `.env`. Sin ello, la URL del proveedor debe ser https y pública.
