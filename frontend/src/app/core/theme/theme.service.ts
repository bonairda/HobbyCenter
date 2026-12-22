import { DOCUMENT, Injectable, inject, signal } from '@angular/core';

export type ThemeMode = 'SYSTEM' | 'LIGHT' | 'DARK';
const STORAGE_KEY = 'hc.theme';

/**
 * Tema claro/oscuro (valores de user_settings.theme). Material 3 usa light-dark(),
 * así que basta con cambiar color-scheme en <html>.
 */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly document = inject(DOCUMENT);
  readonly mode = signal<ThemeMode>('SYSTEM');

  init(): void {
    let stored: string | null = null;
    try {
      stored = localStorage.getItem(STORAGE_KEY);
    } catch {
      stored = null;
    }
    this.set(stored === 'LIGHT' || stored === 'DARK' ? stored : 'SYSTEM');
  }

  set(mode: ThemeMode): void {
    this.mode.set(mode);
    const scheme = mode === 'LIGHT' ? 'light' : mode === 'DARK' ? 'dark' : 'light dark';
    this.document.documentElement.style.colorScheme = scheme;
    // «Oscuro intenso» no se pone por encima de quien ha elegido el claro (appearance.scss)
    this.document.documentElement.classList.toggle('mode-light', mode === 'LIGHT');
    try {
      localStorage.setItem(STORAGE_KEY, mode);
    } catch {
      // almacenamiento no disponible: se ignora
    }
  }

  cycle(): void {
    const next: Record<ThemeMode, ThemeMode> = { SYSTEM: 'LIGHT', LIGHT: 'DARK', DARK: 'SYSTEM' };
    this.set(next[this.mode()]);
  }
}
