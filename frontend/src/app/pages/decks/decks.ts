import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createDeck } from '../../api/fn/decks-controller/create-deck';
import { listMyDecks } from '../../api/fn/decks-controller/list-my-decks';
import { DeckSummaryView } from '../../api/models/deck-summary-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState, SkeletonGrid } from '../../shared/states';

/** Mis mazos de un juego de cartas (ADR-250). */
@Component({
  selector: 'hc-decks',
  imports: [
    DatePipe,
    EmptyState,
    MatButtonModule,
    MatIconModule,
    RouterLink,
    SkeletonGrid,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">{{ t('decks.title') }}</h1>
        @if (decks()?.length) {
          <div class="actions">
            <button mat-flat-button (click)="create()">
              <mat-icon>add</mat-icon>{{ t('decks.new') }}
            </button>
          </div>
        }
      </div>
      @if (decks(); as list) {
        <div class="grid">
          @for (d of list; track d.id) {
            <a class="deck hc-rise" [routerLink]="['/h', hobby(), 'decks', d.id]">
              <span class="covers" aria-hidden="true">
                @for (c of d.covers; track c) {
                  <img [src]="c" alt="" loading="lazy" />
                } @empty {
                  <mat-icon>style</mat-icon>
                }
              </span>
              <span class="text">
                <strong>{{ d.name }}</strong>
                <span>{{ t('decks.cards', { count: d.cards }) }}</span>
                <span [class.done]="d.cards && !d.missing">{{
                  d.missing
                    ? t('decks.missing', { count: d.missing })
                    : t(d.cards ? 'decks.complete' : 'decks.empty')
                }}</span>
                <small>{{ d.updatedAt | date: 'mediumDate' : '' : language.current() }}</small>
              </span>
            </a>
          }
        </div>
        @if (!list.length) {
          <hc-empty-state
            icon="style"
            [title]="t('decks.emptyTitle')"
            [text]="t('decks.emptyText')"
          >
            <button mat-flat-button (click)="create()">
              <mat-icon>add</mat-icon>{{ t('decks.new') }}
            </button>
          </hc-empty-state>
        }
      } @else {
        <hc-skeleton-grid [count]="3" layout="list" />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
      margin-bottom: 16px;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(280px, 100%), 1fr));
      gap: 12px;
    }
    .deck {
      display: flex;
      align-items: center;
      gap: 16px;
      padding: 12px 16px;
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container);
      color: inherit;
      text-decoration: none;
    }
    .covers {
      display: flex;
      flex: none;
      align-items: center;
      justify-content: center;
      width: 104px;
      height: 84px;
      color: var(--mat-sys-on-surface-variant);
      img {
        width: 56px;
        height: 78px;
        object-fit: contain;
        transform: rotate(-8deg);
      }
      img + img {
        margin-left: -36px;
        transform: none;
      }
      img + img + img {
        transform: rotate(8deg);
      }
    }
    .text {
      display: grid;
      gap: 2px;
      min-width: 0;
      strong {
        font: var(--mat-sys-title-medium);
        overflow-wrap: anywhere;
      }
      span,
      small {
        color: var(--mat-sys-on-surface-variant);
      }
      .done {
        color: var(--mat-sys-primary);
      }
    }
  `,
})
export class Decks {
  readonly hobby = input.required<string>();
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly sections = inject(HobbySections);
  private readonly dialogs = inject(Dialogs);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  protected readonly decks = signal<DeckSummaryView[] | null>(null);

  constructor() {
    effect(() => {
      const hobby = this.hobby();
      const section = this.sections.current(hobby)?.code;
      untracked(() => {
        this.decks.set(null);
        this.api
          .invoke(listMyDecks, { hobby, section })
          .then((d) => this.decks.set(d))
          .catch((e) => {
            this.decks.set([]);
            this.fail(e);
          });
      });
    });
  }

  protected async create(): Promise<void> {
    const name = await this.dialogs.prompt({
      title: this.i18n.translate('decks.new'),
      label: this.i18n.translate('decks.name'),
      maxLength: 100,
      confirmKey: 'common.create',
    });
    if (!name) return;
    try {
      const hobby = this.hobby();
      const section = this.sections.current(hobby)?.code;
      const deck = await this.api.invoke(createDeck, { hobby, body: { name, section } });
      await this.router.navigate(['/h', hobby, 'decks', deck.id]);
    } catch (e) {
      this.fail(e);
    }
  }

  private fail(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
