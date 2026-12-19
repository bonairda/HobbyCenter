import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Translation, TranslocoLoader } from '@jsverse/transloco';

/** Carga las traducciones de la UI desde public/i18n/{lang}.json (ADR-016). */
@Injectable({ providedIn: 'root' })
export class TranslocoHttpLoader implements TranslocoLoader {
  private readonly http = inject(HttpClient);

  getTranslation(lang: string) {
    // Siempre los de esta versión: con los guardados de otra, lo nuevo saldría sin traducir (ADR-184)
    return this.http.get<Translation>(`/i18n/${lang}.json`, { cache: 'no-cache' });
  }
}

export const AVAILABLE_LANGS = ['es', 'en'] as const;
export type Lang = (typeof AVAILABLE_LANGS)[number];
export const DEFAULT_LANG: Lang = 'es';
