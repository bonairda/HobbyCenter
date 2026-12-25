import { Component, Directive, ElementRef, inject, OnDestroy, signal } from '@angular/core';
import { NgControl } from '@angular/forms';
import { Overlay, OverlayRef } from '@angular/cdk/overlay';
import { ComponentPortal } from '@angular/cdk/portal';
import { Api } from '../api/api';
import { searchPeople } from '../api/fn/social-controller/search-people';
import { UserSummaryView } from '../api/models/user-summary-view';
import { Avatar } from './avatar';

/** La lista de personas que sale bajo el campo. */
@Component({
  selector: 'hc-mention-list',
  imports: [Avatar],
  template: `
    @for (u of people(); track u.username; let i = $index) {
      <button
        type="button"
        role="option"
        tabindex="-1"
        [attr.aria-selected]="i === active()"
        [class.on]="i === active()"
        (mousedown)="$event.preventDefault(); pick(u)"
      >
        <hc-avatar
          [url]="u.avatarUrl"
          [frame]="u.avatarFrame"
          [name]="u.displayName || u.username"
          [size]="28"
        />
        <span
          >{{ u.displayName || u.username }} <small>&#64;{{ u.username }}</small></span
        >
      </button>
    }
  `,
  host: { role: 'listbox' },
  styles: `
    :host {
      display: block;
      min-width: 220px;
      padding: 4px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-high);
      box-shadow: var(--mat-sys-level2);
    }
    button {
      display: flex;
      align-items: center;
      gap: 8px;
      width: 100%;
      min-height: 44px;
      padding: 4px 8px;
      border: 0;
      border-radius: var(--hc-radius-sm);
      background: none;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-medium);
      text-align: left;
      cursor: pointer;
      &.on,
      &:hover {
        background: var(--mat-sys-secondary-container);
        color: var(--mat-sys-on-secondary-container);
      }
    }
    small {
      opacity: 0.8;
    }
  `,
})
export class MentionList {
  readonly people = signal<UserSummaryView[]>([]);
  readonly active = signal(0);
  pick: (u: UserSummaryView) => void = () => undefined;
}

/**
 * Sugiere personas al escribir «@» en un campo de texto (ADR-193). Con las flechas y Intro, o
 * tocando; Escape la cierra.
 */
@Directive({
  selector: 'textarea[hcMentions], input[hcMentions]',
  host: {
    '(input)': 'look()',
    '(click)': 'look()',
    '(blur)': 'close()',
    '(keydown)': 'key($event)',
  },
})
export class Mentions implements OnDestroy {
  private readonly el = inject<ElementRef<HTMLTextAreaElement | HTMLInputElement>>(ElementRef);
  private readonly overlay = inject(Overlay);
  private readonly api = inject(Api);
  private readonly control = inject(NgControl, { optional: true });
  private ref: OverlayRef | null = null;
  private list: MentionList | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private turn = 0;

  /** Lo que se está escribiendo detrás de la «@», hasta el cursor. */
  private word(): string | null {
    const el = this.el.nativeElement;
    const before = el.value.slice(0, el.selectionStart ?? el.value.length);
    return /(?:^|[\s(¡¿])@([\w.]{1,30})$/.exec(before)?.[1] ?? null;
  }

  protected look(): void {
    clearTimeout(this.timer);
    const q = this.word();
    if (!q || q.length < 2) {
      this.close();
      return;
    }
    const turn = ++this.turn;
    this.timer = setTimeout(() => {
      this.api
        .invoke(searchPeople, { q })
        .then((found) => {
          if (turn !== this.turn) return;
          if (found.length) this.show(found.slice(0, 6).map((p) => p.user));
          else this.close();
        })
        .catch(() => undefined);
    }, 200);
  }

  private show(people: UserSummaryView[]): void {
    if (!this.ref) {
      this.ref = this.overlay.create({
        positionStrategy: this.overlay
          .position()
          .flexibleConnectedTo(this.el)
          .withPositions([
            { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top' },
            { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom' },
          ]),
        scrollStrategy: this.overlay.scrollStrategies.reposition(),
      });
      this.list = this.ref.attach(new ComponentPortal(MentionList)).instance;
      this.list.pick = (u) => this.pick(u);
    }
    this.list!.people.set(people);
    this.list!.active.set(0);
  }

  private pick(u: UserSummaryView): void {
    const el = this.el.nativeElement;
    const at = el.selectionStart ?? el.value.length;
    const start = at - (this.word()?.length ?? 0);
    const value = el.value.slice(0, start) + u.username + ' ' + el.value.slice(at);
    const cursor = start + u.username.length + 1;
    el.value = value;
    this.control?.control?.setValue(value);
    el.setSelectionRange(cursor, cursor);
    this.close();
  }

  protected key(event: Event): void {
    const list = this.list;
    if (!list) return;
    const e = event as KeyboardEvent;
    const n = list.people().length;
    if (e.key === 'ArrowDown') list.active.update((i) => (i + 1) % n);
    else if (e.key === 'ArrowUp') list.active.update((i) => (i + n - 1) % n);
    else if (e.key === 'Enter' || e.key === 'Tab') this.pick(list.people()[list.active()]);
    else if (e.key === 'Escape') this.close();
    else return;
    e.preventDefault();
    e.stopImmediatePropagation();
  }

  protected close(): void {
    clearTimeout(this.timer);
    this.turn++;
    this.ref?.dispose();
    this.ref = null;
    this.list = null;
  }

  ngOnDestroy(): void {
    this.close();
  }
}
