import { Signal, computed, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../api/api';
import { getPublishedSchema } from '../api/fn/public-config-controller/get-published-schema';
import { AttributeView } from '../api/models/attribute-view';
import { CollectionItemRef } from '../api/models/collection-item-ref';
import { LanguageService } from '../core/i18n/language.service';
import { keepSignals } from '../core/navigation/back.service';
import { Bounds, Facets, FilterValue, Filters, isFilterable, isSet } from './item-filters';
import { whenRange } from './release-when';

/** Un item ya cargado, con sus valores en los atributos por los que se filtra. */
export interface FilterEntry {
  item: CollectionItemRef;
  facts: Record<string, string[]>;
  /** Copias que tengo; sin él, no se cuenta lo que tengo. */
  quantity?: number;
}

const plain = (s: string) => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();

function matchesValue(attr: AttributeView, f: FilterValue, values: string[]): boolean {
  if (f.values?.length) return values.some((v) => f.values!.includes(v));
  if (f.text?.trim()) return values.some((v) => plain(v).includes(plain(f.text!)));
  if (!f.min && !f.max) return true;
  return values.some((v) => {
    if (attr.type === 'DATE') return (!f.min || v >= f.min) && (!f.max || v <= f.max);
    const scale = attr.type === 'MONEY' ? 100 : 1;
    const n = Number(v);
    return (!f.min || n >= Number(f.min) * scale) && (!f.max || n <= Number(f.max) * scale);
  });
}

/**
 * Los filtros del catálogo sobre algo que ya está cargado entero, como una expansión o una lista
 * (ADR-348): sin pedir nada al servidor. Se crea en un contexto de inyección.
 * @param all todo lo que hay: de aquí salen los filtros que se ofrecen
 * @param pool lo que se está mirando (p. ej. solo lo que falta)
 */
export class ItemFiltering<T extends FilterEntry> {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);

  readonly q = signal('');
  readonly when = signal('');
  readonly sort = signal('');
  readonly filters = signal<Filters>({});
  readonly open = signal(false);
  readonly allFilters = signal(false);

  private readonly schema = signal<AttributeView[]>([]);

  /** Los que sirven aquí: si todos tienen el mismo valor (la expansión, dentro de una), no hay qué elegir. */
  readonly attributes = computed(() => {
    const all = this.all();
    const counts = countValues(all, (e) => e.facts);
    return this.schema().filter((a) =>
      Object.values(counts[a.key] ?? {}).some((n) => n < all.length),
    );
  });

  readonly hasPrices = computed(() => this.all().some((e) => e.item.market?.amountCents));
  /** Salieron en días distintos. */
  readonly dated = computed(
    () =>
      !!this.when() ||
      new Set(this.all().flatMap((e) => (e.item.releaseDate ? [e.item.releaseDate] : []))).size > 1,
  );

  private readonly used = computed(() =>
    this.attributes().filter((a) => isSet(this.filters()[a.key])),
  );
  /** Filtros puestos, para el número del botón. */
  readonly active = computed(() => this.used().length);
  /** Se ve solo una parte. */
  readonly narrowed = computed(() => !!this.q().trim() || !!this.when() || this.active() > 0);

  /** Lo buscado por texto y fecha, antes de los filtros. */
  private readonly searched = computed(() => {
    const words = plain(this.q()).split(/\s+/).filter(Boolean);
    const { releasedFrom: from, releasedTo: to } = whenRange(this.when());
    if (!words.length && !from && !to) return this.pool();
    return this.pool().filter(({ item }) => {
      const text = plain(`${item.title} ${item.detail ?? ''}`);
      const day = item.releaseDate;
      return (
        words.every((w) => text.includes(w)) &&
        ((!from && !to) || (!!day && (!from || day >= from) && (!to || day <= to)))
      );
    });
  });

  /** Lo que se ve, en el orden elegido. */
  readonly shown = computed(() => this.sorted(this.passing()));

  /** Cuántos quedarían con cada valor: cada filtro cuenta con los demás puestos, no consigo mismo. */
  readonly facets = computed(() => this.count(() => true));
  /** De ellos, cuántos tengo; null si aquí no se cuenta. */
  readonly owned = computed(() =>
    this.all().some((e) => e.quantity !== undefined) && this.pool().length === this.all().length
      ? this.count((e) => !!e.quantity)
      : null,
  );
  readonly bounds = computed<Bounds>(() => {
    const out: Bounds = {};
    for (const a of this.attributes()) {
      if (a.type !== 'INTEGER' && a.type !== 'DECIMAL' && a.type !== 'MONEY') continue;
      for (const e of this.passing(a.key)) {
        for (const v of e.facts[a.key] ?? []) {
          const n = Number(v);
          const b = (out[a.key] ??= { min: n, max: n });
          b.min = Math.min(b.min, n);
          b.max = Math.max(b.max, n);
        }
      }
    }
    return out;
  });

  constructor(
    name: string,
    private readonly all: Signal<T[]>,
    private readonly pool: Signal<T[]> = all,
  ) {
    keepSignals(name + '.filters', {
      q: this.q,
      when: this.when,
      sort: this.sort,
      filters: this.filters,
      open: this.open,
      all: this.allFilters,
    });
    // Los tipos de lo que hay, primero el que más: de ahí salen los nombres de los filtros
    const types = computed(() => {
      const counts = new Map<string, number>();
      for (const { item } of all()) {
        const key = `${item.hobby}/${item.contentType}`;
        counts.set(key, (counts.get(key) ?? 0) + 1);
      }
      return [...counts]
        .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))
        .map(([key]) => key)
        .join(' ');
    });
    let turn = 0;
    effect(() => {
      const keys = types().split(' ').filter(Boolean);
      this.language.current();
      const mine = ++turn;
      untracked(() => {
        Promise.all(
          keys.map((key) => {
            const [slug, code] = key.split('/');
            return this.api.invoke(getPublishedSchema, { slug, code }).then(
              (s) => s.attributes.filter(isFilterable),
              () => [] as AttributeView[],
            );
          }),
        ).then((lists) => mine === turn && this.schema.set(mergeAttributes(lists)));
      });
    });
  }

  set(key: string, value: FilterValue): void {
    this.filters.update((f) => ({ ...f, [key]: value }));
  }

  clear(): void {
    this.q.set('');
    this.when.set('');
    this.filters.set({});
  }

  private passing(except?: string): T[] {
    const filters = this.filters();
    const used = this.used().filter((a) => a.key !== except);
    if (!used.length) return this.searched();
    return this.searched().filter((e) =>
      used.every((a) => matchesValue(a, filters[a.key], e.facts[a.key] ?? [])),
    );
  }

  private count(which: (e: T) => boolean): Facets {
    const counted = (a: AttributeView) =>
      a.type === 'ENUM' || a.type === 'MULTI_ENUM' || a.type === 'BOOLEAN';
    const out = countValues(this.passing().filter(which), (e) => e.facts);
    for (const a of this.used()) {
      out[a.key] = countValues(this.passing(a.key).filter(which), (e) => ({
        [a.key]: e.facts[a.key] ?? [],
      }))[a.key];
    }
    return Object.fromEntries(
      this.attributes()
        .filter(counted)
        .map((a) => [a.key, out[a.key] ?? {}]),
    );
  }

  private sorted(list: T[]): T[] {
    const price = (e: T) => e.item.market?.amountCents ?? null;
    const missingLast = <V>(a: V | null, b: V | null, compare: (a: V, b: V) => number) =>
      a === null || b === null ? Number(a === null) - Number(b === null) : compare(a, b);
    switch (this.sort()) {
      case 'title': {
        const byTitle = new Intl.Collator(this.language.current(), { numeric: true });
        return [...list].sort((a, b) => byTitle.compare(a.item.title, b.item.title));
      }
      case 'releaseDate,desc':
        return [...list].sort((a, b) =>
          missingLast(a.item.releaseDate ?? null, b.item.releaseDate ?? null, (x, y) =>
            y < x ? -1 : y > x ? 1 : 0,
          ),
        );
      case 'price,desc':
        return [...list].sort((a, b) => missingLast(price(a), price(b), (x, y) => y - x));
      case 'price,asc':
        return [...list].sort((a, b) => missingLast(price(a), price(b), (x, y) => x - y));
      default:
        return list;
    }
  }
}

function countValues<T>(list: T[], facts: (e: T) => Record<string, string[]>): Facets {
  const out: Facets = {};
  for (const e of list) {
    for (const [key, values] of Object.entries(facts(e))) {
      const counts = (out[key] ??= {});
      for (const v of new Set(values)) counts[v] = (counts[v] ?? 0) + 1;
    }
  }
  return out;
}

/** Los de varios tipos (cartas y precintado, juegos y expansiones): cada uno una vez, con todas sus opciones. */
export function mergeAttributes(lists: AttributeView[][]): AttributeView[] {
  const out = new Map<string, AttributeView>();
  for (const a of lists.flat()) {
    const same = out.get(a.key);
    if (!same) {
      out.set(a.key, a);
    } else if (same.options.length && a.options.length) {
      const known = new Set(same.options.map((o) => o.value));
      out.set(a.key, {
        ...same,
        options: [...same.options, ...a.options.filter((o) => !known.has(o.value))],
      });
    }
  }
  return [...out.values()];
}
