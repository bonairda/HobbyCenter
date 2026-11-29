import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { Router, RouterLink, UrlTree } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getAdminOverview } from '../../api/fn/admin-overview-controller/get-admin-overview';
import { AdminMetric } from '../../api/models/admin-metric';
import { NavigationService } from '../../core/navigation/navigation.service';

type Group = AdminMetric['group'];

/**
 * Portada del panel (ADR-072): primero lo que espera una acción (propuestas, reportes,
 * disputas), después las señales de seguridad y la actividad, y al final las secciones del
 * menú ADMIN. Cada cifra lleva a su pantalla y solo aparecen las que se pueden atender.
 */
@Component({
  selector: 'hc-admin-home',
  imports: [DecimalPipe, RouterLink, MatCardModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('admin.title') }}</h1>

      @if (loaded()) {
        @if (allClear()) {
          <p class="clear" role="status">
            <mat-icon>task_alt</mat-icon>{{ t('admin.overview.allClear') }}
          </p>
        }
        @for (g of groups; track g) {
          @if (byGroup()[g].length) {
            <section [attr.aria-labelledby]="'g-' + g">
              <h2 [id]="'g-' + g">{{ t('admin.overview.groups.' + g) }}</h2>
              <div class="metrics">
                @for (m of byGroup()[g]; track m.key) {
                  <a
                    class="metric"
                    [class.alert]="g !== 'ACTIVITY' && m.value > 0"
                    [routerLink]="link(m)"
                  >
                    <mat-icon>{{ m.icon || 'insights' }}</mat-icon>
                    <span class="value">{{ m.value | number }}</span>
                    <span class="label">{{ t('admin.overview.metrics.' + m.key) }}</span>
                  </a>
                }
              </div>
            </section>
          }
        }
      } @else {
        <div class="metrics" aria-hidden="true">
          @for (n of [1, 2, 3, 4]; track n) {
            <div class="metric skeleton"></div>
          }
        </div>
      }

      <h2>{{ t('admin.overview.sections') }}</h2>
      @for (area of sections(); track area.id) {
        <h3 class="area">
          <mat-icon aria-hidden="true">{{ area.icon || 'folder' }}</mat-icon>{{ area.label }}
        </h3>
        <div class="grid">
          @for (item of area.children; track item.id) {
            <a class="tile" [routerLink]="item.route">
              <mat-card appearance="outlined">
                <mat-card-content>
                  <mat-icon>{{ item.icon || 'tune' }}</mat-icon>
                  <span class="tile-label">{{ item.label }}</span>
                </mat-card-content>
              </mat-card>
            </a>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .area {
      display: flex;
      align-items: center;
      gap: 8px;
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-on-surface-variant);
      margin: 20px 0 8px;
    }
    .tile-label {
      font: var(--mat-sys-title-small);
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 12px;
    }
    .clear {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 12px 16px;
      border-radius: var(--hc-radius, 16px);
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    .metrics {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(170px, 1fr));
      gap: 12px;
    }
    .metric {
      display: grid;
      grid-template-columns: auto 1fr;
      grid-template-rows: auto auto;
      column-gap: 12px;
      align-items: center;
      padding: 16px;
      border-radius: var(--hc-radius, 16px);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      text-decoration: none;
      transition: background 150ms ease;
      &:hover {
        background: var(--mat-sys-surface-container-high);
      }
      mat-icon {
        grid-row: span 2;
        color: var(--mat-sys-primary);
      }
      &.alert {
        border-color: transparent;
        background: var(--mat-sys-error-container);
        color: var(--mat-sys-on-error-container);
        mat-icon {
          color: inherit;
        }
      }
      &.skeleton {
        height: 76px;
        background: var(--mat-sys-surface-container);
      }
    }
    .value {
      font: var(--mat-sys-headline-small);
      font-weight: 600;
    }
    .label {
      font: var(--mat-sys-body-small);
      opacity: 0.85;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      gap: 12px;
    }
    .tile {
      text-decoration: none;
      color: inherit;
    }
    .tile mat-card-content {
      display: flex;
      align-items: center;
      gap: 12px;
      mat-icon {
        color: var(--mat-sys-primary);
      }
    }
  `,
})
export class AdminHome implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly navigation = inject(NavigationService);
  protected readonly groups: Group[] = ['ATTENTION', 'SECURITY', 'ACTIVITY'];
  protected readonly metrics = signal<AdminMetric[]>([]);
  protected readonly loaded = signal(false);
  /** Áreas del panel con sus pantallas (los grupos del menú ADMIN, ADR-086). */
  protected readonly sections = computed(() =>
    this.navigation.nav().admin.filter((i) => i.route.startsWith('#') && i.children.length),
  );
  protected readonly byGroup = computed(() => {
    const out: Record<Group, AdminMetric[]> = { ATTENTION: [], SECURITY: [], ACTIVITY: [] };
    for (const m of this.metrics()) out[m.group].push(m);
    return out;
  });
  /** Nada pendiente ni señales de seguridad: se dice para que no haya que mirar cifra a cifra. */
  protected readonly allClear = computed(() =>
    this.metrics().every((m) => m.group === 'ACTIVITY' || m.value === 0),
  );

  ngOnInit(): void {
    this.api
      .invoke(getAdminOverview)
      .then((m) => this.metrics.set(m))
      .catch(() => this.metrics.set([]))
      .finally(() => this.loaded.set(true));
  }

  /** Las rutas pueden llevar filtros (?action=…). */
  protected link(m: AdminMetric): UrlTree | null {
    return m.route ? this.router.parseUrl(m.route) : null;
  }
}
