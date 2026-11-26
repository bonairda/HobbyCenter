import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import {
  MatAutocompleteModule,
  MatAutocompleteSelectedEvent,
} from '@angular/material/autocomplete';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { autocompleteItems } from '../../api/functions';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';

/** Buscador global de la barra superior con sugerencias (trigram) mientras se escribe. */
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
      <mat-autocomplete #auto="matAutocomplete" (optionSelected)="open($event); box.value = ''">
        @for (s of suggestions(); track s.id) {
          <mat-option [value]="s">
            <span class="title">{{ s.title }}</span>
            <span class="meta">{{ s.contentTypeName }}</span>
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
      border-radius: 24px;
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
    .meta {
      margin-left: 8px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class GlobalSearch {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly box = viewChild<ElementRef<HTMLInputElement>>('box');

  /** «/» o Ctrl/Cmd+K llevan al buscador desde cualquier página (salvo escribiendo en un campo). */
  protected shortcut(e: KeyboardEvent): void {
    const target = e.target as HTMLElement | null;
    const typing =
      !!target && (target.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(target.tagName));
    const isSlash = e.key === '/' && !typing && !e.ctrlKey && !e.metaKey && !e.altKey;
    const isCtrlK = e.key.toLowerCase() === 'k' && (e.ctrlKey || e.metaKey);
    const input = this.box()?.nativeElement;
    if (input && (isSlash || isCtrlK)) {
      e.preventDefault();
      input.focus();
      input.select();
    }
  }
  protected readonly suggestions = signal<ItemSuggestionView[]>([]);
  private debounce: ReturnType<typeof setTimeout> | undefined;
  private requestId = 0;

  protected suggest(value: string): void {
    clearTimeout(this.debounce);
    const q = value.trim();
    if (q.length < 2) {
      this.suggestions.set([]);
      return;
    }
    this.debounce = setTimeout(() => {
      const id = ++this.requestId;
      this.api
        .invoke(autocompleteItems, { q, limit: 8 })
        .then((s) => id === this.requestId && this.suggestions.set(s))
        .catch(() => this.suggestions.set([]));
    }, 200);
  }

  protected open(event: MatAutocompleteSelectedEvent): void {
    const s = event.option.value as ItemSuggestionView;
    this.suggestions.set([]);
    this.router.navigate(['/h', s.hobby, 'items', s.id]);
  }

  protected go(value: string): void {
    this.suggestions.set([]);
    this.router.navigate(['/search'], { queryParams: { q: value.trim() || null } });
  }
}
