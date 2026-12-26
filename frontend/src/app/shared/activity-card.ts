import { Avatar } from './avatar';
import { SmallImage } from './small-image';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatDialog } from '@angular/material/dialog';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { commentActivity } from '../api/fn/activity-controller/comment-activity';
import { deleteActivity } from '../api/fn/activity-controller/delete-activity';
import { deleteActivityComment } from '../api/fn/activity-controller/delete-activity-comment';
import { listActivityComments } from '../api/fn/activity-controller/list-activity-comments';
import { reactToActivity } from '../api/fn/activity-controller/react-to-activity';
import { removeActivityReaction } from '../api/fn/activity-controller/remove-activity-reaction';
import { ActivityView } from '../api/models/activity-view';
import { CommentView } from '../api/models/comment-view';
import { AuthService } from '../core/auth/auth.service';
import { problemKey } from '../core/errors/problem';
import { LanguageService } from '../core/i18n/language.service';
import { CoverPlaceholder } from './cover-placeholder';
import { Mentions } from './mentions';
import { RichText } from './rich-text';
import { ReportDialog } from './report-button';

export const REACTIONS: { code: string; emoji: string }[] = [
  { code: 'LIKE', emoji: '👍' },
  { code: 'LOVE', emoji: '❤️' },
  { code: 'FIRE', emoji: '🔥' },
  { code: 'LAUGH', emoji: '😂' },
  { code: 'WOW', emoji: '😮' },
];

