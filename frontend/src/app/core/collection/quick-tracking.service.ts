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

/** ¿Es el «pendiente» de algún hobby? Lo único que admite lo que aún no ha salido (ADR-178). */
export function isPlanned(code: string): boolean {
  return SAME[code] === 'PLANNED';
}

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

/** Los botones de un tipo de contenido de un hobby; null si ese tipo no se sigue. */
export type TypeTracking = QuickState[] | null;

const ICONS: Record<QuickKind, string> = {
  IN_PROGRESS: 'play_circle',
  COMPLETED: 'check_circle',
  PLANNED: 'schedule',
};

/**
 * Estados de seguimiento de cada tipo de contenido para los botones rápidos de las tarjetas: se
 * piden una vez por hobby y tipo (cada tipo tiene los suyos, ADR-163) y se comparten entre todas
 * las tarjetas de la pantalla.
 */
@Injectable({ providedIn: 'root' })
export class QuickTracking {
  private readonly api = inject(Api);
  private readonly loaded = new Map<string, WritableSignal<TypeTracking>>();

  /** Null mientras carga, si el hobby no tiene seguimiento o si ese tipo no se sigue. */
  forType(slug: string, type: string): Signal<TypeTracking> {
    const key = slug + '|' + type;
    let s = this.loaded.get(key);
    if (!s) {
      s = signal<TypeTracking>(null);
      this.loaded.set(key, s);
      const target = s;
      Promise.all([
        this.api.invoke(getActiveHobby, { slug }),
        this.api.invoke(listTrackingStates, { slug, type }),
      ])
        .then(([hobby, states]) => {
          const trackable = hobby.contentTypes.some((t) => t.code === type && t.trackable);
          if (!hobby.hobby.modules.includes('TRACKING') || !trackable) return;
          const quick = pick(states);
          if (quick.length) target.set(quick);
        })
        .catch(() => this.loaded.delete(key));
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
