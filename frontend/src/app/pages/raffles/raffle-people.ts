import { Component, inject, model, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { searchPeople } from '../../api/fn/social-controller/search-people';
import { RaffleWinnerView } from '../../api/models/raffle-winner-view';
import { problemKey } from '../../core/errors/problem';

/** Elegir una a una a las personas de un sorteo (ADR-327): se buscan por nombre y quedan como chips. */
@Component({
  selector: 'hc-raffle-people',
  imports: [
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <mat-form-field class="hc-search" subscriptSizing="dynamic">
        <mat-label>{{ t('raffles.findPeople') }}</mat-label>
        <mat-icon matPrefix>person_search</mat-icon>
        <input
          matInput
          autocomplete="off"
          [value]="query()"
          (input)="find($any($event.target).value)"
          (keydown.enter)="$event.preventDefault()"
        />
      </mat-form-field>
      @if (error(); as e) {
        <p class="error" role="alert">{{ t(e) }}</p>
      }
      @if (found().length) {
        <ul>
          @for (u of found(); track u.username) {
            <li>
              <button
                mat-button
                type="button"
                (click)="add(u)"
                [attr.aria-label]="t('listShare.addPerson', { user: u.username })"
              >
                <mat-icon>person_add</mat-icon>{{ u.displayName }} · {{ '@' + u.username }}
              </button>
            </li>
          }
        </ul>
      } @else if (searched()) {
        <p class="muted">{{ t('friends.noResults') }}</p>
      }
      @if (people().length) {
        <mat-chip-set [attr.aria-label]="t('raffles.access.SELECTED')">
          @for (p of people(); track p.username) {
            <mat-chip (removed)="remove(p)">
              {{ '@' + p.username }}
              <button
                matChipRemove
                type="button"
                [attr.aria-label]="t('listShare.remove', { user: p.username })"
              >
                <mat-icon>close</mat-icon>
              </button>
            </mat-chip>
          }
        </mat-chip-set>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 8px;
      margin: 4px 0 12px;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
      max-height: 220px;
      overflow-y: auto;
    }
    p {
      margin: 0;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .error {
      color: var(--mat-sys-error);
    }
  `,
})
export class RafflePeople {
  readonly people = model.required<RaffleWinnerView[]>();
  private readonly api = inject(Api);
  protected readonly query = signal('');
  protected readonly found = signal<RaffleWinnerView[]>([]);
  protected readonly searched = signal(false);
  protected readonly error = signal<string | null>(null);
  private timer?: ReturnType<typeof setTimeout>;

  protected find(text: string): void {
    this.query.set(text);
    clearTimeout(this.timer);
    const q = text.trim();
    if (q.length < 2) return this.show([], false);
    this.timer = setTimeout(() => {
      this.api
        .invoke(searchPeople, { q })
        .then((r) => {
          if (this.query().trim() !== q) return;
          const taken = new Set(this.people().map((p) => p.username));
          this.show(
            r
              .filter((p) => !taken.has(p.user.username))
              .map(({ user: u }) => ({
                username: u.username,
                displayName: u.displayName || u.username,
                avatarUrl: u.avatarUrl,
              })),
            true,
          );
        })
        .catch((e) => this.error.set(problemKey(e)));
    }, 250);
  }

  private show(list: RaffleWinnerView[], searched: boolean): void {
    this.error.set(null);
    this.found.set(list);
    this.searched.set(searched);
  }

  protected add(p: RaffleWinnerView): void {
    this.people.update((l) => [...l, p]);
    this.query.set('');
    this.show([], false);
  }

  protected remove(p: RaffleWinnerView): void {
    this.people.update((l) => l.filter((x) => x.username !== p.username));
  }
}
