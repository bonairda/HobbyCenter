import { DOCUMENT, Injectable, inject } from '@angular/core';
import { AppearanceView } from '../../api/models/appearance-view';

const STORAGE_KEY = 'hc.appearance';

export const ACCENTS = [
  'AZURE',
  'VIOLET',
  'ROSE',
  'GREEN',
  'ORANGE',
  'CYAN',
  'MAGENTA',
  'RED',
  'YELLOW',
] as const;
export const CORNERS = ['SOFT', 'ROUNDED', 'EXTRA'] as const;
export const DENSITIES = ['COMFORTABLE', 'COMPACT'] as const;

/** Color de muestra de cada acento (para los selectores). */
export const ACCENT_SWATCH: Record<string, string> = {
  AZURE: '#0061a4',
  VIOLET: '#6750a4',
  ROSE: '#a8305d',
  GREEN: '#2e6c00',
  ORANGE: '#9a4600',
  CYAN: '#006a6a',
  MAGENTA: '#9a25ae',
  RED: '#bb1614',
  YELLOW: '#6d5e00',
};

const DEFAULT: AppearanceView = { accent: 'AZURE', corners: 'ROUNDED', density: 'COMFORTABLE' };

/**
 * Apariencia personal (color principal, esquinas y densidad): clases en {@code <html>} que
 * cambian las variables de Material 3 ({@code accent-*}, {@code corners-*}, {@code density-*}).
 * Se guarda en las preferencias del usuario y, para arrancar sin parpadeo, en este navegador.
 */
@Injectable({ providedIn: 'root' })
export class AppearanceService {
  private readonly document = inject(DOCUMENT);

  init(): void {
    let stored: AppearanceView | null = null;
    try {
      stored = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? 'null') as AppearanceView | null;
    } catch {
      stored = null;
    }
    this.apply(stored ?? DEFAULT);
  }

  apply(appearance: AppearanceView | null | undefined): void {
    const a = { ...DEFAULT, ...(appearance ?? {}) };
    const root = this.document.documentElement;
    for (const cls of [...root.classList]) {
      if (cls.startsWith('accent-') || cls.startsWith('corners-') || cls.startsWith('density-')) {
        root.classList.remove(cls);
      }
    }
    root.classList.add(
      `accent-${a.accent.toLowerCase()}`,
      `corners-${a.corners.toLowerCase()}`,
      `density-${a.density.toLowerCase()}`,
    );
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(a));
    } catch {
      // Sin almacenamiento: se aplica igual
    }
  }
}
