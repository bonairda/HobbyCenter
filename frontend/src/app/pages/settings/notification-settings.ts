import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getMyNotificationPreferences, updateMyNotificationPreferences } from '../../api/functions';
import { NotificationPreferenceView } from '../../api/models/notification-preference-view';
import { problemKey } from '../../core/errors/problem';

/** Ajustes de notificaciones (/settings/notifications): qué tipos llegan a la bandeja. */
@Component({
  selector: 'hc-notification-settings',
  imports: [MatButtonModule, MatSlideToggleModule, TranslocoDirective],
  template: `
    <div class="form-grid" *transloco="let t">
      <p class="lead">{{ t('settings.notifications.lead') }}</p>
      @for (p of prefs(); track p.type) {
        <mat-slide-toggle [checked]="p.inApp" (change)="toggle(p.type, $event.checked)">
          {{ t('settings.notifications.type.' + p.type) }}
        </mat-slide-toggle>
      }
      <div class="actions">
        <button mat-flat-button (click)="save()" [disabled]="!dirty() || saving()">{{ t('common.save') }}</button>
      </div>
    </div>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-slide-toggle {
      margin: 8px 0;
    }
    .actions {
      margin-top: 16px;
    }
  `,
})
export class NotificationSettings implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly prefs = signal<NotificationPreferenceView[]>([]);
  protected readonly dirty = signal(false);
  protected readonly saving = signal(false);

  ngOnInit(): void {
    this.api.invoke(getMyNotificationPreferences).then((p) => this.prefs.set(p));
  }

  protected toggle(type: string, inApp: boolean): void {
    this.prefs.update((list) => list.map((p) => (p.type === type ? { ...p, inApp } : p)));
    this.dirty.set(true);
  }

  protected save(): void {
    this.saving.set(true);
    this.api
      .invoke(updateMyNotificationPreferences, { body: this.prefs() })
      .then((p) => {
        this.prefs.set(p);
        this.dirty.set(false);
        this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
      })
      .catch((e) => this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }))
      .finally(() => this.saving.set(false));
  }
}
