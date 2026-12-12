import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Api } from '../../api/api';
import { refresh } from '../../api/fn/auth-controller/refresh';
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
    api = new FakeApi().on(refresh, () => Promise.reject(new Error('401')));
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

  it('always tries after a sign-in with Google (forced)', async () => {
    localStorage.setItem('hc-session', '0');
    await auth.init(true);
    expect(api.callsTo(refresh).length).toBe(1);
  });
});
