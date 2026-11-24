import type { DecodeHintType } from '@zxing/library';

/**
 * Lectura de códigos de barras de productos (EAN-13, EAN-8, UPC-A, ITF) en una imagen o un
 * fotograma de vídeo (Fase 17, ADR-059). Usa el lector del navegador (BarcodeDetector) si lo
 * hay y, si no, ZXing en JavaScript, que solo se descarga la primera vez que se escanea.
 */
export type BarcodeReader = (source: HTMLCanvasElement) => Promise<string | null>;

interface NativeDetector {
  detect(source: CanvasImageSource): Promise<{ rawValue: string }[]>;
}

interface NativeDetectorClass {
  new (options: { formats: string[] }): NativeDetector;
  getSupportedFormats(): Promise<string[]>;
}

const FORMATS = ['ean_13', 'ean_8', 'upc_a', 'itf'];

export async function createBarcodeReader(): Promise<BarcodeReader> {
  const Native = (globalThis as { BarcodeDetector?: NativeDetectorClass }).BarcodeDetector;
  if (Native) {
    try {
      const supported = await Native.getSupportedFormats();
      if (supported.includes('ean_13')) {
        const detector = new Native({ formats: FORMATS.filter((f) => supported.includes(f)) });
        return async (canvas) => {
          const found = await detector.detect(canvas);
          return found.map((b) => cleanCode(b.rawValue)).find((c) => c !== null) ?? null;
        };
      }
    } catch {
      // Sin lector nativo utilizable: ZXing
    }
  }
  const zx = await import('@zxing/library');
  const hints = new Map<DecodeHintType, unknown>([
    [
      zx.DecodeHintType.POSSIBLE_FORMATS,
      [
        zx.BarcodeFormat.EAN_13,
        zx.BarcodeFormat.EAN_8,
        zx.BarcodeFormat.UPC_A,
        zx.BarcodeFormat.ITF,
      ],
    ],
    [zx.DecodeHintType.TRY_HARDER, true],
  ]);
  const reader = new zx.MultiFormatReader();
  reader.setHints(hints);
  return async (canvas) => {
    try {
      const bitmap = new zx.BinaryBitmap(
        new zx.HybridBinarizer(new zx.HTMLCanvasElementLuminanceSource(canvas)),
      );
      return cleanCode(reader.decode(bitmap).getText());
    } catch {
      return null;
    } finally {
      reader.reset();
    }
  };
}

/** Solo dígitos de 8 a 14 (o ISBN-10 con X); el resto no son códigos de producto. */
export function cleanCode(raw: string | null | undefined): string | null {
  const code = (raw ?? '').replace(/[\s-]/g, '').toUpperCase();
  return /^\d{8,14}$/.test(code) || /^\d{9}[\dX]$/.test(code) ? code : null;
}

/** Un ISBN (libros): EAN-13 que empieza por 978/979 o ISBN-10. */
export function isIsbn(code: string): boolean {
  return /^97[89]\d{10}$/.test(code) || /^\d{9}[\dX]$/.test(code);
}

/** Dibuja una imagen (o la parte indicada, en proporción 0-1) en un lienzo de como mucho {@code max} px. */
export function toCanvas(
  source: CanvasImageSource & {
    width?: number;
    height?: number;
    videoWidth?: number;
    videoHeight?: number;
  },
  crop = { x: 0, y: 0, w: 1, h: 1 },
  max = 1280,
): HTMLCanvasElement {
  const width = (source.videoWidth || source.width || 0) as number;
  const height = (source.videoHeight || source.height || 0) as number;
  const sw = width * crop.w;
  const sh = height * crop.h;
  const scale = Math.min(1, max / Math.max(sw, sh, 1));
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(sw * scale));
  canvas.height = Math.max(1, Math.round(sh * scale));
  canvas
    .getContext('2d')
    ?.drawImage(source, width * crop.x, height * crop.y, sw, sh, 0, 0, canvas.width, canvas.height);
  return canvas;
}

/** Carga un fichero de imagen (foto de la galería o de la cámara del móvil). */
export function loadImage(file: Blob): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(url);
      resolve(img);
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error('image'));
    };
    img.src = url;
  });
}
