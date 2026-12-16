import { isNativeApp } from '../core/native/platform';

/**
 * Da un fichero a la persona: en el navegador se descarga; en la app Android, que no descarga lo que
 * genera la web, se pregunta dónde guardarlo (ADR-126). Con un APK anterior se intenta lo primero.
 */
export async function saveFile(blob: Blob, name: string): Promise<void> {
  if (isNativeApp()) {
    try {
      const { AppTools } = await import('../core/native/app-tools');
      await AppTools.saveFile({
        name,
        type: blob.type.split(';')[0] || 'application/octet-stream',
        data: await base64(blob),
      });
      return;
    } catch {
      // APK sin el complemento
    }
  }
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  a.click();
  URL.revokeObjectURL(url);
}

/** Abre el menú de compartir; {@code false} si no lo hay y toca copiar el enlace. */
export async function shareLink(title: string, url: string): Promise<boolean> {
  if (isNativeApp()) {
    try {
      const { AppTools } = await import('../core/native/app-tools');
      await AppTools.share({ title, url });
      return true;
    } catch {
      return false;
    }
  }
  if (!navigator.share) return false;
  // Cancelar también rechaza: no es un fallo
  await navigator.share({ title, url }).catch(() => undefined);
  return true;
}

function base64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve((reader.result as string).split(',')[1] ?? '');
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}
