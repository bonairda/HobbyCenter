import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getSteamSettings } from '../../api/fn/steam-controller/get-steam-settings';
import { updateSteamSettings } from '../../api/fn/steam-controller/update-steam-settings';
import { SteamSettingsView } from '../../api/models/steam-settings-view';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';

/** Clave de Steam del servidor (ADR-133), en Integraciones. La guardada no se recibe nunca. */
@Component({
  selector: 'hc-steam-settings',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    @if (settings(); as s) {
      <mat-card appearance="outlined" class="card" *transloco="let t">
        <mat-card-header>
          <mat-icon matCardAvatar>sports_esports</mat-icon>
          <mat-card-title>{{ t('steam.admin.title') }}</mat-card-title>
          <mat-card-subtitle>
            {{ t(s.hasApiKey ? 'steam.admin.saved' : 'steam.admin.missing') }} ·
            {{ t('steam.admin.accounts', { count: s.accounts }) }}
          </mat-card-subtitle>
        </mat-card-header>
        <mat-card-content>
          <p>
            {{ t('steam.admin.lead') }}
            <a
              href="https://steamcommunity.com/dev/apikey"
              target="_blank"
              rel="noopener noreferrer"
              >{{ t('steam.admin.get') }}</a
            >
          </p>
          <form class="row" (ngSubmit)="save()">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('steam.admin.key') }}</mat-label>
              <input
                matInput
                type="password"
                autocomplete="off"
                name="steamKey"
                [(ngModel)]="key"
                [placeholder]="s.hasApiKey ? '••••••••' : ''"
              />
            </mat-form-field>
            <button mat-flat-button type="submit" [disabled]="busy() || !key.trim()">
              {{ t('common.save') }}
            </button>
            @if (s.hasApiKey) {
              <button mat-button type="button" (click)="remove()" [disabled]="busy()">
                {{ t('steam.admin.remove') }}
              </button>
            }
          </form>
        </mat-card-content>
      </mat-card>
    }
  `,
  styles: `
    .card {
      margin-bottom: 24px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
    }
  `,
})
export class SteamSettings implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly settings = signal<SteamSettingsView | null>(null);
  protected readonly busy = signal(false);
  protected key = '';

  ngOnInit(): void {
    this.api
      .invoke(getSteamSettings)
      .then((s) => this.settings.set(s))
      .catch(() => undefined);
  }

  protected save(): Promise<void> {
    return this.update(this.key.trim());
  }

  protected async remove(): Promise<void> {
    const text = this.i18n.translate('steam.admin.removeConfirm');
    if (await this.dialogs.confirm(text, { danger: true })) await this.update('');
  }

  private async update(apiKey: string): Promise<void> {
    this.busy.set(true);
    try {
      this.settings.set(await this.api.invoke(updateSteamSettings, { body: { apiKey } }));
      this.key = '';
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }
}
