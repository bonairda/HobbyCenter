import {
  HttpContext,
  HttpContextToken,
  HttpErrorResponse,
  HttpInterceptorFn,
} from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Api, ApiFnOptional, ApiFnRequired } from '../../api/api';
import { LanguageService } from '../i18n/language.service';
import { NetworkQuality } from './network-quality';

/** «:my-collection:» hace que se borre al cerrar sesión, como la del service worker. */
const STORE = 'hc-saved:my-collection:1';
const MAX = 300;

let owner = '';

/** De quién es lo que se guarda: cada persona tiene lo suyo. Sin nadie, no se guarda nada. */
export function savedFor(user: string | null): void {
  owner = user ?? '';
}

/** De quién es la sesión; null si no hay o se está viendo como otra persona. */
export const savedOwner = (): string | null => owner || null;

const address = (key: string) => '/__saved/' + encodeURIComponent(key);

export async function readSaved(key: string): Promise<string | null> {
  if (typeof caches === 'undefined') return null;
  try {
    const found = await (await caches.open(STORE)).match(address(key));
    return found ? await found.text() : null;
  } catch {
    return null;
  }
}

export async function writeSaved(key: string, text: string | null): Promise<void> {
  if (typeof caches === 'undefined') return;
  try {
    const store = await caches.open(STORE);
    if (text === null) {
      await store.delete(address(key));
      return;
    }
    await store.put(address(key), new Response(text));
    if (Math.random() < 0.05) {
      const all = await store.keys();
      await Promise.all(all.slice(0, Math.max(0, all.length - MAX)).map((k) => store.delete(k)));
    }
  } catch {
    // Sin sitio en el dispositivo: se sigue sin copia
  }
}

/** Contesta el servidor o nadie: con mala red el service worker daría a los 6 s lo que ya se ve. */
const FROM_SERVER = new HttpContextToken<boolean>(() => false);

export const fromServerInterceptor: HttpInterceptorFn = (req, next) =>
  next(req.context.get(FROM_SERVER) ? req.clone({ setHeaders: { 'ngsw-bypass': 'true' } }) : req);

/**
 * Enseña lo de la última vez mientras contesta el servidor (ADR-282). Con buena red no se nota: solo
 * se usa si tarda. Sin conexión, es lo que se ve.
 */
@Injectable({ providedIn: 'root' })
export class SavedCopies {
  private readonly api = inject(Api);
  private readonly quality = inject(NetworkQuality);
  private readonly language = inject(LanguageService);

  /**
   * Llama a {@code show} una vez o dos: con lo guardado y, si ha cambiado, con lo de ahora. Acaba en
   * cuanto hay algo que ver; solo falla si no hay nada.
   */
  load<P, T>(
    fn: ApiFnRequired<P, T> | ApiFnOptional<P, T>,
    params: P,
    show: (value: T) => void,
  ): Promise<void> {
    const mine = owner;
    const path = mine && (fn as { PATH?: string }).PATH;
    const key = [mine, this.language.current(), path, JSON.stringify(params)].join(' ');
    const saved = path ? readSaved(key) : Promise.resolve(null);
    let seen: string | null = null;
    let settled = false;
    return new Promise<void>((resolve, reject) => {
      const useSaved = (text: string) => {
        seen = text;
        show(JSON.parse(text) as T);
        resolve();
      };
      this.api
        .invoke(fn as ApiFnRequired<P, T>, params, new HttpContext().set(FROM_SERVER, true))
        .then(
          (value) => {
            settled = true;
            const text = JSON.stringify(value) ?? 'null';
            if (text !== seen) show(value);
            resolve();
            // Si se ha cerrado la sesión mientras llegaba, ya no se guarda
            if (path && mine === owner) void writeSaved(key, text);
          },
          async (e: unknown) => {
            settled = true;
            if (seen !== null) return;
            const status = e instanceof HttpErrorResponse ? e.status : 500;
            const text = await saved;
            // Lo que el servidor niega o ya no existe no se enseña; un corte, sí
            if (text !== null && [0, 502, 503, 504].includes(status)) useSaved(text);
            else {
              if (text !== null && [403, 404, 410].includes(status)) void writeSaved(key, null);
              reject(e);
            }
          },
        )
        .catch(reject);
      void saved.then((text) => {
        if (text === null) return;
        setTimeout(() => {
          if (!settled) useSaved(text);
        }, this.quality.patience());
      });
    });
  }
}
