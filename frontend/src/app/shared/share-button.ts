import { booleanAttribute, Component, inject, input } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { shareLink } from './files';

/** Compartir una página de la app: por mensaje a alguien de aquí, o su enlace donde sea (ADR-315). */
@Component({
  selector: 'hc-share-button',
  imports: [MatButtonModule, MatIconModule, MatMenuModule, MatTooltipModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (labelled()) {
        <button mat-stroked-button type="button" [matMenuTriggerFor]="menu">
          <mat-icon>share</mat-icon>{{ t('links.share') }}
        </button>
      } @else {
        <button
          mat-icon-button
          type="button"
          [matMenuTriggerFor]="menu"
          [matTooltip]="t('links.share')"
          [attr.aria-label]="t('links.share')"
        >
          <mat-icon>share</mat-icon>
        </button>
      }
      <mat-menu #menu="matMenu">
        <button mat-menu-item type="button" (click)="toChat()">
          <mat-icon>chat_bubble_outline</mat-icon>{{ t('links.byMessage') }}
        </button>
        <button mat-menu-item type="button" (click)="outside()">
          <mat-icon>link</mat-icon>{{ t('links.outside') }}
        </button>
      </mat-menu>
    </ng-container>
  `,
})
export class ShareButton {
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly title = input.required<string>();
  /** Ruta de la app ({@code /c/pokemon}). */
  readonly path = input.required<string>();
  /** Con su texto, entre otros botones que lo llevan. */
  readonly labelled = input(false, { transform: booleanAttribute });

  /** Se elige a quién y se abre su chat con el enlace puesto, a falta de darle a enviar. */
  protected async toChat(): Promise<void> {
    const { NewChatDialog } = await import('../pages/messages/new-chat-dialog');
    this.dialog
      .open(NewChatDialog, { width: '420px', maxWidth: '96vw' })
      .afterClosed()
      .subscribe((username?: string) => {
        if (!username) return;
        void this.router.navigate(['/messages', 'to', username], { state: { link: this.path() } });
      });
  }

  protected async outside(): Promise<void> {
    const url = location.origin + this.path();
    try {
      if (await shareLink(this.title(), url)) return;
      await navigator.clipboard.writeText(url);
      this.snack.open(this.i18n.translate('links.copied'), undefined, { duration: 3000 });
    } catch {
      // Sin permiso para copiar: nada que hacer
    }
  }
}
