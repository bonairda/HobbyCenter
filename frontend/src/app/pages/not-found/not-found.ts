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
      <a mat-stroked-button routerLink="/">{{ t('notFound.back') }}</a>
    </ng-container>
  `,
})
export class NotFound {
  /** Viene de route data (withComponentInputBinding). */
  readonly kind = input<'forbidden' | 'upgrade' | undefined>();
}
