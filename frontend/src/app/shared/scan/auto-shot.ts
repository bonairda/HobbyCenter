import { FoundQuad, Quad, quadBox, shift } from './card-quad';
import { sameGlance } from './card-shot';

/** Tiempo quieta y bien colocada antes de la foto. */
export const STILL_MS = 450;
/** Sin carta delante todo este tiempo, la siguiente que aparezca es otra. */
const GONE_MS = 350;

/** Qué hacer con lo que se ve ahora: nada, está bien colocada o hacer la foto. */
export type Aim = 'none' | 'far' | 'good' | 'shoot';

/** La carta se ve entera, con sus bordes claros y a un tamaño que se puede leer. */
export function framing(found: FoundQuad | null): 'none' | 'far' | 'good' {
  if (!found || found.score < 0.5) return 'none';
  const box = quadBox(found.corners);
  if (box.x < 0 || box.y < 0 || box.x + box.w > 1 || box.y + box.h > 1) return 'none';
  return box.w < 0.5 ? 'far' : 'good';
}

/**
 * Cuándo hacer la foto sola (ADR-213): la carta bien colocada y quieta un momento, y que no sea la de
 * la foto anterior. Vale otra puesta encima (cambia lo que se ve) o que se haya retirado.
 */
export class AutoShot {
  private last: Quad | null = null;
  private since = 0;
  private lostAt: number | null = null;
  private shot: Float32Array | null = null;

  look(found: FoundQuad | null, glance: () => Float32Array, now: number): Aim {
    const aim = framing(found);
    if (aim !== 'good' || !found) {
      this.last = null;
      if (aim === 'none') {
        this.lostAt ??= now;
        if (now - this.lostAt >= GONE_MS) this.shot = null;
      }
      return aim;
    }
    this.lostAt = null;
    if (!this.last || shift(this.last, found.corners) > 0.012) this.since = now;
    this.last = found.corners;
    if (now - this.since < STILL_MS) return 'good';
    if (this.shot && sameGlance(this.shot, glance())) return 'good';
    return 'shoot';
  }

  /** Se acaba de hacer una foto (sola o con el botón) de lo que se ve. */
  taken(glance: Float32Array | null): void {
    this.shot = glance;
    this.last = null;
  }
}
