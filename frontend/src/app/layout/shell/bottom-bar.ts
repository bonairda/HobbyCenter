import { Component, computed, inject, input, signal } from '@angular/core';
import { CdkMenu, CdkMenuItem, CdkMenuTrigger } from '@angular/cdk/menu';
import { ConnectedPosition } from '@angular/cdk/overlay';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { HobbyNav } from '../../api/models/hobby-nav';
import { AuthService } from '../../core/auth/auth.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService } from '../../core/theme/appearance.service';
import { AddMenu } from './add-menu';
import { FAN_ITEM, fanLayout } from './fan-layout';
import { primarySections, tabsOf } from './hobby-tabs';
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
  section?: string;
  /** Color del icono (el del hobby). */
  color?: string | null;
  exact?: boolean;
  /** No es una pantalla en la que se está: no se marca. */
  action?: boolean;
  /** De lo que más se usa: va en el arco cuando no cabe todo. */
  main?: boolean;
}

/** El menú sale del centro del botón, que sobresale de la barra. */
const FROM_BUTTON: ConnectedPosition[] = [
  { originX: 'center', originY: 'center', overlayX: 'center', overlayY: 'bottom' },
];

/** Lo del menú de un hobby que ya está en «Añadir». */
const ELSEWHERE = new Set(['/collection/import', '/items/new']);

/** Del menú principal, lo que sale en el menú rápido de la barra inferior (ADR-228). */
const QUICK = new Set(['/explore', '/lists', '/ledger']);
/** Hasta aquí, todo en el arco; a partir de ahí, solo lo principal, y el resto en la tarjeta. */
const ARC_ONLY = 4;
const ARC_MAIN = 3;

