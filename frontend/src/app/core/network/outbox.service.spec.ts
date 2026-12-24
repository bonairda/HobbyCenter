import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoService } from '@jsverse/transloco';
import { of } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthService } from '../auth/auth.service';
import { MyItems } from '../collection/my-items.service';
import { ConnectionService } from './connection.service';
import { canWait, isSavedForLater, outboxInterceptor } from './outbox';
import { enqueue, Outbox } from './outbox.service';

const ID = '01900000-0000-7000-8000-000000000001';
const URL = `/api/v1/me/items/${ID}`;

describe('Outbox', () => {
  const offline = signal(true);
  const me = signal<{ id: string } | null>({ id: 'ana' });
  const reload = vi.fn();
  let http: HttpTestingController;
  let client: HttpClient;

  beforeEach(() => {
    localStorage.clear();
    offline.set(true);
    me.set({ id: 'ana' });
    reload.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([outboxInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { me, impersonating: signal(null) } },
        { provide: ConnectionService, useValue: { offline } },
        { provide: MyItems, useValue: { reload } },
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        { provide: TranslocoService, useValue: { selectTranslate: (k: string) => of(k) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    client = TestBed.inject(HttpClient);
  });

  afterEach(() => localStorage.clear());

  const settle = () => new Promise((r) => setTimeout(r));

  function patch(body: object): Promise<unknown> {
    return new Promise((resolve) => client.patch(URL, body).subscribe({ error: resolve }));
  }

  it('keeps what could not be sent and sends it when the server is back', async () => {
    const first = patch({ quantity: 2 });
    http.expectOne(URL).error(new ProgressEvent('error'));
    expect(isSavedForLater(await first)).toBe(true);
    const second = patch({ inWishlist: true });
    http.expectOne(URL).flush(null, { status: 502, statusText: 'Bad gateway' });
    await second;

    const outbox = TestBed.inject(Outbox);
    expect(outbox.waiting()).toBe(1);
    offline.set(false);
    TestBed.tick();
    const sent = http.expectOne(URL);
    expect(sent.request.body).toEqual({ quantity: 2, inWishlist: true });
    sent.flush({});
    await settle();
    expect(outbox.waiting()).toBe(0);
    expect(localStorage.getItem('hc.outbox')).toBeNull();
    expect(reload).toHaveBeenCalledOnce();
  });

  it('does not keep what the server rejects nor sends the changes of someone else', async () => {
    const rejected = patch({ quantity: 0 });
    http.expectOne(URL).flush(null, { status: 400, statusText: 'Bad request' });
    expect(isSavedForLater(await rejected)).toBe(false);
    const kept = patch({ quantity: 3 });
    http.expectOne(URL).error(new ProgressEvent('error'));
    await kept;

    const outbox = TestBed.inject(Outbox);
    me.set({ id: 'eva' });
    offline.set(false);
    TestBed.tick();
    http.expectNone(URL);
    expect(outbox.waiting()).toBe(0);
    me.set({ id: 'ana' });
    TestBed.tick();
    http.expectOne(URL).flush(null, { status: 422, statusText: 'Unprocessable' });
    await settle();
    expect(outbox.waiting()).toBe(0);
  });

  it('only waits for what can be repeated, and the last change wins', () => {
    expect(canWait('PATCH', URL)).toBe(true);
    expect(canWait('PUT', `${URL}/progress`)).toBe(true);
    expect(canWait('GET', URL)).toBe(false);
    expect(canWait('POST', `${URL}/copies`)).toBe(false);
    expect(canWait('POST', '/api/v1/me/items/bulk')).toBe(false);
    const change = (method: string, body: unknown) => ({ user: 'ana', method, url: URL, body });
    let queue = enqueue([], change('PATCH', { quantity: 2 }));
    queue = enqueue(queue, change('PUT', { inCollection: true }));
    expect(queue).toEqual([change('PUT', { inCollection: true })]);
    queue = enqueue(queue, change('PATCH', { quantity: 5 }));
    expect(queue.map((p) => p.method)).toEqual(['PUT', 'PATCH']);
  });
});
