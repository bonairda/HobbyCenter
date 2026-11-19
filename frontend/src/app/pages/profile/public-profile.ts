import { Component, effect, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { publicProfile } from '../../api/functions';
import { PublicProfileView } from '../../api/models/public-profile-view';
import { LanguageService } from '../../core/i18n/language.service';

/** Perfil público /u/:username (respeta la visibilidad del perfil). */
@Component({
  selector: 'hc-public-profile',
  imports: [DatePipe, MatCardModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (profile(); as p) {
        <mat-card appearance="outlined" class="card">
          <mat-card-content>
            <div class="head">
              <div class="avatar" aria-hidden="true">{{ (p.displayName || p.username).charAt(0).toUpperCase() }}</div>
              <div>
                <h1>{{ p.displayName || p.username }}</h1>
                <p class="handle">&#64;{{ p.username }}</p>
              </div>
            </div>
            @if (p.restricted) {
              <p class="notice info"><mat-icon>lock</mat-icon> {{ t('profile.restricted') }}</p>
            } @else {
              @if (p.bio) {
                <p class="bio">{{ p.bio }}</p>
              }
              <p class="facts">
                @if (p.location) {
                  <span><mat-icon inline>place</mat-icon> {{ p.location }}</span>
                }
                @if (p.memberSince) {
                  <span>
                    <mat-icon inline>calendar_month</mat-icon>
                    {{ t('profile.memberSince', { date: (p.memberSince | date: 'longDate' : undefined : language.current()) }) }}
                  </span>
                }
              </p>
            }
          </mat-card-content>
        </mat-card>
      }
    </ng-container>
  `,
  styles: `
    .card {
      max-width: 640px;
    }
    .head {
      display: flex;
      gap: 16px;
      align-items: center;
    }
    .avatar {
      width: 64px;
      height: 64px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      font: var(--mat-sys-headline-medium);
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
    }
    h1 {
      font: var(--mat-sys-headline-small);
      margin: 0;
    }
    .handle {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
    .bio {
      white-space: pre-line;
      margin-top: 16px;
    }
    .facts {
      display: flex;
      gap: 16px;
      flex-wrap: wrap;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PublicProfile {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  readonly username = input.required<string>();
  protected readonly profile = signal<PublicProfileView | null>(null);
  protected readonly notFound = signal(false);

  constructor() {
    effect(() => {
      const username = this.username();
      this.notFound.set(false);
      this.api
        .invoke(publicProfile, { username })
        .then((p) => this.profile.set(p))
        .catch(() => this.notFound.set(true));
    });
  }
}
