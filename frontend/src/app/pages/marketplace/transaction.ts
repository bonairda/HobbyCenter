import { Stars } from '../shop/shop-bits';
import { SmallImage } from '../../shared/small-image';
import { BackLink } from '../../shared/back-link';
import { ProtectedPayment } from '../../shared/protected-payment';
import { MessagesService } from '../../core/messages/messages.service';
import { Component, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getTransaction } from '../../api/fn/marketplace-controller/get-transaction';
import { listTransactionMessages } from '../../api/fn/marketplace-controller/list-transaction-messages';
import { postTransactionMessage } from '../../api/fn/marketplace-controller/post-transaction-message';
import { rateTransaction } from '../../api/fn/marketplace-controller/rate-transaction';
import { updateCollectionFromTransaction } from '../../api/fn/marketplace-controller/update-collection-from-transaction';
import { updateTransaction } from '../../api/fn/marketplace-controller/update-transaction';
import { MessageView } from '../../api/models/message-view';
import { continuesGroup, endsGroup } from '../../shared/chat-groups';
import { TransactionView } from '../../api/models/transaction-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { money } from './market-utils';
import { RichText } from '../../shared/rich-text';
import { OfferItems } from './offer-items';
import { ShipmentDialogData } from './shipment-dialog';
import { Shipment } from '../../shared/shipment';
import { Dialogs } from '../../shared/dialogs';
import { Loading } from '../../shared/loading';

const STEPS = ['AGREED', 'SHIPPED', 'COMPLETED'];
/** Respaldo de los avisos en tiempo real: se recarga con la página visible. */
const REFRESH_MS = 15_000;

/**
 * Transacción (/marketplace/transactions/:id): el acuerdo entre comprador y vendedor, sus
 * pasos (enviado, recibido), cancelar o abrir disputa, mensajes para acordar pago y envío y
 * valoración al terminar y traspaso a la colección. Se actualiza sola al llegar un aviso
 * (SSE) y cada 15 s con la página visible. La plataforma no interviene en el pago (ADR-011).
 */
