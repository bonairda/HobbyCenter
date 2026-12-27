import { MyItems } from '../../core/collection/my-items.service';
import { SavedCopies } from '../../core/network/saved-copies';
import { Component, computed, DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDividerModule } from '@angular/material/divider';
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
import { Announcements } from '../../core/announcements';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageService } from '../../core/i18n/language.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { DashboardView } from '../dashboard/dashboard-view';
import { Shortcuts } from './shortcuts';

const INTERVALS = [15, 30, 60, 300];

/**
 * Inicio (ADR-067): saludo, invitación al onboarding si aún no sigue hobbies y sus dashboards.
 * Al entrar solo se ve el dashboard; lo demás va en un menú con su nombre (ADR-288): cambiar a otro,
 * su categoría y editarlo. «Fijar» lo deja siempre (preferencia
 * {@code home.mode = PINNED}) y «Rotar» los va cambiando solos cada cierto tiempo
 * ({@code ROTATE}), con pausa mientras el ratón está encima.
 */
@Component({
  selector: 'hc-home',
  imports: [
    DashboardView,
    Shortcuts,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatDividerModule,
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
  private readonly navigation = inject(NavigationService);
  private readonly sections = inject(HobbySections);
  private readonly saved = inject(SavedCopies);
  private readonly items = inject(MyItems);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly announcements = inject(Announcements);
  protected readonly intervals = INTERVALS;
  protected readonly hobbies = signal<FollowedHobbyView[] | null>(null);
  protected readonly dashboards = signal<DashboardSummaryView[]>([]);
  /** Sin hobbies, sin nada apuntado y sin haber hecho otro dashboard. */
  protected readonly fresh = computed(
    () =>
      this.hobbies()?.length === 0 &&
      this.dashboards().length < 2 &&
      !this.items.collection().size &&
      !this.items.wishlist().size &&
      !Object.keys(this.items.tracking()).length,
  );
  protected readonly dashboard = signal<DashboardModel | null>(null);
  protected readonly home = computed<HomeView>(
    () => this.auth.me()?.settings.home ?? { mode: 'PINNED', intervalSeconds: 30 },
  );
  protected readonly paused = signal(false);
  /** Los de cada hobby juntos en el menú; primero, los que valen para todos. */
  protected readonly byHobby = computed(() => {
    const groups = new Map<string, { slug: string; name?: string; list: DashboardSummaryView[] }>();
    for (const d of this.dashboards()) {
      const slug = d.hobby ?? '';
      const group = groups.get(slug) ?? { slug, name: d.hobbyName, list: [] };
      group.list.push(d);
      groups.set(slug, group);
    }
    return [...groups.values()].sort((a, b) => Number(!!a.slug) - Number(!!b.slug));
  });
  /** Categoría elegida en el menú ('' = todas, null = la que ya se tuviera en el hobby). */
  protected readonly picked = signal<string | null>(null);
  protected readonly parts = computed(() => {
    const d = this.dashboard();
    if (!d?.hobby || d.part) return [];
    return this.navigation.nav().hobbies.find((h) => h.slug === d.hobby)?.parts ?? [];
  });
  protected readonly part = computed(
    () => this.picked() ?? this.sections.current(this.dashboard()?.hobby ?? '')?.code ?? '',
  );
  protected readonly partLabel = computed(
    () => this.parts().find((p) => p.code === this.part())?.label ?? '',
  );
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

  /** Muestra un dashboard (menú o rotación). */
  protected async show(id: string): Promise<void> {
    if (this.dashboard()?.id === id) return;
    const next = await this.api.invoke(getDashboard, { id });
    // Una categoría es de su hobby: en otro no vale
    if (next.hobby !== this.dashboard()?.hobby) this.picked.set(null);
    this.dashboard.set(next);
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
      const list = this.dashboards();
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
