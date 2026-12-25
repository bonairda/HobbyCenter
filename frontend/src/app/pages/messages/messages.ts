import { Component, DestroyRef, effect, inject, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterOutlet } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { onDesktop } from '../../shared/screen';
import { Inbox } from './inbox';

/** Lo que hay al lado de la lista mientras no se abre un chat (solo en el ordenador). */
@Component({
  selector: 'hc-no-chat',
  imports: [MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <mat-icon aria-hidden="true">forum</mat-icon>
      <p>{{ t('messages.pick') }}</p>
    </ng-container>
  `,
  styles: `
    :host {
      flex: 1;
      display: grid;
      place-content: center;
      justify-items: center;
      color: var(--mat-sys-on-surface-variant);
    }
    mat-icon {
      font-size: 48px;
      width: 48px;
      height: 48px;
      opacity: 0.6;
    }
  `,
})
export class NoChat {}

/**
 * Mensajes (ADR-313): la lista de chats y el que está abierto, a la vez en el ordenador; en una
 * pantalla más estrecha, uno de los dos, y en el móvil el chat ocupa también el sitio de la barra de
 * abajo.
 */
@Component({
  selector: 'hc-messages',
  imports: [RouterOutlet, Inbox],
  template: `
    @if (wide() || !open()) {
      <hc-inbox [class.side]="wide()" [selected]="open()" />
    }
    <div class="chat" [class.closed]="!wide() && !open()">
      <router-outlet (activate)="activated($event)" (deactivate)="open.set(null)" />
    </div>
  `,
  styles: `
    :host {
      display: block;
    }
    :host(.fixed) {
      display: flex;
      box-sizing: border-box;
      /* Lo que deja la barra de arriba y el margen de la página */
      height: calc(100dvh - 64px - 48px);
      min-height: 360px;
    }
    .side {
      flex: none;
      box-sizing: border-box;
      width: 340px;
      padding-right: 16px;
      margin-right: 16px;
      overflow-y: auto;
      border-right: 1px solid var(--mat-sys-outline-variant);
    }
    .chat {
      flex: 1;
      min-width: 0;
      display: flex;
    }
    .chat.closed {
      display: none;
    }
    @media (max-width: 767.98px) {
      :host(.fixed) {
        height: calc(100dvh - 56px - 32px - env(safe-area-inset-top, 0px));
      }
    }
  `,
  host: { '[class.fixed]': 'wide() || !!open()' },
})
export class Messages {
  protected readonly wide = onDesktop();
  /** Chat abierto: su componente, para saber cuál marcar en la lista. */
  protected readonly open = signal<{ id: () => string | undefined } | null>(null);

  constructor() {
    const root = document.documentElement.classList;
    effect(() => void root.toggle('hc-chatting', !!this.open()));
    inject(DestroyRef).onDestroy(() => root.remove('hc-chatting'));
  }

  protected activated(page: unknown): void {
    this.open.set(page instanceof NoChat ? null : (page as { id: () => string | undefined }));
  }
}
