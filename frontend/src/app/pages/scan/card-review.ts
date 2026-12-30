import { DatePipe } from '@angular/common';
import { SmallImage } from '../../shared/small-image';
import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { changeCardScans } from '../../api/fn/card-scans-controller/change-card-scans';
import { listCardScans } from '../../api/fn/card-scans-controller/list-card-scans';
import { reviewCardScans } from '../../api/fn/card-scans-controller/review-card-scans';
import { undoCardScan } from '../../api/fn/card-scans-controller/undo-card-scan';
import { findItemsByText } from '../../api/fn/item-scan-controller/find-items-by-text';
import { CardScanView } from '../../api/models/card-scan-view';
import { MyItems } from '../../core/collection/my-items.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { BackLink } from '../../shared/back-link';
import { keepSignals } from '../../core/navigation/back.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { cardLanguageName } from '../../shared/card-language';
import { CardCondition } from '../../shared/scan/card-scans.service';
import {
  CardResult,
  CardResultAnswer,
  CardResultData,
  footerOf,
} from '../../shared/scan/card-result';
import { CARD_CONDITIONS } from './card-scan';
import { NotificationService } from '../../core/notifications/notification.service';
import { CardOptions } from '../../shared/scan/card-options';
import { PhoneCamera } from '../../shared/scan/phone-camera';
import { Loading } from '../../shared/loading';

type Filter = 'all' | 'choose' | 'language' | 'reprint';
const PAGE = 60;

/**
 * Revisar lo escaneado (ADR-214): cada copia que entró sola en la colección, con su idioma, su estado
 * y la carta que es. Se corrigen de una en una o varias a la vez, y al darlas por buenas pierden la
 * marca.
 */
