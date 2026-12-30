import { Component, computed, inject, input } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
import { ScanSessionCardView } from '../../api/models/scan-session-card-view';
import { ScanSessionDetail } from '../../api/models/scan-session-detail';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../money';
import { SmallImage } from '../small-image';

/** Cómo va la tanda, para verlo de lejos: lo que lleva el sobre, cuántas cartas, cuánto suman y la mejor. */
@Component({
  selector: 'hc-scan-board',
  imports: [SmallImage, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (scan(); as d) {
        <dl>
          @if (d.session.opening) {
            <div>
              <dt>{{ t('scan.packs.pack', { n: d.session.packs }) }}</dt>
              <dd>{{ euros(sum(pack())) }}</dd>
            </div>
          }
          <div>
            <dt>{{ t('scan.history.cardCount') }}</dt>
            <dd>{{ d.cards.length }}</dd>
          </div>
          <div class="all">
            <dt>{{ t('scan.history.today') }}</dt>
            <dd>{{ euros(sum(d.cards)) }}</dd>
          </div>
        </dl>
        @if (best(); as b) {
          <div class="best">
            @if (b.item?.coverUrl; as url) {
              <img [src]="url | smallImage" alt="" />
            }
            <p>
              <small>{{ t('scan.live.best') }}</small>
              <strong>{{ b.item?.title }}</strong>
              <b>{{ euros(b.nowCents!) }}</b>
            </p>
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      box-sizing: border-box;
      width: 100%;
      max-width: 420px;
      min-width: 0;
      container-type: inline-size;
    }
    dl,
    .best {
      margin: 0 0 14px;
      padding: 16px 20px;
      border-radius: var(--hc-radius);
      background: rgb(8 10 18 / 45%);
      box-shadow: inset 0 0 0 1px rgb(255 255 255 / 12%);
    }
    dl {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(110px, 1fr));
      gap: 14px 20px;
    }
    .all {
      grid-column: 1 / -1;
    }
    dt,
    small {
      color: rgb(255 255 255 / 75%);
      font: var(--mat-sys-label-large);
    }
    dd {
      margin: 0;
      font: var(--mat-sys-headline-medium);
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
    }
    .all dd {
      font: var(--mat-sys-display-medium);
      font-size: min(2.8rem, 15cqi);
    }
    .best {
      display: flex;
      align-items: center;
      gap: 14px;
    }
    img {
      flex: none;
      width: 64px;
      aspect-ratio: 63 / 88;
      object-fit: contain;
    }
    p {
      display: flex;
      flex-direction: column;
      min-width: 0;
      margin: 0;
      overflow-wrap: anywhere;
    }
    strong,
    b {
      font: var(--mat-sys-title-medium);
    }
    @container (max-width: 199.98px) {
      dl,
      .best {
        display: none;
      }
    }
  `,
})
export class ScanBoard {
  private readonly lang = inject(LanguageService).current;
  readonly scan = input.required<ScanSessionDetail | null>();

  protected readonly pack = computed(() => {
    const cards = this.scan()?.cards ?? [];
    const now = Math.max(...cards.map((c) => c.pack));
    return cards.filter((c) => c.pack === now);
  });
  protected readonly best = computed(() => {
    const top = (this.scan()?.cards ?? []).reduce<ScanSessionCardView | null>(
      (a, b) => ((b.nowCents ?? 0) > (a?.nowCents ?? 0) ? b : a),
      null,
    );
    return (this.scan()?.cards.length ?? 0) > 1 ? top : null;
  });

  protected sum(cards: ScanSessionCardView[]): number {
    return cards.reduce((all, c) => all + (c.nowCents ?? 0), 0);
  }

  protected euros(cents: number): string {
    return money(cents, 'EUR', this.lang());
  }
}
