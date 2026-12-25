import { Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink, UrlTree } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

/** Un trozo de lo que alguien ha escrito. */
export type TextPart =
  | { kind: 'text'; text: string }
  | { kind: 'mention'; text: string; username: string }
  | { kind: 'link'; text: string; url: string }
  | { kind: 'spoiler'; parts: TextPart[] };

const PIECES =
  /\|\|([\s\S]+?)\|\||(https?:\/\/[^\s<>"«»|]+)|(?<![\w@./-])@([a-z0-9_.]{2,29}[a-z0-9_])(?![\w@])/gi;

/** Lo que cierra la frase no es de la dirección: «(mira https://x.es/a).» */
function trimUrl(url: string): string {
  let end = url.replace(/[.,;:!?'*_]+$/, '');
  while (end.endsWith(')') && end.split(')').length > end.split('(').length) {
    end = end.slice(0, -1).replace(/[.,;:!?]+$/, '');
  }
  return end;
}

/** Separa un texto en enlaces, menciones, `||spoilers||` y lo demás. */
export function textParts(text: string): TextPart[] {
  const parts: TextPart[] = [];
  let from = 0;
  const plain = (to: number) => {
    if (to > from) parts.push({ kind: 'text', text: text.slice(from, to) });
  };
  for (const m of text.matchAll(PIECES)) {
    if (m.index < from) continue;
    plain(m.index);
    let length = m[0].length;
    if (m[1] !== undefined) {
      parts.push({ kind: 'spoiler', parts: textParts(m[1]) });
    } else if (m[2]) {
      const url = trimUrl(m[2]);
      length = url.length;
      parts.push({ kind: 'link', url, text: shortUrl(url) });
    } else {
      parts.push({ kind: 'mention', text: m[0], username: m[3].toLowerCase() });
    }
    from = m.index + length;
  }
  plain(text.length);
  return parts;
}

/** Sin «https://www.» y, si es larguísima, recortada. */
function shortUrl(url: string): string {
  const short = url.replace(/^https?:\/\/(www\.)?/i, '').replace(/\/$/, '');
  return short.length > 60 ? short.slice(0, 57) + '…' : short;
}

/**
 * Texto escrito por una persona (mensajes, foros, comentarios): los enlaces y las menciones se pueden
 * pulsar y los `||spoilers||` salen tapados hasta tocarlos (ADR-193). Nunca interpreta HTML.
 */
@Component({
  selector: 'hc-rich-text',
  imports: [RouterLink, TranslocoDirective],
  template: `@for (p of shown(); track $index) {
    @switch (p.kind) {
      @case ('mention') {
        <a [routerLink]="['/u', p.username]">{{ p.text }}</a>
      }
      @case ('link') {
        @if (own(p.url); as tree) {
          <a [routerLink]="tree">{{ titles()?.get(p.url) ?? p.text }}</a>
        } @else {
          <a [href]="p.url" target="_blank" rel="noopener noreferrer nofollow ugc">{{ p.text }}</a>
        }
      }
      @case ('spoiler') {
        <ng-container *transloco="let t">
          @if (open().has($index)) {
            <span class="seen"><hc-rich-text [parts]="p.parts" /></span>
          } @else {
            <button type="button" class="spoiler" (click)="reveal($index, $event)">
              {{ t('common.spoiler') }}
            </button>
          }
        </ng-container>
      }
      @default {
        <span [textContent]="p.text"></span>
      }
    }
  }`,
  styles: `
    a {
      color: inherit;
      text-decoration: underline;
      text-underline-offset: 2px;
      overflow-wrap: anywhere;
    }
    .spoiler {
      font: inherit;
      border: 0;
      padding: 0 8px;
      cursor: pointer;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-inverse-surface);
      color: var(--mat-sys-inverse-on-surface);
    }
    .seen {
      background: color-mix(in srgb, currentColor 10%, transparent);
      border-radius: var(--hc-radius-sm);
    }
  `,
})
export class RichText {
  private readonly router = inject(Router);
  readonly text = input<string | null | undefined>('');
  /** Ya separado (el interior de un spoiler). */
  readonly parts = input<TextPart[]>();
  /** Título de los enlaces que se conocen, por su dirección (ADR-315). */
  readonly titles = input<ReadonlyMap<string, string>>();
  protected readonly shown = computed(() => this.parts() ?? textParts(this.text() ?? ''));
  protected readonly open = signal<ReadonlySet<number>>(new Set());

  /** Un enlace a esta misma web se abre aquí, sin recargarla. */
  protected own(url: string): UrlTree | null {
    return url.startsWith(location.origin + '/')
      ? this.router.parseUrl(url.slice(location.origin.length))
      : null;
  }

  protected reveal(index: number, event: Event): void {
    event.preventDefault();
    event.stopPropagation();
    this.open.update((s) => new Set(s).add(index));
  }
}

/** Tapa lo seleccionado en el campo (o deja sitio para escribirlo). */
@Component({
  selector: 'hc-spoiler-button',
  imports: [MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <button *transloco="let t" mat-button type="button" (click)="wrap()">
      <mat-icon>visibility_off</mat-icon>{{ t('common.spoilerAdd') }}
    </button>
  `,
})
export class SpoilerButton {
  readonly field = input.required<HTMLTextAreaElement>();

  protected wrap(): void {
    const el = this.field();
    const from = el.selectionStart;
    const to = el.selectionEnd;
    el.value =
      el.value.slice(0, from) + '||' + el.value.slice(from, to) + '||' + el.value.slice(to);
    // Así se entera el formulario
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.focus();
    el.setSelectionRange(from + 2, to + 2);
  }
}
