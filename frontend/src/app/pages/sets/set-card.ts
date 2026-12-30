import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { SetSummaryView } from '../../api/models/set-summary-view';
import { LanguageService } from '../../core/i18n/language.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';

/** Porcentaje entero de un set (0–100). */
export function setPercent(s: { owned?: number | null; total: number }): number {
  return s.total > 0 && s.owned ? Math.round((s.owned / s.total) * 100) : 0;
}

/** Número de un item del set para «Marcar por números»: el suyo o su posición (desde 1). */
export function memberNumber(m: { number?: string | null }, index: number): string {
  return m.number?.trim() || String(index + 1);
}

/**
 * Lee «1-20, 35, 10a» y devuelve los números de la lista que encajan: los rangos comparan los dígitos
 * del principio («10a» entra en 1-20; «TG01» y «30C12», no) y lo demás se compara tal cual (sin
 * mayúsculas).
 */
export function pickNumbers(text: string, numbers: string[]): Set<string> {
  return new Set(readNumbers(text, numbers).picks.keys());
}

/**
 * Lo mismo, con cuántas copias se han escrito («14x3») y los trozos que no encajan con ninguna, para
 * decirlos en vez de callarlos (ADR-193). Sin copias escritas, 1.
 */
export function readNumbers(
  text: string,
  numbers: string[],
): { picks: Map<string, number>; unknown: string[] } {
  const out = new Map<string, number>();
  const unknown: string[] = [];
  const lead = (n: string): number | null => {
    const m = /^(\d+)(?!\d|[a-z]+\d)/i.exec(n);
    return m ? Number(m[1]) : null;
  };
  // «1 - 20» y «14 x 3» son un solo trozo; «#12» es el 12
  const clean = text
    .replace(/(\d)\s*[-–]\s*(?=\d)/g, '$1-')
    .replace(/(\w)\s+[x×*]\s*(?=\d)/gi, '$1x')
    .replace(/#/g, '');
  for (const raw of clean.split(/[,;\s]+/)) {
    if (!raw) continue;
    const times = /^(.*\d.*?)[x×*](\d{1,3})$/i.exec(raw);
    const part = times ? times[1] : raw;
    const copies = times ? Math.max(1, Number(times[2])) : 1;
    let found = false;
    const add = (n: string) => {
      out.set(n, copies);
      found = true;
    };
    const range = /^(\d+)[-–](\d+)$/.exec(part);
    if (range) {
      const [a, b] = [Number(range[1]), Number(range[2])].sort((x, y) => x - y);
      for (const n of numbers) {
        const v = lead(n);
        if (v !== null && v >= a && v <= b) add(n);
      }
    } else {
      const same = (n: string) =>
        n.toLowerCase() === part.toLowerCase() ||
        (/^\d+$/.test(part) && /^\d+$/.test(n) && Number(n) === Number(part));
      for (const n of numbers) if (same(n)) add(n);
    }
    if (!found) unknown.push(raw);
  }
  return { picks: out, unknown };
}

/** Ficha de un set en «Mis sets» y «Explorar»: portada, nombre, progreso y si es un objetivo. */
@Component({
  selector: 'hc-set-card',
  imports: [
    DatePipe,
    RouterLink,
    MatIconModule,
    MatProgressBarModule,
    TranslocoDirective,
    CoverPlaceholder,
  ],
  template: `
    <ng-container *transloco="let t">
      @let s = set();
      <a class="card" [routerLink]="link()">
        @if (s.cover?.coverUrl && !broken()) {
          <img class="glow" [src]="s.cover!.coverUrl" alt="" loading="lazy" />
        }
        <div class="cover">
          @if (s.cover?.coverUrl && !broken()) {
            <img [src]="s.cover!.coverUrl" alt="" loading="lazy" (error)="broken.set(true)" />
          } @else {
            <hc-cover-placeholder [title]="s.name" icon="style" [hobby]="s.hobby" />
          }
        </div>
        <div class="body">
          @if (complete()) {
            <span class="badge done"
              ><mat-icon>emoji_events</mat-icon>{{ t('sets.complete') }}</span
            >
          } @else if (s.follow?.goal) {
            <span class="badge goal"><mat-icon>flag</mat-icon>{{ t('sets.goal') }}</span>
          }
          <strong class="name">{{ s.name }}</strong>
          <span class="meta">
            {{ t('sets.kind.' + s.kind) }}
            @if (s.groupLabel) {
              · {{ s.groupLabel }}
            }
            @if (s.owner && !s.mine) {
              · {{ t('sets.by', { user: s.owner }) }}
            }
          </span>
          @if (!s.total) {
            <span class="count">{{ t('sets.empty') }}</span>
          } @else if (s.owned !== undefined && s.owned !== null) {
            <mat-progress-bar
              mode="determinate"
              [value]="percent()"
              [attr.aria-label]="t('sets.progressLabel', { name: s.name })"
            />
            <span class="count">{{
              t('sets.progress', { owned: s.owned, total: s.total, percent: percent() })
            }}</span>
          } @else {
            <span class="count">{{ t('sets.size', { count: s.total }) }}</span>
          }
          @if (s.follow?.goalDue && !complete()) {
            <span class="due">{{
              t('sets.due', {
                date: (s.follow!.goalDue | date: 'mediumDate' : 'UTC' : lang.current()),
              })
            }}</span>
          }
        </div>
      </a>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    /* La portada entera a la izquierda y los datos al lado (ADR-182): sin franjas vacías */
    .card {
      position: relative;
      isolation: isolate;
      display: grid;
      grid-template-columns: 96px minmax(0, 1fr);
      align-items: center;
      gap: 16px;
      height: 100%;
      box-sizing: border-box;
      padding: 12px;
      text-decoration: none;
      color: inherit;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      overflow: hidden;
      &:hover,
      &:focus-visible {
        background: var(--mat-sys-surface-container);
      }
    }
    /* Su ilustración, muy suave, tiñe la tarjeta */
    .glow {
      position: absolute;
      inset: 0;
      z-index: -1;
      width: 100%;
      height: 100%;
      object-fit: cover;
      filter: blur(28px);
      opacity: 0.22;
      pointer-events: none;
    }
    .cover {
      position: relative;
      aspect-ratio: 63 / 88;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      img,
      hc-cover-placeholder {
        position: absolute;
        inset: 0;
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
      img {
        display: block;
      }
    }
    .badge {
      align-self: flex-start;
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 8px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
      }
      &.done {
        background: var(--mat-sys-primary);
        color: var(--mat-sys-on-primary);
      }
      &.goal {
        background: var(--mat-sys-tertiary-container);
        color: var(--mat-sys-on-tertiary-container);
      }
    }
    .body {
      display: flex;
      flex-direction: column;
      gap: 6px;
      min-width: 0;
    }
    .name {
      font: var(--mat-sys-title-medium);
      overflow-wrap: anywhere;
    }
    .meta,
    .count,
    .due {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class SetCard {
  protected readonly lang = inject(LanguageService);
  readonly set = input.required<SetSummaryView>();
  protected readonly broken = signal(false);
  /** Una lista normal se abre en la suya; lo demás, con lo que falta y lo que se tiene (ADR-177). */
  protected readonly link = computed(() => {
    const s = this.set();
    return s.plain ? ['/lists', s.key.replace(/^list:/, '')] : ['/h', s.hobby, 'lists', s.key];
  });
  protected readonly percent = computed(() => setPercent(this.set()));
  protected readonly complete = computed(() => {
    const s = this.set();
    return s.total > 0 && s.owned === s.total;
  });
}
