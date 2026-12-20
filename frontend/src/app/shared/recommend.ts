import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { sendDirectMessage } from '../api/fn/messaging-controller/send-direct-message';
import { listMyFriends } from '../api/fn/social-controller/list-my-friends';
import { UserSummaryView } from '../api/models/user-summary-view';
import { problemCode } from '../core/errors/problem';

/** @param url dirección completa del item, que va en el mensaje */
export interface RecommendData {
  title: string;
  url: string;
}

/** Recomendar un item a una amistad: se le manda por mensaje, con su enlace (ADR-193). */
@Component({
  selector: 'hc-recommend-dialog',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('recommend.title', { title: data.title }) }}</h2>
      <mat-dialog-content class="content">
        @if (friends(); as list) {
          @if (list.length) {
            @if (error(); as code) {
              <p class="notice error" role="alert">{{ t('errors.' + code) }}</p>
            }
            <mat-form-field>
              <mat-label>{{ t('recommend.who') }}</mat-label>
              <mat-select [(ngModel)]="username">
                @for (u of list; track u.username) {
                  <mat-option [value]="u.username"
                    >{{ u.displayName || u.username }} (&#64;{{ u.username }})</mat-option
                  >
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('recommend.why') }}</mat-label>
              <textarea matInput rows="3" maxlength="1500" [(ngModel)]="text"></textarea>
            </mat-form-field>
          } @else {
            <p>{{ t('recommend.noFriends') }}</p>
            <a mat-stroked-button routerLink="/friends" mat-dialog-close>{{
              t('recommend.findFriends')
            }}</a>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        @if (friends()?.length) {
          <button mat-flat-button [disabled]="!username || sending()" (click)="send()">
            {{ t('messages.send') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(420px, 80vw);
    }
  `,
})
export class RecommendDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<RecommendDialog>);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly data = inject<RecommendData>(MAT_DIALOG_DATA);
  protected readonly friends = signal<UserSummaryView[] | null>(null);
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);
  protected username = '';
  protected text = this.i18n.translate('recommend.text', { title: this.data.title });

  constructor() {
    this.api
      .invoke(listMyFriends)
      .then((f) => this.friends.set(f.map((x) => x.user)))
      .catch(() => this.friends.set([]));
  }

  protected send(): void {
    this.sending.set(true);
    this.error.set(null);
    this.api
      .invoke(sendDirectMessage, {
        body: {
          username: this.username,
          body: (this.text.trim() + '\n' + this.data.url).trim(),
        },
      })
      .then(() => {
        this.snack.open(this.i18n.translate('recommend.sent'), undefined, { duration: 3000 });
        this.ref.close();
      })
      .catch((e) => this.error.set(problemCode(e)))
      .finally(() => this.sending.set(false));
  }
}
