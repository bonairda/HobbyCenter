import { effect, inject, Injectable, signal, untracked } from '@angular/core';
import { ScanSessionRef } from '../../api/models/scan-session-ref';
import { AuthService } from '../../core/auth/auth.service';
import { uuid } from './uuid';

const STORED = 'hc.scan.opening';
/** Al volver después de este tiempo es otra tanda. */
const LOOSE_MS = 60 * 60_000;
const OPENING_MS = 12 * 60 * 60_000;

export interface ScanPlace {
  hobby: string;
  section?: string;
}

/** Sobres que se están abriendo; {@code inPack}, cartas pasadas del sobre de ahora. */
export interface Opening extends ScanPlace {
  id: string;
  pack: number;
  inPack: number;
  at: number;
}

/**
 * En qué tanda del historial entra cada carta escaneada (ADR-357). Las sueltas forman una por visita; la
 * de abrir sobres empieza y acaba cuando lo dice la persona, y sigue ahí si se cierra la app.
 */
@Injectable({ providedIn: 'root' })
export class ScanSessions {
  readonly opening = signal<Opening | null>(restore());

  private readonly loose = new Map<string, { id: string; at: number }>();
  private readonly here = new Set<string>();

  constructor() {
    const kept = this.opening();
    if (kept) this.here.add(kept.id);
    const auth = inject(AuthService);
    effect(() => {
      if (!auth.isAuthenticated()) {
        untracked(() => {
          this.finish();
          this.loose.clear();
        });
      }
    });
  }

  /** La de abrir sobres, si es de ese sitio. */
  openingAt(place: ScanPlace): Opening | null {
    const o = this.opening();
    return o && key(o) === key(place) ? o : null;
  }

  start(place: ScanPlace): void {
    const { hobby, section } = place;
    const id = uuid();
    this.here.add(id);
    this.keep({ id, hobby, section, pack: 1, inPack: 0, at: Date.now() });
  }

  nextPack(): void {
    const o = this.opening();
    if (o?.inPack) this.keep({ ...o, pack: o.pack + 1, inPack: 0 });
  }

  finish(): void {
    this.keep(null);
  }

  /** Donde va la carta que se acaba de leer. */
  take(place: ScanPlace): ScanSessionRef {
    const o = this.openingAt(place);
    if (o) {
      this.keep({ ...o, inPack: o.inPack + 1, at: Date.now() });
      return { id: o.id, section: o.section, pack: o.pack };
    }
    const before = this.loose.get(key(place));
    const id = before && Date.now() - before.at < LOOSE_MS ? before.id : uuid();
    this.loose.set(key(place), { id, at: Date.now() });
    this.here.add(id);
    return { id, section: place.section };
  }

  /** Se está escaneando en este dispositivo. */
  isHere(id: string): boolean {
    return this.here.has(id);
  }

  private keep(o: Opening | null): void {
    this.opening.set(o);
    try {
      if (o) localStorage.setItem(STORED, JSON.stringify(o));
      else localStorage.removeItem(STORED);
    } catch {
      // Sin almacenamiento, solo mientras la página siga abierta
    }
  }
}

function key(p: ScanPlace): string {
  return p.hobby + '|' + (p.section ?? '');
}

function restore(): Opening | null {
  try {
    const o = JSON.parse(localStorage.getItem(STORED) ?? 'null') as Opening | null;
    return o?.id && Date.now() - o.at < OPENING_MS ? o : null;
  } catch {
    return null;
  }
}
