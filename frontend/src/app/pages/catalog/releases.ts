import { keepSignals } from '../../core/navigation/back.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listCalendarNotes } from '../../api/fn/calendar-controller/list-calendar-notes';
import { listAwaitedReleases } from '../../api/fn/calendar-controller/list-awaited-releases';
import { listHobbyReleases } from '../../api/fn/release-calendar-controller/list-hobby-releases';
import { CalendarNoteView } from '../../api/models/calendar-note-view';
import { ItemCardView } from '../../api/models/item-card-view';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import { ReleaseReminders } from '../../core/collection/release-reminders.service';
import { LanguageService } from '../../core/i18n/language.service';
import { CalendarNoteData, CalendarNoteDialog } from '../../shared/calendar-note-dialog';
import { SmallImage } from '../../shared/small-image';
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
  /** Lo que espera con la campanita puesta (ADR-301): va aparte, delante del resto. */
  awaited: Awaited[];
}

/** Algo que aún no ha salido y de lo que se ha pedido aviso. */
export interface Awaited {
  id: string;
  hobby: string;
  title: string;
  releaseDate?: string;
  coverUrl?: string;
  detail?: string;
}

/**
 * Lo que se espera, por fecha: lo que dice el servidor y lo recién marcado en la lista de este mes; sin lo
 * que ya no tiene la campanita.
 */
export function awaitedFrom(
  known: Awaited[],
  month: Awaited[],
  marked: ReadonlySet<string>,
): Awaited[] {
  const all = new Map([...month, ...known].filter((i) => marked.has(i.id)).map((i) => [i.id, i]));
  return [...all.values()]
    .filter((i) => i.releaseDate)
    .sort((a, b) => a.releaseDate!.localeCompare(b.releaseDate!) || a.title.localeCompare(b.title));
}

