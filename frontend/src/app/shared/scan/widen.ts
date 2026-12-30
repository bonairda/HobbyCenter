/** Una parte de una imagen, en fracciones de ella. */
export interface Part {
  x: number;
  y: number;
  w: number;
  h: number;
}

/**
 * El vídeo del móvil trae más de lo que él enseña: la parte que se ve crece hasta tener la forma `wanted`
 * (ancho entre alto) o hasta donde llegue la imagen, sin mover lo que ya se veía (ADR-383).
 * @param ratio la forma de `part` tal como se ve
 */
export function widen(part: Part, ratio: number, wanted: number): { crop: Part; ratio: number } {
  const w = Math.min(1, part.w * Math.max(1, wanted / ratio));
  const h = Math.min(1, part.h * Math.max(1, ratio / wanted));
  const start = (at: number, size: number, grown: number) =>
    Math.min(1 - grown, Math.max(0, at + (size - grown) / 2));
  return {
    crop: { x: start(part.x, part.w, w), y: start(part.y, part.h, h), w, h },
    ratio: (ratio * (w / part.w)) / (h / part.h),
  };
}
