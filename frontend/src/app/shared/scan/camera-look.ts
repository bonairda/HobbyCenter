import { Injectable, computed, signal } from '@angular/core';

/** Lado corto del vídeo que se pide al móvil; 0, el que él decida. Los mismos que admite el servidor. */
export const LINES = [0, 360, 720, 1080] as const;
export type Lines = (typeof LINES)[number];
export const ZOOMS = [1, 1.5, 2, 3] as const;
/** Cuánto de la ventana ocupa la cámara. */
export const SIZES = [0.4, 0.55, 0.7, 0.85, 1] as const;

interface Look {
  /** Cuál de {@link SIZES}. */
  step: number;
  mirror: boolean;
  /** Cuartos de vuelta, hacia la derecha. */
  turns: number;
  zoom: number;
  lines: Lines;
}

const KEY = 'hc.camera.look';
const PLAIN: Look = { step: SIZES.length - 1, mirror: false, turns: 0, zoom: 1, lines: 0 };

function read(): Look {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) ?? '{}') as Partial<Look>;
    return {
      step: SIZES[saved.step ?? -1] ? saved.step! : PLAIN.step,
      mirror: saved.mirror === true,
      turns: [1, 2, 3].includes(saved.turns ?? 0) ? saved.turns! : 0,
      zoom: ZOOMS.find((z) => z === saved.zoom) ?? 1,
      lines: LINES.find((l) => l === saved.lines) ?? 0,
    };
  } catch {
    return PLAIN;
  }
}

/** Cómo se ve en este dispositivo la cámara del móvil (ADR-371); se recuerda. */
@Injectable({ providedIn: 'root' })
export class CameraLook {
  private readonly look = signal(read());

  readonly mirror = computed(() => this.look().mirror);
  readonly turns = computed(() => this.look().turns);
  readonly zoom = computed(() => this.look().zoom);
  readonly lines = computed(() => this.look().lines);
  readonly size = computed(() => SIZES[this.look().step]);
  readonly smallest = computed(() => this.look().step === 0);
  readonly biggest = computed(() => this.look().step === SIZES.length - 1);

  resize(steps: 1 | -1): void {
    const step = Math.min(SIZES.length - 1, Math.max(0, this.look().step + steps));
    this.change({ step });
  }

  turn(): void {
    this.change({ turns: (this.look().turns + 1) % 4 });
  }

  flip(): void {
    this.change({ mirror: !this.look().mirror });
  }

  zoomTo(zoom: number): void {
    this.change({ zoom });
  }

  ask(lines: Lines): void {
    this.change({ lines });
  }

  private change(part: Partial<Look>): void {
    this.look.update((l) => ({ ...l, ...part }));
    try {
      localStorage.setItem(KEY, JSON.stringify(this.look()));
    } catch {
      // Sin almacenamiento (modo privado): solo dura la sesión
    }
  }
}
