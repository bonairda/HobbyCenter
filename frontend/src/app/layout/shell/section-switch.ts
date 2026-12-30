import { Component, computed, inject, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { NavigationEnd, Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { filter, map } from 'rxjs';
import { HobbyNav } from '../../api/models/hobby-nav';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { AppearanceService } from '../../core/theme/appearance.service';

/** Apartado del hobby en el que se está: el de la ruta más larga que encaja; si no, su inicio. */
export function placeIn(hobby: Pick<HobbyNav, 'slug' | 'items'>, url: string): string {
  const path = url.split(/[?#]/)[0];
  return (
    hobby.items
      .map((i) => i.route)
      .filter((route) => path === route || path.startsWith(route + '/'))
      .sort((a, b) => b.length - a.length)[0] ?? '/h/' + hobby.slug
  );
}

/**
 * La sección elegida de un hobby que se divide (el juego, en las cartas; ADR-124), en la barra de arriba:
 * dice cuál es y la cambia sin salir del apartado (ADR-369).
 */
@Component({
  selector: 'hc-section-switch',
  imports: [MatIconModule, MatMenuModule, RouterLink, TranslocoDirective],
  template: `
    @if (current(); as c) {
      <ng-container *transloco="let t">
        <button
          type="button"
          class="switch"
          [style.--hc-tint]="tint()"
          [matMenuTriggerFor]="menu"
          [attr.aria-label]="c.label + ': ' + t('sections.change')"
        >
          <mat-icon class="kind" aria-hidden="true">{{ hobby().icon || 'interests' }}</mat-icon>
          <span class="name">{{ c.label }}</span>
          <span class="arrow" aria-hidden="true"></span>
        </button>
        <mat-menu #menu="matMenu">
          @for (s of hobby().sections; track s.code) {
            <a
              mat-menu-item
              [routerLink]="place()"
              [queryParams]="{ section: s.code }"
              [attr.aria-current]="s.code === c.code ? 'true' : null"
              [style.--hc-tint]="tint()"
              >{{ s.label }}</a
            >
          }
        </mat-menu>
      </ng-container>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex: 0 1 auto;
      min-width: 44px;
      margin-inline: 4px;
      @media (min-width: 768px) {
        min-width: 152px;
      }
    }
    :host:empty {
      display: none;
    }
    /* Con el cuerpo de los botones y la flecha de los desplegables, en el color del hobby (ADR-369).
       --deep y --turn: su color y el mismo con el tono girado, como la chispa, y siempre legible en blanco */
    .switch {
      --deep: color-mix(in srgb, var(--hc-tint) 80%, #000);
      --turn: var(--deep);
      @supports (color: oklch(from red l c h)) {
        --deep: oklch(from var(--hc-tint) min(l, 0.54) max(c, 0.1) h);
        --turn: oklch(from var(--hc-tint) min(l + 0.04, 0.58) max(c, 0.13) calc(h + 45));
      }
      display: inline-flex;
      align-items: center;
      gap: 10px;
      min-width: 0;
      height: 44px;
      padding: 0 6px 0 5px;
      border: 0;
      border-radius: var(--hc-control-radius);
      background:
        linear-gradient(
          100deg,
          color-mix(in srgb, var(--deep) 30%, transparent),
          color-mix(in srgb, var(--turn) 16%, transparent)
        ),
        var(--hc-piece);
      box-shadow:
        inset 0 0 0 1px color-mix(in srgb, var(--deep) 40%, transparent),
        inset 0 1px 0 rgb(255 255 255 / 22%),
        0 4px 14px -6px color-mix(in srgb, var(--deep) 75%, transparent);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-title-small);
      font-weight: 700;
      letter-spacing: 0;
      cursor: pointer;
      transition:
        transform 120ms ease,
        box-shadow 160ms ease,
        filter 160ms ease;
      &:hover {
        filter: brightness(1.05) saturate(1.1);
      }
      &:active {
        transform: scale(0.97);
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
      }
    }
    .name {
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .kind {
      display: grid;
      place-items: center;
      flex: none;
      width: 34px;
      height: 34px;
      font-size: 21px;
      border-radius: var(--hc-radius-sm);
      background: linear-gradient(135deg, var(--deep), var(--turn));
      box-shadow:
        inset 0 1px 0 rgb(255 255 255 / 34%),
        0 2px 8px -2px color-mix(in srgb, var(--deep) 70%, transparent);
      color: #fff;
    }
    .arrow {
      display: grid;
      place-items: center;
      flex: none;
      width: 28px;
      height: 28px;
      border-radius: var(--hc-radius-sm);
      background: color-mix(in srgb, var(--deep) 26%, transparent);
      transition: background 160ms ease;
      &::after {
        content: '';
        width: 8px;
        height: 8px;
        border: solid currentcolor;
        border-width: 0 2px 2px 0;
        transform: translateY(-2px) rotate(45deg);
        transition: transform 160ms ease;
      }
    }
    .switch[aria-expanded='true'] .arrow {
      background: linear-gradient(135deg, var(--deep), var(--turn));
      color: #fff;
      &::after {
        transform: translateY(2px) rotate(225deg);
      }
    }
    :host-context(html.contrast-high) .switch {
      background: var(--mat-sys-surface);
      box-shadow: inset 0 0 0 1px var(--mat-sys-outline);
    }
    /* En un móvil estrecho, antes el nombre que el dibujo; y en uno muy estrecho, que la flecha */
    @media (max-width: 399.98px) {
      .switch {
        gap: 6px;
        padding-left: 12px;
      }
      .kind {
        display: none;
      }
    }
    @media (max-width: 359.98px) {
      .switch {
        padding: 0 10px;
      }
      .arrow {
        display: none;
      }
    }
  `,
})
export class SectionSwitch {
  private readonly router = inject(Router);
  private readonly sections = inject(HobbySections);
  private readonly appearance = inject(AppearanceService);
  readonly hobby = input.required<HobbyNav>();

  protected readonly tint = computed(() =>
    this.appearance.hobbyColor(this.hobby().slug, this.hobby().color),
  );
  protected readonly current = computed(() => this.sections.current(this.hobby().slug));

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );
  protected readonly place = computed(() => placeIn(this.hobby(), this.url()));
}
