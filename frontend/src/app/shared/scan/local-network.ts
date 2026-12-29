import { isNativeApp } from '../../core/native/platform';

/**
 * Si este dispositivo puede hablar con otro de la misma wifi (ADR-368). Android 17 lo bloquea hasta que se
 * permite, también dentro de la app. {@code old}: la app instalada es anterior y no lo sabe pedir.
 */
export type LocalNetwork = 'granted' | 'denied' | 'old';

let asked = false;

/** Lo pide, una vez hasta volver a abrir la app. En un navegador es cosa suya. */
export async function allowLocalNetwork(): Promise<LocalNetwork> {
  if (!isNativeApp()) return 'granted';
  try {
    const { AppTools } = await import('../../core/native/app-tools');
    let { network } = await AppTools.permissions();
    if (network === 'prompt' && !asked) {
      asked = true;
      await AppTools.requestPermissions({ permissions: ['network'] }).catch(() => undefined);
      network = (await AppTools.permissions()).network;
    }
    if (!network) return 'old';
    return network === 'granted' ? 'granted' : 'denied';
  } catch {
    return 'old';
  }
}
