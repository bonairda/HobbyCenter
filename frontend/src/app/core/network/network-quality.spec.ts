import { TestBed } from '@angular/core/testing';
import { NetworkQuality } from './network-quality';

describe('NetworkQuality', () => {
  beforeEach(() => localStorage.clear());
  afterEach(() => {
    localStorage.clear();
    document.documentElement.classList.remove('saver');
  });

  it('notices a slow network, saves data and recovers', () => {
    const quality = TestBed.inject(NetworkQuality);
    expect(quality.slow()).toBe(false);
    [2000, 1500, 100].forEach((ms) => quality.record(ms));
    expect(quality.slow()).toBe(false);
    quality.record(1800);
    expect(quality.slow()).toBe(true);
    expect(quality.saver()).toBe(true);
    expect(quality.patience()).toBe(0);
    TestBed.tick();
    expect(document.documentElement.classList.contains('saver')).toBe(true);

    for (let i = 0; i < 6; i++) quality.record(80);
    expect(quality.slow()).toBe(false);
    expect(quality.saver()).toBe(false);
  });

  it('obeys what was chosen on this device', () => {
    const quality = TestBed.inject(NetworkQuality);
    quality.setMode('ALWAYS');
    expect(quality.saver()).toBe(true);
    quality.setMode('NEVER');
    for (let i = 0; i < 6; i++) quality.record(3000);
    expect(quality.saver()).toBe(false);
    expect(localStorage.getItem('hc.saver')).toBe('NEVER');
  });
});
