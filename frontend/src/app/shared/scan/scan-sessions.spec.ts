import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { AuthService } from '../../core/auth/auth.service';
import { ScanSessions } from './scan-sessions';

const magic = { hobby: 'tcg', section: 'MAGIC' };
const pokemon = { hobby: 'tcg', section: 'POKEMON' };

describe('ScanSessions (ADR-357)', () => {
  const logged = signal(true);
  const create = () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [{ provide: AuthService, useValue: { isAuthenticated: logged } }],
    });
    const sessions = TestBed.inject(ScanSessions);
    TestBed.tick();
    return sessions;
  };

  beforeEach(() => {
    localStorage.clear();
    logged.set(true);
  });

  it('las sueltas van juntas, cada juego por su lado y sin sobre', () => {
    const s = create();
    const first = s.take(magic);
    expect(s.take(magic)).toEqual(first);
    expect(first.pack).toBeUndefined();
    expect(s.take(pokemon).id).not.toBe(first.id);
    expect(s.isHere(first.id)).toBe(true);
    expect(s.isHere('otra')).toBe(false);
  });

  it('cada carta va a su sobre; uno vacío no se pasa', () => {
    const s = create();
    s.start(magic);
    s.nextPack();
    const first = s.take(magic);
    expect(first.pack).toBe(1);
    s.nextPack();
    expect(s.take(magic)).toEqual({ ...first, pack: 2 });
    // Otro juego no se mezcla
    expect(s.take(pokemon).id).not.toBe(first.id);
    s.finish();
    expect(s.take(magic).id).not.toBe(first.id);
  });

  it('sigue donde estaba si se cierra la app, pero no al salir de la cuenta', () => {
    const before = create();
    before.start(magic);
    const { id } = before.take(magic);
    const after = create();
    expect(after.take(magic)).toEqual({ id, section: 'MAGIC', pack: 1 });
    expect(after.isHere(id)).toBe(true);
    logged.set(false);
    TestBed.tick();
    expect(after.opening()).toBeNull();
    expect(create().opening()).toBeNull();
  });
});
