import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Api } from '../../api/api';
import { refresh } from '../../api/fn/auth-controller/refresh';
import { me } from '../../api/fn/me-controller/me';
import { FakeApi } from '../../../testing/fakes';
import { AppearanceService } from '../theme/appearance.service';
import { LanguageService } from '../i18n/language.service';
import { ThemeService } from '../theme/theme.service';
import { AuthService, sessionHint } from './auth.service';

describe('AuthService session hint', () => {
  let api: FakeApi;
  let auth: AuthService;

  beforeEach(() => {
    localStorage.clear();
    // Sin cookie de refresh: el servidor responde 401
    api = new FakeApi().on(refresh, () => Promise.reject(new HttpErrorResponse({ status: 401 })));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: LanguageService, useValue: { set: () => undefined } },
        { provide: ThemeService, useValue: { set: () => undefined } },
        { provide: AppearanceService, useValue: { apply: () => undefined } },
      ],
    });
    auth = TestBed.inject(AuthService);
  });

  it('tries to restore a session it does not know about, then remembers there is none', async () => {
    await auth.init();
    expect(api.callsTo(refresh).length).toBe(1);
    expect(sessionHint()).toBe('0');
  });

  it('does not call refresh again on the next visit without a session', async () => {
    localStorage.setItem('hc-session', '0');
    await auth.init();
    expect(api.callsTo(refresh).length).toBe(0);
  });

  it('keeps the session when the server cannot be reached', async () => {
    localStorage.setItem('hc-session', '1');
    // Sin token, /me contesta 401 aunque la sesión siga siendo buena
    api.on(me, () => Promise.reject(new HttpErrorResponse({ status: 401 })));
    for (const status of [0, 503, 504]) {
      api.on(refresh, () => Promise.reject(new HttpErrorResponse({ status })));
      await auth.init();
      expect(sessionHint()).toBe('1');
    }
  });

  it('forgets «view as someone» only when the server refuses it', async () => {
    const key = 'hc-impersonation';
    const saved = JSON.stringify({ token: 't', username: 'ana', until: Date.now() + 60_000 });
    for (const [status, kept] of [
      [0, true],
      [401, false],
    ] as const) {
      sessionStorage.setItem(key, saved);
      api.on(me, () => Promise.reject(new HttpErrorResponse({ status })));
      await auth.init();
      expect(sessionStorage.getItem(key) !== null).toBe(kept);
      expect(auth.accessToken()).toBeNull();
    }
    sessionStorage.removeItem(key);
  });

  it('waits for its turn when another tab is renewing the session', async () => {
    let done = () => {};
    const other = new Promise<void>((resolve) => (done = resolve));
    // El navegador de las pruebas no tiene turnos: aquí el de la otra pestaña es `other`
    vi.stubGlobal('navigator', {
      locks: { request: (_: string, run: () => Promise<unknown>) => other.then(run) },
    });
    const renewed = auth.refresh();
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(api.callsTo(refresh).length).toBe(0);
    done();
    await renewed;
    vi.unstubAllGlobals();
    expect(api.callsTo(refresh).length).toBe(1);
  });

  it('always tries after a sign-in with Google (forced)', async () => {
    localStorage.setItem('hc-session', '0');
    await auth.init(true);
    expect(api.callsTo(refresh).length).toBe(1);
  });
});
