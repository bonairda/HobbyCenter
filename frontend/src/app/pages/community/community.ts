import { NativePhoto } from '../../shared/native-photo';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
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
import { createForum } from '../../api/fn/community-controller/create-forum';
import { deleteCommunity } from '../../api/fn/community-controller/delete-community';
import { deleteForum } from '../../api/fn/community-controller/delete-forum';
import { getCommunity } from '../../api/fn/community-controller/get-community';
import { joinCommunity } from '../../api/fn/community-controller/join-community';
import { leaveCommunity } from '../../api/fn/community-controller/leave-community';
import { reorderForums } from '../../api/fn/community-controller/reorder-forums';
import { searchCommunityPosts } from '../../api/fn/community-controller/search-community-posts';
import { updateCommunity } from '../../api/fn/community-controller/update-community';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { CommunitySearchHitView } from '../../api/models/community-search-hit-view';
import { CommunityView } from '../../api/models/community-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService } from '../../core/theme/appearance.service';
import { listRecentTopics } from '../../api/fn/community-controller/list-recent-topics';
import { RecentTopicView } from '../../api/models/recent-topic-view';
import { Dialogs } from '../../shared/dialogs';
import { Avatar } from '../../shared/avatar';
import { AgoPipe } from '../../shared/forum-bits';
import { EmptyState } from '../../shared/states';
import { ShareButton } from '../../shared/share-button';
import { Loading } from '../../shared/loading';

