import { DOCUMENT, Injectable, inject, signal } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import localeEs from '@angular/common/locales/es';
import { TranslocoService } from '@jsverse/transloco';
import { AVAILABLE_LANGS, DEFAULT_LANG, Lang } from './transloco-loader';

const STORAGE_KEY = 'hc.lang';

// Datos de formato (fechas, números) para los idiomas distintos de en-US.
registerLocaleData(localeEs);

/**
 * Idioma activo de la UI. En Fase 2 se sincronizará con user_settings.language;
 * hasta entonces se guarda en localStorage (preferencia del navegador).
 */
@Injectable({ providedIn: 'root' })
export class LanguageService {
  private readonly transloco = inject(TranslocoService);
  private readonly document = inject(DOCUMENT);

  readonly current = signal<Lang>(DEFAULT_LANG);
  readonly available = AVAILABLE_LANGS;

  init(): void {
    this.set(this.detect());
  }

  set(lang: Lang): void {
    this.current.set(lang);
    this.transloco.setActiveLang(lang);
    this.document.documentElement.lang = lang;
    try {
      localStorage.setItem(STORAGE_KEY, lang);
    } catch {
      // almacenamiento no disponible: se ignora
    }
  }

  private detect(): Lang {
    let stored: string | null = null;
    try {
      stored = localStorage.getItem(STORAGE_KEY);
    } catch {
      stored = null;
    }
    const candidate = stored ?? navigator.language?.slice(0, 2);
    return (AVAILABLE_LANGS as readonly string[]).includes(candidate ?? '')
      ? (candidate as Lang)
      : DEFAULT_LANG;
  }
}
