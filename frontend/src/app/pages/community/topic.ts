import { Component, effect, inject, input, signal, untracked } from '@angular/core';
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
import { deletePost, deleteTopic, editPost, getCommunity, getTopic, replyToTopic, updateTopic } from '../../api/functions';
import { ForumView } from '../../api/models/forum-view';
import { CommunityPostView } from '../../api/models/community-post-view';
import { TopicView } from '../../api/models/topic-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { ReportDialog } from '../../shared/report-button';
import { Dialogs } from '../../shared/dialogs';

/**
 * Un topic (/c/:slug/t/:topicId): posts paginados (abre en la última página), responder
 * citando, editar y borrar lo propio, moderar (fijar, cerrar, borrar) y reportar.
 */
@Component({
  selector: 'hc-topic',
  imports: [
    NgTemplateOutlet,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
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
          @if (tp.canModerate || tp.canEditTitle) {
            <button mat-icon-button [matMenuTriggerFor]="mod" [attr.aria-label]="t('community.manage')">
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #mod="matMenu">
              @if (tp.canEditTitle) {
                <button mat-menu-item (click)="rename()"><mat-icon>edit</mat-icon>{{ t('community.renameTopic') }}</button>
              }
              @if (tp.canModerate) {
                <button mat-menu-item (click)="patch({ pinned: !tp.pinned })">
                  <mat-icon>push_pin</mat-icon>{{ t(tp.pinned ? 'community.unpin' : 'community.pin') }}
                </button>
                <button mat-menu-item (click)="patch({ locked: !tp.locked })">
                  <mat-icon>{{ tp.locked ? 'lock_open' : 'lock' }}</mat-icon>{{ t(tp.locked ? 'community.unlock' : 'community.lock') }}
                </button>
                @if (otherForums().length) {
                  <button mat-menu-item [matMenuTriggerFor]="moveTo"><mat-icon>drive_file_move</mat-icon>{{ t('community.moveTopic') }}</button>
                }
                <button mat-menu-item (click)="removeTopic()"><mat-icon>delete</mat-icon>{{ t('community.deleteTopic') }}</button>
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
          @for (p of tp.posts; track p.id) {
            <li [id]="'post-' + p.id" class="post" [class.first-unread]="p.id === tp.firstUnreadPostId">
              @if (p.id === tp.firstUnreadPostId) {
                <p class="new-label">{{ t('community.newPosts') }}</p>
              }
              @if (p.deleted) {
                <p class="muted"><mat-icon inline>delete</mat-icon> {{ t('community.deletedPost') }}</p>
              } @else if (p.hidden) {
                <p class="muted"><mat-icon inline>block</mat-icon> {{ t('community.hiddenPost') }}</p>
              } @else {
                <header>
                  <a class="who" [routerLink]="['/u', p.author!.username]">{{ p.author!.displayName || p.author!.username }}</a>
                  <span class="muted small">
                    {{ p.createdAt | date: 'short' : undefined : language.current() }}
                    @if (p.editedAt) {
                      · {{ t('community.edited') }}
                    }
                  </span>
                  <span class="spacer"></span>
                  @if (tp.canReply) {
                    <button mat-icon-button (click)="quote(p)" [attr.aria-label]="t('community.quote')"><mat-icon>format_quote</mat-icon></button>
                  }
                  @if (p.canEdit || p.canDelete || (auth.isAuthenticated() && p.author!.username !== auth.me()?.username)) {
                    <button mat-icon-button [matMenuTriggerFor]="pm" [attr.aria-label]="t('activity.more')"><mat-icon>more_horiz</mat-icon></button>
                    <mat-menu #pm="matMenu">
                      @if (p.canEdit) {
                        <button mat-menu-item (click)="startEdit(p)"><mat-icon>edit</mat-icon>{{ t('community.editPost') }}</button>
                      }
                      @if (p.canDelete) {
                        <button mat-menu-item (click)="removePost(p)"><mat-icon>delete</mat-icon>{{ t('common.delete') }}</button>
                      }
                      @if (auth.isAuthenticated() && p.author!.username !== auth.me()?.username) {
                        <button mat-menu-item (click)="report(p)"><mat-icon>flag</mat-icon>{{ t('report.action') }}</button>
                      }
                    </mat-menu>
                  }
                </header>
                @if (p.replyToAuthor) {
                  <p class="quoted small">{{ t('community.inReplyTo', { user: p.replyToAuthor }) }}</p>
                }
                @if (editingId() === p.id) {
                  <form (submit)="$event.preventDefault(); saveEdit(p)">
                    <mat-form-field class="full">
                      <textarea matInput name="edit" [(ngModel)]="editBody" rows="5" maxlength="10000"></textarea>
                    </mat-form-field>
                    <button mat-flat-button type="submit">{{ t('common.save') }}</button>
                    <button mat-button type="button" (click)="editingId.set(null)">{{ t('common.cancel') }}</button>
                  </form>
                } @else {
                  <p class="body">{{ p.body }}</p>
                }
              }
            </li>
          }
        </ol>
        @if (tp.totalPages > 1) {
          <ng-container *ngTemplateOutlet="pager" />
        }

        @if (tp.canReply) {
          <form class="reply" (submit)="$event.preventDefault(); send()">
            @if (replyTo(); as r) {
              <p class="quoted small">
                {{ t('community.replyingTo', { user: r.author?.username }) }}
                <button mat-button type="button" (click)="replyTo.set(null)">{{ t('common.cancel') }}</button>
              </p>
            }
            <mat-form-field class="full">
              <mat-label>{{ t('community.reply') }}</mat-label>
              <textarea matInput name="reply" [(ngModel)]="draft" rows="4" maxlength="10000"></textarea>
              <mat-hint>{{ t('community.mentionHint') }}</mat-hint>
            </mat-form-field>
            <button mat-flat-button type="submit">{{ t('community.publish') }}</button>
          </form>
        } @else if (tp.locked) {
          <p class="notice info"><mat-icon inline>lock</mat-icon> {{ t('community.lockedNotice') }}</p>
        } @else if (auth.isAuthenticated()) {
          <p class="muted">
            {{ t('community.joinToReply') }} <a [routerLink]="['/c', tp.community.slug]">{{ tp.community.name }}</a>
          </p>
        }

        <ng-template #pager>
          <div class="pager">
            <button mat-button [disabled]="tp.page === 0" (click)="go(tp.page - 1)">{{ t('community.previous') }}</button>
            <span>{{ tp.page + 1 }} / {{ tp.totalPages }}</span>
            <button mat-button [disabled]="tp.page + 1 >= tp.totalPages" (click)="go(tp.page + 1)">{{ t('community.next') }}</button>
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
    }
    .post {
      padding: 12px 16px;
      margin-bottom: 8px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 12px;
      background: var(--mat-sys-surface-container-low);
      header {
        display: flex;
        align-items: center;
        gap: 8px;
      }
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
      margin: 8px 0 0;
    }
    .first-unread {
      border-color: var(--mat-sys-primary);
    }
    .new-label {
      margin: 0 0 4px;
      color: var(--mat-sys-primary);
      font: var(--mat-sys-label-medium);
    }
    .quoted {
      border-left: 3px solid var(--mat-sys-outline);
      padding-left: 8px;
      color: var(--mat-sys-on-surface-variant);
    }
    .reply {
      max-width: 860px;
      margin-top: 16px;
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
        const anchor = location.hash.slice(1) || (tp.firstUnreadPostId ? 'post-' + tp.firstUnreadPostId : '');
        if (anchor) setTimeout(() => document.getElementById(anchor)?.scrollIntoView({ block: 'center' }));
      })
      .catch((e) => this.error.set(problemKey(e).replace('errors.', '')));
  }

  protected quote(p: CommunityPostView): void {
    this.replyTo.set(p);
    if (p.author && !this.draft.includes('@' + p.author.username)) this.draft = '@' + p.author.username + ' ' + this.draft;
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
    if (!(await this.dialogs.confirm(this.i18n.translate('community.deletePostConfirm'), { danger: true }))) return;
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
        this.snack.open(this.i18n.translate('community.moved', { forum: f.name }), undefined, { duration: 3000 });
      })
      .catch((e) => this.toast(e));
  }

  protected async rename(): Promise<void> {
    const title = await this.dialogs.prompt({ label: this.i18n.translate('community.topicTitle'), value: this.topic()!.title, maxLength: 200, confirmKey: 'common.save' });
    if (title) this.patch({ title });
  }

  protected async removeTopic(): Promise<void> {
    if (!(await this.dialogs.confirm(this.i18n.translate('community.deleteTopicConfirm'), { danger: true }))) return;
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
