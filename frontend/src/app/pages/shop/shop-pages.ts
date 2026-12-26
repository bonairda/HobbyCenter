import { SmallImage } from '../../shared/small-image';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { ShopFollow } from './shop-follow';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getShop } from '../../api/fn/shops-controller/get-shop';
import { listShopMembers } from '../../api/fn/shops-controller/list-shop-members';
import { removeShopMember } from '../../api/fn/shops-controller/remove-shop-member';
import { setShopMember } from '../../api/fn/shops-controller/set-shop-member';
import { ShopMemberView } from '../../api/models/shop-member-view';
import { ShopView } from '../../api/models/shop-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { ShopContext } from '../../core/shops/shop-context.service';
import { Dialogs } from '../../shared/dialogs';
import { ShareButton } from '../../shared/share-button';
import { EmptyState } from '../../shared/states';
import { ShopCatalog } from './shop-extras';
import { Stars } from './shop-bits';
import { ShopCommunity } from './shop-community';
import { listShopReservations } from '../../api/fn/reservations-controller/list-shop-reservations';
import { getShopPlan } from '../../api/fn/products-controller/get-shop-plan';
import { ShopPlanView } from '../../api/models/shop-plan-view';

/** Cabecera común: logo, nombre, insignia y ciudad. */
@Component({
  selector: 'hc-shop-header',
  imports: [SmallImage, DecimalPipe, MatIconModule, TranslocoDirective, Stars, ShareButton],
  template: `
    @let s = shop();
    <header class="head" *transloco="let t">
      <span class="logo" aria-hidden="true">
        @if (s.logoUrl) {
          <img [src]="s.logoUrl | smallImage" alt="" />
        } @else {
          <mat-icon>storefront</mat-icon>
        }
      </span>
      <div>
        <h1 class="page-title">
          {{ s.name }}
          @if (s.verified) {
            <mat-icon class="verified" [attr.aria-label]="t('shop.verified')">verified</mat-icon>
          }
        </h1>
        @if (s.ratingCount) {
          <p class="rating">
            <hc-stars [value]="s.ratingAvg" /> {{ s.ratingAvg | number: '1.1-1' : lang.current() }}
            <span>({{ s.ratingCount }})</span>
          </p>
        }
        @if (s.city || s.address) {
          <p class="muted"><mat-icon inline>place</mat-icon> {{ place() }}</p>
        }
      </div>
      <hc-share-button class="share" [title]="s.name" [path]="'/s/' + s.slug" />
    </header>
  `,
  styles: `
    .share {
      margin-inline-start: auto;
    }
    .head {
      display: flex;
      align-items: center;
      gap: 16px;
      > div {
        min-width: 0;
        overflow-wrap: anywhere;
      }
      margin-bottom: 16px;
    }
    .logo {
      width: 72px;
      height: 72px;
      flex: none;
      border-radius: var(--hc-radius);
      display: grid;
      place-items: center;
      overflow: hidden;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
      mat-icon {
        font-size: 36px;
        width: 36px;
        height: 36px;
      }
    }
    h1 {
      display: flex;
      align-items: center;
      gap: 6px;
      margin: 0;
    }
    .verified {
      color: var(--mat-sys-primary);
      font-variation-settings: 'FILL' 1;
    }
    .rating {
      display: flex;
      align-items: center;
      gap: 4px;
      margin: 4px 0 0;
      span {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .muted {
      margin: 4px 0 0;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class ShopHeader {
  protected readonly lang = inject(LanguageService);
  readonly shop = input.required<ShopView>();
  protected readonly place = computed(() =>
    [this.shop().address, this.shop().city].filter((v) => !!v).join(', '),
  );
}

/** Carga la tienda de la ruta (comparten las pantallas de tienda). */
function loadShop(slug: () => string, api: Api, language: LanguageService) {
  const shop = signal<ShopView | null>(null);
  const notFound = signal(false);
  effect(() => {
    const s = slug();
    language.current();
    untracked(() => {
      notFound.set(false);
      api
        .invoke(getShop, { slug: s })
        .then((v) => shop.set(v))
        .catch(() => notFound.set(true));
    });
  });
  return { shop, notFound };
}

/** Página pública de una tienda (/s/:slug). */
@Component({
  selector: 'hc-shop-public',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
    ShopHeader,
    EmptyState,
    ShopCatalog,
    ShopCommunity,
    ShopFollow,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (shop(); as s) {
        <hc-shop-header [shop]="s" />
        <div class="shop-actions">
          <hc-shop-follow [shopId]="s.id" [own]="!!s.myRole" />
          @if (s.myRole) {
            <a
              mat-stroked-button
              [routerLink]="['/shop', s.slug]"
              (click)="context.switchTo(s.slug, false)"
            >
              <mat-icon>storefront</mat-icon>{{ t('shop.manage') }}
            </a>
          }
        </div>
        @if (s.description) {
          <p class="description">{{ s.description }}</p>
        }
        <dl class="info">
          @if (s.openingHours) {
            <dt><mat-icon>schedule</mat-icon>{{ t('shop.form.hours') }}</dt>
            <dd class="pre">{{ s.openingHours }}</dd>
          }
          @if (s.website) {
            <dt><mat-icon>language</mat-icon>{{ t('shop.form.website') }}</dt>
            <dd>
              <a [href]="s.website" target="_blank" rel="noopener nofollow">{{ s.website }}</a>
            </dd>
          }
          @if (s.phone) {
            <dt><mat-icon>call</mat-icon>{{ t('shop.form.phone') }}</dt>
            <dd>
              <a [href]="'tel:' + s.phone">{{ s.phone }}</a>
            </dd>
          }
          @if (s.email) {
            <dt><mat-icon>mail</mat-icon>{{ t('shop.form.email') }}</dt>
            <dd>
              <a [href]="'mailto:' + s.email">{{ s.email }}</a>
            </dd>
          }
        </dl>
        <hc-shop-catalog [slug]="s.slug" [shopId]="s.id" [shopName]="s.name" [own]="!!s.myRole" />
        <hc-shop-community [slug]="s.slug" />
      } @else if (notFound()) {
        <hc-empty-state icon="storefront" [title]="t('shop.notFound')" />
      }
    </ng-container>
  `,
  styles: `
    .shop-actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px 16px;
      margin-bottom: 16px;
    }
    .description {
      white-space: pre-line;
      max-width: 720px;
    }
    .info {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 8px 16px;
      max-width: 720px;
      dt {
        display: flex;
        align-items: center;
        gap: 6px;
        color: var(--mat-sys-on-surface-variant);
      }
      dd {
        margin: 0;
      }
      .pre {
        white-space: pre-line;
      }
    }
  `,
})
export class ShopPublic {
  readonly slug = input.required<string>();
  protected readonly context = inject(ShopContext);
  private readonly loaded = loadShop(() => this.slug(), inject(Api), inject(LanguageService));
  protected readonly shop = this.loaded.shop;
  protected readonly notFound = this.loaded.notFound;
}

