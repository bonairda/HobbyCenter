import { HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { computed, DOCUMENT, effect, inject, Injectable, signal } from '@angular/core';
import { tap } from 'rxjs';

export const SAVER_MODES = ['AUTO', 'ALWAYS', 'NEVER'] as const;
export type SaverMode = (typeof SAVER_MODES)[number];

const SAVER_KEY = 'hc.saver';
const SLOW_KEY = 'hc.slow';
/** Lo que se recuerda que la red iba lenta, para arrancar ya sabiéndolo. */
const REMEMBER_MS = 30 * 60_000;
const SLOW_MS = 900;
const FAST_MS = 500;
const SAMPLES = 6;
/** Con buena red el servidor contesta antes, y lo guardado no llega a verse. */
const PATIENCE_MS = 400;
const LATER_MS = 3_000;

interface NetworkInformation {
  effectiveType?: string;
  saveData?: boolean;
}

function connection(): NetworkInformation {
  return (navigator as Navigator & { connection?: NetworkInformation }).connection ?? {};
}

function read(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function write(key: string, value: string | null): void {
  try {
    if (value === null) localStorage.removeItem(key);
    else localStorage.setItem(key, value);
  } catch {
    // Sin almacenamiento: vale hasta recargar
  }
}

/**
 * Cómo va la conexión (ADR-282): se mide con lo que tardan las propias lecturas de la web y con lo
 * que diga el navegador. Con mala red se enseña antes lo guardado, lo secundario espera y se activa
 * el ahorro de datos (si está en automático). El ahorro es de cada dispositivo, no de la cuenta.
 */
@Injectable({ providedIn: 'root' })
export class NetworkQuality {
  readonly slow = signal(startsSlow());
  readonly mode = signal<SaverMode>(readMode());
  readonly saver = computed(
    () =>
      this.mode() === 'ALWAYS' ||
      (this.mode() === 'AUTO' && (this.slow() || !!connection().saveData)),
  );
  private times: number[] = [];

  constructor() {
    const root = inject(DOCUMENT).documentElement;
    effect(() => root.classList.toggle('saver', this.saver()));
  }

  setMode(mode: SaverMode): void {
    this.mode.set(mode);
    write(SAVER_KEY, mode);
  }

  /** Cuánto se espera al servidor antes de enseñar lo guardado. */
  patience(): number {
    return this.slow() ? 0 : PATIENCE_MS;
  }

  /** Lo que no hace falta para ver la pantalla: con mala red, después de lo importante. */
  later(run: () => void): void {
    if (this.slow()) setTimeout(run, LATER_MS);
    else run();
  }

  record(ms: number): void {
    this.times = [...this.times, ms].slice(-SAMPLES);
    if (this.times.length < 4) return;
    const middle = [...this.times].sort((a, b) => a - b)[Math.floor(this.times.length / 2)];
    if (middle > SLOW_MS) {
      this.slow.set(true);
      write(SLOW_KEY, String(Date.now()));
    } else if (middle < FAST_MS && this.slow()) {
      this.slow.set(false);
      write(SLOW_KEY, null);
    }
  }
}

function readMode(): SaverMode {
  const stored = read(SAVER_KEY) as SaverMode;
  return SAVER_MODES.includes(stored) ? stored : 'AUTO';
}

function startsSlow(): boolean {
  return (
    ['slow-2g', '2g', '3g'].includes(connection().effectiveType ?? '') ||
    Date.now() - Number(read(SLOW_KEY) ?? 0) < REMEMBER_MS
  );
}

/** Mide lo que tardan las lecturas de la API. */
export const qualityInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.method !== 'GET' || !req.url.startsWith('/api/')) return next(req);
  const quality = inject(NetworkQuality);
  const start = performance.now();
  return next(req).pipe(
    tap((e) => {
      if (e instanceof HttpResponse) quality.record(performance.now() - start);
    }),
  );
};