@Component({
  selector: 'hc-card-review',
  imports: [
    CardOptions,
    DatePipe,
    PhoneCamera,
    SmallImage,
    BackLink,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatMenuModule,
    Loading,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <a class="back" [hcBack]="['/h', hobby(), 'scan']">
        <mat-icon>arrow_back</mat-icon>{{ t('scan.title') }}
      </a>
      <h1 class="page-title">{{ t('scan.review.title') }}</h1>
      @if (someChosen()) {
        <p class="muted">{{ t('scan.review.lead') }}</p>
      }
      @if (loading()) {
        <hc-loading />
      } @else if (error(); as e) {
        <p class="notice error" role="alert">
          {{ t(e) }}
          <button mat-button (click)="load()">{{ t('common.retry') }}</button>
        </p>
      } @else {
        @if (scans().length) {
          <mat-chip-listbox
            class="hc-scroll-chips"
            hideSingleSelectionIndicator
            [value]="filter()"
            (change)="setFilter($event.value ?? 'all')"
            [attr.aria-label]="t('scan.review.show')"
          >
            @for (f of filters(); track f.code) {
              <mat-chip-option [value]="f.code">
                {{ t('scan.review.filters.' + f.code) }} ({{ f.count }})
              </mat-chip-option>
            }
          </mat-chip-listbox>

          <div class="all">
            <mat-checkbox
              [checked]="allPicked()"
              [indeterminate]="picked().size > 0 && !allPicked()"
              (change)="pickAll($event.checked)"
              >{{
                picked().size
                  ? t('bulk.selected', { count: picked().size })
                  : t('scan.review.pickAll', { count: shown().length })
              }}</mat-checkbox
            >
            <span class="spacer"></span>
            @if (picked().size) {
              <button mat-stroked-button [matMenuTriggerFor]="tongues" [disabled]="busy()">
                <mat-icon>translate</mat-icon>{{ t('cardLanguage.label') }}
              </button>
              <button mat-stroked-button [matMenuTriggerFor]="states" [disabled]="busy()">
                <mat-icon>grade</mat-icon>{{ t('itemActions.condition') }}
              </button>
            }
            @if (someChosen()) {
              <button mat-flat-button (click)="approve(targets())" [disabled]="busy()">
                <mat-icon>done_all</mat-icon
                >{{ t(picked().size ? 'scan.review.approve' : 'scan.review.approveAll') }}
              </button>
            }
            <mat-menu #tongues="matMenu">
              @for (l of languages(); track l.code) {
                <button mat-menu-item (click)="change(targets(), { language: l.code })">
                  {{ l.name }}
                </button>
              }
            </mat-menu>
            <mat-menu #states="matMenu">
              @for (c of conditions; track c) {
                <button mat-menu-item (click)="change(targets(), { condition: c })">
                  {{ t('itemActions.conditions.' + c) }}
                </button>
              }
            </mat-menu>
          </div>
        }
        <div class="side">
          <hc-phone-camera plain [hobby]="hobby()" />
          @if (scans().length) {
            <ul>
              @for (s of page(); track s.id) {
                <li animate.leave="hc-leave-row" [class.choosing]="!s.item">
                  <mat-checkbox
                    [checked]="picked().has(s.id)"
                    (change)="pick(s.id, $event.checked)"
                    [aria-label]="
                      t('bulk.pick', { title: s.item?.title ?? t('scan.cards.state.choose') })
                    "
                  />
                  @if (s.item; as i) {
                    @if (i.coverUrl) {
                      <img [src]="i.coverUrl | smallImage" alt="" loading="lazy" />
                    } @else {
                      <span class="nocover"><mat-icon>style</mat-icon></span>
                    }
                    <div class="info">
                      <a [routerLink]="['/h', i.hobby, 'items', i.id]">{{ i.title }}</a>
                      <small>{{ i.detail }}</small>
                      @if (!s.sure) {
                        <small class="doubt">{{ t('scan.cards.reprint') }}</small>
                      }
                    </div>
                    <div class="edit">
                      <mat-form-field subscriptSizing="dynamic">
                        <mat-label>{{ t('cardLanguage.label') }}</mat-label>
                        <mat-select
                          [value]="s.language ?? null"
                          (selectionChange)="change([s.id], { language: $event.value })"
                        >
                          @for (l of languages(); track l.code) {
                            <mat-option [value]="l.code">{{ l.name }}</mat-option>
                          }
                        </mat-select>
                      </mat-form-field>
                      <mat-form-field subscriptSizing="dynamic">
                        <mat-label>{{ t('itemActions.condition') }}</mat-label>
                        <mat-select
                          [value]="s.condition ?? null"
                          (selectionChange)="change([s.id], { condition: $event.value })"
                        >
                          @for (c of conditions; track c) {
                            <mat-option [value]="c">{{
                              t('itemActions.conditions.' + c)
                            }}</mat-option>
                          }
                        </mat-select>
                      </mat-form-field>
                    </div>
                  } @else {
                    <div class="info">
                      <strong>{{ t('scan.cards.state.choose') }}</strong>
                      <small>
                        @if (s.read) {
                          {{ t('scan.review.read', { text: s.read }) }} ·
                        }
                        {{ s.createdAt | date: 'd MMM, HH:mm' : undefined : ui.current() }}
                      </small>
                      <hc-card-options
                        [cards]="s.alternatives"
                        [disabled]="busy()"
                        (choose)="change([s.id], { itemId: $event.id })"
                      />
                      <button mat-stroked-button class="none-of" (click)="other(s)">
                        <mat-icon>search</mat-icon>{{ t('scan.review.noneOf') }}
                      </button>
                    </div>
                  }
                  <div class="acts">
                    @if (s.item) {
                      <button
                        mat-icon-button
                        (click)="other(s)"
                        [attr.aria-label]="t('scan.cards.other')"
                      >
                        <mat-icon>search</mat-icon>
                      </button>
                    }
                    <button
                      mat-icon-button
                      (click)="remove(s)"
                      [attr.aria-label]="t('scan.review.remove')"
                    >
                      <mat-icon>delete</mat-icon>
                    </button>
                    @if (s.item) {
                      <button
                        mat-icon-button
                        (click)="approve([s.id])"
                        [attr.aria-label]="t('scan.review.ok')"
                      >
                        <mat-icon>check</mat-icon>
                      </button>
                    }
                  </div>
                </li>
              }
            </ul>
          } @else {
            <div class="none">
              <mat-icon>task_alt</mat-icon>
              <p>{{ t('scan.review.empty') }}</p>
              <a mat-flat-button [routerLink]="['/h', hobby(), 'scan']">
                <mat-icon>photo_camera</mat-icon>{{ t('scan.review.goOn') }}
              </a>
            </div>
          }
        </div>
        @if (page().length < shown().length) {
          <div class="more">
            <button mat-stroked-button (click)="limit.set(limit() + size)">
              {{ t('catalog.more') }}
            </button>
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .none {
      display: grid;
      justify-items: center;
      gap: 8px;
      padding: 48px 16px;
      text-align: center;
      > mat-icon {
        width: 48px;
        height: 48px;
        font-size: 48px;
        color: var(--mat-sys-primary);
      }
    }
    .all {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin: 12px 0;
    }
    .spacer {
      flex: 1;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      padding: 10px 0;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    img,
    .nocover {
      flex: none;
      width: 60px;
      height: 84px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
    }
    .nocover {
      display: grid;
      place-items: center;
      overflow: hidden;
      background: var(--mat-sys-surface-container);
      font: var(--mat-sys-label-small);
    }
    .info {
      flex: 1 1 140px;
      min-width: 0;
      display: flex;
      flex-direction: column;
      a {
        font-weight: 600;
        overflow-wrap: anywhere;
      }
      small {
        color: var(--mat-sys-on-surface-variant);
      }
      .doubt {
        color: var(--mat-sys-tertiary);
      }
    }
    .edit {
      display: flex;
      flex: 0 1 340px;
      min-width: 0;
      gap: 8px;
      mat-form-field {
        flex: 1 1 0;
        min-width: 0;
      }
    }
    .choosing {
      align-items: flex-start;
    }
    hc-card-options {
      margin: 4px 0 8px;
    }
    .none-of {
      align-self: flex-start;
    }
    hc-phone-camera {
      display: block;
      &:not(:empty) {
        margin: 12px 0;
      }
    }
    /* Al lado y siempre a la vista: se va leyendo y revisando a la vez */
    @media (min-width: 1100px) {
      .side {
        display: flex;
        align-items: flex-start;
        gap: 24px;
        > :is(ul, .none) {
          flex: 1;
          min-width: 0;
        }
        hc-phone-camera {
          order: 1;
          flex: none;
          max-width: 55%;
          position: sticky;
          top: 80px;
        }
      }
    }
    .acts {
      display: flex;
      flex: none;
      margin-left: auto;
    }
    .more {
      display: grid;
      justify-content: center;
      margin: 16px 0;
    }
    @media (max-width: 720px) {
      .edit {
        order: 3;
        flex: 1 1 100%;
      }
    }
  `,
})
export class CardReview {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly ui = inject(LanguageService);
  private readonly mine = inject(MyItems);
  private readonly preferences = inject(RecordPreferences);
  private readonly sections = inject(HobbySections);

  readonly hobby = input.required<string>();
  private readonly section = computed(() => this.sections.current(this.hobby())?.code);

  protected readonly scans = signal<CardScanView[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly filter = signal<Filter>('all');
  protected readonly size = PAGE;
  protected readonly limit = signal(PAGE);
  protected readonly picked = signal<ReadonlySet<string>>(new Set());
  protected readonly conditions: readonly CardCondition[] = CARD_CONDITIONS;
  protected readonly languages = computed(() =>
    this.preferences.value().cardLanguages.map((code) => ({
      code,
      name: cardLanguageName(code, this.ui.current()),
    })),
  );
  protected readonly filters = computed(() =>
    (['all', 'choose', 'language', 'reprint'] as const)
      .map((code) => ({ code, count: this.scans().filter((s) => matches(s, code)).length }))
      .filter((f) => f.count || f.code === 'all' || f.code === this.filter()),
  );
  protected readonly shown = computed(() => this.scans().filter((s) => matches(s, this.filter())));
  protected readonly page = computed(() => this.shown().slice(0, this.limit()));
  protected readonly allPicked = computed(
    () => this.shown().length > 0 && this.shown().every((s) => this.picked().has(s.id)),
  );
  /** Las elegidas o, sin elegir ninguna, todas las que se están viendo. */
  protected readonly targets = computed(() =>
    this.shown()
      .filter((s) => !this.picked().size || this.picked().has(s.id))
      .map((s) => s.id),
  );

  /** Alguna está ya en la colección; las que faltan por elegir, no. */
  protected readonly someChosen = computed(() => this.shown().some((x) => x.item));

  constructor() {
    keepSignals('scan-review', { filter: this.filter, limit: this.limit });
    void this.preferences.load();
    effect(() => {
      this.hobby();
      this.section();
      untracked(() => void this.load());
    });
    // Lo que se lee con el móvil sale aquí según llega (ADR-361)
    const news = inject(NotificationService);
    const first = news.scans();
    let soon: ReturnType<typeof setTimeout> | undefined;
    inject(DestroyRef).onDestroy(() => clearTimeout(soon));
    effect(() => {
      const scan = news.scans();
      if (!scan?.added || scan === first || scan.hobby !== untracked(this.hobby)) return;
      clearTimeout(soon);
      soon = setTimeout(() => void this.refresh(), 300);
    });
  }

  /** Las nuevas, sin tocar lo que se está haciendo. */
  private async refresh(): Promise<void> {
    try {
      const all = await this.api.invoke(listCardScans, {
        hobby: this.hobby(),
        section: this.section(),
      });
      if (!this.busy()) this.scans.set(all);
    } catch {
      // Ya saldrán al volver a entrar
    }
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      this.scans.set(
        await this.api.invoke(listCardScans, { hobby: this.hobby(), section: this.section() }),
      );
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.loading.set(false);
    }
  }

  protected setFilter(filter: Filter): void {
    this.filter.set(filter);
    this.limit.set(PAGE);
    this.picked.set(new Set());
  }

  protected pick(id: string, on: boolean): void {
    this.picked.update((all) => {
      const next = new Set(all);
      if (on) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  protected pickAll(on: boolean): void {
    this.picked.set(new Set(on ? this.shown().map((s) => s.id) : []));
  }

  protected async change(
    ids: string[],
    change: { language?: string; condition?: CardCondition; itemId?: string },
  ): Promise<boolean> {
    return this.run(async () => {
      const saved = new Map(
        (await this.api.invoke(changeCardScans, { body: { ids, ...change } })).map((s) => [
          s.id,
          s,
        ]),
      );
      this.scans.update((all) => all.map((s) => saved.get(s.id) ?? s));
      if (change.itemId) void this.mine.reload();
    });
  }

  /** Están bien. Las que faltan por elegir se quedan. */
  protected approve(ids: string[]): Promise<boolean> {
    const chosen = new Set(ids);
    const ready = this.scans().filter((s) => chosen.has(s.id) && s.item);
    if (!ready.length) {
      this.say('scan.review.chooseFirst');
      return Promise.resolve(false);
    }
    return this.run(async () => {
      await this.api.invoke(reviewCardScans, { body: { ids: ready.map((s) => s.id) } });
      this.drop(ready.map((s) => s.id));
      this.say('scan.review.done', { count: ready.length });
    });
  }

  protected remove(scan: CardScanView): Promise<boolean> {
    return this.run(async () => {
      await this.api.invoke(undoCardScan, { id: scan.id });
      this.drop([scan.id]);
      if (scan.item) this.say('scan.cards.undone', { title: scan.item.title });
    });
  }

  private drop(ids: string[]): void {
    const gone = new Set(ids);
    this.scans.update((all) => all.filter((s) => !gone.has(s.id)));
    this.picked.set(new Set());
    void this.mine.reload();
  }

  /** Es otra carta: las parecidas o, si no está entre ellas, por nombre y número. */
  protected other(scan: CardScanView): void {
    const items = [...(scan.item ? [scan.item] : []), ...scan.alternatives];
    this.dialog.open<CardResult, CardResultData, CardResultAnswer>(CardResult, {
      width: '480px',
      maxWidth: '96vw',
      autoFocus: 'dialog',
      data: {
        items,
        exactId: scan.sure ? (scan.item?.id ?? null) : null,
        byHand: true,
        error: null,
        hobby: this.hobby(),
        search: async (name, number) =>
          (
            await this.api.invoke(findItemsByText, {
              body: {
                hobby: this.hobby(),
                section: this.section(),
                text: name,
                footer: footerOf(number),
              },
            })
          ).items,
        add: (card) => this.change([scan.id], { itemId: card.id }),
      },
    });
  }

  private async run(action: () => Promise<void>): Promise<boolean> {
    this.busy.set(true);
    try {
      await action();
      return true;
    } catch (e) {
      this.say(problemKey(e));
      // Lo que se ve tiene que ser lo que hay
      void this.load();
      return false;
    } finally {
      this.busy.set(false);
    }
  }

  private say(key: string, params: Record<string, unknown> = {}): void {
    this.snack.open(this.i18n.translate(key, params), undefined, { duration: 3500 });
  }
}

function matches(scan: CardScanView, filter: Filter): boolean {
  switch (filter) {
    case 'choose':
      return !scan.item;
    case 'language':
      return !!scan.item && !scan.language;
    case 'reprint':
      return !!scan.item && !scan.sure;
    default:
      return true;
  }
}
