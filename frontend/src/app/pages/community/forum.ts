import { BackLink } from '../../shared/back-link';
import { keepOnBack, keepSignals } from '../../core/navigation/back.service';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createTopic } from '../../api/fn/community-controller/create-topic';
import { getForumTopics } from '../../api/fn/community-controller/get-forum-topics';
import { ForumPageView } from '../../api/models/forum-page-view';
import { problemKey } from '../../core/errors/problem';
import { Mentions } from '../../shared/mentions';
import { SpoilerButton } from '../../shared/rich-text';
import { Avatar } from '../../shared/avatar';
import { AgoPipe } from '../../shared/forum-bits';
import { EmptyState, SkeletonGrid } from '../../shared/states';

const PAGE = 20;
type Sort = 'ACTIVE' | 'TOP' | 'NEW' | 'UNANSWERED';

/**
 * Un foro (/c/:slug/f/:forumId, ADR-079): temas en tarjetas con su puntuación, un extracto,
 * autor, respuestas y última actividad; ordenar por activos, más votados, nuevos o sin
 * respuesta; abrir un tema nuevo.
 */
@Component({
  selector: 'hc-forum',
  imports: [
    BackLink,
    AgoPipe,
    Avatar,
    Mentions,
    SpoilerButton,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (error()) {
        <p class="notice error">{{ t('errors.' + error()) }}</p>
      } @else if (data(); as d) {
        <a class="back" [hcBack]="['/c', d.community.slug]"
          ><mat-icon>arrow_back</mat-icon>{{ d.community.name }}</a
        >
        <header class="head">
          <div>
            <h1 class="page-title">{{ d.forum.name }}</h1>
            @if (d.forum.description) {
              <p class="muted">{{ d.forum.description }}</p>
            }
          </div>
          @if (d.canPost) {
            @if (composing()) {
              <button mat-button (click)="composing.set(false)">
                <mat-icon>close</mat-icon>{{ t('common.cancel') }}
              </button>
            } @else {
              <button mat-flat-button (click)="composing.set(true)">
                <mat-icon>edit_square</mat-icon>{{ t('community.newTopic') }}
              </button>
            }
          }
        </header>

        @if (composing() && d.canPost) {
          <form class="composer" (submit)="$event.preventDefault(); create()">
            <input
              class="title-input"
              name="title"
              [(ngModel)]="title"
              maxlength="200"
              [placeholder]="t('community.topicTitlePlaceholder')"
              [attr.aria-label]="t('community.topicTitle')"
            />
            <textarea
              #field
              hcMentions
              name="body"
              [(ngModel)]="body"
              rows="5"
              maxlength="10000"
              [placeholder]="t('community.bodyPlaceholder')"
              [attr.aria-label]="t('community.message')"
            ></textarea>
            <div class="composer-foot">
              <hc-spoiler-button [field]="field" />
              <span class="muted small grow">{{ t('community.mentionHint') }}</span>
              <button mat-flat-button type="submit" [disabled]="!title.trim() || !body.trim()">
                <mat-icon>send</mat-icon>{{ t('community.publish') }}
              </button>
            </div>
          </form>
        }

        <mat-chip-listbox class="sorts" [attr.aria-label]="t('community.sortBy')">
          @for (s of sorts; track s) {
            <mat-chip-option
              [selected]="sort() === s"
              (selectionChange)="$event.selected && setSort(s)"
              >{{ t('community.sort.' + s) }}</mat-chip-option
            >
          }
        </mat-chip-listbox>

        <ul class="topics">
          @for (tp of d.topics; track tp.id) {
            <li>
              <a
                class="topic"
                [routerLink]="['/c', d.community.slug, 't', tp.id]"
                [class.unread]="tp.unread"
              >
                <span
                  class="score"
                  [class.positive]="tp.score > 0"
                  [attr.aria-label]="t('community.score', { count: tp.score })"
                >
                  <mat-icon>arrow_upward</mat-icon>{{ tp.score }}
                </span>
                <span class="main">
                  <span class="title">
                    @if (tp.unread) {
                      <span class="dot" role="img" [attr.aria-label]="t('community.unread')"></span>
                    }
                    {{ tp.title }}
                  </span>
                  @if (tp.excerpt) {
                    <span class="excerpt">{{ tp.excerpt }}</span>
                  }
                  <span class="meta">
                    <hc-avatar
                      [url]="tp.author.avatarUrl"
                      [frame]="tp.author.avatarFrame"
                      [name]="tp.author.displayName || tp.author.username"
                      [size]="20"
                    />
                    <span>{{ tp.author.displayName || tp.author.username }}</span>
                    <span>· {{ tp.createdAt | ago }}</span>
                    @if (tp.pinned) {
                      <span class="badge"
                        ><mat-icon>push_pin</mat-icon>{{ t('community.pinned') }}</span
                      >
                    }
                    @if (tp.locked) {
                      <span class="badge"
                        ><mat-icon>lock</mat-icon>{{ t('community.locked') }}</span
                      >
                    }
                    @if (tp.solved) {
                      <span class="badge solved"
                        ><mat-icon>check_circle</mat-icon>{{ t('community.solved') }}</span
                      >
                    }
                  </span>
                </span>
                <span class="side">
                  <span
                    class="replies"
                    [attr.aria-label]="t('community.replies', { count: tp.replies })"
                  >
                    <mat-icon>chat_bubble_outline</mat-icon>{{ tp.replies }}
                  </span>
                  <span class="muted small">{{ tp.lastPostAt | ago }}</span>
                </span>
              </a>
            </li>
          } @empty {
            <li class="empty-item">
              <hc-empty-state
                icon="forum"
                [title]="
                  t(sort() === 'UNANSWERED' ? 'community.allAnswered' : 'community.noTopics')
                "
                [text]="d.canPost ? t('community.startOne') : undefined"
              />
            </li>
          }
        </ul>
        @if (d.total > pageSize) {
          <div class="pager">
            <button mat-stroked-button [disabled]="d.page === 0" (click)="go(d.page - 1)">
              <mat-icon>chevron_left</mat-icon>{{ t('community.previous') }}
            </button>
            <span class="muted">{{ d.page + 1 }} / {{ pages(d.total) }}</span>
            <button
              mat-stroked-button
              [disabled]="d.page + 1 >= pages(d.total)"
              (click)="go(d.page + 1)"
            >
              {{ t('community.next') }}<mat-icon iconPositionEnd>chevron_right</mat-icon>
            </button>
          </div>
        }
      } @else {
        <hc-skeleton-grid [count]="5" layout="list" />
      }
    </ng-container>
  `,
  styles: `
    .back {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      color: var(--mat-sys-on-surface-variant);
      text-decoration: none;
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
      flex-wrap: wrap;
      p {
        margin: 4px 0 0;
      }
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .composer {
      display: flex;
      flex-direction: column;
      gap: 8px;
      margin: 16px 0;
      padding: 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-low);
      input,
      textarea {
        all: unset;
        box-sizing: border-box;
        width: 100%;
        white-space: pre-wrap;
        color: var(--mat-sys-on-surface);
      }
      .title-input {
        font: var(--mat-sys-title-large);
      }
      textarea {
        font: var(--mat-sys-body-large);
        min-height: 110px;
      }
    }
    .composer-foot {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      flex-wrap: wrap;
      padding-top: 8px;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    .grow {
      flex: 1;
    }
    .sorts {
      display: block;
      margin: 16px 0 8px;
    }
    .topics {
      list-style: none;
      padding: 0;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .topic {
      display: flex;
      gap: 14px;
      align-items: flex-start;
      padding: 14px 16px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      color: inherit;
      text-decoration: none;
      transition:
        background 120ms ease,
        border-color 120ms ease;
      &:hover,
      &:focus-visible {
        background: var(--mat-sys-surface-container-low);
        border-color: var(--mat-sys-outline);
      }
    }
    .score {
      flex: none;
      min-width: 44px;
      display: flex;
      flex-direction: column;
      align-items: center;
      padding: 6px 4px;
      border-radius: var(--hc-radius);
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-on-surface-variant);
      background: var(--mat-sys-surface-container);
      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
      }
      &.positive {
        color: var(--mat-sys-primary);
        background: color-mix(in srgb, var(--mat-sys-primary) 12%, transparent);
      }
    }
    .main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .title {
      display: flex;
      align-items: center;
      gap: 6px;
      font: var(--mat-sys-title-medium);
    }
    .unread .title {
      font-weight: 700;
    }
    .dot {
      width: 8px;
      height: 8px;
      flex: none;
      border-radius: 50%;
      background: var(--mat-sys-primary);
    }
    .excerpt {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .meta {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 6px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .badge {
      display: inline-flex;
      align-items: center;
      gap: 2px;
      padding: 1px 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-high);
      mat-icon {
        font-size: 14px;
        width: 14px;
        height: 14px;
      }
      &.solved {
        background: color-mix(in srgb, var(--mat-sys-tertiary) 18%, transparent);
        color: var(--mat-sys-tertiary);
        font-weight: 600;
      }
    }
    .side {
      flex: none;
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      gap: 4px;
    }
    .replies {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      font: var(--mat-sys-label-large);
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
    @media (max-width: 600px) {
      .side .small {
        display: none;
      }
    }
  `,
})
export class Forum {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  readonly slug = input.required<string>();
  readonly forumId = input.required<string>();
  /** ?new=1: se llega desde «Nuevo tema», con el formulario abierto. */
  readonly new = input<string>();
  protected readonly data = signal<ForumPageView | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly composing = signal(false);
  protected readonly sort = signal<Sort>('ACTIVE');
  protected readonly sorts: Sort[] = ['ACTIVE', 'TOP', 'NEW', 'UNANSWERED'];
  protected readonly pageSize = PAGE;
  protected title = '';
  protected body = '';

  constructor() {
    keepSignals('forum', { sort: this.sort });
    let page = 0;
    keepOnBack(
      'forum.page',
      () => this.data()?.page ?? 0,
      (p) => (page = p),
    );
    effect(() => {
      this.forumId();
      untracked(() => this.go(page));
      page = 0;
    });
    effect(() => {
      if (this.new()) this.composing.set(true);
    });
  }

  protected setSort(s: Sort): void {
    this.sort.set(s);
    this.go(0);
  }

  protected go(page: number): void {
    this.api
      .invoke(getForumTopics, { id: this.forumId(), page, size: PAGE, sort: this.sort() })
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
      .invoke(createTopic, {
        id: this.forumId(),
        body: { title: this.title.trim(), body: this.body },
      })
      .then((r) => this.router.navigate(['/c', this.slug(), 't', r.id]))
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
