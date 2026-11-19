import { TestBed } from '@angular/core/testing';
import { ThemeService } from './theme.service';

describe('ThemeService', () => {
  it('cycles SYSTEM → LIGHT → DARK → SYSTEM and applies color-scheme', () => {
    const service = TestBed.inject(ThemeService);
    service.set('SYSTEM');
    service.cycle();
    expect(service.mode()).toBe('LIGHT');
    expect(document.documentElement.style.colorScheme).toBe('light');
    service.cycle();
    expect(service.mode()).toBe('DARK');
    expect(document.documentElement.style.colorScheme).toBe('dark');
    service.cycle();
    expect(service.mode()).toBe('SYSTEM');
  });
});