/** Panel de la tienda (/shop/:slug): estado y accesos a su gestión. */
@Component({
  selector: 'hc-shop-dashboard',
  imports: [RouterLink, MatButtonModule, MatIconModule, TranslocoDirective, ShopHeader, EmptyState],
  template: `
    <ng-container *transloco="let t">
      @if (shop(); as s) {
        <hc-shop-header [shop]="s" />
        @if (!s.myRole) {
          <hc-empty-state icon="lock" [title]="t('shop.notMember')">
            <a mat-flat-button [routerLink]="['/s', s.slug]">{{ t('shop.goPublic') }}</a>
          </hc-empty-state>
        } @else {
          <p class="status" [class.ok]="s.verified">
            <mat-icon>{{ s.verified ? 'verified' : 'hourglass_top' }}</mat-icon>
            {{ s.verified ? t('shop.verifiedText') : t('shop.unverifiedText') }}
          </p>
          <p class="muted">{{ t('shop.yourRole', { role: t('shop.roles.' + s.myRole) }) }}</p>
          @if (plan(); as p) {
            <div class="plan" [class.pro]="p.pro">
              <mat-icon>{{ p.pro ? 'workspace_premium' : 'inventory_2' }}</mat-icon>
              <div>
                <strong>{{ p.pro ? t('shop.pro.name') : t('shop.pro.free') }}</strong>
                <span class="muted">
                  @if (p.productLimit != null) {
                    {{ t('shop.products.usage', { count: p.products, limit: p.productLimit }) }}
                  } @else {
                    {{ t('shop.products.unlimited', { count: p.products }) }}
                  }
                </span>
              </div>
              @if (!p.pro) {
                <a mat-flat-button routerLink="/shops/pro">{{ t('shop.pro.cta') }}</a>
              }
            </div>
          }
          <div class="cards">
            @for (c of cards(); track c.route) {
              <a class="card" [routerLink]="c.route">
                <mat-icon>{{ c.icon }}</mat-icon>
                <span>{{ c.label }}</span>
                @if (c.route.endsWith('/reservations') && waiting()) {
                  <span class="count">{{ t('shop.waiting', { count: waiting() }) }}</span>
                }
              </a>
            }
          </div>
        }
      } @else if (notFound()) {
        <hc-empty-state icon="storefront" [title]="t('shop.notFound')" />
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .status {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      padding: 8px 14px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      &.ok {
        background: var(--mat-sys-primary-container);
        color: var(--mat-sys-on-primary-container);
      }
    }
    .plan {
      display: flex;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
      margin-top: 12px;
      padding: 14px 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      div {
        flex: 1;
        display: flex;
        flex-direction: column;
      }
      &.pro {
        border-color: var(--mat-sys-primary);
        mat-icon {
          color: var(--mat-sys-primary);
        }
      }
    }
    .cards {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
      gap: 12px;
      margin-top: 16px;
    }
    .card {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 18px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      text-decoration: none;
      font: var(--mat-sys-title-small);
      &:hover {
        background: var(--mat-sys-surface-container-high);
      }
      mat-icon {
        color: var(--mat-sys-primary);
      }
    }
    .count {
      margin-left: auto;
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      font: var(--mat-sys-label-medium);
    }
  `,
})
export class ShopDashboard {
  readonly slug = input.required<string>();
  private readonly context = inject(ShopContext);
  private readonly loaded = loadShop(() => this.slug(), inject(Api), inject(LanguageService));
  protected readonly shop = this.loaded.shop;
  protected readonly notFound = this.loaded.notFound;
  private readonly api = inject(Api);
  protected readonly plan = signal<ShopPlanView | null>(null);
  /** Pedidos y reservas sin contestar o sin enviar. */
  protected readonly waiting = signal(0);
  /** Accesos: las entradas del menú de tienda salvo el propio panel. */
  protected readonly cards = computed(() =>
    this.context.menu().filter((m) => m.route !== '/shop/' + this.slug()),
  );

