import { booleanAttribute, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { ScanSessionCardView } from '../../api/models/scan-session-card-view';
import { ScanSessionDetail } from '../../api/models/scan-session-detail';
import { LanguageService } from '../../core/i18n/language.service';
import { money } from '../money';
import { SmallImage } from '../small-image';

/** La última que se ha leído. */
export function lastCard(cards: ScanSessionCardView[] = []): ScanSessionCardView | null {
  return cards.reduce<ScanSessionCardView | null>(
    (a, b) => (!a || b.createdAt >= a.createdAt ? b : a),
    null,
  );
}

/** La última carta leída, en grande. */
@Component({
  selector: 'hc-last-card',
  host: { '[class.hero]': 'hero()' },
  imports: [TranslocoDirective],
  template: `
    <section class="last" aria-live="polite" *transloco="let t">
      @if (card(); as c) {
        @if (c.item; as i) {
          @if (i.coverUrl) {
            @for (one of [c]; track one.id) {
              <img [src]="i.coverUrl" alt="" animate.enter="hc-swap-in" />
            }
          }
          <div>
            <strong>{{ i.title }}</strong>
            <span>{{ i.detail }}</span>
            @if (c.nowCents; as cents) {
              <b>{{ euros(cents) }}</b>
            }
          </div>
        } @else {
          <strong>{{ t('scan.history.unknown') }}</strong>
        }
      }
    </section>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
      container-type: inline-size;
    }
    .last {
      display: flex;
      align-items: center;
      gap: 20px;
      padding: 16px;
      border-radius: var(--hc-radius);
      background: var(--hc-piece);
      box-shadow: var(--hc-piece-edge);
    }
    .last:not(:has(strong)) {
      display: none;
    }
    img {
      flex: none;
      width: min(40%, 230px);
      aspect-ratio: 63 / 88;
      object-fit: contain;
    }
    div {
      display: flex;
      flex-direction: column;
      gap: 4px;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    strong {
      font: var(--mat-sys-headline-small);
    }
    span {
      color: var(--mat-sys-on-surface-variant);
    }
    b {
      font: var(--mat-sys-title-large);
    }
    /* A pantalla completa, tan alta como deje el sitio */
    :host(.hero) {
      .last {
        flex-direction: column;
        gap: 14px;
        padding: 0;
        background: none;
        box-shadow: none;
        text-align: center;
      }
      img {
        width: min(100%, 62cqh * 63 / 88);
        filter: drop-shadow(0 18px 36px rgb(0 0 0 / 55%));
      }
      div {
        align-items: center;
      }
      strong {
        color: #fff;
      }
      span {
        color: rgb(255 255 255 / 78%);
      }
      b {
        margin-top: 4px;
        padding: 4px 18px;
        border-radius: var(--hc-control-radius);
        background: var(--hc-spark);
        color: var(--mat-sys-on-primary);
      }
    }
    @container (max-width: 359.98px) {
      .last {
        flex-direction: column;
        gap: 12px;
        text-align: center;
      }
      img {
        width: min(100%, 230px);
      }
      strong {
        font: var(--mat-sys-title-medium);
      }
    }
    /* En una pantalla estrecha, en una fila bajo la cámara */
    @container deck (max-width: 799.98px) {
      :host(.hero) {
        .last {
          flex-direction: row;
          text-align: start;
        }
        img {
          width: 72px;
        }
        div {
          align-items: flex-start;
        }
      }
    }
  `,
})
export class LastCard {
  private readonly lang = inject(LanguageService).current;
  readonly card = input.required<ScanSessionCardView | null>();
  readonly hero = input(false, { transform: booleanAttribute });

  protected euros(cents: number): string {
    return money(cents, 'EUR', this.lang());
  }
}

/**
 * Las cartas de una tanda en el orden en que se han leído, numeradas y con la última delante (ADR-374).
 * Llenan el ancho; las que no caben, bajando.
 */
@Component({
  selector: 'hc-live-cards',
  imports: [MatIconModule, RouterLink, SmallImage, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <!-- A pantalla completa ya se dice al lado de la cámara -->
      @if (!bare() && detail(); as d) {
        <p class="sum" aria-live="polite">
          @if (d.session.opening) {
            <span>{{ t('scan.packs.pack', { n: d.session.packs }) }}</span>
          }
          <strong>{{ t('scan.packs.cards', { count: d.cards.length }) }}</strong>
          @if (value(); as cents) {
            <b>{{ euros(cents) }}</b>
          }
        </p>
      }
      <ol [attr.aria-label]="t('scan.cards.tray')">
        @for (c of cards(); track c.id; let i = $index) {
          <li animate.enter="hc-swap-in" [class.new]="i === 0">
            <a
              [title]="c.item?.title ?? t('scan.history.unknown')"
              [routerLink]="
                c.item
                  ? ['/h', c.item.hobby, 'items', c.item.id]
                  : ['/h', hobby(), 'scan', 'review']
              "
            >
              @if (c.item?.coverUrl; as url) {
                <img [src]="url | smallImage" alt="" />
              } @else {
                <span class="nocover"
                  ><mat-icon>{{ c.item ? 'style' : 'help' }}</mat-icon></span
                >
              }
              <i>{{ cards().length - i }}</i>
              <span class="name">{{ c.item?.title ?? t('scan.history.unknown') }}</span>
              @if (c.nowCents; as cents) {
                <b>{{ euros(cents) }}</b>
              }
            </a>
          </li>
        } @empty {
          <li class="empty"><mat-icon>style</mat-icon>{{ t('scan.live.empty') }}</li>
        }
      </ol>
    </ng-container>
  `,
  styles: `
    :host {
      --cover: 132px;
      display: block;
      min-width: 0;
    }
    .sum {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 4px 14px;
      margin: 0 0 10px;
      strong {
        font: var(--mat-sys-title-medium);
      }
      span {
        color: var(--mat-sys-on-surface-variant);
      }
      b {
        font: var(--mat-sys-title-medium);
        color: var(--hc-hobby-accent, var(--mat-sys-primary));
      }
    }
    ol {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      flex: none;
      width: calc(var(--cover) * 63 / 88);
    }
    a {
      position: relative;
      display: flex;
      flex-direction: column;
      gap: 2px;
      color: inherit;
      font: var(--mat-sys-label-medium);
      text-decoration: none;
    }
    img,
    .nocover {
      width: 100%;
      height: var(--cover);
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
    }
    .nocover {
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container-high);
    }
    .new :is(img, .nocover) {
      outline: 2px solid var(--hc-hobby-accent, var(--mat-sys-primary));
      outline-offset: 2px;
    }
    i {
      position: absolute;
      top: 4px;
      left: 4px;
      min-width: 20px;
      box-sizing: border-box;
      padding: 1px 6px;
      border-radius: var(--hc-control-radius);
      background: rgb(0 0 0 / 72%);
      color: #fff;
      font: var(--mat-sys-label-small);
      text-align: center;
    }
    .name {
      display: var(--names, block);
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .empty {
      display: flex;
      flex: 1;
      align-items: center;
      justify-content: center;
      gap: 8px;
      width: auto;
      min-height: var(--cover);
      border: 1px dashed var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class LiveCards {
  private readonly lang = inject(LanguageService).current;
  readonly hobby = input.required<string>();
  readonly detail = input.required<ScanSessionDetail | null>();
  readonly bare = input(false, { transform: booleanAttribute });

  protected readonly cards = computed(() => [...(this.detail()?.cards ?? [])].reverse());
  protected readonly value = computed(() =>
    this.cards().reduce((sum, c) => sum + (c.nowCents ?? 0), 0),
  );

  protected euros(cents: number): string {
    return money(cents, 'EUR', this.lang());
  }
}
