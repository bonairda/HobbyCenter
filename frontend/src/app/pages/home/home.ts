import { Component, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { DatePipe } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getDefaultDashboard, info, listFollowedHobbies } from '../../api/functions';
import { DashboardView as DashboardModel } from '../../api/models/dashboard-view';
import { DashboardView } from '../dashboard/dashboard-view';
import { FollowedHobbyView } from '../../api/models/followed-hobby-view';
import { LanguageService } from '../../core/i18n/language.service';
import { AuthService } from '../../core/auth/auth.service';

type ApiState =
  | { status: 'loading' }
  | { status: 'up'; version: string; serverTime: string }
  | { status: 'down' };

/**
 * Inicio: dashboard por defecto del usuario (se crea desde la plantilla HOME la
 * primera vez), invitación al onboarding si aún no sigue hobbies y estado de la API.
 */
@Component({
  selector: 'hc-home',
  imports: [DatePipe, DashboardView, RouterLink, MatButtonModule, MatCardModule, MatIconModule, MatProgressSpinnerModule, TranslocoDirective],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  private readonly apiClient = inject(Api);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly api = signal<ApiState>({ status: 'loading' });
  protected readonly hobbies = signal<FollowedHobbyView[] | null>(null);
  protected readonly dashboard = signal<DashboardModel | null>(null);

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      this.language.current();
      untracked(() => {
        if (!logged) {
          this.hobbies.set(null);
          this.dashboard.set(null);
          return;
        }
        this.apiClient.invoke(listFollowedHobbies).then((h) => this.hobbies.set(h));
        this.apiClient.invoke(getDefaultDashboard).then((d) => this.dashboard.set(d));
      });
    });
    this.apiClient
      .invoke(info)
      .then((res) => this.api.set({ status: 'up', version: res.version, serverTime: res.serverTime }))
      .catch(() => this.api.set({ status: 'down' }));
  }
}