  constructor() {
    // Entrar en el panel de una tienda tuya la deja como activa
    effect(() => {
      const s = this.shop();
      if (s?.myRole)
        untracked(() => {
          this.context.switchTo(s.slug, false);
          this.api
            .invoke(getShopPlan, { id: s.id })
            .then((p) => this.plan.set(p))
            .catch(() => this.plan.set(null));
          this.api
            .invoke(listShopReservations, { id: s.id, open: true })
            .then((r) => this.waiting.set(r.length))
            .catch(() => this.waiting.set(0));
        });
    });
  }
}

/** Equipo de la tienda (/shop/:slug/team). */
@Component({
  selector: 'hc-shop-team',
  imports: [
    SmallImage,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('shop.team.title') }}</h1>
      <p class="muted">{{ t('shop.team.lead') }}</p>
      @if (isOwner()) {
        <form
          class="add"
          #addForm="ngForm"
          (ngSubmit)="add(); addForm.resetForm({ username: '', role: newRole })"
        >
          <mat-form-field>
            <mat-label>{{ t('shop.team.username') }}</mat-label>
            <input matInput name="username" [(ngModel)]="newUsername" required />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('shop.team.role') }}</mat-label>
            <mat-select name="role" [(ngModel)]="newRole">
              @for (r of roles; track r) {
                <mat-option [value]="r">{{ t('shop.roles.' + r) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <button mat-flat-button type="submit" [disabled]="!newUsername.trim()">
            <mat-icon>person_add</mat-icon>{{ t('shop.team.add') }}
          </button>
        </form>
      }
      <ul class="members">
        @for (m of members(); track m.username) {
          <li>
            <a class="person" [routerLink]="['/u', m.username]">
              <span class="avatar" aria-hidden="true">
                @if (m.avatarUrl) {
                  <img [src]="m.avatarUrl | smallImage" alt="" />
                } @else {
                  {{ (m.displayName || m.username).charAt(0).toUpperCase() }}
                }
              </span>
              <span class="names">
                <strong>{{ m.displayName || m.username }}</strong>
                <small
                  >&#64;{{ m.username }} ·
                  @if (m.pending) {
                    {{ t('shop.team.pending') }}
                  } @else {
                    {{
                      t('shop.team.since', {
                        date: (m.since | date: 'mediumDate' : undefined : lang.current()),
                      })
                    }}
                  }
                </small>
              </span>
            </a>
            @if (isOwner()) {
              <mat-form-field class="role" subscriptSizing="dynamic">
                <mat-select
                  [value]="m.role"
                  (selectionChange)="changeRole(m, $event.value)"
                  [attr.aria-label]="t('shop.team.role')"
                >
                  @for (r of roles; track r) {
                    <mat-option [value]="r">{{ t('shop.roles.' + r) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            } @else {
              <span class="tag">{{ t('shop.roles.' + m.role) }}</span>
            }
            @if (isOwner() || m.username === me()) {
              <button mat-button (click)="remove(m)">
                {{
                  m.pending
                    ? t('shop.team.uninvite')
                    : m.username === me()
                      ? t('shop.team.leave')
                      : t('shop.team.remove')
                }}
              </button>
            }
          </li>
        } @empty {
          <li class="empty-item">
            <hc-empty-state compact icon="badge" [title]="t('shop.team.empty')" />
          </li>
        }
      </ul>
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .add {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
    }
    .members {
      list-style: none;
      padding: 0;
      max-width: 760px;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 10px 0;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
    }
    .person {
      flex: 1;
      display: flex;
      align-items: center;
      gap: 12px;
      min-width: 0;
      color: inherit;
      text-decoration: none;
    }
    .avatar {
      width: 40px;
      height: 40px;
      flex: none;
      border-radius: 50%;
      display: grid;
      place-items: center;
      overflow: hidden;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      img {
        width: 100%;
        height: 100%;
        object-fit: cover;
      }
    }
    .names {
      display: flex;
      flex-direction: column;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .role {
      width: 160px;
    }
    .tag {
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-medium);
    }
  `,
})
export class ShopTeam {
  readonly slug = input.required<string>();
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  private readonly context = inject(ShopContext);
  protected readonly lang = inject(LanguageService);
  private readonly loaded = loadShop(() => this.slug(), this.api, this.lang);
  protected readonly shop = this.loaded.shop;
  protected readonly roles = ['OWNER', 'MANAGER', 'STAFF'] as const;
  protected readonly members = signal<ShopMemberView[]>([]);
  protected readonly me = computed(() => this.auth.me()?.username);
  protected readonly isOwner = computed(() => this.shop()?.myRole === 'OWNER');
  protected newUsername = '';
  protected newRole: 'OWNER' | 'MANAGER' | 'STAFF' = 'STAFF';

  constructor() {
    effect(() => {
      const s = this.shop();
      if (s) untracked(() => this.load());
    });
  }

  private load(): void {
    const s = this.shop();
    if (!s) return;
    this.api
      .invoke(listShopMembers, { id: s.id })
      .then((m) => this.members.set(m))
      .catch((e) => this.error(e));
  }

  protected add(): void {
    this.set(
      this.newUsername.trim().replace(/^@/, ''),
      this.newRole,
      () => (this.newUsername = ''),
    );
  }

  protected changeRole(m: ShopMemberView, role: 'OWNER' | 'MANAGER' | 'STAFF'): void {
    this.set(m.username, role);
  }

  private set(username: string, role: 'OWNER' | 'MANAGER' | 'STAFF', done?: () => void): void {
    const s = this.shop();
    if (!s) return;
    this.api
      .invoke(setShopMember, { id: s.id, body: { username, role } })
      .then(() => {
        done?.();
        this.load();
        if (done) {
          this.snack.open(this.i18n.translate('shop.team.invited', { name: username }), undefined, {
            duration: 4000,
          });
        }
      })
      .catch((e) => {
        this.error(e);
        this.load();
      });
  }

  protected async remove(m: ShopMemberView): Promise<void> {
    const s = this.shop();
    if (!s) return;
    const leaving = m.username === this.me();
    const ok = await this.dialogs.confirm(
      this.i18n.translate(leaving ? 'shop.team.leaveConfirm' : 'shop.team.removeConfirm', {
        name: m.displayName || m.username,
        shop: s.name,
      }),
      { danger: true },
    );
    if (!ok) return;
    this.api
      .invoke(removeShopMember, { id: s.id, username: m.username })
      .then(async () => {
        if (leaving) {
          await this.context.reload();
          this.context.switchTo(null);
        } else this.load();
      })
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