/** Días de una fecha (aaaa-mm-dd) a otra. */
export function daysBetween(from: string, to: string): number {
  return Math.round((Date.parse(to) - Date.parse(from)) / 86_400_000);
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
  awaited: Awaited[] = [],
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
    awaited: [],
  }));
  const waiting = new Set(awaited.map((i) => i.id));
  for (let d = 1; d <= days; d++) {
    const date = `${month}-${String(d).padStart(2, '0')}`;
    const today = items.filter((i) => i.releaseDate === date && !waiting.has(i.id));
    cells.push({
      date,
      day: d,
      items: today,
      entries: groupBySet(today),
      notes: notes.filter((n) => n.day === date),
      awaited: awaited.filter((i) => i.releaseDate === date),
    });
  }
  while (cells.length % 7)
    cells.push({ date: null, day: null, items: [], entries: [], notes: [], awaited: [] });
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
    SmallImage,
    TranslocoDirective,
    ItemCard,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('releases.title') }}</h1>
      <p class="lead">{{ t('releases.lead') }}</p>
      @if (awaited().length) {
        <!-- Lo pendiente, sea del mes que sea: se ve sin ir pasando meses (ADR-301) -->
        <section class="awaited" aria-labelledby="awaited-title">
          <h2 id="awaited-title">
            <mat-icon aria-hidden="true">notifications_active</mat-icon>{{ t('releases.awaited') }}
          </h2>
          <ul>
            @for (i of awaitedAll() ? awaited() : awaited().slice(0, 4); track i.id) {
              <li animate.leave="hc-leave-row">
                <a [routerLink]="['/h', i.hobby, 'items', i.id]">
                  <span class="cover">
                    @if (i.coverUrl) {
                      <img [src]="i.coverUrl | smallImage" alt="" loading="lazy" />
                    } @else {
                      <mat-icon aria-hidden="true">event</mat-icon>
                    }
                  </span>
                  <span class="what">
                    <strong>{{ i.title }}</strong>
                    <small>{{ dayName(i.releaseDate!) }}</small>
                  </span>
                  <span class="left">{{ t('releases.daysLeft', { count: left(i) }) }}</span>
                </a>
                <button
                  mat-icon-button
                  type="button"
                  (click)="reminders.toggle(i.id)"
                  [attr.aria-label]="t('releases.forget', { title: i.title })"
                >
                  <mat-icon>notifications_off</mat-icon>
                </button>
              </li>
            }
          </ul>
          @if (awaited().length > 4) {
            <button mat-button type="button" (click)="awaitedAll.set(!awaitedAll())">
              {{
                awaitedAll()
                  ? t('releases.showLess')
                  : t('releases.showAll', { count: awaited().length })
              }}
            </button>
          }
        </section>
      }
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
        <button
          mat-icon-button
          type="button"
          (click)="link()"
          [attr.aria-label]="t('calendarLink.title')"
          [title]="t('calendarLink.title')"
        >
          <mat-icon>add_link</mat-icon>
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
      @if (!loading() && items().length === 0 && notes().length === 0 && !days().length) {
        <p class="nothing" role="status">
          <mat-icon aria-hidden="true">event_busy</mat-icon>
          <span>{{ t('releases.emptyText') }}</span>
        </p>
      }
      <!-- Pulsar un día añade un recordatorio (ADR-255). En la lista va reducido: solo marca los días con algo -->
      <table class="calendar" [class.mini]="view() === 'list'">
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
                    <button
                      type="button"
                      class="num"
                      [attr.aria-label]="t('releases.note.addOn', { day: dayName(c.date!) })"
                      (click)="note(c.date!)"
                    >
                      {{ c.day }}
                    </button>
                    <mat-icon class="plus" aria-hidden="true">add</mat-icon>
                    @for (n of c.notes; track n.id) {
                      <button type="button" class="release note" (click)="note(n.day, n)">
                        {{ n.time }} {{ n.title }}
                      </button>
                    }
                    @for (i of c.awaited; track i.id) {
                      <a class="release bell" [routerLink]="['/h', i.hobby, 'items', i.id]"
                        ><mat-icon inline aria-hidden="true">notifications_active</mat-icon
                        ><span class="visually-hidden">{{ t('releases.pending') }}: </span
                        >{{ i.title }}</a
                      >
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
      @if (view() === 'list' && loading()) {
        <hc-skeleton-grid [count]="4" layout="list" />
      } @else if (view() === 'list') {
        @if (earlier()) {
          <button mat-button type="button" (click)="past.set(true)">
            <mat-icon>expand_less</mat-icon>{{ t('releases.earlier') }}
          </button>
        }
        @for (d of listed(); track d.date) {
          <section>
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
              @for (i of d.awaited; track i.id) {
                <a class="note-row bell" [routerLink]="['/h', i.hobby, 'items', i.id]">
                  <mat-icon aria-hidden="true">notifications_active</mat-icon>
                  <span>
                    <strong>{{ i.title }}</strong>
                    <small>{{ t('releases.pendingLong') }}</small>
                  </span>
                </a>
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
        position: relative;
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
      font: var(--mat-sys-label-large);
      margin-bottom: 2px;
      /* Se pulsa el día entero; lo que hay dentro queda por encima */
      &::after {
        content: '';
        position: absolute;
        inset: 0;
      }
      &:focus-visible {
        outline: none;
        &::after {
          outline: 2px solid var(--mat-sys-primary);
          outline-offset: -2px;
        }
      }
    }
    .plus {
      position: absolute;
      top: 4px;
      right: 4px;
      width: 20px;
      height: 20px;
      font-size: 20px;
      color: var(--mat-sys-primary);
      opacity: 0;
      pointer-events: none;
    }
    td:has(.num:hover),
    td:has(.num:focus-visible) {
      background: var(--mat-sys-surface-container-high);
      .plus {
        opacity: 1;
      }
    }
    .release {
      position: relative;
      z-index: 1;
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
    .release.bell {
      background: var(--mat-sys-tertiary);
      color: var(--mat-sys-on-tertiary);
      font-weight: 600;
      mat-icon {
        margin-right: 2px;
        vertical-align: text-bottom;
      }
    }
    .awaited {
      max-width: 640px;
      margin-bottom: 16px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      h2 {
        display: flex;
        align-items: center;
        gap: 8px;
        margin: 0 0 4px;
        font: var(--mat-sys-title-medium);
        mat-icon {
          color: var(--mat-sys-tertiary);
        }
      }
      ul {
        margin: 0;
        padding: 0;
        list-style: none;
      }
      li {
        display: flex;
        align-items: center;
        gap: 4px;
      }
      a {
        display: flex;
        flex: 1;
        align-items: center;
        gap: 12px;
        min-width: 0;
        padding: 6px 0;
        color: inherit;
        text-decoration: none;
      }
      .cover {
        display: grid;
        flex: none;
        place-items: center;
        width: 36px;
        height: 48px;
        overflow: hidden;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface-container-high);
        img {
          width: 100%;
          height: 100%;
          object-fit: contain;
        }
      }
      .what {
        display: grid;
        flex: 1;
        min-width: 0;
        strong {
          overflow: hidden;
          font: var(--mat-sys-title-small);
          text-overflow: ellipsis;
          white-space: nowrap;
        }
        small {
          color: var(--mat-sys-on-surface-variant);
          &::first-letter {
            text-transform: uppercase;
          }
        }
      }
      .left {
        flex: none;
        font: var(--mat-sys-label-large);
      }
    }
    .note-row.bell {
      box-sizing: border-box;
      border-left-color: var(--mat-sys-tertiary);
      text-decoration: none;
      mat-icon {
        color: var(--mat-sys-tertiary);
      }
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
    /* Encima de la lista: el mes en pequeño, con una raya en los días con algo */
    .calendar.mini {
      max-width: 480px;
      margin-bottom: 8px;
      td {
        height: 44px;
        text-align: center;
        vertical-align: middle;
      }
      .num {
        text-align: center;
        margin: 0;
      }
      .plus,
      .release {
        display: none;
      }
      td:has(.release)::after {
        content: '';
        position: absolute;
        bottom: 4px;
        left: calc(50% - 8px);
        width: 16px;
        height: 3px;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-tertiary);
      }
      td:has(.release.note)::after {
        background: var(--mat-sys-primary);
      }
    }
  `,
})
export class Releases {
  private readonly api = inject(Api);
  private readonly language = inject(LanguageService);
  protected readonly mine = inject(MyItems);
  protected readonly reminders = inject(ReleaseReminders);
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
  private readonly asked = signal<Awaited[]>([]);
  /** Lo que se espera con la campanita, por fecha; al quitarla se va solo. */
  protected readonly awaited = computed(() =>
    awaitedFrom(this.asked(), this.items(), this.mine.reminders()).filter(
      (i) => i.releaseDate! >= this.today,
    ),
  );
  protected readonly awaitedAll = signal(false);
  protected readonly weeks = computed(() =>
    calendarWeeks(this.month(), this.items(), this.notes(), this.awaited()),
  );
  protected readonly days = computed(() =>
    this.weeks()
      .flat()
      .filter((c) => c.items.length || c.notes.length || c.awaited.length),
  );
  /** El mes en curso empieza en la lista por hoy; lo anterior, al pedirlo. */
  protected readonly past = signal(false);
  protected readonly listed = computed(() =>
    this.past() || !this.today.startsWith(this.month())
      ? this.days()
      : this.days().filter((d) => d.date! >= this.today),
  );
  protected readonly earlier = computed(() => this.listed().length < this.days().length);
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
      const section = this.section();
      untracked(() => {
        this.api
          .invoke(listAwaitedReleases, { hobby, section })
          .then((all) => {
            if (hobby === this.hobby() && section === this.section()) this.asked.set(all);
          })
          .catch(() => this.asked.set([]));
      });
    });
    effect(() => {
      const hobby = this.hobby();
      const month = this.month();
      const section = this.section();
      untracked(() => this.load(hobby, month, section));
    });
  }

  protected left(i: Awaited): number {
    return daysBetween(this.today, i.releaseDate!);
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

  /** El calendario, también en el del móvil (ADR-340). */
  protected async link(): Promise<void> {
    const { CalendarLinkDialog } = await import('./calendar-link-dialog');
    this.dialog.open(CalendarLinkDialog, { width: '480px', maxWidth: '96vw' });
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
    }
  }
}
