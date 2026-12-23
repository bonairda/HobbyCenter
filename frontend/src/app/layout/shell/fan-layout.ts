export interface FanSpot {
  /** Desde el centro del botón: a la derecha y hacia arriba, en píxeles. */
  x: number;
  y: number;
}

/** Lo que ocupa cada entrada: el círculo y hasta dos líneas de nombre. */
export const FAN_ITEM = { width: 72, height: 74 };
/** El primer arco, y lo que hay de uno a otro. */
const FIRST_RADIUS = 108;
const STEP = 98;
/** Lo más abajo que puede quedar el centro de una entrada sin pisar la barra. */
const LOWEST = 76;
const EDGE = 4;

/**
 * Reparte `count` entradas en semicírculos alrededor del botón (ADR-278): llena el arco de dentro,
 * que es el que queda más cerca del dedo, y sigue por el siguiente, sin que dos se pisen ni se
 * salgan de una pantalla de `width`.
 */
export function fanLayout(count: number, width: number): FanSpot[] {
  const reach = width / 2 - FAN_ITEM.width / 2 - EDGE;
  const spots: FanSpot[] = [];
  for (let radius = FIRST_RADIUS; spots.length < count; radius += STEP) {
    // Por los lados mandan la barra (abajo) y el borde de la pantalla
    const start = Math.max(Math.asin(LOWEST / radius), Math.acos(Math.min(1, reach / radius)));
    const clear = (ring: FanSpot[]) =>
      ring.every((a, i) => [...spots, ...ring.slice(0, i)].every((b) => apart(a, b)));
    const span = Math.PI - 2 * start;
    let full = 9;
    while (full > 1 && !clear(arc(radius, span, full))) full--;
    const left = count - spots.length;
    // El último arco, si no se llena, va junto y centrado; si así no cabe, repartido
    const together = arc(radius, (span * (left - 1)) / (full - 1 || 1), left);
    spots.push(
      ...(left >= full
        ? arc(radius, span, full)
        : clear(together)
          ? together
          : arc(radius, span, left)),
    );
  }
  return spots;
}

/** `n` puntos de izquierda a derecha, repartidos por un arco de `span` radianes. */
function arc(radius: number, span: number, n: number): FanSpot[] {
  return Array.from({ length: n }, (_, i) => {
    const angle = Math.PI / 2 + (n === 1 ? 0 : span / 2 - (span * i) / (n - 1));
    return { x: Math.round(radius * Math.cos(angle)), y: Math.round(radius * Math.sin(angle)) };
  });
}

function apart(a: FanSpot, b: FanSpot): boolean {
  return Math.abs(a.x - b.x) >= FAN_ITEM.width || Math.abs(a.y - b.y) >= FAN_ITEM.height;
}
