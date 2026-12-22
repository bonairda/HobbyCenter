import {
  afterNextRender,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  linkedSignal,
  Signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatChipListbox, MatChipListboxChange, MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { ActivatedRoute, Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { NavigationService } from '../core/navigation/navigation.service';
import { AppearanceService } from '../core/theme/appearance.service';

/** Lo que no es de ningún hobby en concreto (`?hobby=general`, también en la API). */
export const GENERAL = 'general';
/** Lo que no tiene sección: un producto de cartas sin juego (solo en la administración). */
export const NO_SECTION = 'none';

/** Cuántas cosas hay de un hobby (y de una sección suya); sin hobby, lo general. */
export interface HobbyTally {
  hobby?: string | null;
  section?: string | null;
  count: number;
}

export interface HobbyChoice {
  code: string;
  label: string;
  icon?: string;
  color?: string;
  /** null si no se cuenta en esta pantalla. */
  count: number | null;
}

interface Options {
  /** Pantallas que recuerdan juntas el último hobby elegido: `admin`, `mine`…; null, ninguna. */
  remember: string | null;
  /**
   * Cuántos hay de cada uno; null mientras cargan (se espera a saberlo para elegir el primero que
   * tenga algo). Sin él, salen todos los hobbies sin número.
   */
  counts?: Signal<HobbyTally[] | null>;
  /** Enseña también los hobbies sin nada (la administración); si no, solo los que tienen algo. */
  all?: boolean;
  /** Admite lo que no es de ningún hobby: siempre, o solo si lo hay. */
  general?: 'always' | 'if-any';
  /** Divide también por sección los hobbies que las tienen (el juego, en las cartas). */
  sections?: boolean;
}

export interface HobbyFilter {
  /** El hobby elegido (o `general`); null mientras no se sabe, o si no hay ninguno. */
  readonly hobby: Signal<string | null>;
  /** Ya se sabe cuál (o que no hay ninguno): se pueden pedir los datos. */
  readonly ready: Signal<boolean>;
  readonly section: Signal<string | undefined>;
  readonly hobbies: Signal<HobbyChoice[]>;
  readonly sections: Signal<HobbyChoice[]>;
  /** Nombre del hobby elegido. */
  readonly name: Signal<string>;
  pick(hobby: string): void;
  pickSection(section: string): void;
  /** Deja pasar solo lo del hobby elegido. */
  only<T>(items: readonly T[], hobbyOf: (item: T) => string | null | undefined): T[];
}

/**
 * Filtro por hobby de una pantalla que reúne cosas de varios (ADR-192). Siempre hay uno elegido, sin
 * opción «todos» (ADR-124): el de la dirección (`?hobby=&section=`), el último que se usó o el
 * primero que tiene algo. Si lo elegido se queda a cero no salta solo a otro.
 */
export function hobbyFilter(options: Options): HobbyFilter {
  const router = inject(Router);
  const route = inject(ActivatedRoute);
  const navigation = inject(NavigationService);
  const appearance = inject(AppearanceService);
  const params = toSignal(route.queryParamMap, { initialValue: route.snapshot.queryParamMap });
  const key = options.remember && 'hc.hobby.' + options.remember;
  const tally = computed(() => (options.counts ? options.counts() : []));

  const hobbies = computed<HobbyChoice[]>(() => {
    const rows = tally() ?? [];
    const counted = !!options.counts && !!tally();
    const sum = (code: string) =>
      rows.filter((r) => (r.hobby ?? GENERAL) === code).reduce((n, r) => n + r.count, 0);
    // Uno oculto solo si tiene algo que enseñar aquí o se llega con su enlace; en la administración,
    // siempre: hay que poder llenarlo (ADR-237)
    const offered = navigation
      .nav()
      .hobbies.filter(
        (h) =>
          !h.hidden ||
          options.remember === 'admin' ||
          (counted && sum(h.slug)) ||
          params().get('hobby') === h.slug,
      );
    const list = offered.map<HobbyChoice>((h) => ({
      code: h.slug,
      label: h.name,
      icon: h.icon ?? 'interests',
      color: appearance.hobbyColor(h.slug, h.color) ?? undefined,
      count: counted ? sum(h.slug) : null,
    }));
    if (options.general) {
      const count = counted ? sum(GENERAL) : null;
      if (options.general === 'always' || count) {
        list.push({ code: GENERAL, label: '', icon: 'category', count });
      }
    }
    return options.all ? list : list.filter((h) => h.count !== 0);
  });

  const waiting = computed(() => !navigation.loaded() || tally() === null);

  const hobby = linkedSignal<
    { url: string | null; codes: HobbyChoice[]; waiting: boolean },
    string | null
  >({
    source: () => ({
      url: params().get('hobby'),
      codes: hobbies(),
      waiting: waiting(),
    }),
    computation: ({ url, codes, waiting }, previous) => {
      const has = (code: string | null | undefined) => codes.some((h) => h.code === code);
      if (url && has(url) && (options.all || !waiting)) return url;
      if (waiting) return null;
      if (previous?.value && has(previous.value)) return previous.value;
      const last = key && read(key);
      const some = codes.filter((h) => h.count !== 0);
      return (
        some.find((h) => h.code === last)?.code ??
        (options.counts ? some[0]?.code : undefined) ??
        (has(last) ? last : (codes[0]?.code ?? null))
      );
    },
  });

  const sections = computed<HobbyChoice[]>(() => {
    const slug = hobby();
    const known = navigation.nav().hobbies.find((h) => h.slug === slug)?.sections ?? [];
    if (!options.sections || !known.length) return [];
    const rows = (tally() ?? []).filter((r) => r.hobby === slug);
    const counted = !!options.counts;
    const count = (code: string) =>
      counted
        ? rows.reduce((n, r) => n + ((r.section || NO_SECTION) === code ? r.count : 0), 0)
        : null;
    const list = known.map<HobbyChoice>((s) => ({
      code: s.code,
      label: s.label,
      count: count(s.code),
    }));
    // Un juego que aún no tiene nada publicado no sale en el menú, pero puede tener propuestas
    rows
      .filter((r) => r.section && !known.some((s) => s.code === r.section))
      .forEach((r) => list.push({ code: r.section!, label: r.section!, count: r.count }));
    const none = count(NO_SECTION);
    if (none !== 0) list.push({ code: NO_SECTION, label: '', count: none });
    return list;
  });

  const section = linkedSignal<
    { url: string | null; codes: HobbyChoice[]; slug: string | null },
    string | undefined
  >({
    source: () => ({ url: params().get('section'), codes: sections(), slug: hobby() }),
    computation: ({ url, codes, slug }, previous) => {
      if (!codes.length) return undefined;
      const has = (code: string | null | undefined) => codes.some((s) => s.code === code);
      if (url && has(url)) return url;
      if (previous?.source.slug === slug && has(previous.value)) return previous.value;
      const last = key && read(key + '.' + slug);
      const some = codes.filter((s) => s.count !== 0);
      return (some.find((s) => s.code === last) ?? some[0] ?? codes[0]).code;
    },
  });

  // Elegir uno lo recuerda; llegar por un enlace, también: al moverse por la administración sigue ahí
  effect(() => {
    const slug = hobby();
    if (!key || !slug || slug === GENERAL) return;
    write(key, slug);
    const code = section();
    if (code) write(key + '.' + slug, code);
  });

  const go = (hobby: string | null, section: string | null) =>
    void router.navigate([], {
      relativeTo: route,
      queryParams: { hobby, section, page: null },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });

  return {
    hobby,
    ready: computed(() => !!hobby() || !waiting()),
    section,
    hobbies,
    sections,
    name: computed(() => hobbies().find((h) => h.code === hobby())?.label ?? ''),
    pick: (slug) => go(slug, null),
    pickSection: (code) => go(hobby(), code),
    only: (items, hobbyOf) => {
      const slug = hobby();
      return items.filter((i) => (hobbyOf(i) || GENERAL) === slug);
    },
  };
}

/** Suma de elementos por hobby, para {@link Options.counts} cuando la pantalla ya los tiene todos. */
export function tallyBy<T>(
  items: readonly T[],
  hobbyOf: (item: T) => string | null | undefined,
): HobbyTally[] {
  const counts = new Map<string, number>();
  items.forEach((i) => {
    const code = hobbyOf(i) || GENERAL;
    counts.set(code, (counts.get(code) ?? 0) + 1);
  });
  return [...counts].map(([hobby, count]) => ({ hobby, count }));
}

function read(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function write(key: string, value: string): void {
  try {
    localStorage.setItem(key, value);
  } catch {
    // Sin almacenamiento (modo privado): se vuelve a elegir
  }
}

/**
 * Los hobbies para elegir uno (y debajo sus secciones), de un {@link hobbyFilter}. Con un solo hobby
 * y sin secciones no hay nada que elegir: no ocupa sitio.
 */
@Component({
  selector: 'hc-hobby-chips',
  imports: [MatChipsModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (filter().hobby() && filter().hobbies().length > 1) {
        <mat-chip-listbox
          #hobbies
          class="hc-scroll-chips"
          [attr.aria-label]="t('hobbyFilter.hobby')"
          [value]="filter().hobby()"
          (change)="choose($event, hobbies, filter().hobby(), false)"
          hideSingleSelectionIndicator
        >
          @for (h of filter().hobbies(); track h.code) {
            <mat-chip-option [value]="h.code">
              <mat-icon matChipAvatar [style.color]="h.color">{{ h.icon }}</mat-icon>
              {{ h.label || t(general()) }}
              @if (h.count !== null) {
                <span class="n">{{ h.count }}</span>
              }
            </mat-chip-option>
          }
        </mat-chip-listbox>
      }
      @if (filter().sections().length > 1) {
        <mat-chip-listbox
          #sections
          class="hc-scroll-chips sections"
          [attr.aria-label]="t('hobbyFilter.section')"
          [value]="filter().section()"
          (change)="choose($event, sections, filter().section(), true)"
          hideSingleSelectionIndicator
        >
          @for (s of filter().sections(); track s.code) {
            <mat-chip-option [value]="s.code">
              {{ s.label || t('hobbyFilter.noSection') }}
              @if (s.count !== null) {
                <span class="n">{{ s.count }}</span>
              }
            </mat-chip-option>
          }
        </mat-chip-listbox>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      &:not(:empty) {
        margin-bottom: 12px;
      }
    }
    .sections {
      display: block;
      margin-top: 8px;
    }
    .n {
      margin-left: 4px;
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class HobbyChips {
  readonly filter = input.required<HobbyFilter>();
  /** Clave del texto para lo que no es de un hobby. */
  readonly general = input('hobbyFilter.general');

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    const injector = inject(Injector);
    // Con muchos hobbies la caja de chips se desplaza hacia abajo: el elegido, a la vista
    effect(() => {
      this.filter().hobby();
      this.filter().section();
      this.filter().hobbies();
      afterNextRender(
        () =>
          host.querySelectorAll<HTMLElement>('.mat-mdc-chip-selected').forEach((chip) => {
            const row = chip.parentElement!;
            const y = chip.offsetTop - row.offsetTop;
            if (y < row.scrollTop || y + chip.offsetHeight > row.scrollTop + row.clientHeight)
              row.scrollTop = y - 8;
          }),
        { injector },
      );
    });
  }

  /** Siempre hay uno elegido: volver a pulsar el que ya lo está no lo quita. */
  protected choose(
    e: MatChipListboxChange,
    box: MatChipListbox,
    current: string | null | undefined,
    section: boolean,
  ): void {
    if (!e.value) {
      queueMicrotask(() => (box.value = current));
    } else if (e.value !== current) {
      if (section) this.filter().pickSection(e.value);
      else this.filter().pick(e.value);
    }
  }
}
