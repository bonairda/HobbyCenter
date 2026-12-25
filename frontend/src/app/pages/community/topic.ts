import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deletePost } from '../../api/fn/community-controller/delete-post';
import { deleteTopic } from '../../api/fn/community-controller/delete-topic';
import { editPost } from '../../api/fn/community-controller/edit-post';
import { getCommunity } from '../../api/fn/community-controller/get-community';
import { getTopic } from '../../api/fn/community-controller/get-topic';
import { replyToTopic } from '../../api/fn/community-controller/reply-to-topic';
import { joinCommunity } from '../../api/fn/community-controller/join-community';
import { threadPosts } from './thread';
import { setTopicSolution } from '../../api/fn/community-controller/set-topic-solution';
import { updateTopic } from '../../api/fn/community-controller/update-topic';
import { votePost } from '../../api/fn/community-controller/vote-post';
import { Avatar } from '../../shared/avatar';
import { AgoPipe, VoteControl } from '../../shared/forum-bits';
import { ForumView } from '../../api/models/forum-view';
import { CommunityPostView } from '../../api/models/community-post-view';
import { TopicView } from '../../api/models/topic-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { Mentions } from '../../shared/mentions';
import { RichText, SpoilerButton } from '../../shared/rich-text';
import { ReportDialog } from '../../shared/report-button';
import { Dialogs } from '../../shared/dialogs';
import { ShareButton } from '../../shared/share-button';

/**
 * Un topic (/c/:slug/t/:topicId): posts paginados (abre en la última página), responder
 * citando, editar y borrar lo propio, moderar (fijar, cerrar, borrar) y reportar.
 */
