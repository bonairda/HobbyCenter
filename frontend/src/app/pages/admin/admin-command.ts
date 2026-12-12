import { Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchUsers } from '../../api/fn/admin-user-controller/search-users';
import { listAdminItems } from '../../api/fn/admin-items-controller/list-admin-items';
import { searchEverything } from '../../api/fn/global-search-controller/search-everything';
import { AuthService } from '../../core/auth/auth.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { adminPages, normalize } from './admin-nav';

interface Result {
  kind: 'page' | 'person' | 'item' | 'shop' | 'community';
  label: string;
  detail?: string;
  icon: string;
  route: string;
}

/**
 * Buscador del panel (Ctrl+K, ADR-086): pantallas del panel y, a partir de 2 letras, personas
 * (por usuario o email), items, tiendas y comunidades. Se navega con las flechas y Enter.
 */
@Component({
  selector: 'hc-admin-command',
  imports: [MatDialogModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <div class="box">
        <mat-icon aria-hidden="true">search</mat-icon>
        <input
          #box
          type="search"
          role="combobox"
          aria-autocomplete="list"
          aria-controls="admin-command-results"
          [attr.aria-activedescendant]="results().length ? 'acr-' + active() : null"
          aria-expanded="true"
          [attr.aria-label]="t('admin.command.label')"
          [placeholder]="t('admin.command.placeholder')"
          (input)="search(box.value)"
          (keydown)="key($event)"
        />
        <kbd>Esc</kbd>
      </div>
      <ul id="admin-command-results" role="listbox" [attr.aria-label]="t('admin.command.results')">
        @for (r of results(); track r.kind + r.route; let i = $index) {
          <li
            [id]="'acr-' + i"
            role="option"
            [attr.aria-selected]="i === active()"
            [class.active]="i === active()"
            (click)="go(r)"
            (mousemove)="active.set(i)"
          >
            <mat-icon aria-hidden="true">{{ r.icon }}</mat-icon>
            <span class="label">{{ r.label }}</span>
            @if (r.detail) {
              <span class="detail">{{ r.detail }}</span>
            }
            <span class="kind">{{ t('admin.command.kinds.' + r.kind) }}</span>
          </li>
        } @empty {
          <li class="empty" role="option" aria-disabled="true">
            {{ t('admin.command.empty') }}
          </li>
        }
      </ul>
      <p class="hint">{{ t('admin.command.hint') }}</p>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      width: min(640px, 92vw);
    }
    .box {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 14px 18px;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      input {
        flex: 1;
        border: 0;
        outline: none;
        background: transparent;
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-title-medium);
      }
    }
    kbd {
      font: var(--mat-sys-label-small);
      padding: 2px 6px;
      border-radius: var(--hc-radius-sm);
      border: 1px solid var(--mat-sys-outline-variant);
      color: var(--mat-sys-on-surface-variant);
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 6px;
      max-height: min(420px, 60vh);
      overflow: auto;
    }
    li {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 10px 12px;
      border-radius: var(--hc-radius-sm);
      cursor: pointer;
      &.active {
        background: var(--mat-sys-secondary-container);
        color: var(--mat-sys-on-secondary-container);
      }
      &.empty {
        cursor: default;
        color: var(--mat-sys-on-surface-variant);
      }
    }
    .label {
      flex: 1;
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .detail,
    .kind,
    .hint {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .hint {
      margin: 0;
      padding: 8px 18px 12px;
    }
  `,
})
export class AdminCommand {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly navigation = inject(NavigationService);
  private readonly ref = inject(MatDialogRef<AdminCommand>);

  private readonly query = signal('');
  private readonly entities = signal<Result[]>([]);
  protected readonly active = signal(0);
  private debounce: ReturnType<typeof setTimeout> | undefined;
  private seq = 0;

  private readonly pages = computed<Result[]>(() =>
    adminPages(this.navigation.nav().admin).map((p) => ({
      kind: 'page',
      label: p.label,
      detail: p.group,
      icon: p.icon || 'tune',
      route: p.route,
    })),
  );

  protected readonly results = computed<Result[]>(() => {
    const q = normalize(this.query().trim());
    const pages = q
      ? this.pages().filter((p) => normalize(p.label + ' ' + (p.detail ?? '')).includes(q))
      : this.pages();
    return [...pages, ...this.entities()].slice(0, 40);
  });

  protected search(value: string): void {
    this.query.set(value);
    this.active.set(0);
    clearTimeout(this.debounce);
    const q = value.trim();
    if (q.length < 2) {
      this.entities.set([]);
      return;
    }
    this.debounce = setTimeout(() => void this.loadEntities(q), 200);
  }

  private async loadEntities(q: string): Promise<void> {
    const seq = ++this.seq;
    const found: Result[] = [];
    const tasks: Promise<void>[] = [];
    if (this.auth.hasPermission('admin.user.read')) {
      tasks.push(
        this.api
          .invoke(searchUsers, { q, size: 5 })
          .then((p) =>
            p.content.forEach((u) =>
              found.push({
                kind: 'person',
                label: '@' + u.username,
                detail: u.email,
                icon: 'person',
                route: '/admin/users/' + u.id,
              }),
            ),
          )
          .catch(() => undefined),
      );
    }
    if (
      this.auth.hasPermission('content.item.write') ||
      this.auth.hasPermission('content.item.moderate')
    ) {
      tasks.push(
        this.api
          .invoke(listAdminItems, { q, size: 5 })
          .then((p) =>
            p.content.forEach((i) =>
              found.push({
                kind: 'item',
                label: i.title,
                detail: i.contentTypeName ?? i.hobby,
                icon: 'category',
                route: `/h/${i.hobby}/items/${i.id}`,
              }),
            ),
          )
          .catch(() => undefined),
      );
    }
    tasks.push(
      this.api
        .invoke(searchEverything, { q, types: ['SHOP', 'COMMUNITY'], limit: 4 })
        .then((r) =>
          r.groups.forEach((g) =>
            g.hits.forEach((h) =>
              found.push({
                kind: g.type === 'SHOP' ? 'shop' : 'community',
                label: h.title,
                detail: h.subtitle ?? undefined,
                icon: g.type === 'SHOP' ? 'storefront' : 'groups',
                route: h.route,
              }),
            ),
          ),
        )
        .catch(() => undefined),
    );
    await Promise.all(tasks);
    if (seq !== this.seq) return;
    const order = ['person', 'item', 'shop', 'community'];
    this.entities.set(found.sort((a, b) => order.indexOf(a.kind) - order.indexOf(b.kind)));
  }

  protected key(e: KeyboardEvent): void {
    const n = this.results().length;
    if (e.key === 'ArrowDown' && n) {
      e.preventDefault();
      this.active.set((this.active() + 1) % n);
    } else if (e.key === 'ArrowUp' && n) {
      e.preventDefault();
      this.active.set((this.active() - 1 + n) % n);
    } else if (e.key === 'Enter') {
      e.preventDefault();
      const r = this.results()[this.active()];
      if (r) this.go(r);
    }
  }

  protected go(r: Result): void {
    this.ref.close();
    void this.router.navigateByUrl(r.route);
  }
}
