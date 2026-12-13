import { Component, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { MatTabsModule } from '@angular/material/tabs';
import { TranslocoDirective } from '@jsverse/transloco';
import { HobbyNav } from '../../api/models/hobby-nav';

/**
 * Secciones del hobby en el que estás (las entradas de su menú), en pestañas encima de la página.
 * El menú lateral lleva solo el hobby: así no crece con cada hobby abierto (ADR-114). Sin panel de
 * pestañas: son enlaces de navegación y la página va debajo.
 */
@Component({
  selector: 'hc-hobby-tabs',
  imports: [MatTabsModule, RouterLink, RouterLinkActive, TranslocoDirective],
  template: `
    <nav
      *transloco="let t"
      mat-tab-nav-bar
      class="tabs"
      [attr.aria-label]="t('nav.hobbySections', { name: hobby().name })"
    >
      @for (item of hobby().items; track item.id; let first = $first) {
        <a
          mat-tab-link
          [routerLink]="item.route"
          routerLinkActive
          #rla="routerLinkActive"
          [routerLinkActiveOptions]="{ exact: first }"
          [active]="rla.isActive"
        >
          {{ item.label }}
        </a>
      }
    </nav>
  `,
  styles: `
    :host {
      display: block;
      margin: -8px 0 20px;
    }
    .tabs {
      --mat-tab-divider-color: var(--mat-sys-outline-variant);
    }
    /* Solo texto, sin iconos: caben más secciones sin desplazar la barra */
    a {
      min-width: 0;
      padding-inline: 14px;
    }
  `,
})
export class HobbyTabs {
  readonly hobby = input.required<HobbyNav>();
}
