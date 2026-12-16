import {
  afterNextRender,
  Component,
  ElementRef,
  inject,
  input,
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
import { SearchGroupView } from '../../api/models/search-group-view';
import { SearchHit } from '../../api/models/search-hit';
import { SEARCH_ICONS, SearchType } from '../../shared/search-hit';
import { isSearchShortcut } from './search-shortcut';

/**
 * Buscador global de la barra superior (ADR-081): mientras se escribe, sugerencias agrupadas por
 * tipo (items, personas, tiendas, comunidades y temas); Intro abre la página de resultados.
 */
@Component({
  selector: 'hc-global-search',
  host: { '(document:keydown)': 'shortcut($event)' },
  imports: [MatAutocompleteModule, MatIconModule, TranslocoDirective],
  template: `
    <form
      class="search"
      role="search"
      (submit)="$event.preventDefault(); go(box.value)"
      *transloco="let t"
    >
      <mat-icon>search</mat-icon>
      <input
        #box
        [placeholder]="t('search.placeholderShortcut')"
        aria-keyshortcuts="/ Control+K"
        [attr.aria-label]="t('search.placeholder')"
        [matAutocomplete]="auto"
        (input)="suggest(box.value)"
      />
      <mat-autocomplete
        #auto="matAutocomplete"
        class="hc-global-search-panel"
        (optionSelected)="open($event); box.value = ''"
      >
        @for (g of groups(); track g.type) {
          <mat-optgroup [label]="t('search.types.' + g.type)">
            @for (h of g.hits; track h.id) {
              <mat-option [value]="h">
                <span class="opt">
                  <span class="thumb" [class.round]="g.type === 'PERSON'" aria-hidden="true">
                    @if (h.imageUrl) {
                      <img [src]="h.imageUrl" alt="" />
                    } @else {
                      <mat-icon>{{ icon(g.type) }}</mat-icon>
                    }
                  </span>
                  <span class="title">{{ h.title }}</span>
                  @if (h.subtitle) {
                    <span class="meta">{{ h.subtitle }}</span>
                  }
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
    .search {
      display: flex;
      align-items: center;
      gap: 8px;
      background: var(--mat-sys-surface-container-high);
      border-radius: var(--hc-control-radius);
      padding: 0 16px;
      height: 40px;
      width: min(360px, 40vw);
      mat-icon {
        color: var(--mat-sys-on-surface-variant);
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
      width: 28px;
      height: 28px;
      flex: none;
      border-radius: var(--hc-radius-sm);
      overflow: hidden;
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
      &.round {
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
    .title {
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .meta {
      margin-left: auto;
      padding-left: 8px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
      white-space: nowrap;
    }
  `,
})
export class GlobalSearch {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly box = viewChild<ElementRef<HTMLInputElement>>('box');

  /** Se pidió con el atajo antes de cargarse: se enfoca nada más aparecer. */
  readonly focusOnLoad = input(false);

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
      this.api
        .invoke(searchEverything, { q, limit: 3 })
        .then((r) => id === this.requestId && this.groups.set(r.groups))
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
    this.router.navigate(['/search'], { queryParams: { q: value.trim() || null } });
  }
}
