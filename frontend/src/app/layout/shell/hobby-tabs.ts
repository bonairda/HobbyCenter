import { afterRenderEffect, Component, computed, ElementRef, inject, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive } from '@angular/router';
import { MatTabsModule } from '@angular/material/tabs';
import { MatMenuModule } from '@angular/material/menu';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { filter, map } from 'rxjs';
import { HobbyNav } from '../../api/models/hobby-nav';
import { AppearanceService } from '../../core/theme/appearance.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';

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
 * la administración por hobby; las demás, en «Más». En el inicio del hobby, en el móvil, las secciones
 * van en su lanzador y las pestañas no salen (ADR-172).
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
      <!-- Buscador del hobby en el móvil (ADR-165); en el ordenador lo hace el de arriba (ADR-169) -->
      @if (!inCatalog()) {
        <form class="find" role="search" (submit)="$event.preventDefault(); find(box.value)">
          <mat-icon aria-hidden="true">search</mat-icon>
          <input
            #box
            type="search"
            enterkeyhint="search"
            [placeholder]="t('hobbySearch.placeholder', { name: section()?.label ?? hobby().name })"
            [attr.aria-label]="t('hobbySearch.label', { name: hobby().name })"
          />
        </form>
      }
      @if (section(); as s) {
        <div class="section">
          <strong>{{ s.label }}</strong>
          <a [routerLink]="'/h/' + hobby().slug + '/choose'" [queryParams]="{ next: place() }">
            <mat-icon aria-hidden="true">swap_horiz</mat-icon>{{ t('sections.change') }}
          </a>
        </div>
      }
    </ng-container>
    <nav
      *transloco="let t"
      mat-tab-nav-bar
      mat-stretch-tabs="false"
      mat-align-tabs="start"
      class="tabs"
      [class.at-home]="atHome()"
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
    .section {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 12px;
      margin-bottom: 4px;
      padding-inline: 14px;
      a {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        min-height: 40px;
        padding: 0;
        color: var(--mat-sys-primary);
      }
    }
    .more mat-icon {
      margin-inline-start: 2px;
    }
    /* Sin el campo de Material: la cabecera va en la carga inicial y debe pesar poco */
    @media (min-width: 768px) {
      .find {
        display: none;
      }
    }
    .find {
      position: relative;
      max-width: 480px;
      margin-bottom: 8px;
      mat-icon {
        position: absolute;
        left: 12px;
        top: 50%;
        transform: translateY(-50%);
        color: var(--mat-sys-on-surface-variant);
        pointer-events: none;
      }
      input {
        box-sizing: border-box;
        width: 100%;
        min-height: 44px;
        padding: 0 14px 0 44px;
        border: 1px solid var(--mat-sys-outline);
        border-radius: var(--hc-control-radius);
        background: var(--mat-sys-surface-container-lowest);
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-body-large);
        &::placeholder {
          color: var(--mat-sys-on-surface-variant);
        }
        &:focus-visible {
          outline: 2px solid var(--mat-sys-primary);
          outline-offset: 1px;
          border-color: var(--mat-sys-primary);
        }
      }
    }
    /* Móvil (ADR-170): pegadas arriba (shell.scss), de borde a borde y de cristal */
    @media (max-width: 767.98px) {
      :host {
        margin: -16px -16px 16px;
        padding: 6px 4px 0;
        background: var(--hc-glass, var(--mat-sys-surface));
        backdrop-filter: saturate(1.4) blur(14px);
        border-bottom: 1px solid var(--hc-hairline, var(--mat-sys-outline-variant));
      }
      .tabs {
        --mat-tab-divider-height: 0;
      }
      /* En el inicio ya están todas las secciones en el lanzador: no se repiten (ADR-172) */
      .tabs.at-home {
        display: none;
      }
      .section {
        margin-bottom: 0;
        font: var(--mat-sys-label-large);
      }
    }
  `,
})
export class HobbyTabs {
  private readonly router = inject(Router);
  readonly hobby = input.required<HobbyNav>();

  private readonly appearance = inject(AppearanceService);
  /** Las pestañas que esta persona eligió para este hobby (ADR-201). */
  private readonly chosen = computed(() => {
    const routes = this.appearance.current().hobbyTabs[this.hobby().slug];
    const ids = this.hobby()
      .items.filter((i) => routes?.includes(i.route))
      .map((i) => i.id);
    return ids.length ? ids : null;
  });

  protected readonly main = computed(() =>
    primarySections(this.hobby().items, this.chosen() ?? this.hobby().primary),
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

  private readonly sections = inject(HobbySections);

  /** Apartado del hobby en el que estás: el de la ruta más larga que encaja. */
  protected readonly place = computed(() => {
    const path = this.url().split(/[?#]/)[0];
    return this.hobby()
      .items.filter((i) => path === i.route || path.startsWith(i.route + '/'))
      .sort((a, b) => b.route.length - a.route.length)[0]?.route;
  });

  /** En el inicio del hobby. */
  protected readonly atHome = computed(
    () => this.url().split(/[?#]/)[0] === '/h/' + this.hobby().slug,
  );

  /** En el catálogo del hobby ya hay un buscador: no se repite arriba. */
  protected readonly inCatalog = computed(() =>
    this.url()
      .split(/[?#]/)[0]
      .startsWith('/h/' + this.hobby().slug + '/catalog'),
  );

  /** Busca solo en este hobby (y en su sección, que el catálogo ya respeta). */
  protected find(q: string): void {
    const query = q.trim();
    void this.router.navigate(['/h', this.hobby().slug, 'catalog'], {
      queryParams: query ? { q: query } : {},
    });
  }

  /** El juego elegido (ADR-124): manda en todo el hobby. */
  protected readonly section = computed(() => this.sections.current(this.hobby().slug));

  /** La sección de «Más» en la que estás: la pestaña lleva su nombre y se marca. */
  protected readonly activeMore = computed(() => {
    const path = this.url().split(/[?#]/)[0];
    return this.more().find((i) => path === i.route || path.startsWith(i.route + '/'));
  });
}
