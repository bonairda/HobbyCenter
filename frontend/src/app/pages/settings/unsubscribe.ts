import { Component, inject, input, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { describeUnsubscribe } from '../../api/fn/notification-admin-controller/describe-unsubscribe';
import { unsubscribeEmail } from '../../api/fn/notification-admin-controller/unsubscribe-email';

/**
 * Baja de un tipo de email desde el enlace del propio email (/unsubscribe?token=). Pide
 * confirmación para que los antivirus que abren enlaces no den de baja por su cuenta.
 */
@Component({
  selector: 'hc-unsubscribe',
  imports: [RouterLink, MatButtonModule, TranslocoDirective],
  template: `
    <section class="auth-card" *transloco="let t">
      <h1>{{ t('unsubscribe.title') }}</h1>
      @switch (state()) {
        @case ('invalid') {
          <div class="notice error" role="alert">{{ t('unsubscribe.invalid') }}</div>
        }
        @case ('done') {
          <div class="notice info" role="status">
            {{ t('unsubscribe.done', { what: t(what()) }) }}
          </div>
          <p>
            <a routerLink="/settings/notifications">{{ t('unsubscribe.settings') }}</a>
          </p>
        }
        @case ('ready') {
          <p>{{ t('unsubscribe.question', { what: t(what()) }) }}</p>
          <button mat-flat-button (click)="confirm()">{{ t('unsubscribe.confirm') }}</button>
        }
      }
    </section>
  `,
})
export class Unsubscribe implements OnInit {
  private readonly api = inject(Api);
  readonly token = input<string>();
  protected readonly state = signal<'loading' | 'ready' | 'done' | 'invalid'>('loading');
  protected readonly what = signal('');

  ngOnInit(): void {
    const token = this.token();
    if (!token) {
      this.state.set('invalid');
      return;
    }
    this.api
      .invoke(describeUnsubscribe, { token })
      .then((r) => {
        this.what.set(this.label(r.scope));
        this.state.set('ready');
      })
      .catch(() => this.state.set('invalid'));
  }

  protected confirm(): void {
    this.api
      .invoke(unsubscribeEmail, { token: this.token()! })
      .then(() => this.state.set('done'))
      .catch(() => this.state.set('invalid'));
  }

  /** Clave de traducción del email del que se da de baja (se traduce en la plantilla). */
  private label(scope: string): string {
    return scope === 'DIGEST' ? 'unsubscribe.digest' : 'settings.notifications.type.' + scope;
  }
}
