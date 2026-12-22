/** Una cosa de una compra conjunta: su importe si se sabe, lo que vale cada una y cuántas son. */
export interface SplitLine {
  /** Céntimos escritos a mano para todas sus unidades; null, que se reparta. */
  fixed: number | null;
  /** Lo que vale una, en céntimos; null si no se sabe. */
  value: number | null;
  units: number;
}

export interface Split {
  /** Lo que toca a cada una; null si no hay con qué saberlo. */
  cents: (number | null)[];
  /** Lo que sobra o falta frente al total cuando todo tiene importe a mano y se ha repartido. */
  spread: number;
  /** Los importes a mano pasan del total. */
  over: boolean;
}

/** Reparte {@code total} según los pesos; lo que no es exacto se va arrastrando y la suma cuadra. */
export function share(total: number, weights: number[]): number[] {
  const all = weights.reduce((a, b) => a + b, 0);
  let done = 0;
  let given = 0;
  return weights.map((w, i) => {
    done += w;
    const until = i === weights.length - 1 ? total : Math.round((total * done) / (all || 1));
    const mine = until - given;
    given = until;
    return mine;
  });
}

/**
 * Reparte lo pagado en una compra conjunta (ADR-204). Lo escrito a mano se respeta y el resto se divide
 * según lo que vale cada cosa (o a partes iguales); lo que no tiene precio cuenta como la media de lo que
 * sí. Con todo a mano, lo que sobra (el envío) o falta (un descuento) se reparte en proporción.
 */
export function splitPurchase(
  total: number | null,
  lines: SplitLine[],
  by: 'VALUE' | 'EQUAL',
): Split {
  const fixed = lines.reduce((sum, l) => sum + (l.fixed ?? 0), 0);
  const cents = lines.map((l) => l.fixed);
  if (total === null) return { cents, spread: 0, over: false };
  const free = lines.flatMap((l, i) => (l.fixed === null ? [i] : []));
  if (!free.length) {
    if (!lines.length || total === fixed) return { cents, spread: 0, over: false };
    const weights = lines.map((l) => (fixed ? l.fixed! : l.units));
    return { cents: share(total, weights), spread: total - fixed, over: false };
  }
  if (fixed > total) return { cents, spread: 0, over: true };
  const priced = by === 'VALUE' ? free.filter((i) => lines[i].value) : [];
  const units = priced.reduce((sum, i) => sum + lines[i].units, 0);
  const mean = units
    ? priced.reduce((sum, i) => sum + lines[i].value! * lines[i].units, 0) / units
    : 1;
  const weights = free.map((i) => (units ? lines[i].value || mean : 1) * lines[i].units);
  const parts = share(total - fixed, weights);
  free.forEach((i, n) => (cents[i] = parts[n]));
  return { cents, spread: 0, over: false };
}
