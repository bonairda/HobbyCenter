import { AppearanceService } from '../theme/appearance.service';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Api } from '../../api/api';
import { login as loginFn } from '../../api/fn/auth-controller/login';
import { logout as logoutFn } from '../../api/fn/auth-controller/logout';
import { me as meFn } from '../../api/fn/me-controller/me';
import { refresh as refreshFn } from '../../api/fn/auth-controller/refresh';
import { updateMySettings } from '../../api/fn/me-controller/update-my-settings';
import { MeView } from '../../api/models/me-view';
import { TokenResponse } from '../../api/models/token-response';
import { LanguageService } from '../i18n/language.service';
import { Lang } from '../i18n/transloco-loader';
import { ThemeMode, ThemeService } from '../theme/theme.service';

/**
 * Sesión del usuario (Documentacion/05-api-rest.md#identity):
 * - access token (JWT, 15 min) solo en memoria;
 * - refresh token en cookie HttpOnly gestionada por el navegador;
 * - al arrancar se intenta recuperar la sesión con /auth/refresh.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly language = inject(LanguageService);
  private readonly theme = inject(ThemeService);
  private readonly appearance = inject(AppearanceService);

  readonly accessToken = signal<string | null>(null);
  readonly me = signal<MeView | null>(null);
  readonly isAuthenticated = computed(() => this.me() !== null);
  readonly permissions = computed(() => new Set(this.me()?.permissions ?? []));

  private refreshing: Promise<boolean> | null = null;

  /** Recupera la sesión si hay cookie de refresh válida. Nunca lanza. */
  async init(): Promise<void> {
    if (await this.refresh()) {
      await this.loadMe().catch(() => this.clear());
    }
  }

  async login(identifier: string, password: string): Promise<void> {
    const token = await this.api.invoke(loginFn, { body: { identifier, password } });
    this.setSession(token);
    await this.loadMe();
  }

  /** Rota el refresh token. Las llamadas concurrentes comparten la misma petición. */
  refresh(): Promise<boolean> {
    this.refreshing ??= this.api
      .invoke(refreshFn)
      .then((token) => {
        this.setSession(token);
        return true;
      })
      .catch(() => {
        this.clear();
        return false;
      })
      .finally(() => (this.refreshing = null));
    return this.refreshing;
  }

  async loadMe(): Promise<MeView> {
    const me = await this.api.invoke(meFn);
    this.me.set(me);
    this.language.set(me.settings.language as Lang);
    this.theme.set(me.settings.theme as ThemeMode);
    this.appearance.apply(me.settings.appearance);
    return me;
  }

  private readonly logoutHooks: (() => Promise<void>)[] = [];

  /** Tareas a hacer antes de cerrar sesión con la sesión aún válida (p.ej. dar de baja el móvil). */
  onLogout(hook: () => Promise<void>): void {
    this.logoutHooks.push(hook);
  }

  async logout(): Promise<void> {
    for (const hook of this.logoutHooks) {
      await hook().catch(() => undefined);
    }
    try {
      await this.api.invoke(logoutFn);
    } catch {
      // la sesión local se cierra igualmente
    }
    this.clear();
    await this.router.navigateByUrl('/');
  }

  /** La sesión caducó y no se pudo renovar: volver al login conservando la ruta. */
  async sessionExpired(): Promise<void> {
    this.clear();
    await this.router.navigate(['/login'], {
      queryParams: { returnUrl: this.router.url, expired: 1 },
    });
  }

  setSession(token: TokenResponse): void {
    this.accessToken.set(token.accessToken);
  }

  clear(): void {
    this.accessToken.set(null);
    this.me.set(null);
  }

  hasPermission(code: string): boolean {
    return this.permissions().has(code);
  }

  hasFeature(key: string): boolean {
    return this.me()?.entitlements.features[key]?.enabled ?? false;
  }

  /** Guarda idioma/tema en user_settings si hay sesión (si no, solo en el navegador). */
  async savePreferences(changes: { language?: Lang; theme?: ThemeMode }): Promise<void> {
    if (changes.language) this.language.set(changes.language);
    if (changes.theme) this.theme.set(changes.theme);
    const me = this.me();
    if (!me) return;
    const settings = await this.api.invoke(updateMySettings, {
      body: { ...me.settings, ...changes },
    });
    this.me.set({ ...me, settings });
  }
}
