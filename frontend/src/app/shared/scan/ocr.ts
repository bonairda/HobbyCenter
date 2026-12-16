import type { Worker } from 'tesseract.js';

/**
 * Reconocimiento de texto (OCR) en el navegador con Tesseract (Fase 17, ADR-059): la foto
 * nunca sale del dispositivo; solo se envía el texto reconocido. El motor y el idioma se
 * sirven desde /ocr (copiados de node_modules al compilar) y se descargan la primera vez
 * que se usa (unos 7 MB; después quedan en caché).
 */
let worker: Promise<Worker> | null = null;
let progressListener: ((progress: number) => void) | null = null;

function base(): string {
  return new URL('/ocr/', window.location.origin).href;
}

/** Las exportaciones de un módulo CommonJS importado de forma diferida, estén o no en `default`. */
export function commonJs<T extends object>(loaded: T): T {
  const own = Object.keys(loaded).filter((k) => k !== 'default' && k !== '__esModule');
  const inner = (loaded as { default?: unknown }).default;
  return own.length === 0 && inner && typeof inner === 'object' ? (inner as T) : loaded;
}

function getWorker(): Promise<Worker> {
  worker ??= import('tesseract.js').then((loaded) => {
    // tesseract.js es CommonJS: en la build de producción sus exportaciones llegan dentro de
    // `default` (en desarrollo, Vite las aplana). Sin esto, OEM llegaba vacío y el OCR fallaba.
    const { createWorker, OEM } = commonJs(loaded);
    return createWorker('eng', OEM.LSTM_ONLY, {
      workerPath: base() + 'worker.min.js',
      corePath: base() + 'core',
      langPath: base() + 'lang',
      gzip: true,
      logger: (m: { status: string; progress: number }) => progressListener?.(m.progress),
    });
  });
  worker.catch(() => (worker = null));
  return worker;
}

/** Texto reconocido en la imagen, una línea por renglón. */
export async function recognizeText(
  image: HTMLCanvasElement,
  onProgress?: (progress: number) => void,
): Promise<string> {
  progressListener = onProgress ?? null;
  try {
    const w = await getWorker();
    const result = await w.recognize(image);
    return result.data.text ?? '';
  } finally {
    progressListener = null;
  }
}

/** Libera el motor (al salir de la pantalla de escaneo). */
export async function releaseOcr(): Promise<void> {
  const current = worker;
  worker = null;
  if (current) {
    await current.then((w) => w.terminate()).catch(() => undefined);
  }
}
