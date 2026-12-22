import { Box, toCanvas } from './barcode';
import { cardZones, CardZones, FINDER_WIDTH, findCardIn } from './card-finder';
import { discard } from './card-shot';

/**
 * Los recortes que leer de una foto en los hobbies que no son de cartas (ADR-158): la carta, a un
 * tamaño fijo, y sus zonas. Las cartas de verdad van por {@link CardScans}.
 */

/** Ancho de la carta recortada: la letra del pie queda de unos 25 px, lo que mejor lee Tesseract. */
const CARD_WIDTH = 1300;
/** Lo que se espera a la foto de alta resolución antes de quedarse con el fotograma del vídeo. */
const PHOTO_TIMEOUT = 1200;

/** La carta en la foto, en proporción de ella. */
function locateCard(photo: HTMLCanvasElement): Box | null {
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
}

/**
 * Recortes que leer de una foto. Con la carta encontrada, se iguala su tamaño (siempre
 * {@link CARD_WIDTH} de ancho) y se cortan sus zonas; si no, las de alrededor de {@code guide}.
 */
export function cutCard(photo: HTMLCanvasElement, guide: Box): CardCuts {
  const card = locateCard(photo);
  if (card) {
    const width = Math.min(CARD_WIDTH, Math.max(1, Math.round(photo.width * card.w)));
    const sheet = toCanvas(photo, card, (width * 88) / 63);
    try {
      return {
        exact: true,
        title: toCanvas(sheet, TITLE, 4000),
        ...cuts(sheet, cardZones({ x: 0, y: 0, w: 1, h: 1 }, true)),
      };
    } finally {
      discard(sheet);
    }
  }
  return { exact: false, title: null, ...cuts(photo, cardZones(guide, false)) };
}

function cuts(source: HTMLCanvasElement, zones: CardZones) {
  const cut = (z: Box) => toCanvas(source, z, 4000);
  // La franja del medio primero: es la que suele tener el número
  const footers = zones.footers.map(cut);
  const middle = footers.splice(Math.floor(footers.length / 2), 1);
  return { name: cut(zones.name), footers: [...middle, ...footers] };
}
