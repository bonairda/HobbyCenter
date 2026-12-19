import type { PSM, Worker } from 'tesseract.js';

/**
 * Reconocimiento de texto (OCR) en el navegador con Tesseract (Fase 17, ADR-059): la foto
 * nunca sale del dispositivo; solo se envía el texto reconocido. El motor y el idioma se
 * sirven desde /ocr (copiados de node_modules al compilar) y se descargan la primera vez
 * que se usa (unos 7 MB; después quedan en caché).
 */
/**
 * Lectores en marcha. Con 4 núcleos o más hay dos, y el nombre y el pie de una carta se leen a la
 * vez (ADR-158): cada lectura en un móvil cuesta casi un segundo.
 */
const workers: (Promise<Worker> | null)[] = [null, null];
const listeners: (((progress: number) => void) | null)[] = [null, null];
/** El segundo lector ya está cargado: hasta entonces, todo con el primero. */
let second = false;

/** Lecturas que se pueden hacer a la vez ahora mismo. */
export function ocrSlots(): number {
  return second ? 2 : 1;
}

function base(): string {
  return new URL('/ocr/', window.location.origin).href;
}

/** Las exportaciones de un módulo CommonJS importado de forma diferida, estén o no en `default`. */
export function commonJs<T extends object>(loaded: T): T {
  const own = Object.keys(loaded).filter((k) => k !== 'default' && k !== '__esModule');
  const inner = (loaded as { default?: unknown }).default;
  return own.length === 0 && inner && typeof inner === 'object' ? (inner as T) : loaded;
}

function getWorker(slot = 0): Promise<Worker> {
  const existing = workers[slot];
  if (existing) return existing;
  const worker = import('tesseract.js').then((loaded) => {
    // tesseract.js es CommonJS: en la build de producción sus exportaciones llegan dentro de
    // `default` (en desarrollo, Vite las aplana). Sin esto, OEM llegaba vacío y el OCR fallaba.
    const { createWorker, OEM } = commonJs(loaded);
    return createWorker('eng', OEM.LSTM_ONLY, {
      workerPath: base() + 'worker.min.js',
      corePath: base() + 'core',
      langPath: base() + 'lang',
      gzip: true,
      logger: (m: { status: string; progress: number }) => listeners[slot]?.(m.progress),
    });
  });
  workers[slot] = worker;
  worker.catch(() => (workers[slot] = null));
  return worker;
}

/** Carga el motor sin leer nada todavía. */
export async function warmUpOcr(): Promise<void> {
  await getWorker(0);
  // El segundo, después y sin esperarlo: así el primero está listo antes
  if ((navigator.hardwareConcurrency ?? 2) >= 4 && !workers[1]) {
    getWorker(1).then(
      () => (second = true),
      () => undefined,
    );
  }
}

/**
 * De qué color es la letra que se busca (ADR-158). {@code dark}: oscura sobre un fondo de color, que
 * se aclara (el canal más claro de cada punto). {@code light}: blanca sobre un dibujo, que se
 * oscurece (el canal más oscuro). {@code gray}: el gris de siempre.
 */
export type TextTone = 'gray' | 'dark' | 'light';

/** Cada punto (RGBA) con el gris que mejor separa una letra de ese color de lo que la rodea. */
export function toTone(data: Uint8ClampedArray, tone: TextTone): void {
  if (tone === 'gray') return;
  for (let i = 0; i < data.length; i += 4) {
    const [r, g, b] = [data[i], data[i + 1], data[i + 2]];
    data[i] = data[i + 1] = data[i + 2] = tone === 'dark' ? Math.max(r, g, b) : Math.min(r, g, b);
  }
}

/**
 * Prepara los píxeles (RGBA) para leerlos (ADR-127): en gris, con el contraste estirado entre su
 * 2 % más oscuro y más claro, y siempre letra oscura sobre fondo claro (el pie de muchas cartas es
 * al revés).
 */
