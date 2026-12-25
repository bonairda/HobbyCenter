import { arriveFromUpdate, leaveForNewVersion } from './arrival-flag';

describe('llegada con la versión nueva (ADR-311)', () => {
  const covered = () => document.documentElement.classList.contains('hc-arriving');
  beforeEach(() => sessionStorage.clear());

  it('se enseña una vez, con la app tapada hasta entonces', async () => {
    leaveForNewVersion();
    const show = vi.fn(async () => expect(covered()).toBe(true));
    await arriveFromUpdate(show);
    await arriveFromUpdate(show);
    expect(show).toHaveBeenCalledTimes(1);
    expect(covered()).toBe(false);
  });

  it('no sale al abrir la app sin más, ni si se tardó mucho en volver', async () => {
    const show = vi.fn(async () => undefined);
    await arriveFromUpdate(show);
    leaveForNewVersion(Date.now() - 60_000);
    await arriveFromUpdate(show);
    expect(show).not.toHaveBeenCalled();
  });

  it('si la animación no carga, la app se ve igual', async () => {
    leaveForNewVersion();
    await arriveFromUpdate(() => Promise.reject(new Error('sin red')));
    expect(covered()).toBe(false);
  });
});
