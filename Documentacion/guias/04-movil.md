# Guía · App móvil (Android)

> Decisión: [ADR-058](../08-registro-decisiones.md#adr-058). Proyecto en `frontend/android` (Capacitor 9, Android 8.0 o posterior; [ADR-117](../08-registro-decisiones.md#adr-117)).

La app es un contenedor nativo que **carga la web desplegada** (`HOBBYCENTER_APP_URL`, por defecto `https://hobbycenter.app`) y añade enlaces, push, cámara y el login con Google en el navegador del sistema. Los cambios de la web llegan a la app al desplegar; solo los cambios nativos (plugins, permisos, icono, `capacitor.config.ts`) exigen publicar una versión nueva.

## Compilar

No hace falta el SDK de Android en local: `.github/workflows/android.yml` genera el **APK de depuración** en cada PR y, a mano con `release` marcado, el **AAB de release** (artefacto `hobbycenter-android`). Para tener el APK: doble clic en `Servidor\Generar app Android` (queda en Descargas) o, en GitHub, Actions › *App Android* › *Run workflow* ([ADR-125](../08-registro-decisiones.md#adr-125)).

En local (con Android Studio 2026.1.4 o posterior, o el SDK 37, y JDK 21):

```bash
cd frontend
HOBBYCENTER_APP_URL=https://staging.hobbycenter.app npm run mobile:sync   # cap sync android
cd android && ./gradlew assembleDebug                                      # app/build/outputs/apk/debug
```

Variables (entorno o `-P` de Gradle): `HOBBYCENTER_APP_URL` (web y dominio de los App Links), `HOBBYCENTER_APP_ID` (por defecto `app.hobbycenter`), `ANDROID_VERSION_CODE` (en CI, el número de ejecución: Google Play exige que suba), `ANDROID_VERSION_NAME`, y para firmar `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

## Probar en local con el emulador

1. Infraestructura, backend y `npm start` como siempre.
2. `HOBBYCENTER_APP_URL=http://10.0.2.2:4200 npm run mobile:sync` (`10.0.2.2` es el ordenador visto desde el emulador; con `http://` se permite el tráfico sin cifrar) y abrir `frontend/android` en Android Studio (`npx cap open android`).
3. Lo que no se puede probar así: App Links (necesitan el dominio con `assetlinks.json`), login con Google (la redirección registrada es la del dominio) y push (necesita Firebase). Todo está cubierto por tests del backend con servidores falsos.

## Icono

`frontend/mobile/assets/icon.svg` (y `icon-foreground.svg` para el icono adaptable) es la fuente. `npm run mobile:icons` regenera los PNG de la PWA, el favicon y todos los recursos de Android (iconos y pantalla de inicio).

## Puesta en marcha (persona responsable)

1. **Firebase** (push): crear un proyecto en la consola de Firebase y añadir una app Android con el paquete `app.hobbycenter`. **Con el servidor en casa**, descargar los dos ficheros y abrir `Servidor\Avisos del movil`: hace lo demás ([guía](07-servidor-en-casa.md#avisos-en-el-movil)). A mano:
   - Descargar `google-services.json` y guardar su contenido como secreto del repositorio `ANDROID_GOOGLE_SERVICES_JSON`. Sin él la app funciona sin push: el complemento `PushSupport` evita registrarlos, porque sin Firebase la app se cerraría ([ADR-120](../08-registro-decisiones.md#adr-120)).
   - En *Configuración del proyecto › Cuentas de servicio*, generar una clave privada (JSON) y ponerla en `FCM_SERVICE_ACCOUNT` del `.env` del servidor (`base64 -w0 fichero.json`). No commitearla.
   - Comprobarlo en la app: *Ajustes › Notificaciones › Enviarme un aviso de prueba*.
2. **Almacén de claves de subida**: `keytool -genkeypair -v -keystore upload.jks -alias hobbycenter -keyalg RSA -keysize 2048 -validity 10000`. Guardarlo a buen recaudo (sin él no se pueden publicar actualizaciones, salvo pidiendo a Google un cambio de clave).
   - Secretos del repositorio: `ANDROID_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` y `ANDROID_KEY_PASSWORD`.
   - Variable del repositorio `HOBBYCENTER_APP_URL` si la web no es `https://hobbycenter.app`.
3. **Google Play Console** (cuenta de desarrollador, pago único): crear la app «HobbyCenter», activar la *firma de apps de Google Play* y subir el primer AAB del CI a la pista de pruebas internas.
   - Ficha: descripción, capturas, icono de 512 px (`frontend/public/icons/icon-512x512.png`), gráfico destacado, política de privacidad (`https://<dominio>/legal/privacy`), clasificación de contenido y formulario de seguridad de los datos (cuenta, email, fotos que sube el usuario, identificador del dispositivo para avisos).
4. **App Links**: en Play Console › *Integridad de la app* copiar la huella SHA-256 del certificado de firma de apps y la de la clave de subida, y ponerlas en `ANDROID_CERT_SHA256` del servidor (separadas por comas). Comprobar `https://<dominio>/.well-known/assetlinks.json`.
5. **Google OAuth**: no hace falta otro cliente; la app usa el mismo cliente web en el navegador del sistema. **Con el servidor en casa**, `Servidor\Entrar con Google` ([guía](07-servidor-en-casa.md#entrar-con-google)).
6. Probar en un móvil desde la pista interna: entrar (también con Google), recibir un aviso, abrir un enlace de HobbyCenter desde otra app, subir una foto con la cámara y comprobar que las barras del sistema no tapan nada. Después, pasar a producción.

## Cómo funciona

| Pieza | Dónde |
|---|---|
| Arranque nativo (enlaces, botón atrás, push) | `src/app/core/native/native-app.ts` (solo se carga dentro de la app) |
| Cámara en las fotos | directiva `hcNativePhoto` (`src/app/shared/native-photo.ts`) |
| Login con Google | `shared/google-button.ts` abre el navegador del sistema con `client=app`; vuelta en `pages/auth/app-callback.ts`; si Android no pudo verificar el dominio, su botón «Abrir la app» usa una URL `intent:` (ADR-129) |
| Envío push | backend `notification/internal/FcmSender.java` (canal `MOBILE_PUSH`) |
| Ubicación («Tiendas cerca de mí») | permisos en `AndroidManifest.xml`; la pide el WebView al pulsar el botón ([ADR-123](../08-registro-decisiones.md#adr-123)) |
| Red local (la cámara en el ordenador) | `ACCESS_LOCAL_NETWORK` en `AndroidManifest.xml`: desde Android 17 el WebView no llega a otro aparato de la misma wifi sin él. Lo pide `shared/scan/local-network.ts` ([ADR-368](../08-registro-decisiones.md#adr-368)) |
| Permisos, guardar ficheros y compartir | `AppToolsPlugin.java`, `core/native/app-tools.ts`, `shared/files.ts` y `/settings/app` ([ADR-126](../08-registro-decisiones.md#adr-126)) |
| App Links | `AndroidManifest.xml` (host del `HOBBYCENTER_APP_URL`) y `/.well-known/assetlinks.json` del backend |

## Si la app dice que no llega al servidor

La pantalla distingue entre no tener red, que el servidor no conteste y que esté arrancando ([ADR-143](../08-registro-decisiones.md#adr-143)). Con el servidor en casa, casi siempre es **Tailscale apagado en el móvil**: abrir su app y activarla. HobbyCenter entra sola al volver.

La página es `frontend/mobile/www/offline.html`; al sincronizar, `scripts/offline-server.mjs` le pone la dirección del servidor. Un cambio en ella necesita una APK nueva (`home-server.sh app`). Prueba: `e2e/offline.spec.ts`.
