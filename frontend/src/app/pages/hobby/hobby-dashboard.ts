import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createDashboard } from '../../api/fn/dashboards-controller/create-dashboard';
import { getMyDashboard } from '../../api/fn/dashboards-controller/get-my-dashboard';
import { listMyDashboards } from '../../api/fn/dashboards-controller/list-my-dashboards';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { DashboardSummaryView } from '../../api/models/dashboard-summary-view';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { DashboardView } from '../dashboard/dashboard-view';

/**
 * El dashboard que la persona ha elegido para el inicio de este hobby (ADR-183): cualquiera de los de
 * este hobby o de los de todos. Si el hobby va por secciones, cada una puede tener el suyo (ADR-245); si
 * no lo tiene, sale el de todo el hobby. Sin elegir ninguno, solo una línea para hacerlo.
 */
@Component({
  selector: 'hc-hobby-dashboard',
  imports: [
    DashboardView,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    TranslocoDirective,
  ],
  template: `
    <section *transloco="let t" [class.none]="!dashboard()">
      <header>
        @if (dashboard(); as d) {
          <!-- De qué se está viendo, si el panel vale para todos los juegos (ADR-256) -->
          <h2>{{ d.name }}{{ !d.part && section() ? ' · ' + section()!.label : '' }}</h2>
          <button
            mat-icon-button
            type="button"
            [matMenuTriggerFor]="menu"
            (click)="loadList()"
            [attr.aria-label]="t('hobbyDashboard.choose')"
          >
            <mat-icon>more_vert</mat-icon>
          </button>
        } @else {
          <p>{{ t('hobbyDashboard.hint') }}</p>
          <button mat-stroked-button type="button" [matMenuTriggerFor]="menu" (click)="loadList()">
            <mat-icon>dashboard_customize</mat-icon>{{ t('hobbyDashboard.choose') }}
          </button>
        }
        <!-- Con uno puesto, todo lo suyo va aquí y al entrar solo se ve el dashboard (ADR-288) -->
        <mat-menu #menu="matMenu">
          @if (dashboard(); as d) {
            <a mat-menu-item [routerLink]="['/dashboards', d.id]">
              <mat-icon>edit</mat-icon>{{ t('dashboard.edit') }}
            </a>
          }
          @for (d of options(); track d.id) {
            <button
              mat-menu-item
              type="button"
              [attr.aria-current]="d.id === chosen() ? 'true' : null"
              (click)="choose(d.id)"
            >
              <mat-icon>{{ d.id === chosen() ? 'check' : 'dashboard' }}</mat-icon>{{ d.name }} ·
              {{ d.partName || d.hobbyName || t('dashboard.allHobbies') }}
            </button>
          }
          <button mat-menu-item type="button" [disabled]="busy()" (click)="create()">
            <mat-icon>add</mat-icon>{{ t('hobbyDashboard.create', { name: title() }) }}
          </button>
          @if (chosen()) {
            <button mat-menu-item type="button" (click)="choose(undefined)">
              <mat-icon>visibility_off</mat-icon>{{ t('hobbyDashboard.remove') }}
            </button>
          }
        </mat-menu>
      </header>
      @if (dashboard(); as d) {
        <hc-dashboard-view [dashboard]="d" [within]="{ hobby: hobby(), part: section()?.code }" />
      }
    </section>
  `,
  styles: `
    section {
      margin-bottom: 24px;
    }
    header {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin-bottom: 12px;
    }
    h2,
    p {
      flex: 1 1 200px;
      margin: 0;
    }
    h2 {
      font: var(--mat-sys-title-large);
      overflow-wrap: anywhere;
    }
    .none header {
      margin: 0;
      padding: 8px 8px 8px 16px;
      border: 1px dashed var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class HobbyDashboard {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly language = inject(LanguageService);

  readonly hobby = input.required<string>();
  readonly name = input.required<string>();
  /** Sección elegida (un juego de cartas), si el hobby se divide. */
  readonly section = input<{ code: string; label: string } | null>(null);
  private readonly key = computed(() => {
    const s = this.section();
    return s ? `${this.hobby()}:${s.code}` : this.hobby();
  });

  protected readonly dashboard = signal<DashboardModel | null>(null);
  protected readonly busy = signal(false);
  private readonly mine = signal<DashboardSummaryView[]>([]);
  /** Los de este hobby primero y después los de todos; los de otros hobbies no valen aquí. */
  protected readonly options = computed(() => {
    const all = this.mine();
    const part = this.section()?.code;
    return [
      ...all.filter((d) => d.hobby === this.hobby() && (!d.part || !part || d.part === part)),
      ...all.filter((d) => !d.hobby),
    ];
  });
  protected readonly chosen = computed(() => {
    const all = this.auth.me()?.settings.hobbyDashboards;
    return all?.[this.key()] ?? all?.[this.hobby()];
  });

  constructor() {
    effect(() => {
      const id = this.chosen();
      this.language.current();
      untracked(() => {
        if (this.dashboard()?.id !== id) this.dashboard.set(null);
        if (!id) return;
        this.api
          .invoke(getMyDashboard, { id })
          .then((d) => {
            if (this.chosen() === id) this.dashboard.set(d);
          })
          // Se borró: se queda como si no hubiera ninguno
          .catch(() => this.dashboard.set(null));
      });
    });
  }

  /** «Cartas · Pokémon» o solo el hobby. */
  protected title(): string {
    const s = this.section();
    return s ? `${this.name()} · ${s.label}` : this.name();
  }

  protected loadList(): void {
    this.api
      .invoke(listMyDashboards)
      .then((list) => this.mine.set(list))
      .catch(() => undefined);
  }

  protected async choose(dashboardId: string | undefined): Promise<void> {
    try {
      await this.save(dashboardId);
    } catch (e) {
      this.fail(e);
    }
  }

  /** Uno nuevo para este hobby, ya elegido, y a ponerle widgets. */
  protected async create(): Promise<void> {
    this.busy.set(true);
    try {
      const d = await this.api.invoke(createDashboard, {
        body: {
          name: this.title().slice(0, 80),
          hobby: this.hobby(),
          part: this.section()?.code,
        },
      });
      await this.save(d.id);
      await this.router.navigate(['/dashboards', d.id]);
    } catch (e) {
      this.fail(e);
    } finally {
      this.busy.set(false);
    }
  }

  private async save(dashboardId: string | undefined): Promise<void> {
    // Quitar el de todo el hobby desde una sección lo quita de verdad
    const own = this.auth.me()?.settings.hobbyDashboards[this.key()];
    const hobby = dashboardId || own ? this.key() : this.hobby();
    const settings = await this.api.invoke(updateMyPreferences, {
      body: { hobbyDashboard: { hobby, dashboardId } },
    });
    const me = this.auth.me();
    if (me) this.auth.me.set({ ...me, settings });
  }

  private fail(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
