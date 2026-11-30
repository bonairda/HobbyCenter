import { TestBed } from '@angular/core/testing';
import { AppearanceService, DEFAULT_APPEARANCE, normalize } from './appearance.service';

describe('AppearanceService', () => {
  beforeEach(() => localStorage.removeItem('hc.appearance'));

  it('fills an old or partial appearance with the defaults', () => {
    const a = normalize({ accent: 'ROSE', theme: 'NEON', cardFields: ['PRICE', 'RATING', 'X'] });
    expect(a.accent).toBe('ROSE');
    expect(a.theme).toBe('VIVID');
    expect(a.cardFields).toEqual(['RATING', 'PRICE']);
    expect(normalize(null)).toEqual(DEFAULT_APPEARANCE);
  });

  it('puts one class per option on <html>, replacing the previous ones', () => {
    const service = TestBed.inject(AppearanceService);
    const root = document.documentElement;
    service.apply({ theme: 'RETRO', buttons: 'ICON', cardFields: ['RATING'], listView: 'COMPACT' });
    expect(root.classList).toContain('theme-retro');
    expect(root.classList).toContain('buttons-icon');
    expect(root.classList).toContain('list-compact');
    expect(root.classList).toContain('cards-no-price');
    expect(root.classList).not.toContain('cards-no-rating');

    service.apply(DEFAULT_APPEARANCE);
    expect(root.classList).toContain('theme-vivid');
    expect(root.classList).toContain('buttons-icon-text');
    expect([...root.classList].some((c) => c.startsWith('cards-no-'))).toBe(false);
    expect(root.classList).not.toContain('theme-retro');
    expect(JSON.parse(localStorage.getItem('hc.appearance')!).theme).toBe('VIVID');
  });

  it('uses the person’s own hobby colour when there is one', () => {
    const service = TestBed.inject(AppearanceService);
    service.apply({ hobbyColors: { gaming: '#ff8800' } });
    expect(service.hobbyColor('gaming', '#3f51b5')).toBe('#ff8800');
    expect(service.hobbyColor('lego', '#f9a825')).toBe('#f9a825');
    expect(service.hobbyColor(null, null)).toBeNull();
  });
});