@Component({
  selector: 'hc-topic',
  imports: [
    AgoPipe,
    Avatar,
    VoteControl,
    Mentions,
    RichText,
    SpoilerButton,
    NgTemplateOutlet,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    ShareButton,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (error()) {
        <p class="notice error">{{ t('errors.' + error()) }}</p>
      } @else if (topic(); as tp) {
        <nav class="crumbs">
          <a [routerLink]="['/c', tp.community.slug]">{{ tp.community.name }}</a> ›
          <a [routerLink]="['/c', tp.community.slug, 'f', tp.forum.id]">{{ tp.forum.name }}</a>
        </nav>
        <header class="head">
          <h1 class="page-title">
            @if (tp.pinned) {
              <mat-icon [attr.aria-label]="t('community.pinned')">push_pin</mat-icon>
            }
            @if (tp.locked) {
              <mat-icon [attr.aria-label]="t('community.locked')">lock</mat-icon>
            }
            {{ tp.title }}
          </h1>
          <hc-share-button [title]="tp.title" [path]="'/c/' + tp.community.slug + '/t/' + tp.id" />
          @if (tp.canModerate || tp.canEditTitle) {
            <button
              mat-icon-button
              [matMenuTriggerFor]="mod"
              [attr.aria-label]="t('community.manage')"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #mod="matMenu">
              @if (tp.canEditTitle) {
                <button mat-menu-item (click)="rename()">
                  <mat-icon>edit</mat-icon>{{ t('community.renameTopic') }}
                </button>
              }
              @if (tp.canModerate) {
                <button mat-menu-item (click)="patch({ pinned: !tp.pinned })">
                  <mat-icon>push_pin</mat-icon
                  >{{ t(tp.pinned ? 'community.unpin' : 'community.pin') }}
                </button>
                <button mat-menu-item (click)="patch({ locked: !tp.locked })">
                  <mat-icon>{{ tp.locked ? 'lock_open' : 'lock' }}</mat-icon>{{
                    t(tp.locked ? 'community.unlock' : 'community.lock')
                  }}
                </button>
                @if (otherForums().length) {
                  <button mat-menu-item [matMenuTriggerFor]="moveTo">
                    <mat-icon>drive_file_move</mat-icon>{{ t('community.moveTopic') }}
                  </button>
                }
                <button mat-menu-item (click)="removeTopic()">
                  <mat-icon>delete</mat-icon>{{ t('community.deleteTopic') }}
                </button>
              }
            </mat-menu>
            <mat-menu #moveTo="matMenu">
              @for (f of otherForums(); track f.id) {
                <button mat-menu-item (click)="moveTopic(f)">{{ f.name }}</button>
              }
            </mat-menu>
          }
        </header>

        @if (tp.totalPages > 1) {
          <ng-container *ngTemplateOutlet="pager" />
        }
        <ol class="posts">
          @for (row of threaded(); track row.post.id; let first = $first) {
            @let p = row.post;
            <li
              [id]="'post-' + p.id"
              class="post"
              [class.reply]="row.depth > 0"
              [style.--depth]="row.depth"
              [class.first-unread]="p.id === tp.firstUnreadPostId"
              [class.is-solution]="p.solution"
              [class.question]="first && tp.page === 0"
            >
              @if (p.id === tp.firstUnreadPostId) {
                <p class="new-label">{{ t('community.newPosts') }}</p>
              }
              @if (p.deleted) {
                <p class="muted">
                  <mat-icon inline>delete</mat-icon> {{ t('community.deletedPost') }}
                </p>
              } @else if (p.hidden) {
                <p class="muted">
                  <mat-icon inline>block</mat-icon> {{ t('community.hiddenPost') }}
                </p>
              } @else {
                <header>
                  <hc-avatar
                    [url]="p.author!.avatarUrl"
                    [frame]="p.author!.avatarFrame"
                    [name]="p.author!.displayName || p.author!.username"
                  />
                  <div class="who-box">
                    <a class="who" [routerLink]="['/u', p.author!.username]">{{
                      p.author!.displayName || p.author!.username
                    }}</a>
                    <span class="muted small">
                      &#64;{{ p.author!.username }} ·
                      <time
                        [attr.datetime]="p.createdAt"
                        [title]="p.createdAt | date: 'medium' : undefined : language.current()"
                        >{{ p.createdAt | ago }}</time
                      >
                      @if (p.editedAt) {
                        · {{ t('community.edited') }}
                      }
                    </span>
                  </div>
                  @if (p.solution) {
                    <span class="solution-badge"
                      ><mat-icon>check_circle</mat-icon>{{ t('community.solution') }}</span
                    >
                  }
                </header>
                @if (p.replyToAuthor && row.quote) {
                  <p class="quoted small">
                    <mat-icon inline>reply</mat-icon>
                    {{ t('community.inReplyTo', { user: p.replyToAuthor }) }}
                  </p>
                }
                @if (editingId() === p.id) {
                  <form class="edit" (submit)="$event.preventDefault(); saveEdit(p)">
                    <textarea
                      #editField
                      hcMentions
                      name="edit"
                      [(ngModel)]="editBody"
                      rows="5"
                      maxlength="10000"
                      [attr.aria-label]="t('community.editPost')"
                    ></textarea>
                    <div class="row-actions">
                      <hc-spoiler-button [field]="editField" />
                      <button mat-button type="button" (click)="editingId.set(null)">
                        {{ t('common.cancel') }}
                      </button>
                      <button mat-flat-button type="submit">{{ t('common.save') }}</button>
                    </div>
                  </form>
                } @else {
                  <p class="body"><hc-rich-text [text]="p.body" /></p>
                }
                <footer>
                  <hc-vote
                    [score]="p.score"
                    [myVote]="p.myVote"
                    [canVote]="p.canVote"
                    (vote)="vote(p, $event)"
                  />
                  @if (tp.canReply) {
                    <button mat-button (click)="quote(p)">
                      <mat-icon>reply</mat-icon>{{ t('community.replyAction') }}
                    </button>
                  }
                  @if (tp.canMarkSolution && !(first && tp.page === 0)) {
                    <button
                      mat-button
                      (click)="markSolution(p.solution ? null : p)"
                      [class.on]="p.solution"
                    >
                      <mat-icon>{{ p.solution ? 'cancel' : 'check_circle' }}</mat-icon>{{
                        p.solution ? t('community.unmarkSolution') : t('community.markSolution')
                      }}
                    </button>
                  }
                  <span class="spacer"></span>
                  @if (
                    p.canEdit ||
                    p.canDelete ||
                    (auth.isAuthenticated() && p.author!.username !== auth.me()?.username)
                  ) {
                    <button
                      mat-icon-button
                      [matMenuTriggerFor]="pm"
                      [attr.aria-label]="t('community.postOptions')"
                    >
                      <mat-icon>more_horiz</mat-icon>
                    </button>
                    <mat-menu #pm="matMenu">
                      @if (p.canEdit) {
                        <button mat-menu-item (click)="startEdit(p)">
                          <mat-icon>edit</mat-icon>{{ t('community.editPost') }}
                        </button>
                      }
                      @if (p.canDelete) {
                        <button mat-menu-item (click)="removePost(p)">
                          <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                        </button>
                      }
                      @if (auth.isAuthenticated() && p.author!.username !== auth.me()?.username) {
                        <button mat-menu-item (click)="report(p)">
                          <mat-icon>flag</mat-icon>{{ t('report.action') }}
                        </button>
                      }
                    </mat-menu>
                  }
                </footer>
              }
              @if (first && tp.page === 0 && tp.solution; as sol) {
                <a
                  class="solution-card"
                  [routerLink]="[]"
                  [queryParams]="{}"
                  (click)="$event.preventDefault(); jumpTo(sol.postId, sol.page)"
                >
                  <span class="solution-head"
                    ><mat-icon>check_circle</mat-icon
                    >{{ t('community.solutionBy', { user: sol.author?.username }) }}</span
                  >
                  <span class="solution-text">{{ sol.excerpt }}</span>
                  <span class="solution-link"
                    >{{ t('community.goToSolution') }} <mat-icon>arrow_downward</mat-icon></span
                  >
                </a>
              }
            </li>
          }
        </ol>
        @if (tp.totalPages > 1) {
          <ng-container *ngTemplateOutlet="pager" />
        }

        @if (tp.canReply) {
          <form class="answer" (submit)="$event.preventDefault(); send()">
            @if (replyTo(); as r) {
              <p class="quoted small">
                <mat-icon inline>reply</mat-icon>
                {{ t('community.replyingTo', { user: r.author?.username }) }}
                <button mat-button type="button" (click)="replyTo.set(null)">
                  {{ t('common.cancel') }}
                </button>
              </p>
            }
            <textarea
              #replyField
              hcMentions
              name="reply"
              [(ngModel)]="draft"
              rows="2"
              maxlength="10000"
              [placeholder]="t('community.replyPlaceholder')"
              [attr.aria-label]="t('community.reply')"
            ></textarea>
            <div class="reply-foot">
              <hc-spoiler-button [field]="replyField" />
              <button mat-flat-button type="submit" [disabled]="!draft.trim()">
                <mat-icon>send</mat-icon>{{ t('community.publish') }}
              </button>
            </div>
          </form>
        } @else if (tp.locked) {
          <p class="notice info">
            <mat-icon inline>lock</mat-icon> {{ t('community.lockedNotice') }}
          </p>
        } @else if (auth.isAuthenticated()) {
          <p class="join">
            {{ t('community.joinToReply') }}
            <button mat-flat-button type="button" (click)="join(tp.community.slug)">
              {{ t('community.joinNamed', { name: tp.community.name }) }}
            </button>
          </p>
        }

        <ng-template #pager>
          <div class="pager">
            <button mat-button [disabled]="tp.page === 0" (click)="go(tp.page - 1)">
              {{ t('community.previous') }}
            </button>
            <span>{{ tp.page + 1 }} / {{ tp.totalPages }}</span>
            <button mat-button [disabled]="tp.page + 1 >= tp.totalPages" (click)="go(tp.page + 1)">
              {{ t('community.next') }}
            </button>
          </div>
        </ng-template>
      }
    </ng-container>
  `,
  styles: `
    .crumbs {
      color: var(--mat-sys-on-surface-variant);
      a {
        color: inherit;
      }
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 12px;
    }
    .page-title {
      display: flex;
      align-items: center;
      gap: 6px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .small {
      font: var(--mat-sys-body-small);
    }
    .posts {
      list-style: none;
      padding: 0;
      max-width: 860px;
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
    .post {
      padding: 14px 16px 8px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface);
      header {
        display: flex;
        align-items: center;
        gap: 10px;
      }
      footer {
        display: flex;
        align-items: center;
        gap: 4px;
        flex-wrap: wrap;
        margin-top: 8px;
      }
      &.question {
        background: var(--mat-sys-surface-container-low);
        .body {
          font: var(--mat-sys-body-large);
        }
      }
      &.is-solution {
        border-color: var(--mat-sys-tertiary);
        box-shadow: inset 3px 0 0 var(--mat-sys-tertiary);
      }
    }
    .who-box {
      display: flex;
      flex-direction: column;
      min-width: 0;
      flex: 1;
    }
    .who {
      font-weight: 600;
      color: inherit;
      text-decoration: none;
    }
    .spacer {
      flex: 1;
    }
    .body {
      white-space: pre-line;
      overflow-wrap: anywhere;
      margin: 10px 0 0;
      line-height: 1.55;
    }
    .solution-badge {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-tertiary);
      background: color-mix(in srgb, var(--mat-sys-tertiary) 16%, transparent);
      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
      }
    }
    .solution-card {
      display: flex;
      flex-direction: column;
      gap: 4px;
      margin: 10px 0 6px;
      padding: 12px 14px;
      border-radius: var(--hc-radius);
      color: inherit;
      text-decoration: none;
      background: color-mix(in srgb, var(--mat-sys-tertiary) 10%, transparent);
      border: 1px solid color-mix(in srgb, var(--mat-sys-tertiary) 40%, transparent);
    }
    .solution-head,
    .solution-link {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      color: var(--mat-sys-tertiary);
      font: var(--mat-sys-label-large);
      mat-icon {
        font-size: 18px;
        width: 18px;
        height: 18px;
      }
    }
    .solution-text {
      white-space: pre-line;
    }
    footer .on {
      color: var(--mat-sys-tertiary);
    }
    .first-unread {
      border-color: var(--mat-sys-primary);
    }
    .new-label {
      margin: 0 0 6px;
      color: var(--mat-sys-primary);
      font: var(--mat-sys-label-medium);
    }
    .quoted {
      margin: 8px 0 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .edit,
    .answer {
      display: flex;
      flex-direction: column;
      gap: 8px;
      textarea {
        all: unset;
        box-sizing: border-box;
        width: 100%;
        min-height: 48px;
        white-space: pre-wrap;
        font: var(--mat-sys-body-large);
        color: var(--mat-sys-on-surface);
      }
    }
    .edit {
      margin-top: 8px;
      padding: 10px 12px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline);
    }
    .row-actions {
      display: flex;
      justify-content: flex-end;
      gap: 8px;
    }
    /* Una respuesta, sangrada bajo lo que contesta; en el móvil, lo justo */
    .post.reply {
      margin-left: calc(var(--depth) * clamp(10px, 3vw, 28px));
      border-left: 3px solid var(--mat-sys-outline-variant);
    }
    .join {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px 12px;
      margin-top: 16px;
    }
    .answer {
      position: sticky;
      z-index: 2;
      bottom: calc(var(--hc-bottom-dock, 0px) + 8px);
      max-width: 860px;
      margin-top: 16px;
      padding: 8px 14px;
      border-radius: var(--hc-radius);
      border: 1px solid var(--mat-sys-outline-variant);
      background: var(--mat-sys-surface-container-high);
      box-shadow: var(--mat-sys-level2);
    }
    .reply-foot {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      flex-wrap: wrap;
    }
    .full {
      width: 100%;
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 8px 0;
    }
  `,
})
export class TopicPage {
  /** Mensajes de la página en cascada: cada respuesta bajo el mensaje al que contesta (Fase 25). */
  protected readonly threaded = computed(() => {
    const tp = this.topic();
    if (!tp) return [];
    const questionId = tp.page === 0 ? tp.posts[0]?.id : null;
    return threadPosts(tp.posts, questionId);
  });

  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialog = inject(MatDialog);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  readonly slug = input.required<string>();
  readonly topicId = input.required<string>();

  protected readonly topic = signal<TopicView | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly replyTo = signal<CommunityPostView | null>(null);
  protected readonly editingId = signal<string | null>(null);
  /** Foros a los que se puede mover el topic (solo moderación). */
  protected readonly otherForums = signal<ForumView[]>([]);
  protected draft = '';
  protected editBody = '';

  constructor() {
    effect(() => {
      this.topicId();
      untracked(() => this.go(undefined));
    });
  }

  /** Sin página: la última (respuestas más recientes). Tras cargar, va al post del ancla. */
  protected go(page: number | undefined): void {
    this.api
      .invoke(getTopic, { id: this.topicId(), page })
      .then((tp) => {
        this.topic.set(tp);
        this.error.set(null);
        if (tp.canModerate && !this.otherForums().length) {
          this.api
            .invoke(getCommunity, { slug: tp.community.slug })
            .then((c) => this.otherForums.set(c.forums.filter((f) => f.id !== tp.forum.id)));
        }
        // El ancla manda; si no hay, el primer post sin leer
        const anchor =
          location.hash.slice(1) || (tp.firstUnreadPostId ? 'post-' + tp.firstUnreadPostId : '');
        if (anchor)
          setTimeout(() => document.getElementById(anchor)?.scrollIntoView({ block: 'center' }));
      })
      .catch((e) => this.error.set(problemKey(e).replace('errors.', '')));
  }

  /** Votar al momento (se corrige si el servidor dice otra cosa). */
  protected vote(p: CommunityPostView, value: -1 | 0 | 1): void {
    const before = { score: p.score, myVote: p.myVote };
    this.updatePost(p.id, { score: p.score - p.myVote + value, myVote: value });
    this.api
      .invoke(votePost, { id: p.id, body: { value } })
      .then((v) => this.updatePost(p.id, { score: v.score, myVote: v.myVote }))
      .catch((e) => {
        this.updatePost(p.id, before);
        this.toast(e);
      });
  }

  private updatePost(id: string, change: Partial<CommunityPostView>): void {
    const tp = this.topic();
    if (!tp) return;
    this.topic.set({ ...tp, posts: tp.posts.map((x) => (x.id === id ? { ...x, ...change } : x)) });
  }

  protected markSolution(p: CommunityPostView | null): void {
    this.api
      .invoke(setTopicSolution, { id: this.topicId(), body: { postId: p?.id } })
      .then(() => {
        this.snack.open(
          this.i18n.translate(p ? 'community.solutionMarked' : 'community.solutionRemoved'),
          undefined,
          { duration: 2500 },
        );
        this.go(this.topic()!.page);
      })
      .catch((e) => this.toast(e));
  }

  /** Ir a la solución (puede estar en otra página). */
  protected jumpTo(postId: string, page: number): void {
    const go = () =>
      setTimeout(() =>
        document
          .getElementById('post-' + postId)
          ?.scrollIntoView({ behavior: 'smooth', block: 'center' }),
      );
    if (page === this.topic()!.page) go();
    else {
      history.replaceState(null, '', location.pathname + '#post-' + postId);
      this.go(page);
    }
  }

  protected quote(p: CommunityPostView): void {
    this.replyTo.set(p);
    if (p.author && !this.draft.includes('@' + p.author.username))
      this.draft = '@' + p.author.username + ' ' + this.draft;
  }

  protected send(): void {
    const body = this.draft.trim();
    if (!body) return;
    this.api
      .invoke(replyToTopic, { id: this.topicId(), body: { body, replyToId: this.replyTo()?.id } })
      .then(() => {
        this.draft = '';
        this.replyTo.set(null);
        this.go(undefined);
      })
      .catch((e) => this.toast(e));
  }

  /** Unirse sin salir del tema. */
  protected join(slug: string): void {
    this.api
      .invoke(joinCommunity, { slug })
      .then(() => this.go(this.topic()!.page))
      .catch((e) => this.toast(e));
  }

  protected startEdit(p: CommunityPostView): void {
    this.editBody = p.body ?? '';
    this.editingId.set(p.id);
  }

  protected saveEdit(p: CommunityPostView): void {
    this.api
      .invoke(editPost, { id: p.id, body: { body: this.editBody } })
      .then(() => {
        this.editingId.set(null);
        this.go(this.topic()!.page);
      })
      .catch((e) => this.toast(e));
  }

  protected async removePost(p: CommunityPostView): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('community.deletePostConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deletePost, { id: p.id })
      .then(() => this.go(this.topic()!.page))
      .catch((e) => this.toast(e));
  }

  protected patch(body: { pinned?: boolean; locked?: boolean; title?: string }): void {
    this.api
      .invoke(updateTopic, { id: this.topicId(), body })
      .then(() => this.go(this.topic()!.page))
      .catch((e) => this.toast(e));
  }

  protected moveTopic(f: ForumView): void {
    this.api
      .invoke(updateTopic, { id: this.topicId(), body: { forumId: f.id } })
      .then(() => {
        this.otherForums.set([]);
        this.go(this.topic()!.page);
        this.snack.open(this.i18n.translate('community.moved', { forum: f.name }), undefined, {
          duration: 3000,
        });
      })
      .catch((e) => this.toast(e));
  }

  protected async rename(): Promise<void> {
    const title = await this.dialogs.prompt({
      label: this.i18n.translate('community.topicTitle'),
      value: this.topic()!.title,
      maxLength: 200,
      confirmKey: 'common.save',
    });
    if (title) this.patch({ title });
  }

  protected async removeTopic(): Promise<void> {
    if (
      !(await this.dialogs.confirm(this.i18n.translate('community.deleteTopicConfirm'), {
        danger: true,
      }))
    )
      return;
    this.api
      .invoke(deleteTopic, { id: this.topicId() })
      .then(() => this.router.navigate(['/c', this.slug(), 'f', this.topic()!.forum.id]))
      .catch((e) => this.toast(e));
  }

  protected report(p: CommunityPostView): void {
    this.dialog.open(ReportDialog, { data: { type: 'POST', id: p.id } });
  }

  private toast(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