@Component({
  selector: 'hc-transaction',
  imports: [
    Loading,
    Stars,
    SmallImage,
    BackLink,
    ProtectedPayment,
    OfferItems,
    Shipment,
    RichText,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (tx(); as x) {
        <a class="back" hcBack="/marketplace/me"
          ><mat-icon inline>arrow_back</mat-icon> {{ t('market.mine') }}</a
        >
        <header class="head">
          @if (x.item.coverUrl) {
            <img [src]="x.item.coverUrl | smallImage" alt="" />
          }
          <div>
            <h1 class="page-title">{{ x.item.title }}</h1>
            <p class="muted">
              {{ t(x.offeredItems.length ? 'market.roles.TRADE' : 'market.roles.' + x.role) }}
              @if (x.quantity > 1) {
                {{ t('market.unitsN', { count: x.quantity }) }}
              }
              {{ t('market.with') }}
              <a [routerLink]="['/u', other(x).username]">&#64;{{ other(x).username }}</a>
              @if (x.amountCents !== null && x.amountCents !== undefined) {
                · <strong>{{ price(x.amountCents, x.currency) }}</strong>
              }
            </p>
            @if (x.item.detail) {
              <p class="muted small">{{ x.item.detail }}</p>
            }
            <a [routerLink]="['/marketplace', x.listingId]">{{ t('market.seeListing') }}</a>
          </div>
        </header>

        @if (x.offeredItems.length) {
          <section class="exchange">
            <h2>{{ t(x.role === 'SELLER' ? 'market.youGet' : 'market.youGive') }}</h2>
            <hc-offer-items [items]="x.offeredItems" />
            @if (x.buyerShippedAt) {
              <p class="muted small">
                <mat-icon inline>local_shipping</mat-icon>
                {{
                  t(x.role === 'SELLER' ? 'market.theirsSent' : 'market.mineSent', {
                    date:
                      (x.buyerShippedAt | date: 'mediumDate' : undefined : language.current()) ??
                      '',
                  })
                }}
              </p>
            }
          </section>
        }

        @for (s of x.shipments; track s.role) {
          <section class="exchange">
            <h2>
              {{
                s.role === x.role
                  ? t('market.shipment.mine')
                  : t('market.shipment.theirs', { username: other(x).username })
              }}
            </h2>
            <hc-shipment [shipment]="s" />
          </section>
        }

        @if (x.status === 'CANCELLED' || x.status === 'DISPUTED') {
          <p class="notice" [class.error]="x.status === 'DISPUTED'">
            {{ t('market.txStatusHelp.' + x.status) }}
          </p>
        } @else {
          <ol class="steps">
            @for (s of steps; track s; let i = $index) {
              <li [class.done]="stepIndex(x.status) >= i">
                <mat-icon>{{
                  stepIndex(x.status) >= i ? 'check_circle' : 'radio_button_unchecked'
                }}</mat-icon>
                {{ t('market.txStatus.' + s) }}
              </li>
            }
          </ol>
          @if (!(x.status === 'COMPLETED' && x.myFeedback)) {
            <p class="muted">
              {{
                t(
                  (x.offeredItems.length && x.status !== 'SHIPPED'
                    ? 'market.tradeHelp.'
                    : 'market.txStatusHelp.') +
                    x.status +
                    '_' +
                    x.role
                )
              }}
            </p>
          }
        }

        <div class="actions">
          @if (x.canShip) {
            <button mat-flat-button (click)="act('ship')">
              <mat-icon>local_shipping</mat-icon>{{ t('market.ship') }}
            </button>
          }
          @if (x.canShipMine) {
            <button mat-stroked-button (click)="act('ship-mine')">
              <mat-icon>local_shipping</mat-icon>{{ t('market.shipMine') }}
            </button>
          }
          @if (x.canEditShipment) {
            <button mat-stroked-button (click)="editShipment(x)">
              <mat-icon>package_2</mat-icon
              >{{ t(mineShipment(x) ? 'market.shipment.edit' : 'market.shipment.add') }}
            </button>
          }
          @if (x.canComplete) {
            <button mat-flat-button (click)="act('complete')">
              <mat-icon>inventory</mat-icon
              >{{
                x.status === 'DISPUTED' ? t('market.closeDisputeReceived') : t('market.complete')
              }}
            </button>
          }
          @if (x.canCancel) {
            <button mat-button (click)="act('cancel')">
              {{ x.status === 'DISPUTED' ? t('market.closeDisputeRefund') : t('market.cancelTx') }}
            </button>
          }
          @if (x.canDispute) {
            <button mat-button class="danger" (click)="act('dispute')">
              {{ t('market.dispute') }}
            </button>
          }
        </div>

        <hc-protected-payment [tx]="x" />

        @if (x.canUpdateCollection) {
          <section class="box">
            <h2>{{ t('market.collectionTitle') }}</h2>
            <p class="muted">
              {{
                t('market.collectionHelp.' + x.role, { quantity: x.quantity, title: x.item.title })
              }}
              @if (x.offeredItems.length) {
                {{ t('market.collectionTradeHelp.' + x.role, { items: offeredTitles(x) }) }}
              }
            </p>
            <div>
              <button mat-stroked-button (click)="updateCollection()">
                <mat-icon>inventory_2</mat-icon>{{ t('market.collectionButton') }}
              </button>
            </div>
          </section>
        }

        @if (x.canReview) {
          <form class="box" (submit)="$event.preventDefault(); rate()">
            <h2>{{ t('market.rateTitle', { username: other(x).username }) }}</h2>
            <hc-stars [value]="rating" [pickable]="true" (picked)="rating = $event" />
            <mat-form-field>
              <mat-label>{{ t('market.comment') }}</mat-label>
              <textarea
                matInput
                name="comment"
                rows="2"
                maxlength="1000"
                [(ngModel)]="comment"
              ></textarea>
            </mat-form-field>
            <div>
              <button mat-flat-button type="submit" [disabled]="!rating">
                {{ t('market.sendRating') }}
              </button>
            </div>
          </form>
        }
        @if (x.feedbackWaiting) {
          <p class="notice info">
            {{ t('market.feedbackWaiting', { username: other(x).username }) }}
          </p>
        }
        @if (x.theirFeedback; as f) {
          <p class="feedback">
            <strong>{{ f.rating }} ★</strong>
            {{ t('market.theyRated', { username: f.from.username }) }}
            {{ f.comment ? '«' + f.comment + '»' : '' }}
          </p>
        }
        @if (x.myFeedback; as f) {
          <p class="feedback muted">
            <strong>{{ f.rating }} ★</strong> {{ t('market.youRated') }}
            {{ f.comment ? '«' + f.comment + '»' : '' }}
          </p>
        }

        <section class="chat">
          <h2>{{ t('market.messages') }}</h2>
          <p class="muted small"><mat-icon inline>info</mat-icon> {{ t('market.disclaimer') }}</p>
          <ul>
            @for (m of messages(); track m.id; let i = $index) {
              <li [class.mine]="m.mine" [class.cont]="continues(i)">
                <span
                  class="bubble"
                  [title]="m.createdAt | date: 'medium' : undefined : language.current()"
                  ><hc-rich-text [text]="m.body"
                /></span>
                @if (ends(i)) {
                  <span class="muted small">
                    @if (m.mine) {
                      <span class="cdk-visually-hidden">{{ t('market.you') }} </span>
                    }
                    {{ m.mine ? '' : '@' + m.author.username + ' · '
                    }}{{ m.createdAt | date: 'short' : undefined : language.current() }}</span
                  >
                }
              </li>
            } @empty {
              <li class="empty-item">
                <p class="muted">{{ t('market.noMessages') }}</p>
              </li>
            }
          </ul>
          <form class="send" (submit)="$event.preventDefault(); send()">
            <mat-form-field subscriptSizing="dynamic" class="grow">
              <mat-label>{{ t('market.writeMessage') }}</mat-label>
              <input matInput name="body" maxlength="2000" [(ngModel)]="body" />
            </mat-form-field>
            <button mat-flat-button type="submit" [disabled]="!body.trim()">
              {{ t('market.send') }}
            </button>
          </form>
        </section>
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .back {
      color: var(--mat-sys-on-surface-variant);
      text-decoration: none;
    }
    .head {
      display: flex;
      gap: 16px;
      align-items: center;
      margin: 12px 0;
      img {
        width: 72px;
        height: 72px;
        object-fit: contain;
        border-radius: var(--hc-radius);
      }
      p {
        margin: 4px 0;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .exchange {
      margin: 0 0 16px;
      h2 {
        margin: 0 0 8px;
        font: var(--mat-sys-title-small);
      }
    }
    .steps {
      list-style: none;
      padding: 0;
      display: flex;
      gap: 24px;
      flex-wrap: wrap;
      li {
        display: flex;
        align-items: center;
        gap: 4px;
        color: var(--mat-sys-on-surface-variant);
      }
      li.done {
        color: var(--mat-sys-primary);
      }
    }
    .notice.error {
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 12px 0;
    }
    .danger {
      color: var(--mat-sys-error);
    }
    .box {
      display: flex;
      flex-direction: column;
      gap: 8px;
      max-width: 560px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      h2 {
        margin: 0;
        font: var(--mat-sys-title-medium);
      }
    }
    .chat {
      max-width: 720px;
      margin-top: 24px;
      ul {
        list-style: none;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 8px;
      }
      li {
        display: flex;
        flex-direction: column;
        align-items: flex-start;
      }
      li.mine {
        align-items: flex-end;
      }
      /* Mensajes seguidos de la misma persona: juntos y sin repetir quién y la hora */
      li.cont {
        margin-top: -5px;
      }
    }
    .bubble {
      padding: 8px 12px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-high);
      white-space: pre-line;
      max-width: 80%;
    }
    li.mine .bubble {
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .send {
      display: flex;
      gap: 8px;
      align-items: center;
    }
    .grow {
      flex: 1;
    }
  `,
})
export class TransactionPage {
  protected continues(i: number): boolean {
    return continuesGroup(this.messages(), i, (m) => m.author.username);
  }

  protected ends(i: number): boolean {
    return endsGroup(this.messages(), i, (m) => m.author.username);
  }

  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);
  private readonly notifications = inject(NotificationService);
  private readonly inbox = inject(MessagesService);
  readonly id = input.required<string>();
  protected readonly tx = signal<TransactionView | null>(null);
  protected readonly messages = signal<MessageView[]>([]);
  protected readonly notFound = signal(false);
  protected readonly steps = STEPS;
  protected body = '';
  protected rating: number | null = null;
  protected comment = '';

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => {
        this.load(id);
        this.inbox.read('MARKETPLACE', id);
      });
    });
    // Un aviso nuevo (mensaje, cambio de estado) puede ser de esta transacción
    let first = true;
    effect(() => {
      this.notifications.pushes();
      this.notifications.chats();
      if (first) {
        first = false;
        return;
      }
      untracked(() => this.refresh());
    });
    const timer = setInterval(() => {
      if (document.visibilityState === 'visible') this.refresh();
    }, REFRESH_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  private load(id: string): void {
    this.api
      .invoke(getTransaction, { id })
      .then((t) => this.tx.set(t))
      .catch(() => this.notFound.set(true));
    this.api
      .invoke(listTransactionMessages, { id })
      .then((m) => this.messages.set(m))
      .catch(() => undefined);
  }

  /** Recarga silenciosa (sin tocar lo que se está escribiendo). */
  private refresh(): void {
    if (!this.tx()) return;
    const id = this.id();
    this.api
      .invoke(getTransaction, { id })
      .then((t) => this.tx.set(t))
      .catch(() => undefined);
    this.api
      .invoke(listTransactionMessages, { id })
      .then((m) => {
        if (m.length !== this.messages().length || m.at(-1)?.id !== this.messages().at(-1)?.id)
          this.messages.set(m);
      })
      .catch(() => undefined);
  }

  protected offeredTitles(x: TransactionView): string {
    return x.offeredItems.map((i) => i.title).join(', ');
  }

  protected updateCollection(): void {
    this.api
      .invoke(updateCollectionFromTransaction, { id: this.id() })
      .then((t) => {
        this.tx.set(t);
        this.snack.open(this.i18n.translate('market.collectionDone'), undefined, {
          duration: 3000,
        });
      })
      .catch((e) => this.error(e));
  }

  protected mineShipment(x: TransactionView) {
    return x.shipments.find((s) => s.role === x.role);
  }

  protected async editShipment(x: TransactionView): Promise<void> {
    const { ShipmentDialog } = await import('./shipment-dialog');
    this.dialog
      .open<unknown, ShipmentDialogData, TransactionView>(ShipmentDialog, {
        data: { id: x.id, shipment: this.mineShipment(x) },
        width: '460px',
        maxWidth: '95vw',
      })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) this.tx.set(saved);
      });
  }

  protected other(x: TransactionView) {
    return x.role === 'SELLER' ? x.buyer : x.seller;
  }

  protected stepIndex(status: string): number {
    return STEPS.indexOf(status);
  }

  protected price(cents: number, currency: string): string {
    return money(cents, currency, this.language.current());
  }

  protected async act(
    action: 'ship' | 'ship-mine' | 'complete' | 'cancel' | 'dispute',
  ): Promise<void> {
    // Recibir también se confirma: cierra el trato y no tiene vuelta atrás
    const asks = action === 'cancel' || action === 'dispute' || action === 'complete';
    if (
      asks &&
      !(await this.dialogs.confirm(
        this.i18n.translate('market.confirm.' + action, { title: this.tx()?.item.title }),
        action === 'complete' ? { confirmKey: 'market.complete' } : { danger: true },
      ))
    )
      return;
    this.api
      .invoke(updateTransaction, { id: this.id(), action })
      .then((t) => this.tx.set(t))
      .catch((e) => this.error(e));
  }

  protected send(): void {
    const text = this.body.trim();
    if (!text) return;
    this.api
      .invoke(postTransactionMessage, { id: this.id(), body: { body: text } })
      .then((m) => {
        this.messages.update((all) => [...all, m]);
        this.body = '';
      })
      .catch((e) => this.error(e));
  }

  protected rate(): void {
    if (!this.rating) return;
    this.api
      .invoke(rateTransaction, {
        id: this.id(),
        body: { rating: this.rating, comment: this.comment.trim() || undefined },
      })
      .then((t) => this.tx.set(t))
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
