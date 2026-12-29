import { afterRenderEffect, Component, computed, ElementRef, inject, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive } from '@angular/router';
import { MatTabsModule } from '@angular/material/tabs';
import { MatMenuModule } from '@angular/material/menu';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { filter, map } from 'rxjs';
import { HobbyNav } from '../../api/models/hobby-nav';

/** Secciones que caben en la barra; el resto va en «Más» y en el inicio del hobby (ADR-115). */
export const MAIN_SECTIONS = 5;

/**
 * Las secciones de la barra: el inicio y las principales que eligió la administración para ese
 * hobby (ADR-164), en su orden; si no eligió ninguna, las primeras del menú.
 */
export function primarySections<T extends { id: string }>(
  items: T[],
  primary: string[] | undefined,
): T[] {
  if (!primary?.length) return items.slice(0, MAIN_SECTIONS);
  const chosen = new Set(primary);
  return items.filter((i, index) => index === 0 || chosen.has(i.id));
}

/**
 * Secciones del hobby en el que estás (las entradas de su menú), en pestañas encima de la página.
 * El menú lateral lleva solo el hobby (ADR-114). Salen las primeras del orden del menú, que decide
 * la administración por hobby; las demás, en «Más». En el móvil no hay
 * pestañas: las secciones van en el botón del centro (ADR-236, ADR-239). El juego elegido va en la barra
 * de arriba (`hc-section-switch`, ADR-369).
 */
@Component({
  selector: 'hc-hobby-tabs',
  imports: [
    MatTabsModule,
    MatMenuModule,
    MatIconModule,
    RouterLink,
    RouterLinkActive,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <nav
        mat-tab-nav-bar
        mat-stretch-tabs="false"
        mat-align-tabs="start"
        class="tabs"
        [tabPanel]="panel"
        [attr.aria-label]="t('nav.hobbySections', { name: hobby().name })"
      >
        @for (item of main(); track item.id; let first = $first) {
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
        @if (more().length) {
          <a
            mat-tab-link
            class="more"
            [active]="!!activeMore()"
            [matMenuTriggerFor]="moreMenu"
            (click)="$event.preventDefault()"
            href=""
            aria-haspopup="menu"
          >
            {{ activeMore()?.label ?? t('nav.more') }}
            <mat-icon>arrow_drop_down</mat-icon>
          </a>
        }
      </nav>
      <!-- Material exige el panel; la sección se pinta en el router-outlet de debajo -->
      <mat-tab-nav-panel #panel />
      <mat-menu #moreMenu="matMenu">
        @for (item of more(); track item.id) {
          <a mat-menu-item [routerLink]="item.route">
            @if (item.icon) {
              <mat-icon>{{ item.icon }}</mat-icon>
            }
            {{ item.label }}
          </a>
        }
      </mat-menu>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      margin: -8px 0 20px;
    }
    .tabs {
      --mat-tab-divider-color: var(--mat-sys-outline-variant);
    }
    a {
      min-width: 0;
      padding-inline: 14px;
    }
    .more mat-icon {
      margin-inline-start: 2px;
    }
  `,
})
export class HobbyTabs {
  private readonly router = inject(Router);
  readonly hobby = input.required<HobbyNav>();

  protected readonly main = computed(() =>
    primarySections(this.hobby().items, this.hobby().primary),
  );
  protected readonly more = computed(() => {
    const main = new Set(this.main());
    return this.hobby().items.filter((i) => !main.has(i));
  });

  private readonly el = inject<ElementRef<HTMLElement>>(ElementRef);

  constructor() {
    // La barra se desplaza con el dedo: la pestaña en la que estás, siempre entera a la vista
    afterRenderEffect(() => {
      this.url();
      this.main();
      const strip = this.el.nativeElement.querySelector('.mat-mdc-tab-link-container');
      const tab = strip?.querySelector<HTMLElement>('.mdc-tab--active');
      if (strip && tab)
        strip.scrollLeft = tab.offsetLeft - (strip.clientWidth - tab.offsetWidth) / 2;
    });
  }

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );

  /** La sección de «Más» en la que estás: la pestaña lleva su nombre y se marca. */
  protected readonly activeMore = computed(() => {
    const path = this.url().split(/[?#]/)[0];
    return this.more().find((i) => path === i.route || path.startsWith(i.route + '/'));
  });
}
