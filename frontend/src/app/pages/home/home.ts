import { SavedCopies } from '../../core/network/saved-copies';
import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getDashboard } from '../../api/fn/dashboards-controller/get-dashboard';
import { getDefaultDashboard } from '../../api/fn/dashboards-controller/get-default-dashboard';
import { listFollowedHobbies } from '../../api/fn/collection-controller/list-followed-hobbies';
import { listMyDashboards } from '../../api/fn/dashboards-controller/list-my-dashboards';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { DashboardSummaryView } from '../../api/models/dashboard-summary-view';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { FollowedHobbyView } from '../../api/models/followed-hobby-view';
import { HomeView } from '../../api/models/home-view';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { DashboardView } from '../dashboard/dashboard-view';

const INTERVALS = [15, 30, 60, 300];

/**
 * Inicio (ADR-067): saludo, invitación al onboarding si aún no sigue hobbies y sus dashboards.
 * Con varios, se elige uno con las pestañas; «Fijar» lo deja siempre (preferencia
 * {@code home.mode = PINNED}) y «Rotar» los va cambiando solos cada cierto tiempo
 * ({@code ROTATE}), con pausa mientras el ratón está encima.
 */
@Component({
  selector: 'hc-home',
  imports: [
    DashboardView,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatCardModule,
    MatFormFieldModule,
    MatSelectModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  private readonly api = inject(Api);
  private readonly saved = inject(SavedCopies);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly intervals = INTERVALS;
  protected readonly hobbies = signal<FollowedHobbyView[] | null>(null);
  protected readonly dashboards = signal<DashboardSummaryView[]>([]);
  protected readonly dashboard = signal<DashboardModel | null>(null);
  protected readonly home = computed<HomeView>(
    () => this.auth.me()?.settings.home ?? { mode: 'PINNED', intervalSeconds: 30 },
  );
  protected readonly paused = signal(false);
  /** Para quedarse con los de un hobby (ADR-183): su slug, '' = los que son de todos, null = sin filtrar. */
  protected readonly scope = signal<string | null>(null);
  protected readonly scopes = computed(() => {
    const bySlug = new Map<string, string | undefined>();
    for (const d of this.dashboards()) bySlug.set(d.hobby ?? '', d.hobbyName);
    return [...bySlug].map(([slug, name]) => ({ slug, name }));
  });
  protected readonly shown = computed(() => {
    const scope = this.scope();
    return this.dashboards().filter((d) => scope === null || (d.hobby ?? '') === scope);
  });
  private timer: ReturnType<typeof setInterval> | null = null;

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      this.language.current();
      untracked(() => {
        if (!logged) {
          this.hobbies.set(null);
          this.dashboard.set(null);
          this.dashboards.set([]);
          return;
        }
        void this.saved
          .load(listFollowedHobbies, {}, (h) => this.hobbies.set(h))
          .catch(() => undefined);
        void this.loadDashboards();
      });
    });
    // Rotación automática según la preferencia
    effect(() => {
      const h = this.home();
      const count = this.dashboards().length;
      untracked(() => this.schedule(h, count));
    });
    inject(DestroyRef).onDestroy(() => this.stop());
  }

  /** Muestra un dashboard (pestaña o rotación). */
  protected async show(id: string): Promise<void> {
    if (this.dashboard()?.id === id) return;
    this.dashboard.set(await this.api.invoke(getDashboard, { id }));
  }

  /** Solo los de un hobby; si el que se ve es de otro, se pasa al primero. */
  protected chooseScope(scope: string | null): void {
    this.scope.set(scope);
    const list = this.shown();
    if (list.length && !list.some((d) => d.id === this.dashboard()?.id)) void this.show(list[0].id);
  }

  /** Fija el dashboard actual en el inicio (deja de rotar). */
  protected pin(): void {
    const id = this.dashboard()?.id;
    void this.savePreference({
      mode: 'PINNED',
      dashboardId: id,
      intervalSeconds: this.home().intervalSeconds,
    });
  }

  protected rotate(seconds: number): void {
    void this.savePreference({
      mode: 'ROTATE',
      dashboardId: this.home().dashboardId,
      intervalSeconds: seconds,
    });
  }

  private async loadDashboards(): Promise<void> {
    // El que va en el inicio, a la vez que la lista: sin esperar una cosa a la otra
    const pinned = this.home().dashboardId;
    const main = () =>
      this.saved.load(getDefaultDashboard, {}, (d) => {
        // Lo de ahora no quita el que se haya elegido mientras llegaba
        if (!this.dashboard() || this.dashboard()?.id === d.id) this.dashboard.set(d);
      });
    await Promise.all([
      this.saved.load(listMyDashboards, {}, (list) => this.dashboards.set(list)),
      pinned
        ? this.saved
            .load(getDashboard, { id: pinned }, (d) => {
              if (!this.dashboard() || this.dashboard()?.id === d.id) this.dashboard.set(d);
            })
            .catch(main)
        : main(),
    ]);
  }

  private schedule(h: HomeView, count: number): void {
    this.stop();
    if (h.mode !== 'ROTATE' || count < 2) return;
    this.timer = setInterval(() => {
      if (this.paused() || document.hidden) return;
      const list = this.shown();
      const index = list.findIndex((d) => d.id === this.dashboard()?.id);
      void this.show(list[(index + 1) % list.length].id);
    }, h.intervalSeconds * 1000);
  }

  private stop(): void {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
  }

  private async savePreference(home: HomeView): Promise<void> {
    const settings = await this.api.invoke(updateMyPreferences, { body: { home } });
    const me = this.auth.me();
    if (me) this.auth.me.set({ ...me, settings });
  }
}
