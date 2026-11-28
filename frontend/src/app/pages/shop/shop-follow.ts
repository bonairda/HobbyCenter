import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { followShop } from '../../api/fn/shop-follows-controller/follow-shop';
import { getShopFollow } from '../../api/fn/shop-follows-controller/get-shop-follow';
import { unfollowShop } from '../../api/fn/shop-follows-controller/unfollow-shop';
import { ShopFollowView } from '../../api/models/shop-follow-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';

/**
 * Seguir una tienda (ADR-083): sus eventos y productos nuevos llegan en el resumen por email.
 * Sin sesión, lleva a entrar y vuelve a la tienda.
 */
@Component({
  selector: 'hc-shop-follow',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (state(); as s) {
        @if (s.following) {
          <button
            mat-stroked-button
            (click)="toggle()"
            [disabled]="busy()"
            [attr.aria-pressed]="true"
          >
            <mat-icon>notifications_active</mat-icon>{{ t('shop.follow.following') }}
          </button>
        } @else {
          <button
            mat-flat-button
            (click)="toggle()"
            [disabled]="busy()"
            [attr.aria-pressed]="false"
          >
            <mat-icon>add</mat-icon>{{ t('shop.follow.follow') }}
          </button>
        }
        <span class="count">{{ t('shop.follow.followers', { count: s.followers }) }}</span>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ShopFollow {
  readonly shopId = input.required<string>();
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly state = signal<ShopFollowView | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    effect(() => {
      const id = this.shopId();
      this.auth.isAuthenticated();
      untracked(() =>
        this.api
          .invoke(getShopFollow, { id })
          .then((s) => this.state.set(s))
          .catch(() => this.state.set(null)),
      );
    });
  }

  protected toggle(): void {
    if (!this.auth.isAuthenticated()) {
      void this.router.navigate(['/login'], { queryParams: { returnUrl: this.router.url } });
      return;
    }
    const id = this.shopId();
    const following = this.state()?.following;
    this.busy.set(true);
    this.api
      .invoke(following ? unfollowShop : followShop, { id })
      .then((s) => {
        this.state.set(s);
        if (s.following) {
          this.snack.open(this.i18n.translate('shop.follow.followed'), undefined, {
            duration: 3500,
          });
        }
      })
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      )
      .finally(() => this.busy.set(false));
  }
}
