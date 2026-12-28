import { endImpersonation as endImpersonationFn } from '../../api/fn/admin-people-controller/end-impersonation';
import { AppearanceService } from '../theme/appearance.service';
import { Injectable, computed, effect, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Api } from '../../api/api';
import { login as loginFn } from '../../api/fn/auth-controller/login';
import { completeMfaLogin } from '../../api/fn/auth-controller/complete-mfa-login';
import { completeTrustedLogin } from '../../api/fn/auth-controller/complete-trusted-login';
import { HttpErrorResponse } from '@angular/common/http';
import { logout as logoutFn } from '../../api/fn/auth-controller/logout';
import { me as meFn } from '../../api/fn/me-controller/me';
import { refresh as refreshFn } from '../../api/fn/auth-controller/refresh';
import { updateMySettings } from '../../api/fn/me-controller/update-my-settings';
import { MeView } from '../../api/models/me-view';
import { TokenResponse } from '../../api/models/token-response';
import { LanguageService } from '../i18n/language.service';
import { Lang } from '../i18n/transloco-loader';
import { ThemeMode, ThemeService } from '../theme/theme.service';
import { NetworkQuality } from '../network/network-quality';
import { forgetDrafts } from '../network/drafts';
import { readSaved, savedFor, savedOwner, writeSaved } from '../network/saved-copies';

/** La cuenta de la última vez, para abrir sin esperar a la sesión. */
const SAVED_ME = 'me';

const VIEW_AS_USER = 'hc.view-as-user';

