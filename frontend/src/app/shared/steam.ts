import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../api/api';
import { getMySteamItem } from '../api/fn/steam-controller/get-my-steam-item';
import { listMySteamAchievements } from '../api/fn/steam-controller/list-my-steam-achievements';
import { SteamAchievementView } from '../api/models/steam-achievement-view';
import { SteamGameView } from '../api/models/steam-game-view';
import { LanguageService } from '../core/i18n/language.service';

/** Tiempo jugado, como lo enseña Steam: minutos hasta la hora y, desde ahí, horas con un decimal. */
export function hours(minutes: number, lang: string): string {
  if (minutes < 60) return `${minutes} min`;
  const h = minutes / 60;
  return `${new Intl.NumberFormat(lang, { maximumFractionDigits: h < 100 ? 1 : 0 }).format(h)} h`;
}

/** Logros de un juego de Steam (ADR-133): los conseguidos, con su fecha, y los que faltan. */
@Component({
  selector: 'hc-steam-achievements',
  imports: [DatePipe, MatIconModule, MatProgressBarModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (failed()) {
        <p class="muted">{{ t('errors.generic') }}</p>
      } @else {
        @if (list(); as achievements) {
          <ul>
            @for (a of achievements; track a.id) {
              <li [class.locked]="!a.unlocked">
                <mat-icon aria-hidden="true">{{ a.unlocked ? 'emoji_events' : 'lock' }}</mat-icon>
                <div>
                  <span>{{ a.name }}</span>
                  @if (a.description) {
                    <small>{{ a.description }}</small>
                  }
                  <small>
                    @if (a.unlockedAt) {
                      {{ a.unlockedAt | date: 'mediumDate' : undefined : language.current() }}
                    } @else {
                      {{ t(a.unlocked ? 'steam.unlocked' : 'steam.locked') }}
                    }
                  </small>
                </div>
              </li>
            }
          </ul>
        } @else {
          <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('steam.achievements')" />
        }
      }
    </ng-container>
  `,
  styles: `
    ul {
      list-style: none;
      margin: 8px 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(240px, 100%), 1fr));
      gap: 8px 16px;
      max-height: 420px;
      overflow-y: auto;
    }
    li {
      display: flex;
      gap: 8px;
      min-width: 0;
    }
    li div {
      min-width: 0;
      overflow-wrap: anywhere;
    }
    mat-icon {
      flex: none;
      color: var(--mat-sys-primary);
    }
    .locked mat-icon,
    small,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    small {
      display: block;
      font: var(--mat-sys-body-small);
    }
  `,
})
export class SteamAchievements {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  readonly appId = input.required<string>();
  protected readonly list = signal<SteamAchievementView[] | null>(null);
  protected readonly failed = signal(false);

  constructor() {
    effect(() => {
      const appId = this.appId();
      untracked(() => {
        this.list.set(null);
        this.failed.set(false);
        this.api
          .invoke(listMySteamAchievements, { appId })
          .then((l) => appId === this.appId() && this.list.set(l))
          .catch(() => appId === this.appId() && this.failed.set(true));
      });
    });
  }
}

/** Lo que llevo en Steam de un item, en su ficha. No sale nada si no lo tengo allí. */
@Component({
  selector: 'hc-steam-item',
  imports: [DatePipe, MatButtonModule, MatIconModule, SteamAchievements, TranslocoDirective],
  template: `
    @if (game(); as g) {
      <section *transloco="let t">
        <h2>{{ t('steam.inSteam') }}</h2>
        <p>
          <strong>{{ g.minutes ? time(g.minutes) : t('steam.never') }}</strong>
          @if (g.lastPlayedAt) {
            <span class="muted">
              · {{ t('steam.lastPlayed') }}
              {{ g.lastPlayedAt | date: 'mediumDate' : undefined : language.current() }}</span
            >
          }
        </p>
        @if (g.achievements) {
          <button
            mat-stroked-button
            type="button"
            (click)="open.set(!open())"
            [attr.aria-expanded]="open()"
          >
            <mat-icon>emoji_events</mat-icon
            >{{ t('steam.achievementsCount', { unlocked: g.unlocked, total: g.achievements }) }}
          </button>
          @if (open()) {
            <hc-steam-achievements [appId]="g.appId" />
          }
        }
      </section>
    }
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class SteamItem {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  readonly itemId = input.required<string>();
  protected readonly game = signal<SteamGameView | null>(null);
  protected readonly open = signal(false);

  constructor() {
    effect(() => {
      const itemId = this.itemId();
      untracked(() => {
        this.game.set(null);
        this.open.set(false);
        this.api
          .invoke(getMySteamItem, { itemId })
          .then((g) => itemId === this.itemId() && this.game.set(g ?? null))
          .catch(() => undefined);
      });
    });
  }

  protected time(minutes: number): string {
    return hours(minutes, this.language.current());
  }
}
