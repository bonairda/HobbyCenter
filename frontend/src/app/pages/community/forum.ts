import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createTopic, getForumTopics } from '../../api/functions';
import { ForumPageView } from '../../api/models/forum-page-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

const PAGE = 20;

/** Un foro (/c/:slug/f/:forumId): topics (fijados primero) y abrir uno nuevo. */
@Component({
  selector: 'hc-forum',
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (error()) {
        <p class="notice error">{{ t('errors.' + error()) }}</p>
      } @else if (data(); as d) {
        <a class="back" [routerLink]="['/c', d.community.slug]"><mat-icon inline>arrow_back</mat-icon> {{ d.community.name }}</a>
        <header class="head">
          <h1 class="page-title">{{ d.forum.name }}</h1>
          @if (d.canPost) {
            <button mat-flat-button (click)="composing.set(!composing())"><mat-icon>add</mat-icon>{{ t('community.newTopic') }}</button>
          }
        </header>
        @if (d.forum.description) {
          <p class="muted">{{ d.forum.description }}</p>
        }
        @if (composing()) {
          <form class="box" (submit)="$event.preventDefault(); create()">
            <mat-form-field>
              <mat-label>{{ t('community.topicTitle') }}</mat-label>
              <input matInput name="title" [(ngModel)]="title" maxlength="200" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('community.message') }}</mat-label>
              <textarea matInput name="body" [(ngModel)]="body" rows="6" maxlength="10000"></textarea>
              <mat-hint>{{ t('community.mentionHint') }}</mat-hint>
            </mat-form-field>
            <div><button mat-flat-button type="submit">{{ t('community.publish') }}</button></div>
          </form>
        }
        <ul class="topics">
          @for (tp of d.topics; track tp.id) {
            <li>
              <a [routerLink]="['/c', d.community.slug, 't', tp.id]" [class.unread]="tp.unread">
                <span class="title">
                  @if (tp.unread) {
                    <span class="dot" [attr.aria-label]="t('community.unread')"></span>
                  }
                  @if (tp.pinned) {
                    <mat-icon inline [attr.aria-label]="t('community.pinned')">push_pin</mat-icon>
                  }
                  @if (tp.locked) {
                    <mat-icon inline [attr.aria-label]="t('community.locked')">lock</mat-icon>
                  }
                  {{ tp.title }}
                </span>
                <span class="muted small">{{ tp.author.displayName || tp.author.username }}</span>
              </a>
              <span class="muted small stats">
                {{ t('community.replies', { count: tp.replies }) }}<br />
                {{ tp.lastPostAt | date: 'short' : undefined : language.current() }}
              </span>
            </li>
          } @empty {
            <p class="muted">{{ t('community.noTopics') }}</p>
          }
        </ul>
        @if (d.total > pageSize) {
          <div class="pager">
            <button mat-button [disabled]="d.page === 0" (click)="go(d.page - 1)">{{ t('community.previous') }}</button>
            <span>{{ d.page + 1 }} / {{ pages(d.total) }}</span>
            <button mat-button [disabled]="d.page + 1 >= pages(d.total)" (click)="go(d.page + 1)">{{ t('community.next') }}</button>
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .back {
      color: var(--mat-sys-on-surface-variant);
      text-decoration: none;
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      flex-wrap: wrap;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .box {
      display: flex;
      flex-direction: column;
      max-width: 760px;
      padding: 12px;
      margin: 12px 0;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 12px;
    }
    .topics {
      list-style: none;
      padding: 0;
      max-width: 860px;
      li {
        display: flex;
        gap: 12px;
        align-items: center;
        padding: 12px;
        border-bottom: 1px solid var(--mat-sys-outline-variant);
      }
      a {
        flex: 1;
        display: flex;
        flex-direction: column;
        color: inherit;
        text-decoration: none;
      }
    }
    .title {
      font: var(--mat-sys-title-small);
      display: flex;
      align-items: center;
      gap: 4px;
    }
    .unread .title {
      font-weight: 700;
    }
    .dot {
      width: 8px;
      height: 8px;
      border-radius: 50%;
      background: var(--mat-sys-primary);
    }
    .stats {
      text-align: right;
      white-space: nowrap;
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
  `,
})
export class Forum {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  readonly slug = input.required<string>();
  readonly forumId = input.required<string>();
  protected readonly data = signal<ForumPageView | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly composing = signal(false);
  protected readonly pageSize = PAGE;
  protected title = '';
  protected body = '';

  constructor() {
    effect(() => {
      this.forumId();
      untracked(() => this.go(0));
    });
  }

  protected go(page: number): void {
    this.api
      .invoke(getForumTopics, { id: this.forumId(), page, size: PAGE })
      .then((d) => {
        this.data.set(d);
        this.error.set(null);
      })
      .catch((e) => this.error.set(problemKey(e).replace('errors.', '')));
  }

  protected pages(total: number): number {
    return Math.ceil(total / PAGE);
  }

  protected create(): void {
    if (!this.title.trim() || !this.body.trim()) return;
    this.api
      .invoke(createTopic, { id: this.forumId(), body: { title: this.title.trim(), body: this.body } })
      .then((r) => this.router.navigate(['/c', this.slug(), 't', r.id]))
      .catch((e) => this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }));
  }
}
