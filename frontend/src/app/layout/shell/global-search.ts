import { SmallImage } from '../../shared/small-image';
import {
  afterNextRender,
  Component,
  computed,
  ElementRef,
  inject,
  input,
  linkedSignal,
  signal,
  viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
} from '@angular/material/autocomplete';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchEverything } from '../../api/fn/global-search-controller/search-everything';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { SearchGroupView } from '../../api/models/search-group-view';
import { SearchHit } from '../../api/models/search-hit';
import { SEARCH_ICONS, SearchType } from '../../shared/search-hit';
import { isSearchShortcut } from './search-shortcut';

/**
 * Buscador global de la barra superior (ADR-081): mientras se escribe, sugerencias agrupadas por
 * tipo (items, personas, tiendas, comunidades y temas); Intro abre la página de resultados.
 * Dentro de un hobby busca solo en él, con una etiqueta que se quita para buscar en todo: un solo
 * buscador en vez de dos (ADR-169).
 */
@Component({
  selector: 'hc-global-search',
  host: { '(document:keydown)': 'shortcut($event)' },
  imports: [SmallImage, MatAutocompleteModule, MatIconModule, TranslocoDirective],
  template: `
    <form
      class="search"
      role="search"
      (submit)="$event.preventDefault(); go(box.value)"
      *transloco="let t"
    >
      <mat-icon>search</mat-icon>
      @if (scoped()) {
        <button
          type="button"
          class="scope"
          (click)="everywhere.set(true); box.focus()"
          [attr.aria-label]="t('search.everywhereInstead', { name: hobbyName() })"
        >
          <span>{{ hobbyName() }}</span>
          <mat-icon aria-hidden="true">close</mat-icon>
        </button>
      }
      <input
        #box
        [placeholder]="t(placeholderKey(), { name: hobbyName() })"
        aria-keyshortcuts="/ Control+K"
        [attr.aria-label]="t('search.placeholder')"
        [matAutocomplete]="auto"
        (input)="suggest(box.value)"
      />
      <mat-autocomplete
        #auto="matAutocomplete"
        class="hc-global-search-panel"
        panelWidth="min(440px, 94vw)"
        (optionSelected)="open($event); box.value = ''"
      >
        @for (g of groups(); track g.type) {
          <mat-optgroup [label]="t('search.types.' + g.type)">
            @for (h of g.hits; track h.id) {
              <mat-option [value]="h">
                <span class="opt">
                  <span class="thumb" [class.round]="g.type === 'PERSON'" aria-hidden="true">
                    @if (h.imageUrl) {
                      <img [src]="h.imageUrl | smallImage" alt="" />
                    } @else {
                      <mat-icon>{{ icon(g.type) }}</mat-icon>
                    }
                  </span>
                  <span class="text">
                    <span class="title">{{ h.title }}</span>
                    @if (h.subtitle) {
                      <span class="meta">{{ h.subtitle }}</span>
                    }
                  </span>
                </span>
              </mat-option>
            }
          </mat-optgroup>
        }
        @if (groups().length) {
          <mat-option [value]="null" class="all">
            <mat-icon>search</mat-icon>{{ t('search.seeAllFor', { q: box.value }) }}
          </mat-option>
        }
      </mat-autocomplete>
    </form>
  `,
  styles: `
    /* Cede sitio al juego elegido en una ventana mediana */
    :host {
      flex: 0 1 392px;
      min-width: 100px;
    }
    .search {
      box-sizing: border-box;
      display: flex;
      align-items: center;
      gap: 8px;
      background: var(--mat-sys-surface-container-high);
      border-radius: var(--hc-control-radius);
      padding: 0 16px;
      height: 40px;
      mat-icon {
        color: var(--mat-sys-on-surface-variant);
      }
      .scope {
        display: inline-flex;
        align-items: center;
        gap: 2px;
        flex: none;
        max-width: 45%;
        padding: 2px 4px 2px 10px;
        border: 0;
        border-radius: var(--hc-control-radius);
        background: var(--mat-sys-secondary-container);
        color: var(--mat-sys-on-secondary-container);
        font: var(--mat-sys-label-medium);
        cursor: pointer;
        span {
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }
        mat-icon {
          font-size: 16px;
          width: 16px;
          height: 16px;
          color: inherit;
        }
      }
      input {
        border: 0;
        outline: 0;
        background: transparent;
        color: var(--mat-sys-on-surface);
        font: var(--mat-sys-body-large);
        flex: 1;
        min-width: 0;
      }
    }
    .opt {
      display: flex;
      align-items: center;
      gap: 10px;
      min-width: 0;
    }
    .thumb {
      width: 32px;
      height: 40px;
      flex: none;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      &.round {
        height: 32px;
        border-radius: 50%;
      }
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
      &.round img {
        object-fit: cover;
      }
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
        margin: 0;
      }
    }
    /* Una línea para el nombre y otra para la edición: en una sola no se leía ninguna */
    .text {
      display: flex;
      flex-direction: column;
      min-width: 0;
      padding: 4px 0;
      line-height: 1.3;
    }
    .title,
    .meta {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class GlobalSearch {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly box = viewChild<ElementRef<HTMLInputElement>>('box');

  /** Se pidió con el atajo antes de cargarse: se enfoca nada más aparecer. */
  readonly focusOnLoad = input(false);
  /** El hobby en el que se está: se busca en él hasta que se quite la etiqueta. */
  readonly hobby = input<string | null>(null);
  readonly hobbyName = input<string | null>(null);
  /** Sección del hobby (el juego de cartas elegido, ADR-124). */
  readonly section = input<string | undefined>(undefined);
  /** Se ha quitado la etiqueta del hobby; vuelve a salir al cambiar de hobby. */
  protected readonly everywhere = linkedSignal({ source: this.hobby, computation: () => false });
  protected readonly scoped = computed(() => !!this.hobby() && !this.everywhere());
  protected readonly placeholderKey = computed(() =>
    this.scoped() ? 'hobbySearch.placeholder' : 'search.placeholderShortcut',
  );

  constructor() {
    afterNextRender(() => {
      if (this.focusOnLoad()) this.box()?.nativeElement.focus();
    });
  }

  /** «/» o Ctrl/Cmd+K llevan al buscador desde cualquier página (salvo escribiendo en un campo). */
  protected shortcut(e: KeyboardEvent): void {
    const input = this.box()?.nativeElement;
    if (input && isSearchShortcut(e)) {
      e.preventDefault();
      input.focus();
      input.select();
    }
  }
  protected readonly groups = signal<SearchGroupView[]>([]);
  private lastQuery = '';
  private debounce: ReturnType<typeof setTimeout> | undefined;
  private requestId = 0;

  protected suggest(value: string): void {
    clearTimeout(this.debounce);
    const q = value.trim();
    this.lastQuery = q;
    if (q.length < 2) {
      this.groups.set([]);
      return;
    }
    this.debounce = setTimeout(() => {
      const id = ++this.requestId;
      const hobby = this.scoped() ? this.hobby() : null;
      const found: Promise<SearchGroupView[]> = hobby
        ? this.api
            .invoke(autocompleteItems, { q, hobby, section: this.section(), limit: 6 })
            .then((items) => [
              {
                type: 'ITEM',
                hits: items.map((i) => ({
                  id: i.id,
                  title: i.title,
                  subtitle: [i.contentTypeName, i.detail].filter(Boolean).join(' · '),
                  imageUrl: i.coverUrl,
                  route: `/h/${i.hobby}/items/${i.id}`,
                })),
              },
            ])
        : this.api.invoke(searchEverything, { q, limit: 3 }).then((r) => r.groups);
      found
        .then((groups) => {
          if (id === this.requestId) this.groups.set(groups.filter((g) => g.hits.length));
        })
        .catch(() => this.groups.set([]));
    }, 200);
  }

  protected open(event: MatAutocompleteSelectedEvent): void {
    const hit = event.option.value as SearchHit | null;
    this.groups.set([]);
    if (hit) void this.router.navigateByUrl(hit.route);
    else this.go(this.lastQuery);
  }

  protected icon(type: string): string {
    return SEARCH_ICONS[type as SearchType] ?? 'search';
  }

  protected go(value: string): void {
    this.groups.set([]);
    const q = value.trim() || null;
    const hobby = this.scoped() ? this.hobby() : null;
    if (hobby) void this.router.navigate(['/h', hobby, 'catalog'], { queryParams: { q } });
    else void this.router.navigate(['/search'], { queryParams: { q } });
  }
}
