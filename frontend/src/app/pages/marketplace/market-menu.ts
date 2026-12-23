import { Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { TranslocoDirective } from '@jsverse/transloco';
import { MarketPartView } from '../../api/models/market-part-view';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { HobbyChoice } from '../../shared/hobby-filter';

/** Lo elegido en el menú: un hobby y, si se divide, su sección o su tipo. */
export interface MarketPlace {
  hobby: string;
  section?: string;
  type?: string;
}

interface Part extends MarketPlace {
  label: string;
  count: number;
}

/**
 * Qué se mira del mercado (ADR-270): un botón con los hobbies y, dentro de cada uno, un submenú con
 * sus juegos o sus tipos de contenido. El número es el de anuncios de personas: sin ninguno no sale,
 * porque puede haber productos de tiendas.
 */
@Component({
  selector: 'hc-market-menu',
  imports: [MatButtonModule, MatIconModule, MatMenuModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <button
        mat-stroked-button
        type="button"
        class="trigger hc-labelled"
        [matMenuTriggerFor]="menu"
        [attr.aria-label]="t('hobbyFilter.hobby') + ': ' + now()"
      >
        @if (current()?.icon; as icon) {
          <mat-icon [style.color]="current()?.color">{{ icon }}</mat-icon>
        }
        {{ now() }}
        <mat-icon iconPositionEnd aria-hidden="true">expand_more</mat-icon>
      </button>
      <mat-menu #menu="matMenu">
        @for (h of entries(); track h.code) {
          @if (h.parts.length) {
            <button mat-menu-item [matMenuTriggerFor]="sub">
              <mat-icon [style.color]="h.color">{{ h.icon || 'interests' }}</mat-icon>
              <span
                >{{ h.label }}
                @if (h.count) {
                  <span class="n">{{ h.count }}</span>
                }
              </span>
            </button>
            <mat-menu #sub="matMenu">
              @for (p of h.parts; track p.section ?? p.type ?? '') {
                <button
                  mat-menu-item
                  role="menuitemradio"
                  [attr.aria-checked]="isNow(p)"
                  (click)="picked.emit(p)"
                >
                  <mat-icon>{{ isNow(p) ? 'check' : '' }}</mat-icon>
                  <span
                    >{{ p.label || t('market.wholeHobby') }}
                    @if (p.count) {
                      <span class="n">{{ p.count }}</span>
                    }
                  </span>
                </button>
              }
            </mat-menu>
          } @else {
            <button
              mat-menu-item
              role="menuitemradio"
              [attr.aria-checked]="h.code === hobby()"
              (click)="picked.emit({ hobby: h.code })"
            >
              <mat-icon [style.color]="h.color">{{
                h.code === hobby() ? 'check' : h.icon || 'interests'
              }}</mat-icon>
              <span
                >{{ h.label }}
                @if (h.count) {
                  <span class="n">{{ h.count }}</span>
                }
              </span>
            </button>
          }
        }
      </mat-menu>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      margin-bottom: 12px;
    }
    .trigger {
      max-width: 100%;
      min-height: 40px;
      height: auto;
      white-space: normal;
      text-align: start;
    }
    .n {
      margin-left: 4px;
      color: var(--mat-sys-on-surface-variant);
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class MarketMenu {
  private readonly sections = inject(HobbySections);
  readonly hobbies = input.required<HobbyChoice[]>();
  readonly parts = input<MarketPartView[]>([]);
  readonly hobby = input<string | null>();
  readonly section = input<string>();
  readonly type = input('');
  readonly picked = output<MarketPlace>();

  protected readonly entries = computed(() =>
    this.hobbies().map((h) => ({ ...h, parts: this.partsOf(h) })),
  );
  protected readonly current = computed(() => this.entries().find((h) => h.code === this.hobby()));
  protected readonly now = computed(() => {
    const h = this.current();
    const part = h?.parts.find((p) => this.isNow(p));
    return [h?.label, part?.label].filter(Boolean).join(' › ');
  });

  private partsOf(h: HobbyChoice): Part[] {
    const listed = this.parts().filter((p) => p.hobby === h.code);
    const sections = this.sections.of(h.code);
    if (sections.length > 1)
      return sections.map((s) => ({
        hobby: h.code,
        section: s.code,
        label: s.label,
        count: listed.find((p) => p.section && p.code === s.code)?.count ?? 0,
      }));
    const types = listed.filter((p) => !p.section);
    if (types.length < 2) return [];
    return [
      { hobby: h.code, label: '', count: h.count ?? 0 },
      ...types.map((p) => ({ hobby: h.code, type: p.code, label: p.name, count: p.count })),
    ];
  }

  protected isNow(p: MarketPlace): boolean {
    return (
      p.hobby === this.hobby() &&
      (p.section ? p.section === this.section() : (p.type ?? '') === this.type())
    );
  }
}
