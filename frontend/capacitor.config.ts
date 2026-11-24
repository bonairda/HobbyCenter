import type { CapacitorConfig } from '@capacitor/cli';

/**
 * App Android de HobbyCenter (Fase 16, ADR-058). La app carga la web desplegada
 * (HOBBYCENTER_APP_URL, por defecto la de producción) en un WebView con los plugins nativos;
 * así cada despliegue de la web llega a la app sin pasar por Google Play. Sin conexión se
 * muestra la página incluida en mobile/www/offline.html.
 *
 * Variables al sincronizar (`npx cap sync android`): HOBBYCENTER_APP_URL y HOBBYCENTER_APP_ID.
 */
const url = process.env['HOBBYCENTER_APP_URL'] ?? 'https://hobbycenter.app';

const config: CapacitorConfig = {
  appId: process.env['HOBBYCENTER_APP_ID'] ?? 'app.hobbycenter',
  appName: 'HobbyCenter',
  webDir: 'mobile/www',
  server: {
    url,
    androidScheme: 'https',
    errorPath: 'offline.html',
    // Desarrollo contra un backend local por http (p.ej. http://10.0.2.2:4200 en el emulador)
    cleartext: url.startsWith('http://'),
  },
  android: {
    // Contenido mixto nunca: la web siempre va por https en staging y producción
    allowMixedContent: false,
  },
  plugins: {
    PushNotifications: {
      presentationOptions: ['badge', 'sound', 'alert'],
    },
  },
};

export default config;
