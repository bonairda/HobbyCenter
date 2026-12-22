import { Component, input, output } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';

export interface MenuTile {
  id: string;
  label: string;
  icon: string;
  route: string;
  /** Color del icono (el del hobby). */
  color?: string | null;
  /** Marcada aunque la dirección no cuelgue de su ruta. */
  active?: boolean;
  /** Solo se marca en su ruta exacta. */
  exact?: boolean;
}

/** Un grupo del menú en el móvil: iconos en tres columnas, para que quepa sin desplazarse (ADR-220). */
@Component({
  selector: 'hc-menu-tiles',
  imports: [RouterLink, RouterLinkActive, MatIconModule],
  template: `
    @for (tile of tiles(); track tile.id) {
      <a
        [routerLink]="tile.route"
        routerLinkActive
        #rla="routerLinkActive"
        [routerLinkActiveOptions]="{ exact: !!tile.exact }"
        [class.is-active]="rla.isActive || tile.active"
        [attr.aria-current]="rla.isActive || tile.active ? 'page' : null"
        (click)="picked.emit()"
      >
        <mat-icon aria-hidden="true" class="hc-hobby-icon" [style.--hc-icon]="tile.color">{{
          tile.icon
        }}</mat-icon>
        <span>{{ tile.label }}</span>
      </a>
    }
  `,
  styles: `
    :host {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 6px;
      padding: 4px 8px 8px;
    }
    a {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 6px;
      box-sizing: border-box;
      min-height: 76px;
      padding: 8px 1px;
      border-radius: var(--hc-control-radius);
      background: color-mix(in srgb, var(--mat-sys-on-surface) 6%, transparent);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-label-medium);
      text-align: center;
      text-decoration: none;
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 1px;
      }
    }
    a.is-active {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    span {
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 2;
      max-width: 100%;
      overflow: hidden;
      overflow-wrap: anywhere;
    }
  `,
})
export class MenuTiles {
  readonly tiles = input.required<MenuTile[]>();
  readonly picked = output<void>();
}