export function toReadable(data: Uint8ClampedArray): void {
  const histogram = new Uint32Array(256);
  const count = data.length / 4;
  for (let i = 0; i < data.length; i += 4) {
    const gray = Math.round(0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2]);
    data[i] = gray;
    histogram[gray]++;
  }
  const percentile = (p: number): number => {
    let seen = 0;
    for (let v = 0; v < 256; v++) {
      seen += histogram[v];
      if (seen >= count * p) return v;
    }
    return 255;
  };
  const low = percentile(0.02);
  const high = Math.max(low + 1, percentile(0.98));
  const invert = percentile(0.5) < (low + high) / 2;
  for (let i = 0; i < data.length; i += 4) {
    const stretched = Math.min(1, Math.max(0, (data[i] - low) / (high - low))) * 255;
    data[i] = data[i + 1] = data[i + 2] = invert ? 255 - stretched : stretched;
    data[i + 3] = 255;
  }
}

/** Copia ampliada (la letra del pie mide poco más de 1 mm) y preparada para leerla. */
export function readable(
  source: HTMLCanvasElement,
  width: number,
  tone: TextTone = 'gray',
): HTMLCanvasElement {
  const scale = Math.min(4, Math.max(1, width / source.width));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(source.width * scale);
  canvas.height = Math.round(source.height * scale);
  const context = canvas.getContext('2d', { willReadFrequently: true });
  if (!context) return source;
  context.imageSmoothingQuality = 'high';
  context.drawImage(source, 0, 0, canvas.width, canvas.height);
  const pixels = context.getImageData(0, 0, canvas.width, canvas.height);
  toTone(pixels.data, tone);
  toReadable(pixels.data);
  context.putImageData(pixels, 0, 0);
  return canvas;
}

/** Cómo está repartido el texto: una foto entera o un bloque de renglones. */
export type TextLayout = 'page' | 'block';

const PAGE_MODES = { page: '3', block: '6' } as const;

/**
 * Seguridad mínima (0-100) de una palabra para quedarse con ella (ADR-159). Lo que Tesseract lee de
 * un dibujo, un brillo o un símbolo sale con poca: eran las «palabras raras» que confundían la
 * búsqueda. El pie se lee con letra muy pequeña y se le exige menos.
 */
export const NAME_CONFIDENCE = 55;
export const FOOTER_CONFIDENCE = 35;

/** Lo que interesa de la página que devuelve Tesseract: renglones con sus palabras. */
export interface OcrBlock {
  paragraphs?: { lines?: { words?: { text: string; confidence: number }[] }[] }[];
}

/**
 * Los renglones con solo las palabras leídas con seguridad; null si Tesseract no da el detalle
 * (entonces vale su texto tal cual).
 */
export function confidentLines(blocks: OcrBlock[] | null | undefined, min: number): string | null {
  if (!blocks) return null;
  const lines: string[] = [];
  for (const block of blocks) {
    for (const paragraph of block.paragraphs ?? []) {
      for (const line of paragraph.lines ?? []) {
        const words = (line.words ?? [])
          .filter((w) => w.confidence >= min && /[\p{L}\p{N}]/u.test(w.text))
          .map((w) => w.text.trim());
        if (words.length) lines.push(words.join(' '));
      }
    }
  }
  return lines.join('\n');
}

/** Texto reconocido en la imagen, una línea por renglón, sin lo leído con poca seguridad. */
export async function recognizeText(
  image: HTMLCanvasElement,
  onProgress?: (progress: number) => void,
  layout: TextLayout = 'page',
  slot = 0,
  minConfidence = NAME_CONFIDENCE,
): Promise<string> {
  slot = Math.min(slot, ocrSlots() - 1);
  listeners[slot] = onProgress ?? null;
  try {
    const w = await getWorker(slot);
    await w.setParameters({ tessedit_pageseg_mode: PAGE_MODES[layout] as PSM });
    const result = await w.recognize(image, {}, { text: true, blocks: true });
    const blocks = result.data.blocks as unknown as OcrBlock[] | null | undefined;
    return confidentLines(blocks, minConfidence) ?? result.data.text ?? '';
  } finally {
    listeners[slot] = null;
  }
}

/** Libera el motor (al salir de la pantalla de escaneo). */
export async function releaseOcr(): Promise<void> {
  second = false;
  const current = workers.splice(0, workers.length, null, null);
  await Promise.all(current.map((w) => w?.then((x) => x.terminate()).catch(() => undefined)));
}
