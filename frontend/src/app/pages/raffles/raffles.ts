import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { enterRaffle } from '../../api/fn/raffle-controller/enter-raffle';
import { leaveRaffle } from '../../api/fn/raffle-controller/leave-raffle';
import { listHostedRaffles } from '../../api/fn/raffle-controller/list-hosted-raffles';
import { listRaffles } from '../../api/fn/raffle-controller/list-raffles';
import { RaffleView } from '../../api/models/raffle-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { EmptyState, SkeletonGrid } from '../../shared/states';
import { RafflePoster } from './raffle-poster';

/** Sorteos (/raffles, ADR-323): los abiertos para mí y los terminados en los que participé. */
@Component({
  selector: 'hc-raffles',
  imports: [
    DatePipe,
    EmptyState,
    MatButtonModule,
    MatIconModule,
    RafflePoster,
    RouterLink,
    SkeletonGrid,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">{{ t('raffles.title') }}</h1>
        @if (organizer()) {
          <a mat-stroked-button routerLink="/raffles/mine">
            <mat-icon>edit_note</mat-icon>{{ t('raffles.mine') }}
          </a>
        }
      </div>
      @if (list(); as raffles) {
        <div class="grid">
          @for (r of raffles; track r.id) {
            <article class="hc-rise">
              <hc-raffle-poster [title]="r.title" [text]="r.text" [image]="r.imageUrl" />
              @if (r.host; as host) {
                <a class="host" [routerLink]="host.url">{{
                  t('raffles.by', { name: host.name })
                }}</a>
              }
              <p class="facts">
                <span
                  ><mat-icon aria-hidden="true">event</mat-icon
                  >{{
                    t(r.open ? 'raffles.until' : 'raffles.ended', {
                      date: (r.endsAt | date: 'medium' : undefined : lang.current()),
                    })
                  }}</span
                >
                <span
                  ><mat-icon aria-hidden="true">groups</mat-icon
                  >{{ t('raffles.entries', { count: r.entries }) }}</span
                >
                <span
                  ><mat-icon aria-hidden="true">redeem</mat-icon
                  >{{ t('raffles.prizes', { count: r.prizes }) }}</span
                >
                @if (r.access !== 'OPEN') {
                  <span
                    ><mat-icon aria-hidden="true">{{
                      r.access === 'PREMIUM' ? 'workspace_premium' : 'mail'
                    }}</mat-icon
                    >{{ t('raffles.badge.' + r.access) }}</span
                  >
                }
              </p>
              @if (r.won) {
                <p class="won" role="status">
                  <mat-icon aria-hidden="true">celebration</mat-icon
                  >{{ r.host ? t('raffles.wonHost', { name: r.host.name }) : t('raffles.won') }}
                </p>
              }
              @if (r.drawn) {
                <p class="winners">
                  {{ t(r.winners.length ? 'raffles.winners' : 'raffles.noWinners') }}
                  @for (w of r.winners; track w.username) {
                    <a [routerLink]="['/u', w.username]">{{ w.displayName }}</a>
                  }
                </p>
              }
              @if (r.terms) {
                <details>
                  <summary>{{ t('raffles.terms') }}</summary>
                  <p>{{ r.terms }}</p>
                </details>
              }
              <div class="buttons">
                @if (r.open && !r.own) {
                  @if (r.entered) {
                    <span class="in"
                      ><mat-icon aria-hidden="true">check_circle</mat-icon
                      >{{ t('raffles.entered') }}</span
                    >
                    <button mat-button type="button" [disabled]="busy()" (click)="toggle(r)">
                      {{ t('raffles.leave') }}
                    </button>
                  } @else {
                    <button mat-flat-button type="button" [disabled]="busy()" (click)="toggle(r)">
                      {{ t('raffles.enter') }}
                    </button>
                  }
                }
                @if (r.link; as link) {
                  @if (link.startsWith('/')) {
                    <a mat-button [routerLink]="link">{{ t('raffles.more') }}</a>
                  } @else {
                    <a mat-button [href]="link" target="_blank" rel="noopener noreferrer">{{
                      t('raffles.more')
                    }}</a>
                  }
                }
              </div>
            </article>
          } @empty {
            <hc-empty-state icon="redeem" [title]="t('raffles.empty')" />
          }
        </div>
      } @else {
        <hc-skeleton-grid />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 12px;
      align-items: flex-start;
    }
    .host {
      margin: 6px 20px 0;
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-primary);
      overflow-wrap: anywhere;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(340px, 100%), 1fr));
      gap: 16px;
    }
    article {
      display: flex;
      flex-direction: column;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      overflow: hidden;
    }
    .facts,
    .won,
    .winners,
    details {
      margin: 12px 20px 0;
    }
    .facts {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 16px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
    .facts span,
    .won,
    .in {
      display: inline-flex;
      align-items: center;
      gap: 6px;
    }
    mat-icon {
      flex: none;
    }
    .won {
      padding: 10px 12px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-primary-container);
      color: var(--mat-sys-on-primary-container);
      font: var(--mat-sys-title-small);
    }
    .winners {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 10px;
    }
    details p {
      white-space: pre-line;
      overflow-wrap: anywhere;
      font: var(--mat-sys-body-small);
    }
    .in {
      color: var(--mat-sys-primary);
      font: var(--mat-sys-label-large);
    }
    .buttons {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
      margin-top: auto;
      padding: 16px 20px;
    }
  `,
})
export class Raffles {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly lang = inject(LanguageService);
  protected readonly list = signal<RaffleView[] | null>(null);
  protected readonly busy = signal(false);
  /** Puede organizar los suyos (ADR-326). */
  protected readonly organizer = signal(false);

  constructor() {
    this.api
      .invoke(listHostedRaffles)
      .then((h) => this.organizer.set(!h.blocked || h.raffles.length > 0))
      .catch(() => undefined);
    this.api
      .invoke(listRaffles)
      .then((r) => this.list.set(r))
      .catch((e) => {
        this.list.set([]);
        this.error(e);
      });
  }

  protected toggle(r: RaffleView): void {
    this.busy.set(true);
    this.api
      .invoke(r.entered ? leaveRaffle : enterRaffle, { id: r.id })
      .then((next) => this.list.update((l) => l?.map((x) => (x.id === r.id ? next : x)) ?? null))
      .catch((e) => this.error(e))
      .finally(() => this.busy.set(false));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
