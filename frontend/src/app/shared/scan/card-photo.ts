import { Box, toCanvas } from './barcode';
import { cardZones, CardZones, FINDER_WIDTH, findCardIn, inside } from './card-finder';
import { cardPicture } from './card-picture';

/**
 * Leer una carta de una foto, no del vídeo (ADR-158). El vídeo de la cámara va comprimido y movido,
 * y la letra del pie (1 mm) no se distingue en él. Con la carta encontrada y quieta se saca una foto
 * a la resolución de la cámara, se recorta la carta, se lee y se borra: nunca se guarda ni se envía.
 */

/** Lado mayor de la foto con la que se trabaja: de sobra para la letra del pie y sin agotar la memoria. */
const PHOTO_MAX = 3200;
/** Ancho de la carta recortada: la letra del pie queda de unos 25 px, lo que mejor lee Tesseract. */
export const CARD_WIDTH = 1300;
/** Lo que se espera a la foto de alta resolución antes de quedarse con el fotograma del vídeo. */
const PHOTO_TIMEOUT = 1200;

interface PhotoCapture {
  takePhoto(): Promise<Blob>;
}
type PhotoCaptureClass = new (track: MediaStreamTrack) => PhotoCapture;

/**
 * Una foto fija de lo que ve la cámara, recortada a lo que se ve en pantalla ({@code view}, en
 * proporción del fotograma). Con {@code sharp} y `ImageCapture` (Chrome y la app de Android) es la
 * foto de la cámara, con enfoque y a toda su resolución, pero en un móvil tarda hasta un segundo;
 * si no, o si no la hay o sale girada, el fotograma del vídeo a su tamaño completo, al momento.
 */
export async function takePhoto(
  video: HTMLVideoElement,
  stream: MediaStream | null,
  view?: Box,
  sharp = true,
): Promise<HTMLCanvasElement> {
  const track = stream?.getVideoTracks()[0];
  const Capture = (globalThis as { ImageCapture?: PhotoCaptureClass }).ImageCapture;
  if (sharp && track && Capture && track.readyState === 'live') {
    let bitmap: ImageBitmap | null = null;
    try {
      const blob = await withTimeout(new Capture(track).takePhoto(), PHOTO_TIMEOUT);
      bitmap = await createImageBitmap(blob);
      const area = photoArea(
        { w: video.videoWidth, h: video.videoHeight },
        { w: bitmap.width, h: bitmap.height },
        view,
      );
      if (area) return toCanvas(bitmap, area, PHOTO_MAX);
    } catch {
      // Sin foto (cámara que no la admite, ocupada o lenta): el fotograma
    } finally {
      bitmap?.close();
    }
  }
  return toCanvas(video, view, PHOTO_MAX);
}

/**
 * Parte de la foto que corresponde a {@code view} (en proporción del fotograma del vídeo). El vídeo
 * es la parte central de la foto con su proporción: un vídeo 16:9 recorta una foto 4:3. Si una sale
 * en vertical y la otra en horizontal no se sabe cómo están giradas: null.
 */
export function photoArea(
  frame: { w: number; h: number },
  photo: { w: number; h: number },
  view: Box = { x: 0, y: 0, w: 1, h: 1 },
): Box | null {
  if (!frame.w || !frame.h || !photo.w || !photo.h) return null;
  const f = frame.w / frame.h;
  const p = photo.w / photo.h;
  if ((f - 1) * (p - 1) < 0) return null;
  const w = p > f ? f / p : 1;
  const h = p > f ? 1 : p / f;
  return inside({ x: (1 - w) / 2, y: (1 - h) / 2, w, h }, view);
}

function withTimeout<T>(promise: Promise<T>, ms: number): Promise<T> {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('timeout')), ms);
    promise.then(
      (v) => (clearTimeout(timer), resolve(v)),
      (e) => (clearTimeout(timer), reject(e)),
    );
  });
}

/** La carta en la foto, en proporción de ella. */
export function locateCard(photo: HTMLCanvasElement): Box | null {
  return findCardIn(toCanvas(photo, undefined, FINDER_WIDTH * 4));
}

/** Franja alta del nombre, en proporción de la carta. */
const TITLE: Box = { x: 0, y: 0, w: 1, h: 0.21 };

/** Lo que se lee de una carta: el nombre y, por orden de probabilidad, las franjas del pie. */
export interface CardCuts {
  /** Se ha encontrado la carta en la foto (si no, se lee alrededor del recuadro guía). */
  exact: boolean;
  name: HTMLCanvasElement;
  /**
   * El nombre en una franja más alta, para las cartas que lo tienen más abajo (las de entrenador
   * antiguas). Solo con la carta encontrada: si no, {@code name} ya es alta.
   */
  title: HTMLCanvasElement | null;
  footers: HTMLCanvasElement[];
  /**
   * Huella del dibujo para reconocer la carta por él (ADR-159); solo con la carta encontrada (si no,
   * la zona del dibujo no se sabe dónde está). Es lo único de la foto que se manda.
   */
  picture: string | null;
}

/**
 * Recortes que leer de una foto. Con la carta encontrada, se iguala su tamaño (siempre
 * {@link CARD_WIDTH} de ancho) y se cortan sus zonas; si no, o si no hay que fiarse de lo encontrado
 * ({@code trust}), las de alrededor de {@code guide}.
 */
export function cutCard(photo: HTMLCanvasElement, guide: Box, trust = true): CardCuts {
  const card = trust ? locateCard(photo) : null;
  if (card) {
    const width = Math.min(CARD_WIDTH, Math.max(1, Math.round(photo.width * card.w)));
    const sheet = toCanvas(photo, card, (width * 88) / 63);
    try {
      return {
        exact: true,
        title: toCanvas(sheet, TITLE, 4000),
        picture: cardPicture(sheet),
        ...cuts(sheet, cardZones({ x: 0, y: 0, w: 1, h: 1 }, true)),
      };
    } finally {
      discard(sheet);
    }
  }
  return { exact: false, title: null, picture: null, ...cuts(photo, cardZones(guide, false)) };
}

function cuts(source: HTMLCanvasElement, zones: CardZones) {
  const cut = (z: Box) => toCanvas(source, z, 4000);
  // La franja del medio primero: es la que suele tener el número
  const footers = zones.footers.map(cut);
  const middle = footers.splice(Math.floor(footers.length / 2), 1);
  return { name: cut(zones.name), footers: [...middle, ...footers] };
}

/** Borra una imagen de la memoria: el lienzo vacío deja de ocupar sus píxeles. */
export function discard(...canvases: (HTMLCanvasElement | null | undefined)[]): void {
  for (const canvas of canvases) {
    if (!canvas) continue;
    canvas.width = 0;
    canvas.height = 0;
  }
}
