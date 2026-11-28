import { Injectable, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { myNavigation } from '../../api/fn/navigation-controller/my-navigation';
import { publicNavigation } from '../../api/fn/navigation-controller/public-navigation';
import { NavigationView } from '../../api/models/navigation-view';
import { AuthService } from '../auth/auth.service';
import { LanguageService } from '../i18n/language.service';

const EMPTY: NavigationView = { main: [], hobbies: [], user: [], admin: [], shop: [] };

/**
 * Menú dinámico (Documentacion/06): lo compone la API según sesión, permisos,
 * entitlements y hobbies activos. Se recarga al cambiar de usuario o de idioma.
 */
@Injectable({ providedIn: 'root' })
export class NavigationService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly language = inject(LanguageService);

  readonly nav = signal<NavigationView>(EMPTY);

  constructor() {
    effect(() => {
      // dependencias: usuario y idioma
      this.auth.me()?.id;
      this.language.current();
      untracked(() => void this.reload());
    });
  }

  async reload(): Promise<void> {
    try {
      const nav = this.auth.isAuthenticated()
        ? await this.api.invoke(myNavigation)
        : await this.api.invoke(publicNavigation);
      this.nav.set(nav);
    } catch {
      this.nav.set(EMPTY);
    }
  }
}
