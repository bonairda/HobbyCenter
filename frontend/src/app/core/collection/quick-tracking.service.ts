import { inject, Injectable, Signal, signal, WritableSignal } from '@angular/core';
import { Api } from '../../api/api';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { TrackingStateView } from '../../api/models/tracking-state-view';

/** Estados equivalentes entre hobbies (como `collection.TrackingStates`, ADR-132). */
const SAME: Record<string, 'IN_PROGRESS' | 'PLANNED'> = {
  IN_PROGRESS: 'IN_PROGRESS',
  PLAYING: 'IN_PROGRESS',
  READING: 'IN_PROGRESS',
  WATCHING: 'IN_PROGRESS',
  BUILDING: 'IN_PROGRESS',
  PAINTING: 'IN_PROGRESS',
  PLANNED: 'PLANNED',
  BACKLOG: 'PLANNED',
  UNBUILT: 'PLANNED',
  SEALED: 'PLANNED',
};

/** Los tres botones rápidos, en este orden: en curso, completado y pendiente. */
export type QuickKind = 'IN_PROGRESS' | 'COMPLETED' | 'PLANNED';

export interface QuickState {
  kind: QuickKind;
  /** Código del estado en ese hobby (WATCHING, PLAYING…). */
  code: string;
  /** Nombre en ese hobby («Viendo», «Jugando»…). */
  label: string;
  icon: string;
}

/** Lo que necesita una tarjeta de un hobby para marcar el seguimiento de un toque. */
export interface HobbyTracking {
  states: QuickState[];
  /** Tipos de contenido que se siguen (los demás no llevan botones). */
  trackable: ReadonlySet<string>;
}

const ICONS: Record<QuickKind, string> = {
  IN_PROGRESS: 'play_circle',
  COMPLETED: 'check_circle',
  PLANNED: 'schedule',
};

/**
 * Estados de seguimiento de cada hobby para los botones rápidos de las tarjetas: se piden una vez
 * por hobby y se comparten entre todas las tarjetas de la pantalla.
 */
@Injectable({ providedIn: 'root' })
export class QuickTracking {
  private readonly api = inject(Api);
  private readonly loaded = new Map<string, WritableSignal<HobbyTracking | null>>();

  /** Null mientras carga o si el hobby no tiene seguimiento. */
  forHobby(slug: string): Signal<HobbyTracking | null> {
    let s = this.loaded.get(slug);
    if (!s) {
      s = signal<HobbyTracking | null>(null);
      this.loaded.set(slug, s);
      const target = s;
      Promise.all([
        this.api.invoke(getActiveHobby, { slug }),
        this.api.invoke(listTrackingStates, { slug }),
      ])
        .then(([hobby, states]) => {
          if (!hobby.hobby.modules.includes('TRACKING')) return;
          const trackable = new Set(
            hobby.contentTypes.filter((t) => t.trackable).map((t) => t.code),
          );
          const quick = pick(states);
          if (trackable.size && quick.length) target.set({ states: quick, trackable });
        })
        .catch(() => this.loaded.delete(slug));
    }
    return s.asReadonly();
  }
}

/** Para cada botón, el primer estado del hobby que le corresponde. */
export function pick(states: TrackingStateView[]): QuickState[] {
  const out: QuickState[] = [];
  for (const kind of ['IN_PROGRESS', 'COMPLETED', 'PLANNED'] as QuickKind[]) {
    const found = states.find((s) => (SAME[s.code] ?? s.code) === kind);
    if (found) out.push({ kind, code: found.code, label: found.label, icon: ICONS[kind] });
  }
  return out;
}
