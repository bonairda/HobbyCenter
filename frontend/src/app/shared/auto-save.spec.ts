import {
  EnvironmentInjector,
  createEnvironmentInjector,
  runInInjectionContext,
} from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { autoSave } from './auto-save';

describe('autoSave', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  function start(save: () => Promise<unknown>) {
    const scope = createEnvironmentInjector([], TestBed.inject(EnvironmentInjector));
    return { scope, changed: runInInjectionContext(scope, () => autoSave(save)) };
  }

  it('guarda una vez aunque se toquen varias cosas seguidas', async () => {
    const save = vi.fn().mockResolvedValue(undefined);
    const { changed } = start(save);
    changed();
    await vi.advanceTimersByTimeAsync(300);
    changed();
    await vi.advanceTimersByTimeAsync(400);
    expect(save).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(200);
    expect(save).toHaveBeenCalledTimes(1);
  });

  it('al salir antes de tiempo guarda lo pendiente, y sin cambios no guarda nada', async () => {
    const save = vi.fn().mockResolvedValue(undefined);
    const first = start(save);
    first.scope.destroy();
    await vi.advanceTimersByTimeAsync(1000);
    expect(save).not.toHaveBeenCalled();
    const second = start(save);
    second.changed();
    second.scope.destroy();
    await vi.advanceTimersByTimeAsync(0);
    expect(save).toHaveBeenCalledTimes(1);
  });

  it('un fallo no impide guardar el cambio siguiente', async () => {
    const save = vi.fn().mockRejectedValueOnce(new Error('red')).mockResolvedValue(undefined);
    const { changed } = start(save);
    changed();
    await vi.advanceTimersByTimeAsync(600);
    changed();
    await vi.advanceTimersByTimeAsync(600);
    expect(save).toHaveBeenCalledTimes(2);
  });
});
