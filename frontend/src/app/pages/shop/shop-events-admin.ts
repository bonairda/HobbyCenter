import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { cancelShopEvent } from '../../api/fn/shop-extras-controller/cancel-shop-event';
import { createShopEvent } from '../../api/fn/shop-extras-controller/create-shop-event';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { getShopPlan } from '../../api/fn/products-controller/get-shop-plan';
import { listShopEvents } from '../../api/fn/shop-extras-controller/list-shop-events';
import { listShopEventSignups } from '../../api/fn/shop-extras-controller/list-shop-event-signups';
import { AttendeeView } from '../../api/models/attendee-view';
import { ShopEventView } from '../../api/models/shop-event-view';
import { ShopView } from '../../api/models/shop-view';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { Avatar } from '../../shared/forum-bits';
import { EmptyState } from '../../shared/states';
import { ShopEventCard } from './shop-bits';

/** Eventos de la tienda (/shop/:slug/events): crear, ver apuntados y cancelar (Tienda Pro). */
@Component({
  selector: 'hc-shop-events-admin',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    EmptyState,
    ShopEventCard,
    Avatar,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('shopEvents.title') }}</h1>
      @if (allowed() === false) {
        <div class="upsell">
          <mat-icon>workspace_premium</mat-icon>
          <span>{{ t('shopEvents.proOnly') }}</span>
          <a mat-flat-button routerLink="/shops/pro">{{ t('shop.pro.cta') }}</a>
        </div>
      } @else if (allowed()) {
        <form class="form" #f="ngForm" (ngSubmit)="create(f)">
          <mat-form-field class="grow">
            <mat-label>{{ t('shopEvents.name') }}</mat-label>
            <input matInput name="title" [(ngModel)]="title" maxlength="120" required />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('shopEvents.when') }}</mat-label>
            <input
              matInput
              type="datetime-local"
              name="starts"
              [(ngModel)]="startsAt"
              [attr.min]="now"
              required
            />
          </mat-form-field>
          <mat-form-field class="small">
            <mat-label>{{ t('shopEvents.capacity') }}</mat-label>
            <input matInput type="number" min="1" name="capacity" [(ngModel)]="capacity" />
          </mat-form-field>
          <mat-form-field class="small">
            <mat-label>{{ t('shopEvents.price') }}</mat-label>
            <input matInput type="number" min="0" step="0.01" name="price" [(ngModel)]="price" />
            <span matTextSuffix>€</span>
          </mat-form-field>
          <mat-form-field class="full">
            <mat-label>{{ t('shopEvents.description') }}</mat-label>
            <textarea
              matInput
              rows="2"
              name="description"
              [(ngModel)]="description"
              maxlength="2000"
            ></textarea>
          </mat-form-field>
          <button mat-flat-button type="submit" [disabled]="!title.trim() || !startsAt">
            <mat-icon>add</mat-icon>{{ t('shopEvents.create') }}
          </button>
        </form>
      }
      <div class="list">
        @for (e of events(); track e.id) {
          <hc-shop-event-card [event]="e">
            <div class="actions">
              <button mat-button (click)="showSignups(e)">
                <mat-icon>group</mat-icon>{{ t('shopEvents.signups', { count: e.signups }) }}
              </button>
              @if (e.status === 'ACTIVE' && e.canManage) {
                <button mat-button (click)="cancel(e)">{{ t('shopEvents.cancel') }}</button>
              }
            </div>
          </hc-shop-event-card>
          @if (open() === e.id) {
            <ul class="attendees">
              @for (a of attendees(); track a.username) {
                <li>
                  <hc-avatar [url]="a.avatarUrl" [name]="a.displayName || a.username" [size]="24" />
                  <a [routerLink]="['/u', a.username]">{{ a.displayName || a.username }}</a>
                  <span class="muted">&#64;{{ a.username }}</span>
                </li>
              } @empty {
                <li class="muted">{{ t('shopEvents.noSignups') }}</li>
              }
            </ul>
          }
        } @empty {
          <hc-empty-state compact icon="event" [title]="t('shopEvents.none')" />
        }
      </div>
    </ng-container>
  `,
  styles: `
    .upsell {
      display: flex;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
      padding: 14px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      border: 1px solid var(--mat-sys-outline-variant);
    }
    .form {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      max-width: 860px;
      .grow {
        flex: 1 1 240px;
      }
      .small {
        width: 130px;
      }
      .full {
        flex-basis: 100%;
      }
    }
    .list {
      display: flex;
      flex-direction: column;
      gap: 10px;
      margin-top: 16px;
      max-width: 860px;
    }
    .actions {
      display: flex;
      flex-direction: column;
    }
    .attendees {
      list-style: none;
      margin: -4px 0 4px 66px;
      padding: 0;
      li {
        display: flex;
        align-items: center;
        gap: 8px;
        padding: 4px 0;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ShopEventsAdmin {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly events = signal<ShopEventView[]>([]);
  protected readonly allowed = signal<boolean | null>(null);
  protected readonly open = signal<string | null>(null);
  protected readonly attendees = signal<AttendeeView[]>([]);
  private shop: ShopView | null = null;
  protected readonly now = new Date(Date.now() - new Date().getTimezoneOffset() * 60_000)
    .toISOString()
    .slice(0, 16);
  protected title = '';
  protected startsAt = '';
  protected capacity: number | null = null;
  protected price: number | null = null;
  protected description = '';

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() =>
        this.api.invoke(getShop, { slug }).then((s) => {
          this.shop = s;
          this.api
            .invoke(getShopPlan, { id: s.id })
            .then((p) => this.allowed.set(p.features.includes('shop.events')));
          this.load();
        }),
      );
    });
  }

  private load(): void {
    this.api
      .invoke(listShopEvents, { slug: this.slug(), all: true })
      .then((e) => this.events.set(e));
  }

  protected create(form: NgForm): void {
    if (!this.shop) return;
    this.api
      .invoke(createShopEvent, {
        id: this.shop.id,
        body: {
          title: this.title.trim(),
          startsAt: new Date(this.startsAt).toISOString(),
          capacity: this.capacity || undefined,
          priceCents: this.price ? Math.round(this.price * 100) : undefined,
          description: this.description.trim() || undefined,
        },
      })
      .then(() => {
        // resetForm deja los campos sin tocar: si no, salían en rojo nada más crear
        form.resetForm({ title: '', startsAt: '', capacity: null, price: null, description: '' });
        this.load();
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }

  protected showSignups(e: ShopEventView): void {
    if (this.open() === e.id) {
      this.open.set(null);
      return;
    }
    this.open.set(e.id);
    this.api.invoke(listShopEventSignups, { id: e.id }).then((a) => this.attendees.set(a));
  }

  protected async cancel(e: ShopEventView): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('shopEvents.cancelConfirm', { title: e.title }),
        { danger: true },
      ))
    )
      return;
    this.api
      .invoke(cancelShopEvent, { id: e.id })
      .then(() => this.load())
      .catch((err) =>
        this.snack.open(this.i18n.translate(problemKey(err)), undefined, { duration: 4000 }),
      );
  }
}
