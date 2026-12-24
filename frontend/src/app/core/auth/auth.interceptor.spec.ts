import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { firstValueFrom } from 'rxjs';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

class FakeAuth {
  token: string | null = 'old';
  refreshResult = true;
  expired = false;
  /** El servidor rechaza la renovación, o no se llega a él. */
  denied = true;
  accessToken = () => this.token;
  viewAsUser = () => false;
  isAuthenticated = () => this.refreshResult || !this.denied;
  refresh = async () => {
    if (this.refreshResult) this.token = 'new';
    return this.refreshResult;
  };
  sessionExpired = async () => {
    this.expired = true;
  };
  mfa: boolean[] = [];
  mfaRequired = async (enrolled: boolean) => {
    this.mfa.push(enrolled);
  };
}

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let auth: FakeAuth;

  beforeEach(() => {
    auth = new FakeAuth();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: auth },
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  it('adds the bearer token to API calls but not to auth endpoints', () => {
    http.get('/api/v1/me').subscribe();
    expect(backend.expectOne('/api/v1/me').request.headers.get('Authorization')).toBe('Bearer old');
    http.post('/api/v1/auth/login', {}).subscribe();
    expect(backend.expectOne('/api/v1/auth/login').request.headers.has('Authorization')).toBe(
      false,
    );
  });

  it('refreshes once on 401 and retries with the new token', async () => {
    const result = firstValueFrom(http.get<{ ok: boolean }>('/api/v1/me'));
    backend.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    await Promise.resolve();
    await Promise.resolve();
    const retry = backend.expectOne('/api/v1/me');
    expect(retry.request.headers.get('Authorization')).toBe('Bearer new');
    retry.flush({ ok: true });
    expect(await result).toEqual({ ok: true });
  });

  it('expires the session when the refresh fails', async () => {
    auth.refreshResult = false;
    const result = firstValueFrom(http.get('/api/v1/me')).catch((e) => e);
    backend.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    const error = await result;
    expect(error.status).toBe(401);
    expect(auth.expired).toBe(true);
  });

  it('keeps the session when the server cannot be reached to refresh it', async () => {
    auth.refreshResult = false;
    auth.denied = false;
    const result = firstValueFrom(http.get('/api/v1/me')).catch((e) => e);
    backend.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    const error = await result;
    expect(error.status).toBe(401);
    expect(auth.expired).toBe(false);
  });

  it('sends people to set up or re-enter two-step verification on 403 mfa-required', async () => {
    const result = firstValueFrom(http.get('/api/v1/admin/users')).catch((e) => e);
    backend
      .expectOne('/api/v1/admin/users')
      .flush(
        { type: 'https://hobbycenter.app/problems/mfa-required', enrolled: false },
        { status: 403, statusText: 'Forbidden' },
      );
    expect((await result).status).toBe(403);
    expect(auth.mfa).toEqual([false]);
  });

  it('leaves other 403 errors alone', async () => {
    const result = firstValueFrom(http.get('/api/v1/admin/users')).catch((e) => e);
    backend
      .expectOne('/api/v1/admin/users')
      .flush(
        { type: 'https://hobbycenter.app/problems/forbidden' },
        { status: 403, statusText: 'Forbidden' },
      );
    await result;
    expect(auth.mfa).toEqual([]);
  });
});
