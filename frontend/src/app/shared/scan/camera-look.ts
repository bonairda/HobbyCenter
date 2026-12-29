import { Injectable, computed, signal } from '@angular/core';

/** Lado corto del vídeo que se pide al móvil; 0, el que él decida. Los mismos que admite el servidor. */
export const LINES = [0, 360, 720, 1080] as const;
export type Lines = (typeof LINES)[number];
export const ZOOMS = [1, 1.5, 2, 3] as const;
/** Anchos de la cámara, en píxeles. */
export const WIDTHS = [220, 300, 420, 560, 760] as const;

interface Look {
  /** Cuál de {@link WIDTHS}. */
  size: number;
  mirror: boolean;
  /** Cuartos de vuelta, hacia la derecha. */
  turns: number;
  zoom: number;
  lines: Lines;
}

const KEY = 'hc.camera.look';
const PLAIN: Look = { size: 1, mirror: false, turns: 0, zoom: 1, lines: 0 };

function read(): Look {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) ?? '{}') as Partial<Look>;
    return {
      size: WIDTHS[saved.size ?? -1] ? saved.size! : PLAIN.size,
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
  readonly width = computed(() => WIDTHS[this.look().size]);
  readonly smallest = computed(() => this.look().size === 0);
  readonly biggest = computed(() => this.look().size === WIDTHS.length - 1);

  resize(steps: 1 | -1): void {
    const size = Math.min(WIDTHS.length - 1, Math.max(0, this.look().size + steps));
    this.change({ size });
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
