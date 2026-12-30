import { ScanTextView } from '../../api/models/scan-text-view';
import { FoundQuad, Quad, quadBox, shift } from './card-quad';
import { sameGlance } from './card-shot';

/** Sin carta delante todo este tiempo, la siguiente que aparezca es otra. */
const GONE_MS = 350;
/** Y sin verse nada parecido este otro, la misma es otra copia: un reflejo o la mano la tapan menos. */
const AWAY_MS = 600;
/** Entre una pregunta al servidor y la siguiente; sin bordes a la vista, con menos prisa. */
const ASK_MS = 200;
const ASK_BLIND_MS = 600;
/** Dos imágenes tienen que decir lo mismo dentro de este tiempo. */
const AGREE_MS = 2500;
/** Bien colocada y sin reconocer: se hace la foto y se lee su texto. */
export const LATE_MS = 1500;
/** Y si no para de moverse, también, un poco después. */
export const LATEST_MS = 2500;

/** La carta se ve entera, con sus bordes claros y a un tamaño que se puede leer. */
export function framing(found: FoundQuad | null): 'none' | 'far' | 'good' {
  if (!found || found.score < 0.5) return 'none';
  const box = quadBox(found.corners);
  if (box.x < 0 || box.y < 0 || box.x + box.w > 1 || box.y + box.h > 1) return 'none';
  return box.w < 0.5 ? 'far' : 'good';
}

/** Nada que hacer, preguntar qué carta es, ya se sabe, o no hay manera: leer su texto. */
export type LiveStep = 'idle' | 'ask' | 'known' | 'late';

/**
 * Qué carta hay delante, reconocida en directo (ADR-218). Se pregunta por su dibujo varias veces por
 * segundo, sin esperar a que esté quieta: un brillo que en una imagen lo tapa, en la siguiente ha
 * cambiado de sitio. Es esa cuando dos imágenes coinciden. La que ya se ha cogido no se repite hasta
 * que se retira o se pone otra encima.
 */
export class LiveCard {
  /** Lo reconocido, mientras siga delante. */
  known: ScanTextView | null = null;
  /** La última que se cogió ya se ha retirado: si ahora sale igual, es otra (ADR-376). */
  gone = true;

  private before: Float32Array | null = null;
  private hereAt = -Infinity;
  private knownGlance: Float32Array | null = null;
  private taken: { glance: Float32Array; id: string | null } | null = null;
  private seenAt: number | null = null;
  private lostAt: number | null = null;
  private last: Quad | null = null;
  private askedAt = -Infinity;
  private asking = false;
  private votes: { key: string; at: number }[] = [];

  /** @param found la carta por sus bordes; null si no se ven @param glance lo que hay ahora */
  look(found: FoundQuad | null, glance: Float32Array, now: number): LiveStep {
    const good = framing(found) === 'good';
    if (good || (this.before && sameGlance(this.before, glance, 0.75))) this.hereAt = now;
    else if (now - this.hereAt >= AWAY_MS) this.gone = true;
    if (good) {
      if (this.lostAt !== null && now - this.lostAt >= GONE_MS) this.taken = null;
      this.lostAt = null;
    } else {
      this.lostAt ??= now;
      if (now - this.lostAt >= GONE_MS) this.seenAt = null;
    }
    if (this.known) {
      if (this.knownGlance && sameGlance(this.knownGlance, glance)) return 'known';
      this.known = null;
    }
    if (this.taken && sameGlance(this.taken.glance, glance, 0.93)) {
      this.seenAt = null;
      return 'idle';
    }
    if (good && found && !this.maybeTaken(glance)) {
      const steady = !!this.last && shift(this.last, found.corners) < 0.02;
      this.last = found.corners;
      this.seenAt ??= now;
      const time = now - this.seenAt;
      if (time >= LATEST_MS || (time >= LATE_MS && steady)) return 'late';
    }
    if (this.asking || now - this.askedAt < (good ? ASK_MS : ASK_BLIND_MS)) return 'idle';
    this.asking = true;
    this.askedAt = now;
    return 'ask';
  }

  /** Una sin reconocer que se parece algo puede ser la misma: se pregunta, pero sin otra foto. */
  private maybeTaken(glance: Float32Array): boolean {
    const taken = this.taken;
    return !!taken && !taken.id && sameGlance(taken.glance, glance, 0.75);
  }

  /** Lo que ha contestado el servidor de esa imagen; null si no ha podido. */
  answer(view: ScanTextView | null, glance: Float32Array, now: number): void {
    this.asking = false;
    // Sin conexión: no se insiste a cada momento
    if (!view) this.askedAt = now + 2000;
    const id = view?.seen ? view.exactItemId : undefined;
    const key = id ?? (view?.sameArt ? 'art:' + view.items[0]?.title : null);
    if (!view || !key) return;
    if (id && id === this.taken?.id) {
      // La misma, con otra luz
      this.taken.glance = glance;
      return;
    }
    this.votes = this.votes.filter((v) => now - v.at < AGREE_MS);
    this.votes.push({ key, at: now });
    if (this.votes.filter((v) => v.key === key).length < 2) return;
    this.known = view;
    this.knownGlance = glance;
  }

  /** Ya se ha cogido lo que hay delante, solo o con el botón. */
  take(glance: Float32Array): void {
    this.taken = { glance, id: this.known?.exactItemId ?? null };
    this.before = glance;
    this.gone = false;
    this.known = null;
    this.votes = [];
    this.seenAt = null;
  }
}
