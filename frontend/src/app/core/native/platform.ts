/**
 * ¿Se ejecuta dentro de la app nativa (Capacitor) y no en un navegador? El puente nativo
 * inyecta {@code window.Capacitor} antes de cargar la web; mirarlo así evita meter
 * {@code @capacitor/core} en el bundle inicial de la web (los plugins se cargan bajo demanda).
 */
export function isNativeApp(): boolean {
  const capacitor = (globalThis as { Capacitor?: { isNativePlatform?: () => boolean } }).Capacitor;
  return capacitor?.isNativePlatform?.() === true;
}
