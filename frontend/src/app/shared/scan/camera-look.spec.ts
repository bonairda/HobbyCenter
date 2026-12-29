import { TestBed } from '@angular/core/testing';
import { CameraLook, WIDTHS } from './camera-look';

describe('CameraLook (ADR-371)', () => {
  beforeEach(() => localStorage.removeItem('hc.camera.look'));

  it('recuerda en este dispositivo cómo se quiere ver', () => {
    const look = TestBed.inject(CameraLook);
    look.turn();
    look.flip();
    look.ask(1080);
    look.resize(1);
    TestBed.resetTestingModule();
    const later = TestBed.inject(CameraLook);
    expect([later.turns(), later.mirror(), later.lines(), later.width()]).toEqual([
      1,
      true,
      1080,
      WIDTHS[2],
    ]);
  });

  it('girar cuatro veces la deja como estaba, y el tamaño no se sale', () => {
    const look = TestBed.inject(CameraLook);
    for (let i = 0; i < 4; i++) look.turn();
    for (let i = 0; i < 9; i++) look.resize(-1);
    expect(look.turns()).toBe(0);
    expect(look.smallest()).toBe(true);
  });

  it('algo raro guardado no la rompe', () => {
    localStorage.setItem('hc.camera.look', '{"size":77,"turns":9,"zoom":40,"lines":5000}');
    const look = TestBed.inject(CameraLook);
    expect([look.width(), look.turns(), look.zoom(), look.lines()]).toEqual([300, 0, 1, 0]);
  });
});
