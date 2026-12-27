import { AppearanceService } from '../core/theme/appearance.service';
import { booleanAttribute, Component, input, model, OnInit, inject } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

/**
 * Esqueleto de carga: siluetas de tarjetas mientras llegan los datos (en lugar de un spinner).
 * {@code <hc-skeleton-grid [count]="8" />}; con {@code layout="list"}, filas.
 */
@Component({
  selector: 'hc-skeleton-grid',
  template: `
    <div class="grid" [class.list]="layout() === 'list'" aria-hidden="true">
      @for (n of slots(); track $index) {
        <div class="card" [style.--i]="$index % 12">
          <div class="cover shimmer"></div>
          <div class="lines">
            <div class="line shimmer"></div>
            <div class="line short shimmer"></div>
          </div>
        </div>
      }
    </div>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
      gap: 16px;
    }
    .grid.list {
      grid-template-columns: 1fr;
      gap: 8px;
      .card {
        display: flex;
        align-items: center;
      }
      .cover {
        width: 56px;
        margin: 8px;
        border-radius: var(--hc-radius-sm);
      }
      .lines {
        flex: 1;
      }
    }
    .card {
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      overflow: hidden;
    }
    .cover {
      aspect-ratio: 3 / 4;
    }
    .lines {
      padding: 12px;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .line {
      height: 12px;
      border-radius: var(--hc-radius-sm);
    }
    .line.short {
      width: 60%;
    }
    .shimmer {
      background: linear-gradient(
        90deg,
        var(--mat-sys-surface-container) 25%,
        color-mix(in oklab, var(--mat-sys-primary) 22%, var(--mat-sys-surface-container-high)) 50%,
        var(--mat-sys-surface-container) 75%
      );
      background-size: 200% 100%;
      /* El brillo pasa de una tarjeta a la siguiente, no por todas a la vez */
      animation: shimmer 1.6s ease-in-out calc(var(--i) * 90ms) infinite both;
    }
    @keyframes shimmer {
      from {
        background-position: 200% 0;
      }
      to {
        background-position: -200% 0;
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .shimmer {
        animation: none;
      }
    }
  `,
})
export class SkeletonGrid {
  readonly count = input(8);
  readonly layout = input<'grid' | 'list'>('grid');
  protected slots(): number[] {
    return Array.from({ length: this.count() });
  }
}

/**
 * Estado vacío: icono grande, título, texto amable y, si se pasa contenido, una acción.
 * {@code <hc-empty-state icon="inventory_2" [title]="…" [text]="…"><a mat-flat-button …/></hc-empty-state>}
 */
@Component({
  selector: 'hc-empty-state',
  imports: [MatIconModule],
  host: { '[class.compact]': 'compact()' },
  template: `
    <div class="empty">
      <div class="bubble">
        <mat-icon>{{ icon() }}</mat-icon>
      </div>
      <h2>{{ title() }}</h2>
      @if (text()) {
        <p>{{ text() }}</p>
      }
      <div class="actions"><ng-content /></div>
    </div>
  `,
  styles: `
    .empty {
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
      padding: 48px 16px;
      gap: 8px;
    }
    /* Compacto: dentro de pestañas o secciones pequeñas */
    :host(.compact) {
      .empty {
        padding: 24px 16px;
      }
      .bubble {
        width: 56px;
        height: 56px;
        mat-icon {
          font-size: 28px;
          width: 28px;
          height: 28px;
        }
      }
      h2 {
        font: var(--mat-sys-title-small);
        margin: 4px 0 0;
      }
    }
    .bubble {
      width: 88px;
      height: 88px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      mat-icon {
        font-size: 44px;
        width: 44px;
        height: 44px;
      }
    }
    h2 {
      font: var(--mat-sys-title-large);
      margin: 8px 0 0;
    }
    p {
      max-width: 420px;
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .actions {
      margin-top: 8px;
      display: flex;
      gap: 8px;
      flex-wrap: wrap;
      justify-content: center;
    }
  `,
})
export class EmptyState {
  readonly icon = input('inbox');
  readonly title = input.required<string>();
  /** Más pequeño, para pestañas y secciones. */
  readonly compact = input(false, { transform: booleanAttribute });
  readonly text = input<string>();
}

/**
 * Cambiar entre cuadrícula y lista; recuerda la elección en este navegador ({@code storageKey}).
 * {@code <hc-view-toggle storageKey="catalog" [(mode)]="view" />}
 */
@Component({
  selector: 'hc-view-toggle',
  imports: [MatIconModule, MatButtonToggleModule, TranslocoDirective],
  template: `
    <mat-button-toggle-group
      *transloco="let t"
      class="view-toggle"
      hideSingleSelectionIndicator
      [value]="mode()"
      (change)="set($event.value)"
      [attr.aria-label]="t('common.view')"
    >
      <mat-button-toggle value="grid" [aria-label]="t('common.viewGrid')"
        ><mat-icon>grid_view</mat-icon></mat-button-toggle
      >
      <mat-button-toggle value="list" [aria-label]="t('common.viewList')"
        ><mat-icon>view_list</mat-icon></mat-button-toggle
      >
    </mat-button-toggle-group>
  `,
})
export class ViewToggle implements OnInit {
  readonly storageKey = input.required<string>();
  readonly mode = model<'grid' | 'list'>('grid');

  private readonly appearance = inject(AppearanceService);

  ngOnInit(): void {
    // Sin elección en esta pantalla: la vista por defecto de Ajustes → Apariencia (ADR-098)
    this.mode.set(this.appearance.listView() === 'LIST' ? 'list' : 'grid');
    try {
      const stored = localStorage.getItem('hc.view.' + this.storageKey());
      if (stored === 'grid' || stored === 'list') this.mode.set(stored);
    } catch {
      // Sin almacenamiento: la de Apariencia
    }
  }

  protected set(value: 'grid' | 'list'): void {
    this.mode.set(value);
    try {
      localStorage.setItem('hc.view.' + this.storageKey(), value);
    } catch {
      // Se ignora
    }
  }
}
