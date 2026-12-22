import { keepSignals } from '../../core/navigation/back.service';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listCalendarNotes } from '../../api/fn/calendar-controller/list-calendar-notes';
import { listHobbyReleases } from '../../api/fn/release-calendar-controller/list-hobby-releases';
import { CalendarNoteView } from '../../api/models/calendar-note-view';
import { ItemCardView } from '../../api/models/item-card-view';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import { LanguageService } from '../../core/i18n/language.service';
import { CalendarNoteData, CalendarNoteDialog } from '../../shared/calendar-note-dialog';
import { ItemCard } from '../../shared/item-card';
import { SkeletonGrid } from '../../shared/states';

export interface CalendarDay {
  /** yyyy-MM-dd, o null para los huecos antes del día 1 y después del último. */
  date: string | null;
  day: number | null;
  items: ItemCardView[];
  /** Lo mismo, con las cartas de un mismo set juntas. */
  entries: ReleaseEntry[];
  /** Lo que se ha apuntado la persona (ADR-244). */
  notes: CalendarNoteView[];
}

/** Lo que sale un día: un item suelto o, en las cartas, un set entero. */
export interface ReleaseEntry {
  key: string;
  /** Nombre del set si son sus cartas. */
  set?: string;
  items: ItemCardView[];
}

/** A partir de cuántas cartas de un set el mismo día se enseñan juntas. */
const SET_MIN = 3;

function setOf(i: ItemCardView): string | null {
  const v = i.attributes?.['set'];
  return typeof v === 'string' && v.trim() ? v.trim() : null;
}

/**
 * Un set de cartas sale entero el mismo día (cientos de cartas): va en una sola entrada, en el
 * sitio de su primera carta. El resto, uno a uno.
 */
export function groupBySet(items: ItemCardView[]): ReleaseEntry[] {
  const bySet = new Map<string, ItemCardView[]>();
  for (const i of items) {
    const set = setOf(i);
    if (set) {
      const key = i.contentType + '|' + set;
      bySet.set(key, [...(bySet.get(key) ?? []), i]);
    }
  }
  const out: ReleaseEntry[] = [];
  const placed = new Set<string>();
  for (const i of items) {
    const set = setOf(i);
    const key = set ? i.contentType + '|' + set : '';
    const group = key ? (bySet.get(key) ?? []) : [];
    if (set && group.length >= SET_MIN) {
      if (!placed.has(key)) {
        placed.add(key);
        out.push({ key: 'set|' + key, set, items: group });
      }
    } else {
      out.push({ key: i.id, items: [i] });
    }
  }
  return out;
}

