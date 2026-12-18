import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ConnectionService } from './connection.service';

describe('ConnectionService', () => {
  let up: boolean;

  beforeEach(() => {
    up = true;
    vi.useFakeTimers();
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        if (!up) throw new TypeError('Failed to fetch');
        return new Response('{}');
      }),
    );
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('is online when the server answers, even if the device says there is no network', async () => {
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false);
    const connection = TestBed.inject(ConnectionService);
    await vi.advanceTimersByTimeAsync(0);
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(connection.offline()).toBe(false);
  });

  it('goes offline when the server does not answer and comes back by itself', async () => {
    const connection = TestBed.inject(ConnectionService);
    up = false;
    await connection.check();
    expect(connection.offline()).toBe(true);
    up = true;
    await vi.advanceTimersByTimeAsync(10_000);
    expect(connection.offline()).toBe(false);
  });
});
