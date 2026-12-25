import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { getUserAchievements } from '../../api/fn/engagement-controller/get-user-achievements';
import { AchievementView } from '../../api/models/achievement-view';
import { AuthService } from '../../core/auth/auth.service';
import { Avatar } from '../../shared/avatar';
import { avatarFrame } from '../../shared/avatar-frames';
import { EmptyState } from '../../shared/states';

/** Elegir marco (ADR-314): se ven todos sobre la propia foto; el que falta dice qué logro lo da. */
@Component({
  selector: 'hc-frames-dialog',
  imports: [
    Avatar,
    EmptyState,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('profile.look.frame') }}</h2>
      <mat-dialog-content>
        @if (failed()) {
          <hc-empty-state compact icon="cloud_off" [title]="t('errors.generic')" />
        }
        @if (frames(); as list) {
          <div class="grid">
            <button
              type="button"
              [class.on]="!me.avatarFrame"
              [attr.aria-pressed]="!me.avatarFrame"
              (click)="ref.close('')"
            >
              <hc-avatar [url]="me.avatarUrl" [name]="me.displayName" [size]="64" />
              <strong>{{ t('profile.look.noFrame') }}</strong>
            </button>
            @for (a of list; track a.code) {
              <button
                type="button"
                [class.on]="me.avatarFrame === a.frame"
                [class.locked]="!a.unlockedAt && !all"
                [disabled]="!a.unlockedAt && !all"
                [attr.aria-pressed]="me.avatarFrame === a.frame"
                (click)="ref.close(a.frame)"
              >
                <hc-avatar
                  [url]="me.avatarUrl"
                  [name]="me.displayName"
                  [frame]="a.frame"
                  [size]="64"
                />
                <strong>
                  @if (!a.unlockedAt && !all) {
                    <mat-icon inline aria-hidden="true">lock</mat-icon>
                  }
                  {{ a.name }}
                </strong>
                @if (!a.unlockedAt && !all) {
                  <small>{{ a.description }}</small>
                  <small class="count">{{ a.progress ?? 0 }} / {{ a.threshold }}</small>
                }
              </button>
            }
          </div>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(124px, 1fr));
      gap: 8px;
    }
    button:not([mat-button]) {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 4px;
      padding: 18px 8px 10px;
      border: 2px solid transparent;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-small);
      text-align: center;
      cursor: pointer;
    }
    button:not([mat-button]):not(:disabled):hover {
      background: color-mix(in srgb, var(--mat-sys-primary) 12%, var(--mat-sys-surface-container));
    }
    button.on {
      border-color: var(--mat-sys-primary);
    }
    button.locked {
      cursor: default;
      background: none;
      border: 2px dashed var(--mat-sys-outline-variant);
      hc-avatar {
        filter: grayscale(0.75);
        opacity: 0.65;
      }
    }
    strong {
      margin-top: 12px;
      font: var(--mat-sys-label-large);
    }
    small {
      color: var(--mat-sys-on-surface-variant);
      font: inherit;
    }
    .count {
      margin-top: auto;
      font-weight: 600;
    }
  `,
})
export class FramesDialog {
  /** Resuelve el código del marco, o '' para no llevar ninguno. */
  protected readonly ref = inject<MatDialogRef<FramesDialog, string>>(MatDialogRef);
  private readonly auth = inject(AuthService);
  protected readonly me = this.auth.me()!.profile;
  /** El equipo le ha desbloqueado todos (ADR-319). */
  protected readonly all = this.auth.hasFeature('profile.all_frames');
  protected readonly frames = signal<AchievementView[] | null>(null);
  protected readonly failed = signal(false);

  constructor() {
    inject(Api)
      .invoke(getUserAchievements, { username: this.auth.me()!.username })
      .then((a) => this.frames.set(a.achievements.filter((x) => avatarFrame(x.frame))))
      .catch(() => this.failed.set(true));
  }
}
