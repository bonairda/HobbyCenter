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
import { listMemberListKeys } from '../../api/fn/member-list-controller/list-member-list-keys';
import { updateMemberListKey } from '../../api/fn/member-list-controller/update-member-list-key';
import { MemberListKeyView } from '../../api/models/member-list-key-view';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';

/** Dónde se saca la clave gratuita de cada web. */
const LINKS: Record<string, string> = {
  MYANIMELIST: 'https://myanimelist.net/apiconfig',
  TRAKT: 'https://trakt.tv/oauth/applications',
};

/** Claves para traer listas de otras webs (ADR-135), en Integraciones. Las guardadas no se reciben. */
@Component({
  selector: 'hc-member-list-settings',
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
    @if (keys().length) {
      <mat-card appearance="outlined" class="card" *transloco="let t">
        <mat-card-header>
          <mat-icon matCardAvatar>playlist_add_check</mat-icon>
          <mat-card-title>{{ t('memberLists.title') }}</mat-card-title>
          <mat-card-subtitle>{{ t('memberLists.subtitle') }}</mat-card-subtitle>
        </mat-card-header>
        <mat-card-content>
          <p>{{ t('memberLists.lead') }}</p>
          @for (k of keys(); track k.source) {
            <form class="row" (ngSubmit)="save(k.source)">
              <mat-form-field subscriptSizing="dynamic">
                <mat-label>{{ t('memberLists.key', { name: k.name }) }}</mat-label>
                <input
                  matInput
                  type="password"
                  autocomplete="off"
                  [name]="k.source"
                  [(ngModel)]="values[k.source]"
                  [placeholder]="k.hasKey ? '••••••••' : ''"
                />
              </mat-form-field>
              <button
                mat-flat-button
                type="submit"
                [disabled]="busy() || !(values[k.source] || '').trim()"
                [attr.aria-label]="t('memberLists.saveKey', { name: k.name })"
              >
                {{ t('common.save') }}
              </button>
              @if (k.hasKey) {
                <button mat-button type="button" (click)="remove(k)" [disabled]="busy()">
                  {{ t('memberLists.remove') }}
                </button>
              } @else {
                <a mat-button [href]="links[k.source]" target="_blank" rel="noopener noreferrer">{{
                  t('memberLists.get', { name: k.name })
                }}</a>
              }
            </form>
          }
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
      margin-top: 12px;
    }
  `,
})
export class MemberListSettings implements OnInit {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly links = LINKS;
  protected readonly keys = signal<MemberListKeyView[]>([]);
  protected readonly busy = signal(false);
  protected values: Record<string, string> = {};

  ngOnInit(): void {
    this.api
      .invoke(listMemberListKeys)
      .then((keys) => this.keys.set(keys))
      .catch(() => undefined);
  }

  protected save(source: string): Promise<void> {
    return this.update(source, (this.values[source] ?? '').trim());
  }

  protected async remove(k: MemberListKeyView): Promise<void> {
    const text = this.i18n.translate('memberLists.removeConfirm', { name: k.name });
    if (await this.dialogs.confirm(text, { danger: true })) await this.update(k.source, '');
  }

  private async update(source: string, apiKey: string): Promise<void> {
    this.busy.set(true);
    try {
      this.keys.set(await this.api.invoke(updateMemberListKey, { source, body: { apiKey } }));
      this.values[source] = '';
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2000 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }
}
