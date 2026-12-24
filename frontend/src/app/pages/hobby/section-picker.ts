import { SmallImage } from '../../shared/small-image';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchItems } from '../../api/fn/items-controller/search-items';
import { HobbySectionNav } from '../../api/models/hobby-section-nav';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';

interface Preview {
  total: number;
  covers: string[];
}

/**
 * Elegir la sección antes de entrar en un hobby que se divide (`/h/:hobby/choose`, ADR-124): p. ej.
 * qué juego de cartas. Cada una con sus portadas más populares y cuánto hay. Al elegir se va a
 * `?next=` (la página del hobby que se quería abrir) o a su inicio.
 */
@Component({
  selector: 'hc-section-picker',
  imports: [SmallImage, RouterLink, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (nav(); as h) {
        <h1 class="page-title">{{ h.name }}</h1>
        <p class="lead">{{ t('sections.lead') }}</p>
        <ul class="options">
          @for (s of h.sections; track s.code) {
            @let p = previews()[s.code];
            <li>
              <a [routerLink]="target().path" [queryParams]="params(s)">
                <span class="covers" aria-hidden="true">
                  @for (c of p?.covers ?? []; track c) {
                    <span class="cover"
                      ><img
                        [src]="c | smallImage"
                        alt=""
                        [class.lying]="lying().has(c)"
                        (load)="measure($event, c)"
                    /></span>
                  } @empty {
                    <mat-icon>{{ h.icon || 'interests' }}</mat-icon>
                  }
                </span>
                <span class="name">{{ s.label }}</span>
                <span class="count">{{ p ? t('sections.count', { count: p.total }) : '…' }}</span>
              </a>
            </li>
          }
        </ul>
      }
    </ng-container>
  `,
  styles: `
    .lead {
      margin: 0 0 20px;
      color: var(--mat-sys-on-surface-variant);
    }
    .options {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(260px, 100%), 1fr));
      /* Todas iguales, tenga el nombre una línea o dos */
      grid-auto-rows: 1fr;
      gap: 16px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    a {
      display: grid;
      grid-template-rows: auto 1fr auto;
      height: 100%;
      box-sizing: border-box;
      gap: 4px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      color: inherit;
      text-decoration: none;
      &:hover,
      &:focus-visible {
        border-color: var(--hc-hobby, var(--mat-sys-primary));
        background: color-mix(in srgb, var(--mat-sys-primary) 8%, transparent);
      }
    }
    .covers {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 8px;
      align-items: center;
      margin-bottom: 8px;
      .cover {
        position: relative;
        container-type: size;
        aspect-ratio: 5 / 7;
        overflow: hidden;
        border-radius: var(--hc-radius-sm);
      }
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
        display: block;
      }
      /* Una carta apaisada, de pie: ocupa lo mismo que las demás y se ve entera */
      .lying {
        position: absolute;
        top: 50%;
        left: 50%;
        width: 100cqh;
        height: 100cqw;
        transform: translate(-50%, -50%) rotate(90deg);
      }
      mat-icon {
        grid-column: 2;
        justify-self: center;
        margin: 32px 0;
      }
    }
    .name {
      font: var(--mat-sys-title-large);
    }
    .count {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class SectionPicker {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly sections = inject(HobbySections);
  private readonly navigation = inject(NavigationService);
  readonly hobby = input.required<string>();
  /** Página del hobby que se quería abrir; cualquier otra dirección se ignora. */
  readonly next = input<string | undefined>();

  protected readonly nav = computed(() =>
    this.navigation.nav().hobbies.find((h) => h.slug === this.hobby()),
  );
  protected readonly previews = signal<Record<string, Preview>>({});

  /** Portadas apaisadas (líderes, campos de batalla): se ponen de pie. */
  protected readonly lying = signal<ReadonlySet<string>>(new Set());

  protected measure(event: Event, cover: string): void {
    const img = event.target as HTMLImageElement;
    if (img.naturalWidth > img.naturalHeight) this.lying.update((s) => new Set(s).add(cover));
  }

  protected readonly target = computed(() => {
    const home = '/h/' + this.hobby();
    const next = this.next();
    const tree = next?.startsWith(home + '/') ? this.router.parseUrl(next) : null;
    const path = next?.split(/[?#]/)[0];
    return { path: tree && path ? path : home, params: tree?.queryParams ?? {} };
  });

  constructor() {
    // Puede haber una sección nueva desde que se abrió la app (p. ej. al importar un juego, ADR-134)
    void this.navigation.refresh();
    effect(() => {
      const slug = this.hobby();
      const options = this.sections.of(slug);
      untracked(() => options.forEach((s) => void this.preview(slug, s)));
    });
  }

  protected params(s: HobbySectionNav): Record<string, unknown> {
    return { ...this.target().params, section: s.code };
  }

  private async preview(hobby: string, s: HobbySectionNav): Promise<void> {
    try {
      const page = await this.api.invoke(searchItems, {
        hobby,
        type: s.contentType,
        attr: [`${s.attribute}:${s.code}`],
        size: 6,
      });
      const covers = page.content.flatMap((i) => (i.coverUrl ? [i.coverUrl] : [])).slice(0, 3);
      this.previews.update((p) => ({ ...p, [s.code]: { total: page.totalElements, covers } }));
    } catch {
      // Sin vista previa: el nombre basta para elegir
    }
  }
}
