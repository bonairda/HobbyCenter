import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';

/** Página de error genérica: 404, sin permiso (forbidden) o feature no incluida (upgrade). */
@Component({
  selector: 'hc-not-found',
  imports: [RouterLink, MatButtonModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @let key = kind() ?? 'notFound';
      <h1>{{ t(key + '.title') }}</h1>
      <p>{{ t(key + '.text') }}</p>
      <div class="actions">
        @if (key === 'upgrade') {
          <a mat-flat-button routerLink="/premium">{{ t('upgrade.seePremium') }}</a>
        }
        <a mat-stroked-button routerLink="/">{{ t('notFound.back') }}</a>
      </div>
    </ng-container>
  `,
  styles: `
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
  `,
})
export class NotFound {
  /** Viene de route data (withComponentInputBinding). */
  readonly kind = input<'forbidden' | 'upgrade' | undefined>();
}
