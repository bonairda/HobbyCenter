import { Component, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { DatePipe } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { info, listFollowedHobbies } from '../../api/functions';
import { FollowedHobbyView } from '../../api/models/followed-hobby-view';
import { LanguageService } from '../../core/i18n/language.service';
import { AuthService } from '../../core/auth/auth.service';

type ApiState =
  | { status: 'loading' }
  | { status: 'up'; version: string; serverTime: string }
  | { status: 'down' };

/**
 * Inicio: hobbies que sigo con accesos a catálogo y colección (o invitación al
 * onboarding) y estado de la API. El dashboard llega en la Fase 6.
 */
@Component({
  selector: 'hc-home',
  imports: [DatePipe, RouterLink, MatButtonModule, MatCardModule, MatIconModule, MatProgressSpinnerModule, TranslocoDirective],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  private readonly apiClient = inject(Api);
  protected readonly language = inject(LanguageService);
  protected readonly auth = inject(AuthService);
  protected readonly api = signal<ApiState>({ status: 'loading' });
  protected readonly hobbies = signal<FollowedHobbyView[] | null>(null);

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      this.language.current();
      untracked(() => {
        if (!logged) {
          this.hobbies.set(null);
          return;
        }
        this.apiClient.invoke(listFollowedHobbies).then((h) => this.hobbies.set(h));
      });
    });
    this.apiClient
      .invoke(info)
      .then((res) => this.api.set({ status: 'up', version: res.version, serverTime: res.serverTime }))
      .catch(() => this.api.set({ status: 'down' }));
  }
}