/** Mes siguiente o anterior de {@code yyyy-MM}. */
export function shiftMonth(month: string, delta: number): string {
  const [y, m] = month.split('-').map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

/** Semanas (de lunes a domingo) de un mes con los lanzamientos y los apuntes de cada día. */
export function calendarWeeks(
  month: string,
  items: ItemCardView[],
  notes: CalendarNoteView[] = [],
): CalendarDay[][] {
  const [y, m] = month.split('-').map(Number);
  const days = new Date(y, m, 0).getDate();
  const offset = (new Date(y, m - 1, 1).getDay() + 6) % 7; // lunes = 0
  const cells: CalendarDay[] = Array.from({ length: offset }, () => ({
    date: null,
    day: null,
    items: [],
    entries: [],
    notes: [],
  }));
  for (let d = 1; d <= days; d++) {
    const date = `${month}-${String(d).padStart(2, '0')}`;
    const today = items.filter((i) => i.releaseDate === date);
    cells.push({
      date,
      day: d,
      items: today,
      entries: groupBySet(today),
      notes: notes.filter((n) => n.day === date),
    });
  }
  while (cells.length % 7) cells.push({ date: null, day: null, items: [], entries: [], notes: [] });
  const weeks: CalendarDay[][] = [];
  for (let i = 0; i < cells.length; i += 7) weeks.push(cells.slice(i, i + 7));
  return weeks;
}

/**
 * Calendario de lanzamientos de un hobby (/h/:hobby/releases, ADR-103): lo que sale cada mes según
 * el catálogo, en calendario o en lista, y lo que cada persona se apunta (ADR-244). Lo que tienes o quieres se marca; el día que sale algo de tu
 * lista de deseos te llega un aviso.
 */
@Component({
  selector: 'hc-releases',
  imports: [
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    TranslocoDirective,
    ItemCard,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('releases.title') }}</h1>
      <p class="lead">{{ t('releases.lead') }}</p>
      <div class="bar">
        <button
          mat-icon-button
          type="button"
          (click)="move(-1)"
          [attr.aria-label]="t('releases.previous')"
        >
          <mat-icon>chevron_left</mat-icon>
        </button>
        <h2 class="month" aria-live="polite">{{ monthName() }}</h2>
        <button
          mat-icon-button
          type="button"
          (click)="move(1)"
          [attr.aria-label]="t('releases.next')"
        >
          <mat-icon>chevron_right</mat-icon>
        </button>
        <span class="spacer"></span>
        <button mat-flat-button type="button" (click)="note(defaultDay())">
          <mat-icon>edit_calendar</mat-icon>{{ t('releases.note.action') }}
        </button>
        <mat-button-toggle-group
          [value]="view()"
          (change)="view.set($event.value)"
          [attr.aria-label]="t('releases.view')"
          hideSingleSelectionIndicator
        >
          <mat-button-toggle value="calendar"
            ><mat-icon>calendar_month</mat-icon> {{ t('releases.calendar') }}</mat-button-toggle
          >
          <mat-button-toggle value="list"
            ><mat-icon>view_list</mat-icon> {{ t('releases.list') }}</mat-button-toggle
          >
        </mat-button-toggle-group>
      </div>

      <!-- El calendario se dibuja siempre, aunque no salga nada ese mes (ADR-178) -->
      @if (!loading() && items().length === 0 && notes().length === 0) {
        <p class="nothing" role="status">
          <mat-icon aria-hidden="true">event_busy</mat-icon>
          <span>{{ t('releases.emptyText') }}</span>
        </p>
      }
      @if (view() === 'calendar' || (!loading() && items().length === 0 && notes().length === 0)) {
        <table class="calendar">
          <caption class="visually-hidden">
            {{
              t('releases.caption', { month: monthName() })
            }}
          </caption>
          <thead>
            <tr>
              @for (d of weekdays(); track $index) {
                <th scope="col">{{ d }}</th>
              }
            </tr>
          </thead>
          <tbody>
            @for (week of weeks(); track $index) {
              <tr>
                @for (c of week; track $index) {
                  <td [class.empty]="!c.date" [class.today]="c.date === today">
                    @if (c.day) {
                      <!-- Tocar el número apunta algo ese día -->
                      <button
                        type="button"
                        class="num"
                        [attr.aria-label]="t('releases.note.addOn', { day: dayName(c.date!) })"
                        (click)="note(c.date!)"
                      >
                        {{ c.day }}
                      </button>
                      @for (n of c.notes; track n.id) {
                        <button type="button" class="release note" (click)="note(n.day, n)">
                          {{ n.time }} {{ n.title }}
                        </button>
                      }
                      @for (e of c.entries; track e.key) {
                        @let i = e.items[0];
                        @if (e.set) {
                          <a class="release set" [routerLink]="['/h', i.hobby, 'items', i.id]">{{
                            t('releases.setOf', { set: e.set, count: e.items.length })
                          }}</a>
                        } @else {
                          <a
                            class="release"
                            [class.wished]="mine.wishlist().has(i.id)"
                            [class.owned]="mine.collection().has(i.id)"
                            [routerLink]="['/h', i.hobby, 'items', i.id]"
                            >{{ i.title }}</a
                          >
                        }
                      }
                    }
                  </td>
                }
              </tr>
            }
          </tbody>
        </table>
      } @else if (loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else {
        @for (d of days(); track d.date) {
          <section [attr.data-day]="d.date">
            <h3>{{ dayName(d.date!) }}</h3>
            <div class="list">
              @for (n of d.notes; track n.id) {
                <button type="button" class="note-row" (click)="note(n.day, n)">
                  <mat-icon aria-hidden="true">event_note</mat-icon>
                  <span>
                    <strong>{{ n.time }} {{ n.title }}</strong>
                    @if (n.notes) {
                      <small>{{ n.notes }}</small>
                    }
                  </span>
                </button>
              }
              @for (e of d.entries; track e.key) {
                @if (e.set) {
                  <div class="set-group">
                    <h4>{{ t('releases.setOf', { set: e.set, count: e.items.length }) }}</h4>
                    @for (i of shown(e); track i.id) {
                      <hc-item-card [item]="i" layout="list" />
                    }
                    @if (shown(e).length < e.items.length) {
                      <button mat-button type="button" (click)="open(e.key)">
                        {{ t('releases.showAll', { count: e.items.length }) }}
                      </button>
                    }
                  </div>
                } @else {
                  <hc-item-card [item]="e.items[0]" layout="list" />
                }
              }
            </div>
          </section>
        }
      }
    </ng-container>
  `,
  styles: `
    section {
      /* Lo que ocupan la barra y las pestañas pegadas arriba */
      scroll-margin-top: 130px;
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: -8px 0 16px;
    }
    .nothing {
      display: flex;
      align-items: center;
      gap: 8px;
      margin: 0 0 12px;
      color: var(--mat-sys-on-surface-variant);
    }
    .visually-hidden {
      position: absolute;
      width: 1px;
      height: 1px;
      overflow: hidden;
      clip: rect(0 0 0 0);
      white-space: nowrap;
    }
    .bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      margin-bottom: 12px;
    }
    .month {
      margin: 0;
      min-width: 10ch;
      text-align: center;
      font: var(--mat-sys-title-large);
    }
    .month::first-letter,
    h3::first-letter {
      text-transform: uppercase;
    }
    .spacer {
      flex: 1;
    }
    .calendar {
      width: 100%;
      table-layout: fixed;
      border-collapse: collapse;
      th {
        font: var(--mat-sys-label-medium);
        color: var(--mat-sys-on-surface-variant);
        padding: 4px;
      }
      td {
        vertical-align: top;
        height: 88px;
        padding: 4px;
        border: 1px solid var(--mat-sys-outline-variant);
        overflow: hidden;
      }
      td.empty {
        background: var(--mat-sys-surface-container-low);
      }
      td.today .num {
        background: var(--mat-sys-primary);
        color: var(--mat-sys-on-primary);
        border-radius: var(--hc-control-radius);
        padding: 0 6px;
      }
    }
    .num {
      display: inline-block;
      min-width: 28px;
      padding: 2px 4px;
      border: 0;
      border-radius: var(--hc-control-radius);
      background: none;
      color: inherit;
      text-align: left;
      cursor: pointer;
      &:hover {
        background: var(--mat-sys-surface-container-high);
      }
      font: var(--mat-sys-label-large);
      margin-bottom: 2px;
    }
    .release {
      display: block;
      font: var(--mat-sys-body-small);
      padding: 2px 4px;
      margin-top: 2px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      text-decoration: none;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    button.release {
      width: 100%;
      border: 0;
      text-align: left;
      cursor: pointer;
    }
    .release.note {
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
    }
    .note-row {
      display: flex;
      align-items: center;
      gap: 12px;
      width: 100%;
      padding: 12px 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-left: 4px solid var(--mat-sys-primary);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      font: inherit;
      text-align: left;
      cursor: pointer;
      span {
        display: grid;
        min-width: 0;
        overflow-wrap: anywhere;
      }
      small {
        color: var(--mat-sys-on-surface-variant);
        white-space: pre-line;
      }
    }
    .release.wished {
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      font-weight: 600;
    }
    .release.owned {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    h3 {
      font: var(--mat-sys-title-medium);
      margin: 16px 0 8px;
    }
    .list {
      display: grid;
      gap: 8px;
    }
    .release.set {
      font-weight: 600;
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .set-group {
      display: grid;
      gap: 8px;
      h4 {
        font: var(--mat-sys-title-small);
        margin: 4px 0 0;
      }
      button {
        justify-self: start;
      }
    }
    @media (max-width: 700px) {
      .calendar td {
        height: 64px;
      }
    }
  `,
})
export class Releases {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  protected readonly mine = inject(MyItems);
  private readonly sections = inject(HobbySections);
  private readonly dialog = inject(MatDialog);
  readonly hobby = input.required<string>();
  /** Mes al que lleva un aviso (?month=yyyy-MM). */
  readonly askedMonth = input<string>(undefined, { alias: 'month' });
  /** Sección elegida del hobby (p. ej. un juego de cartas, ADR-124). */
  private readonly section = computed(() => this.sections.current(this.hobby())?.code);
  protected readonly today = (() => {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  })();
  protected readonly month = signal(this.today.slice(0, 7));
  protected readonly view = signal<'calendar' | 'list'>(
    typeof window !== 'undefined' && window.innerWidth < 700 ? 'list' : 'calendar',
  );
  protected readonly items = signal<ItemCardView[]>([]);
  protected readonly notes = signal<CalendarNoteView[]>([]);
  protected readonly loading = signal(true);
  protected readonly weeks = computed(() =>
    calendarWeeks(this.month(), this.items(), this.notes()),
  );
  protected readonly days = computed(() =>
    this.weeks()
      .flat()
      .filter((c) => c.items.length || c.notes.length),
  );
  protected readonly weekdays = computed(() => {
    const fmt = new Intl.DateTimeFormat(this.language.current(), { weekday: 'short' });
    // 2024-01-01 fue lunes
    return Array.from({ length: 7 }, (_, i) => fmt.format(new Date(2024, 0, 1 + i)));
  });
  protected readonly monthName = computed(() => {
    const [y, m] = this.month().split('-').map(Number);
    return new Intl.DateTimeFormat(this.language.current(), {
      month: 'long',
      year: 'numeric',
    }).format(new Date(y, m - 1, 1));
  });

  constructor() {
    keepSignals('releases', { month: this.month, view: this.view });
    effect(() => {
      const asked = this.askedMonth();
      if (asked && /^\d{4}-(0[1-9]|1[0-2])$/.test(asked)) this.month.set(asked);
    });
    effect(() => {
      const hobby = this.hobby();
      const month = this.month();
      const section = this.section();
      untracked(() => this.load(hobby, month, section));
    });
  }

  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);
  private readonly injector = inject(Injector);
  private shownToday = false;

  /** La lista del mes en curso se abre por hoy (o lo siguiente que sale), no por el día 1. */
  private goToToday(month: string): void {
    if (this.shownToday || month !== this.today.slice(0, 7) || this.view() !== 'list') return;
    this.shownToday = true;
    const next = this.days().find((d) => d.date! >= this.today)?.date;
    if (!next || next === this.days()[0].date) return;
    afterNextRender(
      () =>
        this.host.nativeElement
          .querySelector(`[data-day="${next}"]`)
          ?.scrollIntoView({ block: 'start' }),
      { injector: this.injector },
    );
  }

  /** Sets desplegados en la lista. */
  private readonly opened = signal<ReadonlySet<string>>(new Set());

  /** De un set, las primeras cartas; todas si se ha desplegado. */
  protected shown(e: ReleaseEntry): ItemCardView[] {
    return this.opened().has(e.key) ? e.items : e.items.slice(0, 6);
  }

  protected open(key: string): void {
    this.opened.update((all) => new Set([...all, key]));
  }

  /** Hoy, si se está viendo este mes; si no, el día 1 del que se ve. */
  protected defaultDay(): string {
    return this.today.startsWith(this.month()) ? this.today : this.month() + '-01';
  }

  protected note(day: string, note?: CalendarNoteView): void {
    this.dialog
      .open<CalendarNoteDialog, CalendarNoteData, string>(CalendarNoteDialog, {
        data: { hobby: this.hobby(), section: this.section(), day, note },
        width: '480px',
      })
      .afterClosed()
      .subscribe((touched) => {
        if (!touched) return;
        // Al mes en el que ha quedado, para que se vea
        if (!note && !touched.startsWith(this.month())) this.month.set(touched.slice(0, 7));
        else void this.loadNotes(this.hobby(), this.month(), this.section());
      });
  }

  protected move(delta: number): void {
    this.month.set(shiftMonth(this.month(), delta));
  }

  protected dayName(date: string): string {
    const [y, m, d] = date.split('-').map(Number);
    return new Intl.DateTimeFormat(this.language.current(), {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    }).format(new Date(y, m - 1, d));
  }

  private async loadNotes(hobby: string, month: string, section?: string): Promise<void> {
    const notes = await this.api
      .invoke(listCalendarNotes, { hobby, month, section })
      .catch(() => [] as CalendarNoteView[]);
    if (month === this.month()) this.notes.set(notes);
  }

  private async load(hobby: string, month: string, section?: string): Promise<void> {
    this.loading.set(true);
    try {
      const [items] = await Promise.all([
        this.api.invoke(listHobbyReleases, { slug: hobby, month, section }),
        this.loadNotes(hobby, month, section),
      ]);
      this.items.set(items);
    } catch {
      this.items.set([]);
    } finally {
      this.loading.set(false);
      this.goToToday(month);
    }
  }
}
