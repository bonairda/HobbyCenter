import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { deleteDeck } from '../../api/fn/decks-controller/delete-deck';
import { getDeck } from '../../api/fn/decks-controller/get-deck';
import { setDeckCard } from '../../api/fn/decks-controller/set-deck-card';
import { updateDeck } from '../../api/fn/decks-controller/update-deck';
import { wishMissingDeckCards } from '../../api/fn/decks-controller/wish-missing-deck-cards';
import { DeckCardView } from '../../api/models/deck-card-view';
import { DeckView } from '../../api/models/deck-view';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { MyItems } from '../../core/collection/my-items.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { BackLink } from '../../shared/back-link';
import { Dialogs } from '../../shared/dialogs';
import { saveFile } from '../../shared/files';
import { ItemPickDialog } from '../../shared/item-pick-dialog';
import { money } from '../../shared/money';
import { EmptyState } from '../../shared/states';
import { DeckImportDialog } from './deck-import-dialog';
import { deckText, Zone, ZONES } from './deck-text';
import { Loading } from '../../shared/loading';

/** Un mazo (ADR-250): sus cartas, cuáles tengo, cuáles faltan y cuánto cuestan. */
@Component({
  selector: 'hc-deck-detail',
  imports: [
    Loading,
    BackLink,
    EmptyState,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <a mat-button [hcBack]="'/h/' + hobby() + '/decks'">
        <mat-icon>arrow_back</mat-icon>{{ t('decks.title') }}
      </a>
      @if (deck(); as d) {
        <div class="head">
          <h1 class="page-title">{{ d.name }}</h1>
          <div class="actions">
            <button mat-flat-button (click)="add()">
              <mat-icon>add</mat-icon>{{ t('decks.addCard') }}
            </button>
            <button mat-stroked-button (click)="paste()">
              <mat-icon>content_paste</mat-icon>{{ t('decks.paste') }}
            </button>
            <button mat-icon-button [matMenuTriggerFor]="more" [attr.aria-label]="t('nav.more')">
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #more="matMenu">
              <button mat-menu-item (click)="copy(d)" [disabled]="!d.cards.length">
                <mat-icon>content_copy</mat-icon>{{ t('decks.copy') }}
              </button>
              <button mat-menu-item (click)="save(d)" [disabled]="!d.cards.length">
                <mat-icon>download</mat-icon>{{ t('decks.download') }}
              </button>
              <button mat-menu-item (click)="rename(d)">
                <mat-icon>edit</mat-icon>{{ t('decks.rename') }}
              </button>
              <button mat-menu-item (click)="remove(d)">
                <mat-icon>delete</mat-icon>{{ t('common.delete') }}
              </button>
            </mat-menu>
          </div>
        </div>

        @if (d.cards.length) {
          <div class="facts">
            <div>
              <strong>{{ main() }}{{ d.minCards ? ' / ' + target(d) : '' }}</strong>
              <span>{{ t('decks.inMain') }}</span>
            </div>
            <div>
              <strong>{{ d.missing }}</strong>
              <span>{{ t('decks.toGet') }}</span>
            </div>
            @if (d.missing && d.missingCents) {
              <div>
                <strong>{{ price(d.missingCents, d.currency) }}</strong>
                <span>{{
                  d.unpriced ? t('decks.costPartly', { count: d.unpriced }) : t('decks.cost')
                }}</span>
              </div>
            }
            @if (d.missing) {
              <button mat-stroked-button (click)="wish()" [disabled]="busy()">
                <mat-icon>favorite</mat-icon>{{ t('decks.wish') }}
              </button>
            }
          </div>
          @if (warnings().length) {
            <ul class="notice warnings">
              @for (w of warnings(); track w) {
                <li>{{ w }}</li>
              }
            </ul>
          }
        } @else {
          <hc-empty-state
            icon="style"
            [title]="t('decks.noCards')"
            [text]="t('decks.noCardsText')"
          />
        }

        @for (z of zones(); track z.zone) {
          <section>
            <h2>{{ zoneName(z.zone) }} · {{ z.count }}</h2>
            <ul class="cards">
              @for (c of z.cards; track c.item.id) {
                <li>
                  <a class="card" [routerLink]="['/h', hobby(), 'items', c.item.id]">
                    @if (c.item.coverUrl) {
                      <img [src]="c.item.coverUrl" alt="" loading="lazy" />
                    } @else {
                      <span class="ph" aria-hidden="true"><mat-icon>style</mat-icon></span>
                    }
                    <span class="text">
                      <strong>{{ c.item.title }}</strong>
                      @if (c.item.detail) {
                        <small>{{ c.item.detail }}</small>
                      }
                      <small [class.lack]="c.owned < c.quantity">{{
                        c.owned < c.quantity
                          ? t('decks.have', { owned: c.owned, quantity: c.quantity })
                          : t('decks.haveAll')
                      }}</small>
                    </span>
                  </a>
                  <span class="step">
                    <button
                      mat-icon-button
                      (click)="set(c, c.quantity - 1)"
                      [disabled]="busy()"
                      [attr.aria-label]="t('quickAdd.less', { title: c.item.title })"
                    >
                      <mat-icon>{{ c.quantity > 1 ? 'remove' : 'delete' }}</mat-icon>
                    </button>
                    <b>{{ c.quantity }}</b>
                    <button
                      mat-icon-button
                      (click)="set(c, c.quantity + 1)"
                      [disabled]="busy() || c.quantity >= 99"
                      [attr.aria-label]="t('quickAdd.more', { title: c.item.title })"
                    >
                      <mat-icon>add</mat-icon>
                    </button>
                    <button
                      mat-icon-button
                      [matMenuTriggerFor]="move"
                      [attr.aria-label]="t('decks.moveOf', { title: c.item.title })"
                    >
                      <mat-icon>swap_vert</mat-icon>
                    </button>
                    <mat-menu #move="matMenu">
                      @for (to of others(c.zone); track to) {
                        <button mat-menu-item (click)="moveTo(c, to)">
                          {{ t('decks.moveTo', { zone: zoneName(to) }) }}
                        </button>
                      }
                    </mat-menu>
                  </span>
                </li>
              }
            </ul>
          </section>
        }
      } @else if (missing()) {
        <hc-empty-state icon="style" [title]="t('decks.notFound')" />
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
      margin-bottom: 16px;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
    }
    .facts {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px 28px;
      margin: 4px 0 16px;
      div {
        display: grid;
      }
      strong {
        font: var(--mat-sys-title-large);
        font-variant-numeric: tabular-nums;
      }
      span {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .warnings {
      margin: 0 0 16px;
      padding: 12px 16px 12px 32px;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 20px 0 8px;
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(340px, 100%), 1fr));
      gap: 8px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      min-width: 0;
    }
    .cards > li {
      display: flex;
      align-items: center;
      gap: 4px;
      padding: 6px 4px 6px 8px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
    }
    .card {
      display: flex;
      flex: 1;
      align-items: center;
      gap: 10px;
      min-width: 0;
      color: inherit;
      text-decoration: none;
      img,
      .ph {
        flex: none;
        width: 44px;
        height: 60px;
        object-fit: contain;
      }
    }
    .ph {
      display: grid;
      place-items: center;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-highest);
      color: var(--mat-sys-on-surface-variant);
    }
    .text {
      display: grid;
      min-width: 0;
      strong {
        font: var(--mat-sys-label-large);
        overflow-wrap: anywhere;
      }
      small {
        color: var(--mat-sys-on-surface-variant);
        overflow-wrap: anywhere;
      }
      .lack {
        color: var(--mat-sys-error);
      }
    }
    .step {
      display: flex;
      flex: none;
      align-items: center;
      b {
        min-width: 18px;
        text-align: center;
        font-variant-numeric: tabular-nums;
      }
      button {
        --mat-icon-button-state-layer-size: 36px;
        width: 36px;
        height: 36px;
        padding: 6px;
      }
    }
  `,
})
export class DeckDetail {
  readonly hobby = input.required<string>();
  readonly id = input.required<string>();
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  private readonly mine = inject(MyItems);
  protected readonly deck = signal<DeckView | null>(null);
  protected readonly missing = signal(false);
  protected readonly busy = signal(false);

  protected readonly zones = computed(() =>
    ZONES.map((zone) => {
      const cards = (this.deck()?.cards ?? []).filter((c) => c.zone === zone);
      return { zone, cards, count: cards.reduce((n, c) => n + c.quantity, 0) };
    }).filter((z) => z.cards.length),
  );
  protected readonly main = computed(() => this.zones().find((z) => z.zone === 'MAIN')?.count ?? 0);
  /** Lo que no cumple las reglas del juego: avisa, no impide. */
  protected readonly warnings = computed(() => {
    const d = this.deck();
    if (!d) return [];
    this.language.current();
    const out: string[] = [];
    if (d.maxCards && this.main() > d.maxCards) {
      out.push(this.i18n.translate('decks.tooBig', { max: d.maxCards }));
    }
    if (d.tooMany.length) {
      out.push(
        this.i18n.translate('decks.tooMany', { max: d.maxCopies, names: d.tooMany.join(', ') }),
      );
    }
    return out;
  });

  constructor() {
    effect(() => {
      const id = this.id();
      this.language.current();
      untracked(() => void this.load(id));
    });
  }

  private async load(id: string): Promise<void> {
    try {
      this.deck.set(await this.api.invoke(getDeck, { id }));
    } catch (e) {
      this.missing.set(!this.deck());
      this.fail(e);
    }
  }

  protected target(d: DeckView): string {
    return d.maxCards && d.maxCards !== d.minCards
      ? `${d.minCards}–${d.maxCards}`
      : `${d.minCards}`;
  }

  protected price(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  /** «Extra» se llama de otra forma en cada juego: líder, digihuevos… */
  protected zoneName(zone: string): string {
    const section = this.deck()?.section;
    const own = `decks.zones.${zone}_${section}`;
    const text = zone === 'EXTRA' && section ? this.i18n.translate(own) : own;
    return text === own ? this.i18n.translate('decks.zones.' + zone) : text;
  }

  protected others(zone: string): Zone[] {
    return ZONES.filter((z) => z !== zone);
  }

  protected async add(): Promise<void> {
    const ref = this.dialog.open<ItemPickDialog, unknown, ItemSuggestionView | null>(
      ItemPickDialog,
      {
        data: {
          title: this.i18n.translate('decks.addCard'),
          hobby: this.hobby(),
          section: this.deck()?.section,
        },
      },
    );
    const item = await firstValueFrom(ref.afterClosed());
    if (!item) return;
    const now = this.deck()?.cards.find((c) => c.item.id === item.id && c.zone === 'MAIN');
    await this.put(item.id, 'MAIN', (now?.quantity ?? 0) + 1);
  }

  protected set(c: DeckCardView, quantity: number): Promise<void> {
    return this.put(c.item.id, c.zone, quantity);
  }

  protected async moveTo(c: DeckCardView, zone: Zone): Promise<void> {
    const there = this.deck()?.cards.find((o) => o.item.id === c.item.id && o.zone === zone);
    await this.put(c.item.id, zone, Math.min(99, (there?.quantity ?? 0) + c.quantity));
    if (this.deck()?.cards.some((o) => o.item.id === c.item.id && o.zone === zone)) {
      await this.put(c.item.id, c.zone, 0);
    }
  }

  private async put(itemId: string, zone: DeckCardView['zone'], quantity: number): Promise<void> {
    await this.run(async () =>
      this.deck.set(
        await this.api.invoke(setDeckCard, { id: this.id(), body: { itemId, zone, quantity } }),
      ),
    );
  }

  protected async paste(): Promise<void> {
    const ref = this.dialog.open<DeckImportDialog, string, boolean>(DeckImportDialog, {
      data: this.id(),
      width: '560px',
    });
    if (await firstValueFrom(ref.afterClosed())) await this.load(this.id());
  }

  protected wish(): Promise<void> {
    return this.run(async () => {
      const { added } = await this.api.invoke(wishMissingDeckCards, { id: this.id() });
      void this.mine.reload();
      this.say('decks.wished', { count: added });
    });
  }

  protected async copy(d: DeckView): Promise<void> {
    try {
      await navigator.clipboard.writeText(deckText(d));
      this.say('decks.copied');
    } catch {
      // Sin permiso para el portapapeles (o sin https): el fichero siempre vale
      await this.save(d);
    }
  }

  protected save(d: DeckView): Promise<void> {
    return saveFile(new Blob([deckText(d)], { type: 'text/plain;charset=utf-8' }), `${d.name}.txt`);
  }

  protected async rename(d: DeckView): Promise<void> {
    const name = await this.dialogs.prompt({
      title: this.i18n.translate('decks.rename'),
      label: this.i18n.translate('decks.name'),
      value: d.name,
      maxLength: 100,
    });
    if (!name) return;
    await this.run(async () =>
      this.deck.set(
        await this.api.invoke(updateDeck, { id: d.id, body: { name, notes: d.notes } }),
      ),
    );
  }

  protected async remove(d: DeckView): Promise<void> {
    const sure = await this.dialogs.confirm(
      this.i18n.translate('decks.confirmDelete', { name: d.name }),
      { danger: true, confirmKey: 'common.delete' },
    );
    if (!sure) return;
    await this.run(async () => {
      await this.api.invoke(deleteDeck, { id: d.id });
      await this.router.navigate(['/h', this.hobby(), 'decks']);
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (e) {
      this.fail(e);
    } finally {
      this.busy.set(false);
    }
  }

  private say(key: string, params?: Record<string, unknown>): void {
    this.snack.open(this.i18n.translate(key, params), undefined, { duration: 3000 });
  }

  private fail(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