/** Tarjeta de una actividad del feed: texto, objeto, reacciones y comentarios. */
@Component({
  selector: 'hc-activity-card',
  imports: [
    Avatar,
    SmallImage,
    CoverPlaceholder,
    Mentions,
    RichText,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @let a = activity();
      <article
        class="card"
        [class.opens]="!expanded()"
        (click)="openDetail($event)"
        [attr.aria-label]="a.actor.displayName || a.actor.username"
      >
        <header>
          <a
            class="avatar"
            [routerLink]="['/u', a.actor.username]"
            aria-hidden="true"
            tabindex="-1"
          >
            <hc-avatar
              [url]="a.actor.avatarUrl"
              [name]="a.actor.displayName || a.actor.username"
              [frame]="a.actor.avatarFrame"
              [size]="40"
            />
          </a>
          <div class="line">
            <a class="who" [routerLink]="['/u', a.actor.username]">{{
              a.actor.displayName || a.actor.username
            }}</a>
            {{ t('activity.verb.' + a.verb, { status: a.statusLabel }) }}
            @if (a.groupCount > 1) {
              {{ t('activity.things', { count: a.groupCount }) }}
            }
            @if (a.user) {
              <a class="who" [routerLink]="['/u', a.user.username]">{{
                a.user.displayName || a.user.username
              }}</a>
            }
            @if (a.topic) {
              {{ t('activity.inCommunity') }}
              <a class="who" [routerLink]="['/c', a.topic.communitySlug]">{{
                a.topic.communityName
              }}</a>
            }
            <div class="when">
              <a [routerLink]="['/activity', a.id]">{{
                a.createdAt | date: 'medium' : undefined : language.current()
              }}</a>
            </div>
          </div>
          @if (a.canDelete || (auth.isAuthenticated() && !own())) {
            <button
              mat-icon-button
              [matMenuTriggerFor]="more"
              [attr.aria-label]="t('activity.more')"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #more="matMenu">
              @if (a.canDelete) {
                <button mat-menu-item (click)="remove()">
                  <mat-icon>delete</mat-icon>{{ t('activity.delete') }}
                </button>
              }
              @if (!own()) {
                <button mat-menu-item (click)="report('ACTIVITY', a.id)">
                  <mat-icon>flag</mat-icon>{{ t('report.action') }}
                </button>
              }
            </mat-menu>
          }
        </header>

        <!-- La misma pieza en todas: lo que es y, si son varias cosas, sus portadas (ADR-324). En una lista
             lleva al detalle; dentro del detalle, a cada cosa -->
        <div class="about">
          @if (covers().length > 1) {
            @for (i of covers(); track i.id) {
              <a class="cover" [routerLink]="go(['/h', i.hobby, 'items', i.id])" [title]="i.title">
                @if (i.coverUrl) {
                  <img [src]="i.coverUrl | smallImage" [alt]="i.title" loading="lazy" />
                } @else {
                  <hc-cover-placeholder [title]="i.title" [hobby]="i.hobby" />
                }
              </a>
            }
            @if (a.groupCount > covers().length) {
              <a
                class="rest"
                [routerLink]="['/activity', a.id]"
                [attr.aria-label]="t('activity.day.seeAll')"
                >+{{ a.groupCount - covers().length }}</a
              >
            }
          } @else if (a.item) {
            <a class="one" [routerLink]="go(['/h', a.item.hobby, 'items', a.item.id])">
              <span class="cover">
                @if (a.item.coverUrl) {
                  <img [src]="a.item.coverUrl | smallImage" alt="" loading="lazy" />
                } @else {
                  <hc-cover-placeholder [title]="a.item.title" [hobby]="a.item.hobby" />
                }
              </span>
              <strong>{{ a.item.title }}</strong>
            </a>
          } @else if (a.user) {
            <a class="one" [routerLink]="go(['/u', a.user.username])">
              <hc-avatar
                [url]="a.user.avatarUrl"
                [name]="a.user.displayName || a.user.username"
                [frame]="a.user.avatarFrame"
                [size]="48"
              />
              <strong>{{ a.user.displayName || a.user.username }}</strong>
            </a>
          } @else if (a.topic) {
            <a class="one" [routerLink]="go(['/c', a.topic.communitySlug, 't', a.topic.id])">
              <mat-icon class="sign" aria-hidden="true">forum</mat-icon>
              <strong>{{ a.topic.title }}</strong>
            </a>
          } @else if (a.list) {
            <a class="one" [routerLink]="go(['/lists', a.list.id])">
              <mat-icon class="sign" aria-hidden="true">list_alt</mat-icon>
              <strong>{{ a.list.name }}</strong>
            </a>
          }
        </div>

        <footer>
          <div class="reactions" role="group" [attr.aria-label]="t('activity.reactions')">
            @for (r of reactions; track r.code) {
              <button
                type="button"
                class="reaction"
                [class.mine]="a.myReaction === r.code"
                [attr.aria-pressed]="a.myReaction === r.code"
                [attr.aria-label]="t('activity.reaction.' + r.code)"
                [matTooltip]="t('activity.reaction.' + r.code)"
                [disabled]="!auth.isAuthenticated()"
                (click)="react(r.code)"
              >
                <span aria-hidden="true">{{ r.emoji }}</span>
                @if (a.reactions[r.code]) {
                  <span class="n">{{ a.reactions[r.code] }}</span>
                }
              </button>
            }
          </div>
          <button mat-button (click)="toggleComments()" [attr.aria-expanded]="open()">
            <mat-icon>chat_bubble_outline</mat-icon
            >{{ t('activity.comments', { count: a.commentCount }) }}
          </button>
        </footer>

        @if (open()) {
          <section class="comments">
            @for (c of comments(); track c.id) {
              <div class="comment">
                <a class="who" [routerLink]="['/u', c.author.username]">{{
                  c.author.displayName || c.author.username
                }}</a>
                <span class="body"><hc-rich-text [text]="c.body" /></span>
                <span class="when">{{
                  c.createdAt | date: 'short' : undefined : language.current()
                }}</span>
                @if (c.canDelete) {
                  <button
                    mat-icon-button
                    class="small"
                    (click)="removeComment(c)"
                    [attr.aria-label]="t('common.delete')"
                  >
                    <mat-icon>close</mat-icon>
                  </button>
                }
                @if (auth.isAuthenticated() && c.author.username !== auth.me()?.username) {
                  <button
                    mat-icon-button
                    class="small"
                    (click)="report('COMMENT', c.id)"
                    [attr.aria-label]="t('activity.reportComment')"
                    [matTooltip]="t('activity.reportComment')"
                  >
                    <mat-icon>outlined_flag</mat-icon>
                  </button>
                }
              </div>
            } @empty {
              <p class="muted">{{ t('activity.noComments') }}</p>
            }
            @if (auth.isAuthenticated()) {
              <form class="new" (submit)="$event.preventDefault(); send()">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('activity.writeComment') }}</mat-label>
                  <input
                    matInput
                    hcMentions
                    autocomplete="off"
                    name="body"
                    [(ngModel)]="draft"
                    maxlength="2000"
                  />
                </mat-form-field>
                <button mat-flat-button type="submit">{{ t('activity.send') }}</button>
              </form>
            }
          </section>
        }
      </article>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
    }
    .card {
      box-sizing: border-box;
      height: 100%;
      display: flex;
      flex-direction: column;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 12px 16px;
      background: var(--mat-sys-surface-container-low);
    }
    .opens {
      cursor: pointer;
      &:hover {
        border-color: var(--mat-sys-primary);
      }
    }
    header {
      display: flex;
      gap: 12px;
      align-items: flex-start;
    }
    .line {
      flex: 1;
      min-width: 0;
    }
    .who {
      font-weight: 600;
      color: inherit;
      text-decoration: none;
    }
    .who:hover,
    .when a:hover {
      text-decoration: underline;
    }
    .when,
    .when a {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
      text-decoration: none;
    }
    .about,
    .one {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }
    /* Siempre el mismo alto, y en una fila: con cinco portadas en el móvil, se estrechan */
    .about {
      height: 66px;
      margin: 12px 0 0 52px;
    }
    .one {
      gap: 12px;
      color: inherit;
      text-decoration: none;
      strong {
        display: -webkit-box;
        -webkit-box-orient: vertical;
        -webkit-line-clamp: 2;
        overflow: hidden;
        overflow-wrap: anywhere;
      }
      .cover {
        flex: none;
      }
    }
    .cover {
      position: relative;
      display: block;
      flex: 0 1 48px;
      width: 48px;
      min-width: 0;
      height: 66px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
      overflow: hidden;
      img {
        display: block;
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .sign {
      flex: none;
      display: grid;
      place-items: center;
      width: 48px;
      height: 48px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-primary);
    }
    .rest {
      text-decoration: none;
      font: var(--mat-sys-title-medium);
      color: var(--mat-sys-on-surface-variant);
    }
    footer {
      margin-top: auto;
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      padding: 8px 0 0 52px;
    }
    .reactions {
      display: flex;
      gap: 4px;
    }
    .reaction {
      border: 1px solid var(--mat-sys-outline-variant);
      background: transparent;
      color: inherit;
      border-radius: var(--hc-radius);
      padding: 2px 8px;
      cursor: pointer;
      font: inherit;
      min-height: 32px;
    }
    .reaction.mine {
      background: var(--mat-sys-secondary-container);
      border-color: var(--mat-sys-secondary);
    }
    .reaction:disabled {
      cursor: default;
    }
    .n {
      margin-left: 4px;
      font: var(--mat-sys-label-medium);
    }
    .comments {
      margin: 8px 0 0 52px;
      border-top: 1px solid var(--mat-sys-outline-variant);
      padding-top: 8px;
    }
    .comment {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 8px;
      align-items: baseline;
      padding: 4px 0;
    }
    .body {
      white-space: pre-line;
      overflow-wrap: anywhere;
    }
    .small {
      transform: scale(0.8);
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .new {
      display: flex;
      gap: 8px;
      align-items: center;
      margin-top: 8px;
      mat-form-field {
        flex: 1;
      }
    }
  `,
})
export class ActivityCard {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);

  readonly activity = input.required<ActivityView>();
  /** Vista de detalle: enseña los comentarios, si hay. */
  readonly expanded = input(false);
  readonly changed = output<ActivityView>();
  readonly removed = output<string>();

  /** Portadas de una actividad que junta varias cosas: la suya y las demás. */
  protected readonly covers = computed(() => {
    const a = this.activity();
    return a.item ? [a.item, ...a.groupItems].slice(0, 5) : [];
  });
  protected readonly reactions = REACTIONS;
  protected readonly open = signal(false);
  protected readonly comments = signal<CommentView[]>([]);
  protected draft = '';

  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  /** En una lista, todo lleva al detalle; dentro de él, a la cosa. */
  protected go(link: string[]): string[] {
    return this.expanded() ? link : ['/activity', this.activity().id];
  }

  /** La actividad es del usuario actual. */
  protected own(): boolean {
    return this.activity().actor.username === this.auth.me()?.username;
  }

  protected report(type: 'ACTIVITY' | 'COMMENT', id: string): void {
    this.dialog.open(ReportDialog, { data: { type, id } });
  }

  ngOnInit(): void {
    if (this.expanded() && this.activity().commentCount) this.toggleComments();
  }

  protected react(code: string): void {
    const a = this.activity();
    const removing = a.myReaction === code;
    const counts = { ...a.reactions };
    if (a.myReaction) counts[a.myReaction] = Math.max(0, (counts[a.myReaction] ?? 1) - 1);
    if (!removing) counts[code] = (counts[code] ?? 0) + 1;
    const call = removing
      ? this.api.invoke(removeActivityReaction, { id: a.id })
      : this.api.invoke(reactToActivity, { id: a.id, body: { reaction: code } });
    call
      .then(() =>
        this.changed.emit({ ...a, reactions: counts, myReaction: removing ? undefined : code }),
      )
      .catch((e) => this.error(e));
  }

  /** La tarjeta entera abre su detalle; lo que ya se pulsa (enlaces, botones, comentar) va a lo suyo. */
  protected openDetail(event: MouseEvent): void {
    const target = event.target as Element;
    if (this.expanded() || target.closest('a, button, .comments') || getSelection()?.toString()) {
      return;
    }
    void this.router.navigate(['/activity', this.activity().id]);
  }

  protected toggleComments(): void {
    this.open.update((o) => !o);
    if (this.open()) {
      this.api
        .invoke(listActivityComments, { id: this.activity().id })
        .then((c) => this.comments.set(c))
        .catch((e) => this.error(e));
    }
  }

  protected send(): void {
    const body = this.draft.trim();
    if (!body) return;
    const a = this.activity();
    this.api
      .invoke(commentActivity, { id: a.id, body: { body } })
      .then((c) => {
        this.comments.update((list) => [...list, c]);
        this.draft = '';
        this.changed.emit({ ...a, commentCount: a.commentCount + 1 });
      })
      .catch((e) => this.error(e));
  }

  protected removeComment(c: CommentView): void {
    const a = this.activity();
    this.api
      .invoke(deleteActivityComment, { id: c.id })
      .then(() => {
        this.comments.update((list) => list.filter((x) => x.id !== c.id));
        this.changed.emit({ ...a, commentCount: Math.max(0, a.commentCount - 1) });
      })
      .catch((e) => this.error(e));
  }

  protected remove(): void {
    const a = this.activity();
    this.api
      .invoke(deleteActivity, { id: a.id })
      .then(() => this.removed.emit(a.id))
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
