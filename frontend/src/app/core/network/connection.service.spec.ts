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
    connection.answered();
    up = false;
    const asked = connection.check();
    await vi.advanceTimersByTimeAsync(0);
    expect(connection.offline()).toBe(false);
    await vi.advanceTimersByTimeAsync(1_500);
    await asked;
    expect(connection.offline()).toBe(true);
    expect(connection.reason()).toBe('UNKNOWN');
    up = true;
    await vi.advanceTimersByTimeAsync(10_000);
    expect(connection.offline()).toBe(false);
  });

  it('says whether it is the server or the network', async () => {
    const connection = TestBed.inject(ConnectionService);
    const ask = async () => {
      const asked = connection.check();
      await vi.advanceTimersByTimeAsync(1_500);
      await asked;
      return connection.reason();
    };
    vi.mocked(fetch).mockResolvedValue(new Response('', { status: 502 }));
    expect(await ask()).toBe('SERVER');
    vi.mocked(fetch).mockRejectedValue(new TypeError('Failed to fetch'));
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false);
    expect(await ask()).toBe('NETWORK');
  });

  it('loads the page again if it was opening when the connection was lost', async () => {
    const connection = TestBed.inject(ConnectionService);
    const restart = vi
      .spyOn(connection as unknown as { restart: () => void }, 'restart')
      .mockImplementation(() => undefined);
    connection.answered();
    connection.missed();
    up = false;
    const asked = connection.check();
    await vi.advanceTimersByTimeAsync(1_500);
    await asked;
    up = true;
    await vi.advanceTimersByTimeAsync(10_000);
    expect(restart).toHaveBeenCalledOnce();
  });
});
