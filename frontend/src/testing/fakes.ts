import { signal } from '@angular/core';
import { TranslocoService } from '@jsverse/transloco';
import { Api } from '../app/api/api';
import { LanguageService } from '../app/core/i18n/language.service';
import { Dialogs } from '../app/shared/dialogs';

/**
 * Dobles para los tests unitarios de componentes: el cliente de la API responde según la función
 * que se llama (`handlers`), las traducciones devuelven la clave y los diálogos confirman.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export type Handler = (params: any) => unknown;

export class FakeApi {
  readonly calls: { fn: unknown; params: unknown }[] = [];
  constructor(private readonly handlers = new Map<unknown, Handler>()) {}

  on(fn: unknown, handler: Handler): this {
    this.handlers.set(fn, handler);
    return this;
  }

  invoke = async (fn: unknown, params?: unknown): Promise<unknown> => {
    this.calls.push({ fn, params });
    const handler = this.handlers.get(fn);
    if (!handler) throw new Error('Unexpected API call');
    return handler(params);
  };

  callsTo(fn: unknown): unknown[] {
    return this.calls.filter((c) => c.fn === fn).map((c) => c.params);
  }
}

export function commonProviders(api: FakeApi) {
  return [
    { provide: Api, useValue: api },
    { provide: TranslocoService, useValue: { translate: (key: string) => key } },
    { provide: LanguageService, useValue: { current: signal('es') } },
    { provide: Dialogs, useValue: { confirm: async () => true, prompt: async () => '123456' } },
  ];
}