/** Una comunidad (/c/:slug): cabecera, unirse o salir, de qué se habla, foros y administración. */
@Component({
  selector: 'hc-community',
  imports: [
    Loading,
    AgoPipe,
    Avatar,
    EmptyState,
    NativePhoto,
    DatePipe,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatSelectModule,
    ShareButton,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (notFound()) {
        <h1>{{ t('notFound.title') }}</h1>
      } @else if (c(); as c) {
        <header class="hero" [style.--hobby-color]="place()?.color">
          @if (bannerPreview(); as url) {
            <div
              class="banner"
              [style.background-image]="'url(' + url + ')'"
              role="img"
              [attr.aria-label]="c.name"
            ></div>
          } @else {
            <div class="banner plain" aria-hidden="true">
              <mat-icon>{{ place()?.icon || 'forum' }}</mat-icon>
            </div>
          }
          <div class="identity">
            <span class="face" aria-hidden="true">
              @if (c.avatarUrl) {
                <img [src]="c.avatarUrl" alt="" />
              } @else {
                {{ c.name.charAt(0).toUpperCase() }}
              }
            </span>
            <div class="names">
              <h1>
                {{ c.name }}
                @if (c.visibility === 'PRIVATE') {
                  <mat-icon [attr.aria-label]="t('community.private')">lock</mat-icon>
                }
              </h1>
              <p class="meta">
                {{ t('community.members', { count: c.memberCount }) }}
                @if (c.hobbyName) {
                  · <a [routerLink]="['/h', c.hobby]">{{ c.hobbyName }}</a>
                }
                · {{ t(c.visibility === 'PRIVATE' ? 'community.private' : 'community.public') }} ·
                {{ t('community.ownedBy', { owner: c.owner.displayName || c.owner.username }) }}
              </p>
            </div>
            <div class="actions">
              <hc-share-button [title]="c.name" [path]="'/c/' + c.slug" />
              @if (c.canPost && c.forums.length) {
                @if (c.forums.length === 1) {
                  <a
                    mat-flat-button
                    [routerLink]="['/c', c.slug, 'f', c.forums[0].id]"
                    [queryParams]="{ new: 1 }"
                    ><mat-icon>edit_square</mat-icon>{{ t('community.newTopic') }}</a
                  >
                } @else {
                  <button mat-flat-button [matMenuTriggerFor]="where">
                    <mat-icon>edit_square</mat-icon>{{ t('community.newTopic') }}
                  </button>
                  <mat-menu #where="matMenu">
                    @for (f of c.forums; track f.id) {
                      <a
                        mat-menu-item
                        [routerLink]="['/c', c.slug, 'f', f.id]"
                        [queryParams]="{ new: 1 }"
                        >{{ f.name }}</a
                      >
                    }
                  </mat-menu>
                }
              }
              @if (auth.isAuthenticated()) {
                @switch (c.membership?.status) {
                  @case ('ACTIVE') {
                    @if (!c.isOwner) {
                      <button mat-stroked-button (click)="leave()">
                        {{ t('community.leave') }}
                      </button>
                    }
                  }
                  @case ('PENDING') {
                    <button mat-stroked-button (click)="leave()">
                      {{ t('community.cancelRequest') }}
                    </button>
                  }
                  @case ('BANNED') {
                    <span class="banned">{{ t('community.banned') }}</span>
                  }
                  @default {
                    <button mat-flat-button (click)="join()">
                      {{
                        t(c.visibility === 'PRIVATE' ? 'community.requestJoin' : 'community.join')
                      }}
                    </button>
                  }
                }
              }
              @if (c.canRead) {
                <a mat-button [routerLink]="['/c', c.slug, 'members']"
                  ><mat-icon>group</mat-icon>{{ t('community.membersTitle') }}</a
                >
              }
              @if (c.isOwner || c.canModerate) {
                <button
                  mat-icon-button
                  [matMenuTriggerFor]="admin"
                  [attr.aria-label]="t('community.manage')"
                >
                  <mat-icon>settings</mat-icon>
                </button>
                <mat-menu #admin="matMenu">
                  @if (c.isOwner) {
                    <button mat-menu-item (click)="editing.set(true)">
                      <mat-icon>edit</mat-icon>{{ t('community.edit') }}
                    </button>
                  }
                  <button mat-menu-item (click)="addingForum.set(true)">
                    <mat-icon>add</mat-icon>{{ t('community.addForum') }}
                  </button>
                  @if (c.isOwner) {
                    <button mat-menu-item (click)="remove()">
                      <mat-icon>delete</mat-icon>{{ t('community.delete') }}
                    </button>
                  }
                </mat-menu>
              }
            </div>
          </div>
          @if (c.description) {
            <p class="about">{{ c.description }}</p>
          }
        </header>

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
              <textarea
                matInput
                name="description"
                [(ngModel)]="editDescription"
                rows="3"
                maxlength="2000"
              ></textarea>
            </mat-form-field>
            <div class="row avatar-row">
              @if (avatarPreview(); as url) {
                <img class="avatar big" [src]="url" alt="" />
              }
              <button
                mat-stroked-button
                type="button"
                (click)="file.click()"
                [disabled]="uploading()"
              >
                <mat-icon>image</mat-icon>{{ t('community.avatar') }}
              </button>
              <input
                #file
                type="file"
                hcNativePhoto
                accept="image/png,image/jpeg,image/gif,image/webp"
                hidden
                (change)="upload($event, 'AVATAR')"
              />
              @if (avatarPreview()) {
                <button mat-button type="button" (click)="avatar.set({ id: null, url: null })">
                  {{ t('community.removeAvatar') }}
                </button>
              }
            </div>
            <div class="row avatar-row">
              <button
                mat-stroked-button
                type="button"
                (click)="bannerFile.click()"
                [disabled]="uploading()"
              >
                <mat-icon>panorama</mat-icon>{{ t('community.banner') }}
              </button>
              <input
                #bannerFile
                type="file"
                hcNativePhoto
                accept="image/png,image/jpeg,image/gif,image/webp"
                hidden
                (change)="upload($event, 'BANNER')"
              />
              @if (bannerPreview()) {
                <button mat-button type="button" (click)="banner.set({ id: null, url: null })">
                  {{ t('community.removeBanner') }}
                </button>
              }
              <span class="muted small">{{ t('community.bannerHint') }}</span>
            </div>
            <div class="save-bar">
              <button mat-flat-button type="submit">{{ t('common.save') }}</button>
              <button
                mat-button
                type="button"
                (click)="editing.set(false); avatar.set(null); banner.set(null)"
              >
                {{ t('common.cancel') }}
              </button>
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
              <input
                matInput
                name="forumDescription"
                [(ngModel)]="forumDescription"
                maxlength="500"
              />
            </mat-form-field>
            <div class="row">
              <button mat-flat-button type="submit">{{ t('community.addForum') }}</button>
              <button mat-button type="button" (click)="addingForum.set(false)">
                {{ t('common.cancel') }}
              </button>
            </div>
          </form>
        }

        @if (!c.canRead) {
          <p class="notice info">
            <mat-icon inline>lock</mat-icon> {{ t('community.privateNotice') }}
          </p>
        } @else {
          <form class="search" (submit)="$event.preventDefault(); search()">
            <mat-form-field subscriptSizing="dynamic" class="hc-search">
              <mat-label>{{ t('community.searchPosts') }}</mat-label>
              <mat-icon matPrefix>search</mat-icon>
              <input matInput name="q" [(ngModel)]="query" maxlength="100" />
              @if (hits()) {
                <button
                  matSuffix
                  mat-icon-button
                  type="button"
                  (click)="clearSearch()"
                  [attr.aria-label]="t('common.cancel')"
                >
                  <mat-icon>close</mat-icon>
                </button>
              }
            </mat-form-field>
          </form>
          @if (hits(); as hits) {
            <h2 class="section">{{ t('community.searchResults', { count: hits.length }) }}</h2>
            <ul class="hits">
              @for (h of hits; track h.postId) {
                <li>
                  <a [routerLink]="['/c', c.slug, 't', h.topicId]" [fragment]="'post-' + h.postId">
                    <strong>{{ h.topicTitle }}</strong>
                    <span class="muted small">
                      {{ h.forumName }} · {{ h.author?.displayName || h.author?.username }} ·
                      {{ h.createdAt | date: 'short' : undefined : language.current() }}
                    </span>
                    <span class="excerpt">{{ h.excerpt }}</span>
                  </a>
                </li>
              } @empty {
                <li class="empty-item">
                  <p class="muted">{{ t('community.noResults') }}</p>
                </li>
              }
            </ul>
          }
          <div class="layout">
            @if (!hits()) {
              <section aria-labelledby="recent-title">
                <h2 class="section" id="recent-title">{{ t('community.recent') }}</h2>
                @if (recent(); as topics) {
                  <ul class="topics">
                    @for (topic of topics; track topic.id) {
                      <li>
                        <a class="hc-rise" [routerLink]="['/c', c.slug, 't', topic.id]">
                          <hc-avatar
                            [url]="topic.author?.avatarUrl"
                            [frame]="topic.author?.avatarFrame"
                            [name]="topic.author?.displayName || topic.author?.username || '?'"
                            [size]="36"
                          />
                          <span class="text">
                            <strong>{{ topic.title }}</strong>
                            @if (topic.excerpt) {
                              <span class="excerpt">{{ topic.excerpt }}</span>
                            }
                            <span class="muted small"
                              >{{ topic.author?.displayName || topic.author?.username }} ·
                              {{ t('community.replies', { count: topic.replies }) }} ·
                              {{ topic.lastPostAt | ago }}</span
                            >
                          </span>
                        </a>
                      </li>
                    }
                  </ul>
                  @if (!topics.length) {
                    <hc-empty-state
                      compact
                      icon="forum"
                      [title]="t('community.noTopics')"
                      [text]="c.canPost ? t('community.startOne') : undefined"
                    />
                  }
                }
              </section>
            }
            <section>
              <h2 class="section">{{ t('community.forums') }}</h2>
              <ul class="forums">
                @for (f of c.forums; track f.id; let i = $index, last = $last) {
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
                    @if (c.canModerate && c.forums.length > 1) {
                      <button
                        mat-icon-button
                        (click)="move(i, -1)"
                        [disabled]="i === 0"
                        [attr.aria-label]="t('community.moveUp')"
                      >
                        <mat-icon>arrow_upward</mat-icon>
                      </button>
                      <button
                        mat-icon-button
                        (click)="move(i, 1)"
                        [disabled]="last"
                        [attr.aria-label]="t('community.moveDown')"
                      >
                        <mat-icon>arrow_downward</mat-icon>
                      </button>
                    }
                    @if (c.canModerate && f.topicCount === 0 && c.forums.length > 1) {
                      <button
                        mat-icon-button
                        (click)="removeForum(f.id)"
                        [attr.aria-label]="t('common.delete')"
                      >
                        <mat-icon>delete</mat-icon>
                      </button>
                    }
                  </li>
                }
              </ul>
            </section>
          </div>
        }
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styleUrl: './community.scss',
})
export class CommunityPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  protected readonly language = inject(LanguageService);
  private readonly dialogs = inject(Dialogs);
  private readonly navigation = inject(NavigationService);
  private readonly appearance = inject(AppearanceService);
  readonly slug = input.required<string>();

  protected readonly c = signal<CommunityView | null>(null);
  protected readonly notFound = signal(false);
  /** De qué se está hablando aquí; null mientras carga. */
  protected readonly recent = signal<RecentTopicView[] | null>(null);
  /** Su hobby, con el color de la persona. */
  protected readonly place = computed(() => {
    const slug = this.c()?.hobby;
    if (!slug) return null;
    const h = this.navigation.nav().hobbies.find((x) => x.slug === slug);
    return { icon: h?.icon, color: this.appearance.hobbyColor(slug, h?.color) };
  });
  protected readonly editing = signal(false);
  protected readonly addingForum = signal(false);
  protected editName = '';
  protected editDescription = '';
  protected editVisibility = 'PUBLIC';
  protected forumName = '';
  protected forumDescription = '';
  protected query = '';
  protected readonly hits = signal<CommunitySearchHitView[] | null>(null);
  /** Avatar elegido en la edición (id null = quitarlo); null = sin cambios. */
  protected readonly avatar = signal<{ id: string | null; url: string | null } | null>(null);
  protected readonly avatarPreview = computed(() => {
    const a = this.avatar();
    return a ? a.url : (this.c()?.avatarUrl ?? null);
  });
  /** Cabecera elegida en la edición (id null = quitarla); null = sin cambios. */
  protected readonly banner = signal<{ id: string | null; url: string | null } | null>(null);
  protected readonly bannerPreview = computed(() => {
    const b = this.banner();
    return b ? b.url : (this.c()?.bannerUrl ?? null);
  });
  protected readonly uploading = signal(false);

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
        if (c.canRead) this.loadRecent(slug);
        this.editName = c.name;
        this.editDescription = c.description ?? '';
        this.editVisibility = c.visibility;
        this.avatar.set(null);
        this.banner.set(null);
      })
      .catch(() => this.notFound.set(true));
  }

  private loadRecent(slug: string): void {
    this.api
      .invoke(listRecentTopics, { community: slug, limit: 12 })
      .then((r) => this.recent.set(r))
      .catch(() => this.recent.set([]));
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
        body: {
          name: this.editName,
          description: this.editDescription,
          visibility: this.editVisibility,
          avatarFileId: this.avatar()?.id ?? undefined,
          removeAvatar: this.avatar()?.id === null,
          bannerFileId: this.banner()?.id ?? undefined,
          removeBanner: this.banner()?.id === null,
        },
      })
      .then((v) => {
        this.c.set(v);
        this.avatar.set(null);
        this.banner.set(null);
        this.editing.set(false);
      })
      .catch((e) => this.error(e));
  }

  protected addForum(): void {
    if (!this.forumName.trim()) return;
    this.run(
      this.api.invoke(createForum, {
        slug: this.slug(),
        body: {
          name: this.forumName.trim(),
          description: this.forumDescription.trim() || undefined,
        },
      }),
      () => {
        this.addingForum.set(false);
        this.forumName = '';
        this.forumDescription = '';
      },
    );
  }

  protected upload(event: Event, purpose: 'AVATAR' | 'BANNER'): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.uploading.set(true);
    this.api
      .invoke(uploadFile, { purpose, body: { file } })
      .then((f) => (purpose === 'AVATAR' ? this.avatar : this.banner).set({ id: f.id, url: f.url }))
      .catch((e) => this.error(e))
      .finally(() => this.uploading.set(false));
  }

  /** Mueve un foro una posición arriba (-1) o abajo (+1). */
  protected move(index: number, delta: number): void {
    const ids = this.c()!.forums.map((f) => f.id);
    [ids[index], ids[index + delta]] = [ids[index + delta], ids[index]];
    this.api
      .invoke(reorderForums, { slug: this.slug(), body: { forumIds: ids } })
      .then((forums) => this.c.update((c) => (c ? { ...c, forums } : c)))
      .catch((e) => this.error(e));
  }

  protected search(): void {
    const q = this.query.trim();
    if (q.length < 2) return;
    this.api
      .invoke(searchCommunityPosts, { slug: this.slug(), q })
      .then((h) => this.hits.set(h))
      .catch((e) => this.error(e));
  }

  protected clearSearch(): void {
    this.query = '';
    this.hits.set(null);
  }

  protected removeForum(id: string): void {
    this.run(this.api.invoke(deleteForum, { id }));
  }

  protected async remove(): Promise<void> {
    if (
      !(await this.dialogs.confirm(
        this.i18n.translate('community.deleteConfirm', { name: this.c()!.name }),
        { danger: true },
      ))
    )
      return;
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
