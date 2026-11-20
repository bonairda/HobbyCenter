import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import {
  createForum,
  deleteCommunity,
  deleteForum,
  getCommunity,
  joinCommunity,
  leaveCommunity,
  updateCommunity,
} from '../../api/functions';
import { CommunityView } from '../../api/models/community-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

/** Una comunidad (/c/:slug): cabecera, unirse o salir, foros y administración. */
@Component({
  selector: 'hc-community',
  imports: [
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (c(); as c) {
        <header class="head">
          <div>
            <h1 class="page-title">
              <mat-icon>{{ c.visibility === 'PRIVATE' ? 'lock' : 'forum' }}</mat-icon> {{ c.name }}
            </h1>
            <p class="meta">
              {{ t('community.members', { count: c.memberCount }) }}
              @if (c.hobbyName) {
                · <a [routerLink]="['/h', c.hobby]">{{ c.hobbyName }}</a>
              }
              · {{ t(c.visibility === 'PRIVATE' ? 'community.private' : 'community.public') }}
              · {{ t('community.ownedBy', { owner: c.owner.displayName || c.owner.username }) }}
            </p>
          </div>
          <div class="actions">
            @if (auth.isAuthenticated()) {
              @switch (c.membership?.status) {
                @case ('ACTIVE') {
                  @if (!c.isOwner) {
                    <button mat-stroked-button (click)="leave()">{{ t('community.leave') }}</button>
                  }
                }
                @case ('PENDING') {
                  <button mat-stroked-button (click)="leave()">{{ t('community.cancelRequest') }}</button>
                }
                @case ('BANNED') {
                  <span class="banned">{{ t('community.banned') }}</span>
                }
                @default {
                  <button mat-flat-button (click)="join()">
                    {{ t(c.visibility === 'PRIVATE' ? 'community.requestJoin' : 'community.join') }}
                  </button>
                }
              }
            }
            @if (c.canRead) {
              <a mat-button [routerLink]="['/c', c.slug, 'members']"><mat-icon>group</mat-icon>{{ t('community.membersTitle') }}</a>
            }
            @if (c.isOwner || c.canModerate) {
              <button mat-icon-button [matMenuTriggerFor]="admin" [attr.aria-label]="t('community.manage')">
                <mat-icon>settings</mat-icon>
              </button>
              <mat-menu #admin="matMenu">
                @if (c.isOwner) {
                  <button mat-menu-item (click)="editing.set(true)"><mat-icon>edit</mat-icon>{{ t('community.edit') }}</button>
                }
                <button mat-menu-item (click)="addingForum.set(true)"><mat-icon>add</mat-icon>{{ t('community.addForum') }}</button>
                @if (c.isOwner) {
                  <button mat-menu-item (click)="remove()"><mat-icon>delete</mat-icon>{{ t('community.delete') }}</button>
                }
              </mat-menu>
            }
          </div>
        </header>
        @if (c.description) {
          <p class="desc">{{ c.description }}</p>
        }

        @if (editing()) {
          <form class="box" (submit)="$event.preventDefault(); save()">
            <mat-form-field>
              <mat-label>{{ t('community.name') }}</mat-label>
              <input matInput name="name" [(ngModel)]="editName" maxlength="80" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('community.visibility') }}</mat-label>
              <mat-select name="visibility" [(ngModel)]="editVisibility">
                <mat-option value="PUBLIC">{{ t('community.public') }}</mat-option>
                <mat-option value="PRIVATE">{{ t('community.private') }}</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field class="wide">
              <mat-label>{{ t('community.description') }}</mat-label>
              <textarea matInput name="description" [(ngModel)]="editDescription" rows="3" maxlength="2000"></textarea>
            </mat-form-field>
            <div class="row">
              <button mat-flat-button type="submit">{{ t('common.save') }}</button>
              <button mat-button type="button" (click)="editing.set(false)">{{ t('common.cancel') }}</button>
            </div>
          </form>
        }
        @if (addingForum()) {
          <form class="box" (submit)="$event.preventDefault(); addForum()">
            <mat-form-field>
              <mat-label>{{ t('community.forumName') }}</mat-label>
              <input matInput name="forumName" [(ngModel)]="forumName" maxlength="80" />
            </mat-form-field>
            <mat-form-field class="wide">
              <mat-label>{{ t('community.description') }}</mat-label>
              <input matInput name="forumDescription" [(ngModel)]="forumDescription" maxlength="500" />
            </mat-form-field>
            <div class="row">
              <button mat-flat-button type="submit">{{ t('community.addForum') }}</button>
              <button mat-button type="button" (click)="addingForum.set(false)">{{ t('common.cancel') }}</button>
            </div>
          </form>
        }

        @if (!c.canRead) {
          <p class="notice info"><mat-icon inline>lock</mat-icon> {{ t('community.privateNotice') }}</p>
        } @else {
          <h2 class="section">{{ t('community.forums') }}</h2>
          <ul class="forums">
            @for (f of c.forums; track f.id) {
              <li>
                <a [routerLink]="['/c', c.slug, 'f', f.id]">
                  <strong>{{ f.name }}</strong>
                  @if (f.description) {
                    <span class="muted">{{ f.description }}</span>
                  }
                </a>
                <span class="muted count">
                  {{ t('community.topics', { count: f.topicCount }) }}
                  @if (f.lastPostAt) {
                    · {{ f.lastPostAt | date: 'short' : undefined : language.current() }}
                  }
                </span>
                @if (c.canModerate && f.topicCount === 0 && c.forums.length > 1) {
                  <button mat-icon-button (click)="removeForum(f.id)" [attr.aria-label]="t('common.delete')">
                    <mat-icon>delete</mat-icon>
                  </button>
                }
              </li>
            }
          </ul>
        }
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      justify-content: space-between;
      gap: 12px;
      flex-wrap: wrap;
      align-items: flex-start;
    }
    .page-title {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-bottom: 4px;
    }
    .meta,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .meta {
      margin: 0;
    }
    .actions {
      display: flex;
      gap: 8px;
      align-items: center;
      flex-wrap: wrap;
    }
    .banned {
      color: var(--mat-sys-error);
    }
    .desc {
      white-space: pre-line;
      max-width: 760px;
    }
    .section {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 8px;
    }
    .forums {
      list-style: none;
      padding: 0;
      max-width: 860px;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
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
    .count {
      font: var(--mat-sys-body-small);
      white-space: nowrap;
    }
    .box {
      display: flex;
      flex-wrap: wrap;
      gap: 0 12px;
      max-width: 760px;
      padding: 12px;
      margin: 12px 0;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 12px;
      .wide {
        width: 100%;
      }
    }
    .row {
      display: flex;
      gap: 8px;
    }
  `,
})
export class CommunityPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  readonly slug = input.required<string>();

  protected readonly c = signal<CommunityView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly editing = signal(false);
  protected readonly addingForum = signal(false);
  protected editName = '';
  protected editDescription = '';
  protected editVisibility = 'PUBLIC';
  protected forumName = '';
  protected forumDescription = '';

  constructor() {
    effect(() => {
      const slug = this.slug();
      untracked(() => this.load(slug));
    });
  }

  private load(slug: string): void {
    this.api
      .invoke(getCommunity, { slug })
      .then((c) => {
        this.c.set(c);
        this.editName = c.name;
        this.editDescription = c.description ?? '';
        this.editVisibility = c.visibility;
      })
      .catch(() => this.notFound.set(true));
  }

  protected join(): void {
    this.run(this.api.invoke(joinCommunity, { slug: this.slug() }));
  }

  protected leave(): void {
    this.run(this.api.invoke(leaveCommunity, { slug: this.slug() }));
  }

  protected save(): void {
    const c = this.c()!;
    this.api
      .invoke(updateCommunity, {
        slug: c.slug,
        'If-Match': c.version,
        body: { name: this.editName, description: this.editDescription, visibility: this.editVisibility },
      })
      .then((v) => {
        this.c.set(v);
        this.editing.set(false);
      })
      .catch((e) => this.error(e));
  }

  protected addForum(): void {
    if (!this.forumName.trim()) return;
    this.run(
      this.api.invoke(createForum, {
        slug: this.slug(),
        body: { name: this.forumName.trim(), description: this.forumDescription.trim() || undefined },
      }),
      () => {
        this.addingForum.set(false);
        this.forumName = '';
        this.forumDescription = '';
      },
    );
  }

  protected removeForum(id: string): void {
    this.run(this.api.invoke(deleteForum, { id }));
  }

  protected remove(): void {
    if (!confirm(this.i18n.translate('community.deleteConfirm', { name: this.c()!.name }))) return;
    this.api
      .invoke(deleteCommunity, { slug: this.slug() })
      .then(() => this.router.navigate(['/communities']))
      .catch((e) => this.error(e));
  }

  private run(call: Promise<unknown>, after?: () => void): void {
    call
      .then(() => {
        after?.();
        this.load(this.slug());
      })
      .catch((e) => this.error(e));
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
