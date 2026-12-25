import { StarRating } from './star-rating';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getItemParts } from '../api/fn/engagement-controller/get-item-parts';
import { rateItemPart } from '../api/fn/engagement-controller/rate-item-part';
import { unrateItemPart } from '../api/fn/engagement-controller/unrate-item-part';
import { ItemPartView } from '../api/models/item-part-view';
import { ItemPartsView } from '../api/models/item-parts-view';
import { AuthService } from '../core/auth/auth.service';
import { problemKey } from '../core/errors/problem';
import { LanguageService } from '../core/i18n/language.service';

const SIZE = 50;

/** Tramos de una lista de partes: «1–50», «51–100»… */
export function partRanges(count: number, size: number): string[] {
  return Array.from({ length: Math.ceil(count / size) }, (_, i) => {
    const from = i * size + 1;
    const to = Math.min(count, from + size - 1);
    return from === to ? `${from}` : `${from}–${to}`;
  });
}

/** Episodios o capítulos de un item: nota media, voto propio y por dónde va (ADR-121). */
@Component({
  selector: 'hc-item-parts',
  imports: [
    StarRating,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatMenuModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (data(); as d) {
        @if (d.label) {
          <section>
            <div class="head">
              <h2>{{ d.plural }}</h2>
              @if (ranges().length > 1) {
                <mat-form-field subscriptSizing="dynamic" class="range">
                  <mat-label>{{ t('itemParts.range') }}</mat-label>
                  <mat-select [value]="d.page" (selectionChange)="load($event.value)">
                    @for (r of ranges(); track $index) {
                      <mat-option [value]="$index">{{ r }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              }
            </div>
            @if (!d.count) {
              <p class="lead">{{ t('itemParts.unknown') }}</p>
            } @else {
              <p class="lead">
                {{ t(auth.isAuthenticated() ? 'itemParts.lead' : 'itemParts.login') }}
              </p>
              @if (currentPart(); as c) {
                <button
                  mat-stroked-button
                  class="now"
                  [matMenuTriggerFor]="menu"
                  [matMenuTriggerData]="{ part: c }"
                >
                  <mat-icon>{{ c.mine ? 'star' : 'star_border' }}</mat-icon>
                  {{
                    c.mine
                      ? t('itemParts.yourVote', {
                          label: d.label,
                          number: c.number,
                          rating: format(c.mine),
                        })
                      : t('itemParts.rateNow', { label: d.label, number: c.number })
                  }}
                </button>
              }
              <div class="parts">
                @for (p of d.parts; track p.number) {
                  <button
                    class="part"
                    [class.seen]="p.number <= (current() ?? 0)"
                    [class.here]="p.number === current()"
                    [disabled]="!auth.isAuthenticated()"
                    [matMenuTriggerFor]="menu"
                    [matMenuTriggerData]="{ part: p }"
                  >
                    <span class="cdk-visually-hidden">{{ describe(d, p) }}</span>
                    <span class="number" aria-hidden="true">{{ p.number }}</span>
                    <span class="average" aria-hidden="true">{{
                      p.votes ? format(p.average) : '—'
                    }}</span>
                    @if (p.mine) {
                      <span class="mine" aria-hidden="true"
                        ><mat-icon>star</mat-icon>{{ format(p.mine) }}</span
                      >
                    }
                  </button>
                }
              </div>
            }
          </section>
          <mat-menu #menu="matMenu">
            <ng-template matMenuContent let-part="part">
              <button mat-menu-item (click)="reach.emit(part.number)">
                <mat-icon>flag</mat-icon>{{ t('itemParts.here') }}
              </button>
              <!-- Las estrellas, dentro del menú: elegir una lo cierra; con el teclado no, para poder ir pasando -->
              <div
                class="vote"
                role="presentation"
                (click)="$event.stopPropagation()"
                (keydown)="$event.key !== 'Escape' && $event.stopPropagation()"
              >
                <hc-rating
                  class="big"
                  [pickable]="true"
                  [label]="t('itemParts.vote')"
                  [value]="part.mine"
                  (valueChange)="$event && rate(part, $event)"
                  (picked)="menu.closed.emit('click')"
                />
              </div>
              @if (part.mine) {
                <button mat-menu-item (click)="rate(part, null)">
                  <mat-icon>delete</mat-icon>{{ t('itemParts.remove') }}
                </button>
              }
            </ng-template>
          </mat-menu>
        }
      }
    </ng-container>
  `,
  styles: `
    .vote {
      padding: 8px 16px;
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
    }
    h2 {
      margin: 0;
    }
    .range {
      width: 150px;
    }
    .lead {
      margin: 4px 0 12px;
      color: var(--mat-sys-on-surface-variant);
    }
    .now {
      margin-bottom: 12px;
    }
    .parts {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(72px, 1fr));
      gap: 8px;
    }
    .part {
      position: relative;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 2px;
      padding: 8px 4px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-medium);
      cursor: pointer;
      &:disabled {
        cursor: default;
      }
      &:hover:not(:disabled),
      &:focus-visible {
        border-color: var(--mat-sys-primary);
      }
    }
    .number {
      font: var(--mat-sys-title-medium);
    }
    .mine {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      font: var(--mat-sys-label-medium);
      mat-icon {
        width: 14px;
        height: 14px;
        font-size: 14px;
      }
    }
    .seen {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .here {
      border: 2px solid var(--mat-sys-primary);
    }
  `,
})
export class ItemParts {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);

  readonly itemId = input.required<string>();
  /** Por dónde va quien mira (0: sin empezar o sin sesión). */
  readonly current = input<number>(0);
  /** «Voy por aquí» en uno de la lista. */
  readonly reach = output<number>();

  protected readonly data = signal<ItemPartsView | null>(null);
  protected readonly ranges = computed(() => {
    const d = this.data();
    return d ? partRanges(d.count, d.size) : [];
  });
  protected readonly currentPart = computed(() =>
    this.auth.isAuthenticated()
      ? this.data()?.parts.find((p) => p.number === this.current())
      : undefined,
  );
  private loadedFor = '';

  constructor() {
    effect(() => {
      const key = `${this.itemId()}|${this.language.current()}`;
      const current = this.current();
      untracked(() => {
        const shown = this.data()?.parts.some((p) => p.number === current);
        // Al avanzar dentro de lo que se ve basta con moverse; si no, se abre por donde va
        if (key !== this.loadedFor || (current > 0 && !shown)) {
          this.loadedFor = key;
          this.load();
        }
      });
    });
  }

  protected load(page?: number): void {
    const id = this.itemId();
    this.api
      .invoke(getItemParts, { id, page, size: SIZE, upTo: this.current() })
      .then((d) => {
        if (id === this.itemId()) this.data.set(d);
      })
      .catch(() => this.data.set(null));
  }

  protected rate(part: ItemPartView, rating: number | null): void {
    const target = { id: this.itemId(), number: part.number };
    const request =
      rating === null
        ? this.api.invoke(unrateItemPart, target)
        : this.api.invoke(rateItemPart, { ...target, body: { rating } });
    request
      .then((saved) =>
        this.data.update(
          (d) => d && { ...d, parts: d.parts.map((p) => (p.number === saved.number ? saved : p)) },
        ),
      )
      .catch((e) =>
        this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 }),
      );
  }

  protected format(value: number | undefined): string {
    return ((value ?? 0) / 2).toLocaleString(this.language.current(), { maximumFractionDigits: 1 });
  }

  /** Lo que lee un lector de pantalla: el número, la nota media y el voto propio. */
  protected describe(d: ItemPartsView, p: ItemPartView): string {
    const bits = [`${d.label} ${p.number}`];
    bits.push(
      p.votes
        ? this.transloco.translate('itemParts.average', {
            average: this.format(p.average),
            count: p.votes,
          })
        : this.transloco.translate('itemParts.noVotes'),
    );
    if (p.mine)
      bits.push(this.transloco.translate('itemParts.mine', { rating: this.format(p.mine) }));
    return bits.join('. ');
  }
}