/** Barra inferior del móvil: cinco botones que no cambian de sitio ni de tamaño (ADR-228). */
@Component({
  selector: 'hc-bottom-bar',
  imports: [
    RouterLink,
    RouterLinkActive,
    MatIconModule,
    CdkMenu,
    CdkMenuItem,
    CdkMenuTrigger,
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
            <!-- El del centro, siempre grande y sin nombre (ADR-278): lo del hobby en el que se está
                 o, fuera de ellos, el menú rápido (ADR-228, ADR-236) -->
            <button
              type="button"
              class="main"
              [class.open]="open()"
              [cdkMenuTriggerFor]="fan"
              [cdkMenuPosition]="fromButton"
              (cdkMenuOpened)="opened()"
              (cdkMenuClosed)="open.set(false)"
              [attr.aria-label]="
                here() ? t('nav.quickOf', { name: here()!.name }) : t('nav.quickMenu')
              "
            >
              <mat-icon>{{
                open() ? 'close' : here() ? here()!.icon || 'interests' : 'apps'
              }}</mat-icon>
            </button>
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
      <!-- Fuera de la barra: dentro contaría como un botón más. Va por debajo de ella -->
      @if (open()) {
        <div class="scrim" animate.leave="scrim-out"></div>
      }
      <ng-template #fan>
        <!-- Lo principal, en arco junto al dedo; con más cosas, el resto ordenado en una tarjeta
             encima, siempre en el mismo sitio (ADR-309) -->
        <div cdkMenu class="fan" [style.width.px]="width()">
          <div class="arc" [style.height.px]="height()">
            @for (item of arc(); track item.route + (item.section ?? ''); let i = $index) {
              <a
                cdkMenuItem
                [routerLink]="item.route"
                [queryParams]="item.section ? { section: item.section } : null"
                [routerLinkActive]="item.action ? '' : 'is-active'"
                ariaCurrentWhenActive="page"
                [routerLinkActiveOptions]="{ exact: !!item.exact }"
                [style.--x.px]="spots()[i].x"
                [style.--y.px]="-spots()[i].y"
                [style.--i]="i"
              >
                <mat-icon [class.hc-hobby-icon]="!!item.color" [style.--hc-icon]="item.color">{{
                  item.icon
                }}</mat-icon>
                <span>{{ item.label ?? t(item.labelKey!) }}</span>
              </a>
            }
          </div>
          @if (rest().length) {
            <div class="rest">
              @for (item of rest(); track item.route + (item.section ?? '')) {
                <a
                  cdkMenuItem
                  [routerLink]="item.route"
                  [queryParams]="item.section ? { section: item.section } : null"
                  [routerLinkActive]="item.action ? '' : 'is-active'"
                  ariaCurrentWhenActive="page"
                  [routerLinkActiveOptions]="{ exact: !!item.exact }"
                >
                  <mat-icon [class.hc-hobby-icon]="!!item.color" [style.--hc-icon]="item.color">{{
                    item.icon
                  }}</mat-icon>
                  <span>{{ item.label ?? t(item.labelKey!) }}</span>
                </a>
              }
            </div>
          }
        </div>
      </ng-template>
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
          mat-icon {
            padding: 13px;
            margin-top: -20px;
            border-radius: 50%;
            border: 4px solid var(--mat-sys-surface);
            background: var(--hc-spark, var(--mat-sys-primary));
            color: var(--mat-sys-on-primary);
            box-shadow: var(--hc-spark-shadow, var(--mat-sys-level2));
          }
        }
      }
    }

    /* Lo de detrás se apaga; la barra y su botón se siguen viendo */
    .scrim {
      position: fixed;
      inset: 0;
      z-index: 1;
      background: color-mix(in srgb, var(--mat-sys-surface) 86%, transparent);
      backdrop-filter: blur(6px);
      animation: scrim-in 180ms ease both;
    }
    .scrim-out {
      animation: scrim-in 140ms ease reverse both;
    }
    @keyframes scrim-in {
      from {
        opacity: 0;
      }
    }

    /* Solo se tocan sus entradas: el botón de debajo sigue libre para cerrar */
    .fan {
      display: flex;
      flex-direction: column-reverse;
      pointer-events: none;
      outline: none;

      a {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 4px;
        pointer-events: auto;
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-label-small);
        text-align: center;
        text-decoration: none;
        outline: none;
      }
      mat-icon {
        flex: none;
        box-sizing: border-box;
        width: 44px;
        height: 44px;
        padding: 10px;
        border-radius: 50%;
        background: var(--mat-sys-surface-container-highest);
      }
      /* Fuera de .shell, el color del hobby hay que ponerlo aquí */
      .hc-hobby-icon {
        color: light-dark(
          oklch(from var(--hc-icon) min(l, 0.55) c h),
          oklch(from var(--hc-icon) max(l, 0.72) c h)
        );
      }
      span {
        display: -webkit-box;
        -webkit-box-orient: vertical;
        -webkit-line-clamp: 2;
        max-width: 100%;
        line-height: 13px;
        overflow: hidden;
        overflow-wrap: anywhere;
      }
      .is-active {
        font-weight: 600;
        mat-icon {
          background: var(--mat-sys-secondary-container);
          color: var(--mat-sys-on-secondary-container);
        }
      }
      a:focus-visible mat-icon {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
      }
    }
    .arc {
      position: relative;
      flex: none;

      a {
        position: absolute;
        left: calc(50% - 36px);
        bottom: -37px;
        width: 72px;
        height: 74px;
        transform: translate(var(--x), var(--y));
        animation: fan-out 260ms cubic-bezier(0.2, 0.9, 0.3, 1.15) both;
        animation-delay: calc(var(--i) * 14ms);
      }
      mat-icon {
        box-shadow: var(--mat-sys-level2);
      }
      /* Con el resto en la tarjeta, lo principal destaca */
      &:not(:last-child) mat-icon {
        width: 48px;
        height: 48px;
        padding: 12px;
        margin-top: -4px;
        background: var(--hc-spark);
        color: var(--mat-sys-on-primary);
      }
    }
    .rest {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: 14px 4px;
      box-sizing: border-box;
      /* En una pantalla baja se desplaza por dentro */
      max-height: calc(100dvh - 260px);
      overflow-y: auto;
      margin: 0 10px 14px;
      padding: 14px 8px;
      border: 1px solid var(--hc-hairline);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      box-shadow: var(--mat-sys-level2);
      pointer-events: auto;
      animation: rest-in 200ms ease both;
    }
    @keyframes rest-in {
      from {
        opacity: 0;
        transform: translateY(16px);
      }
    }
    @keyframes fan-out {
      from {
        opacity: 0;
        transform: translate(0, 0) scale(0.4);
      }
    }
  `,
})
export class BottomBar {
  private readonly navigation = inject(NavigationService);
  private readonly auth = inject(AuthService);
  private readonly appearance = inject(AppearanceService);
  /** El hobby en el que se está, si hay. */
  readonly hobby = input<HobbyNav | null>(null);
  readonly color = input<string | null>(null);
  /** Los hobbies de quien mira, en su orden. */
  readonly hobbies = input<MenuTile[]>([]);

  /** Eligiendo el juego: el hobby que se divide. El botón del centro ofrece sus juegos. */
  readonly choosing = input<HobbyNav | null>(null);

  /**
   * Lo rápido del hobby en el que se está (ADR-236): sus secciones, en el orden que puso la
   * administración (ADR-317). En el arco, las principales que eligió esa persona o el equipo y, si no hay,
   * las primeras. Nunca otros hobbies.
   */
  protected readonly quickHere = computed<QuickEntry[]>(() => {
    const hobby = this.hobby();
    if (!hobby) return [];
    const base = `/h/${hobby.slug}`;
    const items = hobby.items.filter((i) => !ELSEWHERE.has(i.route.slice(base.length)));
    const main = new Set(
      primarySections(items, tabsOf(hobby, this.appearance.current().hobbyTabs[hobby.slug]))
        .filter((i) => i.route !== base)
        .slice(0, ARC_MAIN),
    );
    const entries = items.map<QuickEntry>((i) => ({
      label: i.label,
      icon: i.icon || 'chevron_right',
      route: i.route,
      exact: i.route === base || i.route === base + '/collection',
      main: main.has(i),
    }));
    // Las ferias son de las cartas: los hobbies que se dividen en juegos
    if (hobby.sections.length) {
      // Junto a «Escanear», que es lo que se hace en ellas
      const scan = entries.findIndex((e) => e.route === base + '/scan');
      entries.splice(scan < 0 ? entries.length : scan + 1, 0, {
        labelKey: 'fair.title',
        icon: 'handshake',
        route: base + '/fair',
        exact: true,
      });
    }
    return entries;
  });

  /** El hobby del que es el botón del centro. */
  protected readonly here = computed(() => this.hobby() ?? this.choosing());

  /** Lo que abre el botón del centro, según dónde se esté. */
  protected readonly entries = computed<QuickEntry[]>(() => {
    const choosing = this.choosing();
    if (this.hobby()) {
      const change: QuickEntry[] = this.hobby()!.sections.length
        ? // Arriba ya no hay menú (ADR-239): el juego también se cambia desde aquí
          [
            {
              labelKey: 'sections.change',
              icon: 'swap_horiz',
              route: `/h/${this.hobby()!.slug}/choose`,
              action: true,
            },
          ]
        : [];
      return [...this.quickHere(), ...change];
    }
    if (choosing) {
      return choosing.sections.map((s) => ({
        label: s.label,
        icon: choosing.icon || 'interests',
        route: `/h/${choosing.slug}`,
        section: s.code,
        action: true,
      }));
    }
    return [
      ...this.hobbies().map((h) => ({
        label: h.label,
        icon: h.icon,
        route: h.route,
        color: h.color,
        action: true,
      })),
      ...this.navigation
        .nav()
        .main.filter((i) => QUICK.has(i.route))
        .map((i) => ({
          label: i.label,
          icon: i.icon || 'chevron_right',
          route: i.route,
          main: true,
        })),
    ];
  });

  protected readonly fromButton = FROM_BUTTON;
  protected readonly open = signal(false);
  /** El ancho de la pantalla al abrir: de él sale el reparto. */
  protected readonly width = signal(window.innerWidth);
  /** Pocas cosas caben todas en el arco; con más, las tres que más se usan. */
  protected readonly arc = computed(() => {
    const all = this.entries();
    return all.length <= ARC_ONLY ? all : all.filter((e) => e.main);
  });
  protected readonly rest = computed(() => {
    const arc = new Set(this.arc());
    return this.entries().filter((e) => !arc.has(e));
  });
  protected readonly spots = computed(() => fanLayout(this.arc().length, this.width()));
  protected readonly height = computed(() =>
    // Sin arco (elegir entre muchos juegos), la tarjeta queda por encima del botón
    this.arc().length ? Math.max(...this.spots().map((s) => s.y)) + FAN_ITEM.height / 2 : 44,
  );

  protected opened(): void {
    this.width.set(window.innerWidth);
    this.open.set(true);
  }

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
