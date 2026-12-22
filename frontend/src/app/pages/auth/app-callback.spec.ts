import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Api } from '../../api/api';
import { AuthService } from '../../core/auth/auth.service';
import { AppCallback, appIntent } from './app-callback';

/** Android abrió la app a mitad de la vuelta (ADR-229). */
describe('AppCallback', () => {
  const native = globalThis as { Capacitor?: unknown };
  const router = { navigate: vi.fn(async () => true), navigateByUrl: vi.fn(async () => true) };
  const answers: unknown[] = [];
  const invoke = vi.fn(async () => answers.shift());
  let signedIn = false;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.clearAllMocks();
    answers.length = 0;
    signedIn = false;
    native.Capacitor = { isNativePlatform: () => true };
    TestBed.configureTestingModule({
      providers: [
        { provide: Router, useValue: router },
        { provide: Api, useValue: { invoke } },
        { provide: AuthService, useValue: { init: vi.fn(), isAuthenticated: () => signedIn } },
      ],
    }).overrideComponent(AppCallback, { set: { imports: [], template: '' } });
  });
  afterEach(() => {
    vi.useRealTimers();
    delete native.Capacitor;
  });

  async function open(inputs: Record<string, string>) {
    const fixture = TestBed.createComponent(AppCallback);
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(20_000);
    return fixture.componentInstance as unknown as { error: () => boolean };
  }

  it('espera al servidor y pide el código de la verificación en dos pasos', async () => {
    answers.push({ path: null }, { path: '/auth/app-callback?mfa=t%2B1&returnUrl=%2Ffeed' });
    const page = await open({ state: 's' });
    expect(invoke).toHaveBeenCalledTimes(2);
    expect(router.navigate).toHaveBeenCalledWith(['/login'], {
      queryParams: { mfa: 't+1', returnUrl: '/feed' },
      replaceUrl: true,
    });
    expect(page.error()).toBe(false);
  });

  it('sin verificación, entra', async () => {
    signedIn = true;
    answers.push({ path: '/auth/app-callback?code=c' }, { returnUrl: '/feed' });
    await open({ state: 's' });
    expect(router.navigateByUrl).toHaveBeenCalledWith('/feed');
  });

  it('si no se abre la sesión o no hay respuesta, lo dice', async () => {
    answers.push({ returnUrl: '/' });
    expect((await open({ code: 'c' })).error()).toBe(true);
    expect((await open({ state: 's' })).error()).toBe(true);
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });
});

describe('appIntent', () => {
  const location = {
    host: 'casa.red.ts.net',
    pathname: '/auth/app-callback',
    search: '?code=abc%2B1',
  };

  it('en Android abre esta misma dirección con la app, y solo con ella', () => {
    expect(appIntent(location, 'Mozilla/5.0 (Linux; Android 15) Chrome/140')).toBe(
      'intent://casa.red.ts.net/auth/app-callback?code=abc%2B1#Intent;scheme=https;package=app.hobbycenter;end',
    );
  });

  it('en un ordenador no hay app que abrir', () => {
    expect(appIntent(location, 'Mozilla/5.0 (Windows NT 10.0)')).toBeNull();
  });
});
