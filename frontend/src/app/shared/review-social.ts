import { Avatar } from './avatar';
import { RichText } from './rich-text';
import { Component, inject, input, model, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { deleteReviewReply } from '../api/fn/engagement-controller/delete-review-reply';
import { listReviewReplies } from '../api/fn/engagement-controller/list-review-replies';
import { replyToReview } from '../api/fn/engagement-controller/reply-to-review';
import { unvoteReview } from '../api/fn/engagement-controller/unvote-review';
import { voteReview } from '../api/fn/engagement-controller/vote-review';
import { ReviewReplyView } from '../api/models/review-reply-view';
import { ReviewView } from '../api/models/review-view';
import { AuthService } from '../core/auth/auth.service';
import { problemKey } from '../core/errors/problem';
import { LanguageService } from '../core/i18n/language.service';
import { Dialogs } from './dialogs';

/** Votos «útil» y respuestas de una reseña (debajo de cada reseña de la ficha del item). */
@Component({
  selector: 'hc-review-social',
  imports: [
    Avatar,
    RichText,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <div class="bar" *transloco="let t">
      @if (auth.isAuthenticated() && !review().mine) {
        <button
          mat-stroked-button
          [class.on]="review().votedByMe"
          (click)="toggleVote()"
          [attr.aria-pressed]="review().votedByMe"
        >
          <mat-icon>{{ review().votedByMe ? 'thumb_up' : 'thumb_up_off_alt' }}</mat-icon>{{
            review().helpfulCount
              ? t('reviews.helpful', { count: review().helpfulCount })
              : t('reviews.helpfulNone')
          }}
        </button>
      } @else if (review().helpfulCount) {
        <span class="muted small"
          ><mat-icon inline>thumb_up</mat-icon>
          {{ t('reviews.helpfulCount', { count: review().helpfulCount }) }}</span
        >
      }
      @if (review().replyCount || (auth.isAuthenticated() && !review().mine)) {
        <button mat-button (click)="toggleReplies()" [attr.aria-expanded]="open()">
          {{
            review().replyCount
              ? t('reviews.replies', { count: review().replyCount })
              : t('reviews.reply')
          }}
        </button>
      }
      <!-- Editar, borrar o reportar, en la misma línea -->
      <ng-content />
    </div>
    @if (open()) {
      <div class="replies" *transloco="let t">
        @for (r of replies(); track r.id) {
          <div class="reply">
            <hc-avatar
              [url]="r.author.avatarUrl"
              [frame]="r.author.avatarFrame"
              [name]="r.author.displayName || r.author.username"
            />
            <div class="said">
              <a [routerLink]="['/u', r.author.username]">{{
                r.author.displayName || r.author.username
              }}</a>
              <span class="muted small">{{
                r.createdAt | date: 'mediumDate' : undefined : language.current()
              }}</span>
              <hc-rich-text [text]="r.body" />
            </div>
            @if (r.canDelete) {
              <button mat-icon-button (click)="remove(r)" [attr.aria-label]="t('common.delete')">
                <mat-icon>delete</mat-icon>
              </button>
            }
          </div>
        }
        @if (auth.isAuthenticated()) {
          <form class="send" (submit)="$event.preventDefault(); send()">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('reviews.writeReply') }}</mat-label>
              <textarea
                matInput
                name="reply"
                rows="1"
                maxlength="2000"
                [(ngModel)]="draft"
              ></textarea>
              <button
                matSuffix
                mat-icon-button
                type="submit"
                [disabled]="!draft.trim()"
                [attr.aria-label]="t('reviews.reply')"
              >
                <mat-icon>send</mat-icon>
              </button>
            </mat-form-field>
          </form>
        }
      </div>
    }
  `,
  styles: `
    .bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 8px;
      margin-top: 12px;
    }
    .on {
      color: var(--mat-sys-primary);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .replies {
      display: flex;
      flex-direction: column;
      gap: 16px;
      margin-top: 12px;
      padding: 16px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
    }
    .reply {
      display: flex;
      align-items: flex-start;
      gap: 10px;
      --size: 28px;
    }
    .said {
      flex: 1;
      min-width: 0;
      overflow-wrap: anywhere;
      white-space: pre-line;
      a {
        margin-right: 8px;
        color: inherit;
        font: var(--mat-sys-title-small);
        text-decoration: none;
      }
      hc-rich-text {
        display: block;
      }
    }
    .send mat-form-field {
      width: 100%;
    }
  `,
})
export class ReviewSocial {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  readonly review = model.required<ReviewView>();
  protected readonly open = signal(false);
  protected readonly replies = signal<ReviewReplyView[]>([]);
  protected draft = '';

  protected toggleVote(): void {
    const r = this.review();
    (r.votedByMe
      ? this.api.invoke(unvoteReview, { id: r.id })
      : this.api.invoke(voteReview, { id: r.id })
    )
      .then((v) => this.review.set(v))
      .catch((e) => this.error(e));
  }

  protected toggleReplies(): void {
    this.open.update((o) => !o);
    if (this.open()) this.loadReplies();
  }

  private loadReplies(): void {
    this.api
      .invoke(listReviewReplies, { id: this.review().id })
      .then((r) => {
        this.replies.set(r);
        this.review.update((v) => ({ ...v, replyCount: r.length }));
      })
      .catch((e) => this.error(e));
  }

  protected send(): void {
    const text = this.draft.trim();
    if (!text) return;
    this.api
      .invoke(replyToReview, { id: this.review().id, body: { body: text } })
      .then(() => {
        this.draft = '';
        this.loadReplies();
      })
      .catch((e) => this.error(e));
  }

  protected async remove(r: ReviewReplyView): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('reviews.deleteReplyConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteReviewReply, { id: r.id })
      .then(() => this.loadReplies())
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