function readViewAsUser(): boolean {
  try {
    return localStorage.getItem(VIEW_AS_USER) === '1';
  } catch {
    return false;
  }
}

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
  private readonly quality = inject(NetworkQuality);

  readonly accessToken = signal<string | null>(null);
  /** «Ver como esta persona» (ADR-089): a quién se ve y hasta cuándo (ms). */
  readonly impersonating = signal<{ username: string; until: number } | null>(null);
  /** Volver a leerla sin que haya cambiado no recarga nada. */
  readonly me = signal<MeView | null>(null, {
    equal: (a, b) => a === b || JSON.stringify(a) === JSON.stringify(b),
  });
  readonly isAuthenticated = computed(() => this.me() !== null);
  /** «Ver como usuario» (ADR-292): el equipo ve la web como una persona cualquiera. */
  readonly viewAsUser = signal(readViewAsUser());
  /** Es del equipo, aunque ahora la esté viendo como usuario. */
  readonly staff = computed(() => !!this.me()?.permissions.includes('admin.access'));
  readonly permissions = computed(
    () => new Set(this.viewAsUser() ? [] : (this.me()?.permissions ?? [])),
  );

  private refreshing: Promise<boolean> | null = null;

  constructor() {
    // También al cambiar los ajustes: con mala red se entra con esta copia, y vieja los desharía
    effect(() => {
      const me = this.me();
      if (me && savedOwner() === me.id) void writeSaved(SAVED_ME, JSON.stringify(me));
    });
  }

  /**
   * Recupera la sesión si hay cookie de refresh válida. Nunca lanza. {@code force}: intentarlo
   * aunque este navegador no recuerde una sesión (vuelta del login con Google, que deja la cookie).
   */
  async init(force = false): Promise<void> {
    // Una suplantación en curso sigue tras recargar la página, hasta que caduca
    const imp = readImpersonation();
    if (imp) {
      this.accessToken.set(imp.token);
      this.impersonating.set({ username: imp.username, until: imp.until });
      try {
        await this.loadMe();
        return;
      } catch (e) {
        // Solo se olvida si el servidor la rechaza: con un corte de red sigue al volver a cargar
        if (denied(e)) this.dropImpersonation();
        else this.impersonating.set(null);
        this.accessToken.set(null);
      }
    }
    // Sin sesión conocida en este navegador no se pide /auth/refresh: evita un 401 en cada visita anónima
    if (!force && sessionHint() === '0') return;
    let done = false;
    const session = this.restore().finally(() => (done = true));
    const saved = force || sessionHint() !== '1' ? null : await readSaved(SAVED_ME);
    if (!saved) return session;
    // Con mala red se entra ya con la cuenta de la última vez (ADR-282); los datos siguen
    // necesitando la sesión, y si el servidor la rechaza se vuelve a pedir entrar
    await Promise.race([session, new Promise((r) => setTimeout(r, this.quality.patience()))]);
    if (done) return;
    this.useMe(JSON.parse(saved) as MeView);
    void session.then(() => {
      if (!this.me()) void this.sessionExpired();
    });
  }

  /** La renovación de la sesión en marcha, si la hay. */
  renewing(): Promise<boolean> | null {
    return this.refreshing;
  }

  private async restore(): Promise<void> {
    const renewed = await this.refresh();
    if (renewed) {
      await this.loadMe().catch((e) => this.clearIfDenied(e));
    } else if (sessionHint() !== '0') {
      // Sin renovar pero sin que la rechacen: no se llega al servidor. La copia guardada por el
      // service worker deja ver la colección (solo lectura). Si no la hay, o contesta que falta el
      // token, la sesión sigue igualmente para la próxima vez
      await this.loadMe().catch(() => undefined);
    }
  }

  /**
   * Inicia sesión. Con la verificación en dos pasos activada (ADR-093) no abre sesión: devuelve el
   * token del reto para {@link completeMfa}.
   */
  async login(identifier: string, password: string): Promise<{ mfaToken: string } | null> {
    try {
      const token = await this.api.invoke(loginFn, { body: { identifier, password } });
      this.setSession(token);
    } catch (e) {
      const mfaToken = mfaStepToken(e);
      if (mfaToken) return { mfaToken };
      throw e;
    }
    await this.loadMe();
    return null;
  }

  /**
   * Al volver de Google: entra sin código si este dispositivo está recordado (ADR-258). Si no lo
   * está, false y el reto sigue valiendo. Con contraseña, ya lo mira el servidor.
   */
  async completeTrusted(mfaToken: string): Promise<boolean> {
    try {
      this.setSession(await this.api.invoke(completeTrustedLogin, { body: { mfaToken } }));
    } catch {
      return false;
    }
    await this.loadMe();
    return true;
  }

  /**
   * Segundo paso del inicio de sesión: un código de la app o de recuperación. Con {@code remember},
   * este dispositivo no lo vuelve a pedir en 30 días.
   */
  async completeMfa(mfaToken: string, code: string, remember = false): Promise<void> {
    const token = await this.api.invoke(completeMfaLogin, { body: { mfaToken, code, remember } });
    this.setSession(token);
    await this.loadMe();
  }

  private mfaRedirecting = false;

  /**
   * Una sección (panel o tienda) exige la verificación en dos pasos: si la persona aún no la
   * tiene, va a activarla; si la tiene, a iniciar sesión otra vez con su código.
   */
  async mfaRequired(enrolled: boolean): Promise<void> {
    if (this.mfaRedirecting) return;
    this.mfaRedirecting = true;
    const returnUrl = this.router.url;
    try {
      if (enrolled) {
        await this.logoutQuietly();
        await this.router.navigate(['/login'], { queryParams: { returnUrl, reauth: 1 } });
      } else {
        await this.router.navigate(['/settings/security'], {
          queryParams: { required: 1, returnUrl },
        });
      }
    } finally {
      this.mfaRedirecting = false;
    }
  }

  private async logoutQuietly(): Promise<void> {
    await this.api.invoke(logoutFn).catch(() => undefined);
    this.clear();
  }

  /**
   * Rota el refresh token. Las llamadas concurrentes comparten la misma petición. La sesión solo se
   * da por cerrada si el servidor la rechaza, no si no se llega a él (ADR-145).
   */
  refresh(): Promise<boolean> {
    // El token de «ver como» no se renueva: al caducar, se vuelve a la sesión propia
    if (this.impersonating()) this.dropImpersonation();
    this.refreshing ??= oneTabAtATime(() => this.api.invoke(refreshFn))
      .then((token) => {
        this.setSession(token);
        return true;
      })
      .catch((e) => {
        this.clearIfDenied(e);
        return false;
      })
      .finally(() => (this.refreshing = null));
    return this.refreshing;
  }

  async loadMe(): Promise<MeView> {
    const me = await this.api.invoke(meFn);
    this.useMe(me);
    return me;
  }

  private useMe(me: MeView): void {
    // Entrando como otra persona no se guarda nada suyo en este dispositivo
    savedFor(this.impersonating() ? null : me.id);
    // La misma cuenta otra vez no vuelve a poner el aspecto: se habría podido cambiar mientras
    if (JSON.stringify(me) === JSON.stringify(this.me())) return;
    this.me.set(me);
    this.language.set(me.settings.language as Lang);
    this.theme.set(me.settings.theme as ThemeMode);
    this.appearance.apply(me.settings.appearance);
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
    await clearOfflineCopy();
    await this.router.navigateByUrl('/login');
  }

  /** La sesión caducó y no se pudo renovar: volver al login conservando la ruta. */
  async sessionExpired(): Promise<void> {
    this.clear();
    await this.router.navigate(['/login'], {
      queryParams: { returnUrl: this.router.url, expired: 1 },
    });
  }

  /** Empieza a ver HobbyCenter como otra persona (solo lectura, 30 min). */
  async startImpersonation(
    token: string,
    username: string,
    expiresInSeconds: number,
  ): Promise<void> {
    const until = Date.now() + expiresInSeconds * 1000;
    try {
      sessionStorage.setItem(IMPERSONATION_KEY, JSON.stringify({ token, username, until }));
    } catch {
      // sin almacenamiento: dura hasta recargar
    }
    this.accessToken.set(token);
    this.impersonating.set({ username, until });
    await this.loadMe();
  }

  /** Termina «ver como» y vuelve a la sesión propia (la cookie de refresh no se tocó). */
  async endImpersonation(): Promise<void> {
    await this.api.invoke(endImpersonationFn).catch(() => undefined);
    this.dropImpersonation();
    if (await this.refresh()) {
      await this.loadMe().catch(() => this.clear());
    }
  }

  private dropImpersonation(): void {
    try {
      sessionStorage.removeItem(IMPERSONATION_KEY);
    } catch {
      // nada que borrar
    }
    this.impersonating.set(null);
  }

  setSession(token: TokenResponse): void {
    this.accessToken.set(token.accessToken);
    setSessionHint('1');
  }

  private clearIfDenied(e: unknown): void {
    if (denied(e)) this.clear();
  }

  clear(): void {
    this.accessToken.set(null);
    this.me.set(null);
    setSessionHint('0');
    savedFor(null);
    void writeSaved(SAVED_ME, null);
  }

  hasPermission(code: string): boolean {
    return this.permissions().has(code);
  }

  /** Se recarga entera: lo ya leído venía con los permisos de antes. */
  setViewAsUser(on: boolean): void {
    try {
      if (on) localStorage.setItem(VIEW_AS_USER, '1');
      else localStorage.removeItem(VIEW_AS_USER);
    } catch {
      // Sin almacenamiento no se puede recordar
      return;
    }
    if (location.pathname.startsWith('/admin')) location.assign('/');
    else location.reload();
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

/** El servidor ha contestado que no: ni un corte, ni un reinicio, ni demasiadas peticiones. */
function denied(e: unknown): boolean {
  return e instanceof HttpErrorResponse && [400, 401, 403].includes(e.status);
}

const IMPERSONATION_KEY = 'hc-impersonation';

/**
 * Marca de si este navegador tiene una sesión abierta: '1' tras iniciar sesión, '0' al cerrarla o si
 * la renovación falla. Sin marca (sesiones de antes de existir), se intenta renovar igual.
 */
const SESSION_HINT_KEY = 'hc-session';

export function sessionHint(): string | null {
  try {
    return localStorage.getItem(SESSION_HINT_KEY);
  } catch {
    return null;
  }
}

function setSessionHint(value: '0' | '1'): void {
  try {
    localStorage.setItem(SESSION_HINT_KEY, value);
  } catch {
    // sin almacenamiento: se intentará renovar en cada carga, como antes
  }
}

function readImpersonation(): { token: string; username: string; until: number } | null {
  try {
    const raw = sessionStorage.getItem(IMPERSONATION_KEY);
    if (!raw) return null;
    const v = JSON.parse(raw) as { token: string; username: string; until: number };
    return v.until > Date.now() ? v : null;
  } catch {
    return null;
  }
}

/** Token del reto si el error es el 401 {@code mfa-step} del inicio de sesión. */
export function mfaStepToken(e: unknown): string | null {
  if (!(e instanceof HttpErrorResponse) || e.status !== 401) return null;
  const body = e.error as { type?: string; mfaToken?: string } | null;
  return body?.type?.endsWith('/mfa-step') && body.mfaToken ? body.mfaToken : null;
}

/**
 * Borra los borradores y la copia de la colección que guarda el service worker para verla sin conexión: al cerrar
 * sesión no deben quedar datos de la cuenta en el dispositivo.
 */
export async function clearOfflineCopy(): Promise<void> {
  forgetDrafts();
  if (typeof caches === 'undefined') return;
  try {
    const keys = await caches.keys();
    await Promise.all(
      keys.filter((k) => k.includes(':my-collection:')).map((k) => caches.delete(k)),
    );
  } catch {
    // sin acceso a las cachés: nada que borrar
  }
}

/**
 * Las pestañas comparten la cookie y cada renovación la cambia: si dos la usan a la vez, la segunda
 * parece un robo y el servidor cierra la sesión entera. Por turnos, cada una usa la nueva (ADR-212).
 */
function oneTabAtATime<T>(request: () => Promise<T>): Promise<T> {
  return navigator.locks ? navigator.locks.request('hc-refresh', request) : request();
}
