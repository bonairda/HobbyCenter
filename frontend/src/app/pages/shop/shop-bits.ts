import { Component, inject, input, output } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { leaveShopEvent } from '../../api/fn/shop-extras-controller/leave-shop-event';
import { signUpShopEvent } from '../../api/fn/shop-extras-controller/sign-up-shop-event';
import { ShopEventView } from '../../api/models/shop-event-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { formatPrice } from './shop-products';

/** Estrellas de 1 a 5 (solo lectura o para elegir). */
@Component({
  selector: 'hc-stars',
  imports: [MatIconModule],
  template: `
    <span
      class="stars"
      [class.pick]="pickable()"
      role="img"
      [attr.aria-label]="(value() ?? 0) + ' / 5'"
    >
      @for (n of [1, 2, 3, 4, 5]; track n) {
        @if (pickable()) {
          <button type="button" (click)="picked.emit(n)" [attr.aria-label]="n + ' / 5'">
            <mat-icon [class.on]="n <= (value() ?? 0)">star</mat-icon>
          </button>
        } @else {
          <mat-icon [class.on]="n <= Math.round(value() ?? 0)">star</mat-icon>
        }
      }
    </span>
  `,
  styles: `
    .stars {
      display: inline-flex;
      align-items: center;
    }
    /* .mat-icon (clase) para ganar a los estilos globales del icono y que se rellenen */
    .stars .mat-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
      color: var(--mat-sys-outline-variant);
      font-variation-settings: 'FILL' 1;
      &.on {
        color: #f5b301;
      }
    }
    .stars.pick .mat-icon {
      font-size: 30px;
      width: 30px;
      height: 30px;
    }
    button {
      all: unset;
      cursor: pointer;
    }
  `,
})
export class Stars {
  protected readonly Math = Math;
  readonly value = input<number | null | undefined>(0);
  readonly pickable = input(false);
  readonly picked = output<number>();
}

/** Tarjeta de un evento: fecha, plazas, precio y apuntarse. */
@Component({
  selector: 'hc-shop-event-card',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    @let e = event();
    <article class="event" *transloco="let t" [class.cancelled]="e.status === 'CANCELLED'">
      <div class="date" aria-hidden="true">
        <span class="day">{{ e.startsAt | date: 'd' : undefined : lang.current() }}</span>
        <span class="month">{{ e.startsAt | date: 'MMM' : undefined : lang.current() }}</span>
      </div>
      <div class="main">
        <strong>{{ e.title }}</strong>
        <span class="muted small">
          {{ e.startsAt | date: 'EEEE, HH:mm' : undefined : lang.current() }}
          @if (showShop()) {
            · <a [routerLink]="['/s', e.shop.slug]">{{ e.shop.name }}</a>
            @if (e.shop.city) {
              ({{ e.shop.city }})
            }
          }
        </span>
        @if (e.description) {
          <p class="desc">{{ e.description }}</p>
        }
        <span class="meta">
          @if (e.priceCents) {
            <span class="pill">{{ money(e.priceCents, e.currency) }}</span>
          } @else {
            <span class="pill">{{ t('shopEvents.free') }}</span>
          }
          @if (e.capacity != null) {
            <span class="pill" [class.full]="e.spotsLeft === 0">{{
              t('shopEvents.spotsLeft', { count: e.spotsLeft, total: e.capacity })
            }}</span>
          }
          <span class="muted small">{{ t('shopEvents.signups', { count: e.signups }) }}</span>
          @if (e.status === 'CANCELLED') {
            <span class="pill warn">{{ t('shopEvents.cancelled') }}</span>
          }
        </span>
      </div>
      @if (e.status === 'ACTIVE' && auth.isAuthenticated() && !e.canManage) {
        @if (e.signedUp) {
          <button mat-stroked-button (click)="toggle.emit(e)">
            <mat-icon>check</mat-icon>{{ t('shopEvents.going') }}
          </button>
        } @else {
          <button mat-flat-button (click)="toggle.emit(e)" [disabled]="e.spotsLeft === 0">
            {{ t('shopEvents.signUp') }}
          </button>
        }
      }
      <ng-content />
    </article>
  `,
  styles: `
    .event {
      display: flex;
      gap: 14px;
      align-items: flex-start;
      padding: 14px 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      &.cancelled .main {
        opacity: 0.6;
      }
    }
    .date {
      flex: none;
      width: 52px;
      padding: 6px 0;
      border-radius: var(--hc-radius);
      display: flex;
      flex-direction: column;
      align-items: center;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      .day {
        font: var(--mat-sys-title-large);
        font-weight: 700;
        line-height: 1;
      }
      .month {
        font: var(--mat-sys-label-medium);
        text-transform: uppercase;
      }
    }
    .main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .desc {
      margin: 2px 0;
      white-space: pre-line;
    }
    .meta {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      align-items: center;
    }
    .pill {
      padding: 1px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      background: var(--mat-sys-surface-container-high);
      &.full,
      &.warn {
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
      }
    }
  `,
})
export class ShopEventCard {
  readonly event = input.required<ShopEventView>();
  readonly showShop = input(false);
  readonly toggle = output<ShopEventView>();
  protected readonly auth = inject(AuthService);
  protected readonly lang = inject(LanguageService);

  protected money(cents: number, currency: string): string {
    return formatPrice(cents, currency, this.lang.current());
  }
}

/** Ajusta la lista tras apuntarse o desapuntarse. */
export function signupToggle(
  api: Api,
  snack: MatSnackBar,
  i18n: TranslocoService,
  e: ShopEventView,
  done: (next: ShopEventView) => void,
): void {
  const call = e.signedUp
    ? api.invoke(leaveShopEvent, { id: e.id })
    : api.invoke(signUpShopEvent, { id: e.id });
  call
    .then((next) => {
      done(next);
      snack.open(
        i18n.translate(next.signedUp ? 'shopEvents.joined' : 'shopEvents.left'),
        undefined,
        { duration: 2500 },
      );
    })
    .catch((err) => snack.open(i18n.translate(problemKey(err)), undefined, { duration: 4000 }));
}
