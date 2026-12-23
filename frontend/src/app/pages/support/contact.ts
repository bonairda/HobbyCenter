import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getPublicSettings } from '../../api/fn/public-config-controller/get-public-settings';
import { PublicSettingsView } from '../../api/models/public-settings-view';
import { AuthService } from '../../core/auth/auth.service';

/**
 * Contacto (/contact, ADR-261): el correo y el texto que pone la administración en sus ajustes.
 * También sin sesión, para quien no consigue entrar.
 */
@Component({
  selector: 'hc-contact',
  imports: [RouterLink, MatButtonModule, MatIconModule, MatProgressBarModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('contact.title') }}</h1>
      @if (info(); as i) {
        @if (i.contactEmail; as email) {
          <p class="text">{{ i.contactText || t('contact.lead') }}</p>
          <section class="card">
            <mat-icon aria-hidden="true">mail</mat-icon>
            <strong class="email">{{ email }}</strong>
            <div class="actions">
              <a mat-flat-button [href]="'mailto:' + email + '?subject=HobbyCenter'">
                <mat-icon>send</mat-icon>{{ t('contact.write') }}
              </a>
              <button mat-stroked-button type="button" (click)="copy(email)">
                <mat-icon>content_copy</mat-icon>{{ t('contact.copy') }}
              </button>
            </div>
          </section>
        } @else {
          <p class="text">{{ t('contact.none') }}</p>
        }
        @if (member()) {
          <p>
            <a routerLink="/support">{{ t('contact.support') }}</a>
          </p>
        }
      } @else if (failed()) {
        <div class="notice error" role="alert">{{ t('contact.failed') }}</div>
      } @else {
        <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      max-width: 640px;
    }
    .text {
      white-space: pre-line;
      overflow-wrap: anywhere;
    }
    .card {
      display: grid;
      justify-items: center;
      gap: 12px;
      padding: 24px 16px;
      margin-bottom: 16px;
      text-align: center;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      > mat-icon {
        width: 40px;
        height: 40px;
        font-size: 40px;
        color: var(--mat-sys-primary);
      }
    }
    .email {
      font: var(--mat-sys-title-large);
      overflow-wrap: anywhere;
      user-select: all;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      justify-content: center;
      gap: 8px;
    }
  `,
})
export class Contact {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly member = inject(AuthService).isAuthenticated;
  protected readonly info = signal<PublicSettingsView | null>(null);
  protected readonly failed = signal(false);

  constructor() {
    this.api
      .invoke(getPublicSettings)
      .then((i) => this.info.set(i))
      .catch(() => this.failed.set(true));
  }

  protected async copy(email: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(email);
      this.snack.open(this.i18n.translate('contact.copied'), undefined, { duration: 2500 });
    } catch {
      // Sin permiso para el portapapeles: la dirección se puede seleccionar a mano
    }
  }
}
