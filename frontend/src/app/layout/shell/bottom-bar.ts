import { Component, computed, inject, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { TranslocoDirective } from '@jsverse/transloco';
import { HobbyNav } from '../../api/models/hobby-nav';
import { AuthService } from '../../core/auth/auth.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AddMenu } from './add-menu';
import { MenuTile } from './menu-tiles';

interface BottomEntry {
  labelKey: string;
  icon: string;
  route: string;
}

interface QuickEntry {
  label?: string;
  labelKey?: string;
  icon: string;
  route: string;
  exact: boolean;
}

/** En el menú rápido de un hobby, lo que va primero; el resto, en el orden de su menú. */
const FIRST = ['/scan', '/fair', '/collection', '/tracking', '/wishlist', '/lists', '/releases'];
/** Y lo que ya está en «Añadir». */
const ELSEWHERE = new Set(['/collection/import', '/items/new']);

/** Del menú principal, lo que sale en el menú rápido de la barra inferior (ADR-228). */
const QUICK = new Set(['/explore', '/lists', '/ledger']);
/** Y los hobbies que caben sin desplazarse. */
const QUICK_HOBBIES = 6;

/** Barra inferior del móvil: cinco botones que no cambian de sitio ni de tamaño (ADR-228). */
@Component({
  selector: 'hc-bottom-bar',
  imports: [
    RouterLink,
    RouterLinkActive,
    MatIconModule,
    MatMenuModule,
    TranslocoDirective,
    AddMenu,
  ],
  template: `
    <ng-container *transloco="let t">
      <nav
        class="shell__bottom-nav"
        [attr.aria-label]="t('shell.bottomNav')"
        [style.--hc-hobby]="color()"
      >
        @for (item of links(); track item.labelKey) {
          @if (item.labelKey === 'nav.profile') {
            <!-- El del centro, siempre grande: lo rápido del hobby en el que se está o, fuera de ellos,
                 el menú rápido (ADR-228, ADR-236) -->
            @if (hobby() ?? choosing(); as h) {
              <button
                type="button"
                class="main"
                [matMenuTriggerFor]="hobbyMenu"
                [attr.aria-label]="t('nav.quickOf', { name: h.name })"
              >
                <mat-icon>{{ h.icon || 'interests' }}</mat-icon>
                <span>{{ t('nav.quick') }}</span>
              </button>
            } @else {
              <button
                type="button"
                class="main"
                [matMenuTriggerFor]="quickMenu"
                [attr.aria-label]="t('nav.quickMenu')"
              >
                <mat-icon>apps</mat-icon>
                <span>{{ t('nav.quick') }}</span>
              </button>
            }
            <hc-add-menu [hobby]="hobby()?.slug ?? null" />
          }
          <a
            [routerLink]="item.route"
            routerLinkActive="is-active"
            [routerLinkActiveOptions]="{ exact: item.route === '/' }"
          >
            <mat-icon>{{ item.icon }}</mat-icon>
            <span>{{ t(item.labelKey) }}</span>
          </a>
        }
      </nav>
      <!-- Fuera de la barra: dentro contarían como un botón más -->
      <mat-menu #hobbyMenu="matMenu" class="hc-grid-menu" yPosition="above">
        @for (s of choosing()?.sections; track s.code) {
          <a
            mat-menu-item
            [routerLink]="['/h', choosing()!.slug]"
            [queryParams]="{ section: s.code }"
          >
            <mat-icon>{{ choosing()!.icon || 'interests' }}</mat-icon>
            {{ s.label }}
          </a>
        }
        @for (item of quickHere(); track item.route) {
          <a
            mat-menu-item
            [routerLink]="item.route"
            routerLinkActive="is-active"
            ariaCurrentWhenActive="page"
            [routerLinkActiveOptions]="{ exact: item.exact }"
          >
            <mat-icon>{{ item.icon }}</mat-icon>
            {{ item.label ?? t(item.labelKey!) }}
          </a>
        }
        @if (hobby()?.sections?.length) {
          <!-- Arriba ya no hay menú (ADR-239): el juego también se cambia desde aquí -->
          <a mat-menu-item [routerLink]="['/h', hobby()!.slug, 'choose']">
            <mat-icon>swap_horiz</mat-icon>
            {{ t('sections.change') }}
          </a>
        }
      </mat-menu>
      <mat-menu #quickMenu="matMenu" class="hc-grid-menu" yPosition="above">
        @for (h of quickHobbies(); track h.id) {
          <a mat-menu-item [routerLink]="h.route">
            <mat-icon class="hc-hobby-icon" [style.--hc-icon]="h.color">{{ h.icon }}</mat-icon>
            {{ h.label }}
          </a>
        }
        @for (item of quickPlaces(); track item.id) {
          <a
            mat-menu-item
            [routerLink]="item.route"
            routerLinkActive="is-active"
            ariaCurrentWhenActive="page"
          >
            <mat-icon>{{ item.icon || 'chevron_right' }}</mat-icon>
            {{ item.label }}
          </a>
        }
      </mat-menu>
    </ng-container>
  `,
  styles: `
    .shell__bottom-nav {
      /* Barra inferior flotante (ADR-170): una pieza de cristal separada de los bordes, con la */
      /* sección activa marcada por una píldora. Su alto lo reserva --hc-bottom-dock (styles/mobile). */
      position: fixed;
      inset: auto 10px calc(8px + env(safe-area-inset-bottom, 0px)) 10px;
      z-index: 2;
      display: grid;
      grid-auto-flow: column;
      grid-auto-columns: minmax(0, 1fr);
      box-sizing: border-box;
      height: 66px;
      padding: 0 4px;
      border-radius: var(--hc-radius);
      background: var(--hc-glass, var(--mat-sys-surface-container));
      backdrop-filter: saturate(1.5) blur(18px);
      border: 1px solid var(--hc-hairline, var(--mat-sys-outline-variant));
      box-shadow:
        0 10px 30px -12px color-mix(in srgb, var(--mat-sys-shadow, #000) 45%, transparent),
        var(--mat-sys-level1);

      a,
      > button {
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 3px;
        min-width: 0;
        padding: 0;
        border: 0;
        background: none;
        cursor: pointer;
        color: var(--mat-sys-on-surface-variant);
        text-decoration: none;
        font: var(--mat-sys-label-small);

        > span {
          max-width: 100%;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }

        mat-icon {
          box-sizing: content-box;
          padding: 3px 16px;
          border-radius: var(--hc-control-radius);
          transition:
            background-color 180ms ease,
            color 180ms ease;
        }

        /* Dentro de un hobby, la píldora lleva su color (mezclado: se lee con cualquiera) */
        &.is-active:not(.main) {
          color: var(--mat-sys-on-surface);
          font-weight: 600;

          mat-icon {
            background: color-mix(
              in srgb,
              var(--hc-hobby, var(--mat-sys-primary)) 24%,
              var(--mat-sys-surface-container-high)
            );
            color: var(--mat-sys-on-surface);
            font-variation-settings: 'FILL' 1;
          }
        }

        /* El del centro: un botón grande con la chispa que sobresale de la barra */
        &.main {
          color: var(--mat-sys-primary);
          font-weight: 600;

          mat-icon {
            padding: 13px;
            margin-top: -32px;
            border-radius: 50%;
            border: 4px solid var(--mat-sys-surface);
            background: var(--hc-spark, var(--mat-sys-primary));
            color: var(--mat-sys-on-primary);
            box-shadow: var(--hc-spark-shadow, var(--mat-sys-level2));
          }
        }
      }
    }
  `,
})
export class BottomBar {
  private readonly navigation = inject(NavigationService);
  private readonly auth = inject(AuthService);
  /** El hobby en el que se está, si hay. */
  readonly hobby = input<HobbyNav | null>(null);
  readonly color = input<string | null>(null);
  /** Los hobbies de quien mira, en su orden. */
  readonly hobbies = input<MenuTile[]>([]);

  /** Eligiendo el juego: el hobby que se divide. El botón del centro ofrece sus juegos. */
  readonly choosing = input<HobbyNav | null>(null);

  /**
   * Lo rápido del hobby en el que se está (ADR-236): primero lo que se hace (escanear, el modo feria),
   * luego sus secciones empezando por las de uno. Nunca otros hobbies.
   */
  protected readonly quickHere = computed<QuickEntry[]>(() => {
    const hobby = this.hobby();
    if (!hobby) return [];
    const base = `/h/${hobby.slug}`;
    const rank = (route: string) => {
      const i = FIRST.findIndex((end) => route === base + end);
      return i < 0 ? FIRST.length : i;
    };
    const entries = hobby.items
      .filter((i) => !ELSEWHERE.has(i.route.slice(base.length)))
      .map<QuickEntry>((i) => ({
        label: i.label,
        icon: i.icon || 'chevron_right',
        route: i.route,
        exact: i.route === base || i.route === base + '/collection',
      }));
    // Las ferias son de las cartas: los hobbies que se dividen en juegos
    if (hobby.sections.length) {
      entries.push({
        labelKey: 'fair.title',
        icon: 'handshake',
        route: base + '/fair',
        exact: true,
      });
    }
    return entries.sort((a, b) => rank(a.route) - rank(b.route));
  });
  protected readonly quickHobbies = computed(() => this.hobbies().slice(0, QUICK_HOBBIES));
  protected readonly quickPlaces = computed(() =>
    this.navigation.nav().main.filter((i) => QUICK.has(i.route)),
  );

  /** Barra inferior móvil: siempre cinco, en el mismo sitio (ADR-217). Aquí, los enlaces fijos. */
  protected readonly links = computed<BottomEntry[]>(() => [
    { labelKey: 'nav.home', icon: 'home', route: '/' },
    // Dentro de un hobby, se busca en él (ADR-169)
    {
      labelKey: 'nav.search',
      icon: 'search',
      route: this.hobby() ? `/h/${this.hobby()!.slug}/catalog` : '/search',
    },
    {
      labelKey: 'nav.profile',
      icon: 'person',
      route: this.auth.me() ? `/u/${this.auth.me()!.username}` : '/login',
    },
  ]);
}
