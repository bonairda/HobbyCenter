import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { changeCardScans } from '../../api/fn/card-scans-controller/change-card-scans';
import { listCardScans } from '../../api/fn/card-scans-controller/list-card-scans';
import { CardScanView } from '../../api/models/card-scan-view';
import { ScanSessionDetail } from '../../api/models/scan-session-detail';
import { problemKey } from '../../core/errors/problem';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import { CardOptions } from './card-options';
import { openCardSearch } from './card-result';
import { ScanCard } from './card-scans.service';

/** Las ya contestadas o dejadas para luego: al pasar a pantalla completa no se vuelven a preguntar. */
const DONE = signal<ReadonlySet<string>>(new Set());

/**
 * Qué carta es la que acaba de leer el móvil, preguntado en el ordenador (ADR-377): allí se sigue
 * escaneando. No tapa nada; sin contestar, se queda por revisar. Sin dudas no ocupa.
 */
@Component({
  selector: 'hc-card-choice',
  imports: [CardOptions, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (now(); as c) {
        <section class="hc-rise">
          <header aria-live="polite">
            <h2>{{ t('scan.confirm.' + (c.item ? 'title' : 'choose')) }}</h2>
            @if (ids().length > 1) {
              <span>{{ t('scan.choice.more', { count: ids().length - 1 }) }}</span>
            }
            <button
              mat-icon-button
              (click)="leave(c.id)"
              [attr.aria-label]="t('scan.confirm.later')"
              [title]="t('scan.confirm.later')"
            >
              <mat-icon>close</mat-icon>
            </button>
          </header>
          @if (c.read) {
            <p>{{ t('scan.review.read', { text: c.read }) }}</p>
          }
          <hc-card-options
            [cards]="options()"
            [picked]="c.item?.id ?? null"
            [disabled]="busy()"
            (choose)="pick(c, $event)"
          />
          @if (error(); as e) {
            <p class="notice error" role="alert">{{ t(e) }}</p>
          }
          <footer>
            <button mat-button (click)="search(c)" [disabled]="busy()">
              <mat-icon>search</mat-icon>{{ t('scan.confirm.search') }}
            </button>
            @if (c.item; as i) {
              <button mat-flat-button (click)="pick(c, i)" [disabled]="busy()">
                <mat-icon>check</mat-icon>{{ t('scan.confirm.ok') }}
              </button>
            }
          </footer>
        </section>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    section {
      box-sizing: border-box;
      display: flex;
      flex-direction: column;
      gap: 4px;
      max-height: var(--most, none);
      margin-bottom: 16px;
      padding: 8px 16px 12px;
      border-radius: var(--hc-radius);
      background: var(--hc-piece);
      box-shadow:
        var(--hc-piece-edge),
        inset 0 3px 0 var(--mat-sys-tertiary);
    }
    header,
    footer {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-large);
    }
    header button {
      margin-left: auto;
    }
    span,
    p {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    hc-card-options {
      min-height: 0;
      overflow: hidden auto;
    }
    footer {
      justify-content: space-between;
    }
  `,
})
export class CardChoice {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly sections = inject(HobbySections);
  private readonly mine = inject(MyItems);

  readonly hobby = input.required<string>();
  readonly scan = input.required<ScanSessionDetail | null>();
  /** En el móvil está puesto confirmar cada carta: también las que no tienen duda. */
  readonly all = input(false);

  private readonly known = signal<ReadonlyMap<string, CardScanView>>(new Map());
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  /** La que más lleva esperando, primero. */
  protected readonly ids = computed(() =>
    (this.scan()?.cards ?? [])
      .filter((c) => c.pending && (!c.item || !c.sure || this.all()) && !DONE().has(c.id))
      .map((c) => c.id),
  );
  readonly asking = computed(() => !!this.now());
  protected readonly now = computed(() => this.known().get(this.ids()[0]) ?? null);
  protected readonly options = computed(() => {
    const c = this.now();
    return c ? [...(c.item ? [c.item] : []), ...c.alternatives] : [];
  });

  constructor() {
    effect(() => {
      const next = this.ids()[0];
      this.error.set(null);
      if (next && !untracked(this.known).has(next)) untracked(() => void this.load());
    });
  }

  private place(): { hobby: string; section?: string } {
    return { hobby: this.hobby(), section: this.sections.current(this.hobby())?.code };
  }

  private async load(): Promise<void> {
    try {
      const all = await this.api.invoke(listCardScans, this.place());
      this.known.set(new Map(all.map((c) => [c.id, c])));
    } catch {
      // Sigue por revisar; con la siguiente carta se vuelve a pedir
    }
  }

  protected leave(id: string): void {
    DONE.update((all) => new Set(all).add(id));
  }

  /** El móvil se entera y la da por revisada en cuanto acaba de leer su idioma. */
  protected async pick(scan: CardScanView, card: ScanCard): Promise<boolean> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.invoke(changeCardScans, { body: { ids: [scan.id], itemId: card.id } });
      this.leave(scan.id);
      void this.mine.reload();
      return true;
    } catch (e) {
      this.error.set(problemKey(e));
      return false;
    } finally {
      this.busy.set(false);
    }
  }

  protected search(scan: CardScanView): void {
    openCardSearch(this.dialog, this.api, this.place(), null, (card) => this.pick(scan, card));
  }
}
