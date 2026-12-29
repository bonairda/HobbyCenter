import { isNativeApp } from '../../core/native/platform';

/**
 * Permiso de la cámara (ADR-151). {@code prompt}: se puede pedir (otra vez); {@code settings}: la app
 * solo lo cambia en los ajustes de Android; {@code browser}: hay que permitirlo en el navegador.
 */
export type CameraPermission = 'granted' | 'prompt' | 'settings' | 'browser';

export async function cameraPermission(): Promise<CameraPermission> {
  if (isNativeApp()) {
    try {
      const { AppTools } = await import('../../core/native/app-tools');
      const { camera } = await AppTools.permissions();
      return camera === 'denied' ? 'settings' : camera;
    } catch {
      // Un APK anterior no lo sabe decir: se mira como en un navegador
    }
  }
  try {
    const { state } = await navigator.permissions.query({ name: 'camera' as PermissionName });
    return state === 'denied' ? 'browser' : state;
  } catch {
    return 'prompt';
  }
}

/** Lo pide, si la app puede; en un navegador lo pregunta él mismo al abrir la cámara. */
export async function requestCamera(): Promise<CameraPermission> {
  const state = await cameraPermission();
  if (state !== 'prompt' || !isNativeApp()) return state;
  try {
    const { AppTools } = await import('../../core/native/app-tools');
    await AppTools.requestPermissions({ permissions: ['camera'] });
  } catch {
    // Denegado: lo dice el estado
  }
  return cameraPermission();
}

/** Los ajustes de Android de la app, donde se vuelve a permitir. */
export async function openCameraSettings(): Promise<void> {
  const { AppTools } = await import('../../core/native/app-tools');
  await AppTools.openSettings({ notifications: false });
}

const BEST: MediaTrackConstraints = {
  facingMode: { ideal: 'environment' },
  // El pie de una carta es letra de 1 mm: cuanta más resolución, mejor
  width: { ideal: 2560 },
  height: { ideal: 1440 },
  frameRate: { ideal: 30 },
};

/** La cámara de atrás; si no admite esa resolución o está ocupada un momento, lo que dé. */
export async function openCamera(): Promise<MediaStream> {
  try {
    return await navigator.mediaDevices.getUserMedia({ video: BEST, audio: false });
  } catch (e) {
    if (isDenied(e)) throw e;
    await new Promise((r) => setTimeout(r, 400));
    return navigator.mediaDevices.getUserMedia({
      video: { facingMode: { ideal: 'environment' } },
      audio: false,
    });
  }
}

export function isDenied(e: unknown): boolean {
  return e instanceof DOMException && (e.name === 'NotAllowedError' || e.name === 'SecurityError');
}
