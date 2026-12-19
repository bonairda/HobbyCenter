import { keepSignals } from '../../core/navigation/back.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService } from '../../core/theme/appearance.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createCommunity } from '../../api/fn/community-controller/create-community';
import { listMyCommunities } from '../../api/fn/community-controller/list-my-communities';
import { listRecentTopics } from '../../api/fn/community-controller/list-recent-topics';
import { searchCommunities } from '../../api/fn/community-controller/search-communities';
import { CommunitySummaryView } from '../../api/models/community-summary-view';
import { RecentTopicView } from '../../api/models/recent-topic-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { AgoPipe, Avatar } from '../../shared/forum-bits';

const PAGE = 48;

/**
 * Comunidades (/communities y /h/:hobby/community): las mías, el resto, de qué se está hablando y
 * los hobbies que aún no tienen ninguna (ADR-047, ADR-176). El alta se abre con un botón.
 */
@Component({
  selector: 'hc-communities',
  imports: [
    AgoPipe,
    Avatar,
    NgTemplateOutlet,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="top">
        <div class="titles">
          <h1 class="page-title">{{ t('community.title') }}</h1>
          <p class="lead">{{ t(hobby() ? 'community.leadHobby' : 'community.lead') }}</p>
        </div>
        @if (auth.hasFeature('community.create') && !creating()) {
          <button mat-flat-button type="button" class="hc-labelled" (click)="open()">
            <mat-icon>add</mat-icon>{{ t('community.create') }}
          </button>
        }
      </header>

      @if (creating()) {
        <form class="create" (submit)="$event.preventDefault(); create()">
          <h2>{{ t('community.create') }}</h2>
          <mat-form-field>
            <mat-label>{{ t('community.name') }}</mat-label>
            <input matInput name="name" [(ngModel)]="name" maxlength="80" required />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('community.visibility') }}</mat-label>
            <mat-select name="visibility" [(ngModel)]="visibility">
              <mat-option value="PUBLIC">{{ t('community.public') }}</mat-option>
              <mat-option value="PRIVATE">{{ t('community.private') }}</mat-option>
            </mat-select>
          </mat-form-field>
          @if (!hobby() && places().length) {
            <mat-form-field>
              <mat-label>{{ t('community.about') }}</mat-label>
              <mat-select
                name="hobby"
                [value]="place()"
                (selectionChange)="place.set($event.value)"
              >
                <mat-option [value]="null">{{ t('community.anyHobby') }}</mat-option>
                @for (p of places(); track p.id) {
                  <mat-option [value]="p.id">{{ p.label }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-form-field class="wide">
            <mat-label>{{ t('community.description') }}</mat-label>
            <textarea
              matInput
              name="description"
              [(ngModel)]="description"
              maxlength="2000"
              rows="2"
            ></textarea>
          </mat-form-field>
          <div class="wide buttons">
            <button mat-flat-button type="submit" [disabled]="saving()">
              {{ t('community.createAction') }}
            </button>
            <button mat-button type="button" (click)="creating.set(false)">
              {{ t('common.cancel') }}
            </button>
          </div>
        </form>
      }

      <div class="layout">
        <div class="main">
          <mat-form-field subscriptSizing="dynamic" class="hc-search search">
            <mat-label>{{ t('community.search') }}</mat-label>
            <mat-icon matPrefix>search</mat-icon>
            <input matInput [ngModel]="q()" (ngModelChange)="q.set($event); load()" />
          </mat-form-field>

          @if (mine().length && !q()) {
            <h2 class="section">{{ t('community.mine') }}</h2>
            <div class="grid">
              @for (c of mine(); track c.id) {
                <ng-container *ngTemplateOutlet="card; context: { $implicit: c }" />
              }
            </div>
          }

          @if (others().length) {
            <h2 class="section">{{ t(q() ? 'community.found' : 'community.discover') }}</h2>
            <div class="grid">
              @for (c of others(); track c.id) {
                <ng-container *ngTemplateOutlet="card; context: { $implicit: c }" />
              }
            </div>
          } @else if (loaded() && q()) {
            <p class="muted">{{ t('community.noResults') }}</p>
          } @else if (loaded() && !mine().length) {
            <div class="empty">
              <mat-icon>forum</mat-icon>
              <p>{{ t('community.none') }}</p>
            </div>
          }

          @if (missing().length) {
            <h2 class="section">{{ t('community.missing') }}</h2>
            <p class="muted small">{{ t('community.missingLead') }}</p>
            <div class="starters">
              @for (p of missing(); track p.id) {
                <button
                  type="button"
                  class="starter"
                  [style.--hobby-color]="p.color"
                  (click)="open(p.id)"
                  [attr.aria-label]="t('community.startFor', { name: p.label })"
                >
                  <mat-icon>{{ p.icon || 'interests' }}</mat-icon>
                  <span>{{ p.label }}</span>
                  <mat-icon class="plus" aria-hidden="true">add</mat-icon>
                </button>
              }
            </div>
          }
        </div>

        <section class="talk" aria-labelledby="talk-title">
          <h2 id="talk-title">{{ t('community.recent') }}</h2>
          @for (topic of recent(); track topic.id) {
            <a class="topic" [routerLink]="['/c', topic.communitySlug, 't', topic.id]">
              <hc-avatar
                [url]="topic.author?.avatarUrl"
                [name]="topic.author?.displayName || topic.author?.username || '?'"
                [size]="32"
              />
              <span class="text">
                <strong>{{ topic.title }}</strong>
                @if (topic.excerpt) {
                  <span class="excerpt">{{ topic.excerpt }}</span>
                }
                <span class="meta"
                  >{{ topic.communityName }} ·
                  {{ t('community.replies', { count: topic.replies }) }} ·
                  {{ topic.lastPostAt | ago }}</span
                >
              </span>
            </a>
          } @empty {
            @if (loaded()) {
              <p class="muted">{{ t('community.recentNone') }}</p>
            }
          }
        </section>
      </div>

      <ng-template #card let-c>
        <a class="card hc-rise" [routerLink]="['/c', c.slug]" [style.--hobby-color]="color(c)">
          <span class="band">
            @if (c.bannerUrl) {
              <img [src]="c.bannerUrl" alt="" loading="lazy" />
            } @else {
              <mat-icon aria-hidden="true">{{ icon(c) }}</mat-icon>
            }
          </span>
          <span class="face">
            @if (c.avatarUrl) {
              <img [src]="c.avatarUrl" alt="" />
            } @else {
              {{ c.name.charAt(0).toUpperCase() }}
            }
          </span>
          <span class="body">
            <strong class="name"
              >{{ c.name }}
              @if (c.visibility === 'PRIVATE') {
                <mat-icon class="lock" [attr.aria-label]="t('community.private')">lock</mat-icon>
              }
            </strong>
            @if (c.hobbyName) {
              <span class="where">{{ c.hobbyName }}</span>
            }
            @if (c.description) {
              <span class="desc">{{ c.description }}</span>
            }
            <span class="figures">
              <span
                ><mat-icon aria-hidden="true">group</mat-icon
                >{{ t('community.members', { count: c.memberCount }) }}</span
              >
              @if (c.topicCount) {
                <span
                  ><mat-icon aria-hidden="true">forum</mat-icon
                  >{{ t('community.topics', { count: c.topicCount }) }}</span
                >
              }
              @if (c.lastPostAt) {
                <span
                  ><mat-icon aria-hidden="true">schedule</mat-icon>{{ c.lastPostAt | ago }}</span
                >
              }
            </span>
            @if (c.membership) {
              <span class="tag">{{
                t(
                  'community.role.' +
                    (c.membership.status === 'ACTIVE' ? c.membership.role : c.membership.status)
                )
              }}</span>
            }
          </span>
        </a>
      </ng-template>
    </ng-container>
  `,
  styleUrl: './communities.scss',
})
export class Communities {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly navigation = inject(NavigationService);
  private readonly appearance = inject(AppearanceService);
  /** Juego elegido si el hobby se divide (ADR-124); en /communities salen todas. */
  private readonly section = computed(() => {
    const hobby = this.hobby();
    return hobby ? this.sections.current(hobby)?.code : undefined;
  });
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  /** Hobby de la ruta /h/:hobby/community (opcional). */
  readonly hobby = input<string>();

  protected readonly q = signal('');
  protected readonly results = signal<CommunitySummaryView[]>([]);
  private readonly total = signal(0);
  protected readonly loaded = signal(false);
  protected readonly mine = signal<CommunitySummaryView[]>([]);
  protected readonly recent = signal<RecentTopicView[]>([]);
  protected readonly creating = signal(false);
  protected readonly saving = signal(false);
  protected name = '';
  protected description = '';
  protected visibility = 'PUBLIC';
  /** De qué va la comunidad nueva, si no se crea desde dentro de un hobby: hobby, o hobby:sección. */
  protected readonly place = signal<string | null>(null);
  private debounce: ReturnType<typeof setTimeout> | undefined;

  /** Las que no son mías: las mías ya van arriba. Al buscar salen todas. */
  protected readonly others = computed(() => {
    if (this.q()) return this.results();
    const mine = new Set(this.mine().map((c) => c.id));
    return this.results().filter((c) => !mine.has(c.id));
  });

  /** Mis hobbies con comunidades (y cada juego, en los que se dividen). */
  protected readonly places = computed(() =>
    this.navigation
      .nav()
      .hobbies.filter((h) => h.items.some((i) => i.route === `/h/${h.slug}/community`))
      .flatMap((h) => {
        const color = this.appearance.hobbyColor(h.slug, h.color);
        const base = { hobby: h.slug, icon: h.icon, color };
        return h.sections.length
          ? h.sections.map((s) => ({
              ...base,
              id: `${h.slug}:${s.code}`,
              section: s.code as string | undefined,
              label: s.label,
            }))
          : [{ ...base, id: h.slug, section: undefined, label: h.name }];
      }),
  );

  /** Los que aún no tienen ninguna; solo cuando se ven todas las que hay. */
  protected readonly missing = computed(() => {
    if (
      this.hobby() ||
      this.q() ||
      !this.loaded() ||
      this.total() > PAGE ||
      !this.auth.hasFeature('community.create')
    )
      return [];
    const taken = new Set(
      [...this.results(), ...this.mine()].map((c) =>
        c.section ? `${c.hobby}:${c.section}` : c.hobby,
      ),
    );
    return this.places().filter((p) => !taken.has(p.id));
  });

  constructor() {
    keepSignals('communities', { q: this.q });
    effect(() => {
      const hobby = this.hobby();
      const section = this.section();
      untracked(() => {
        this.search();
        this.api
          .invoke(listRecentTopics, { hobby, section, limit: 8 })
          .then((r) => this.recent.set(r))
          .catch(() => this.recent.set([]));
        if (this.auth.isAuthenticated()) {
          this.api.invoke(listMyCommunities).then((m) => {
            this.mine.set(hobby ? m.filter((c) => c.hobby === hobby && this.isHere(c)) : m);
          });
        }
      });
    });
  }

  private isHere(c: CommunitySummaryView): boolean {
    const section = this.section();
    return !section || c.section === section;
  }

  private nav(c: CommunitySummaryView) {
    return this.navigation.nav().hobbies.find((h) => h.slug === c.hobby);
  }

  protected icon(c: CommunitySummaryView): string {
    return this.nav(c)?.icon || 'forum';
  }

  protected color(c: CommunitySummaryView): string | null | undefined {
    return c.hobby ? this.appearance.hobbyColor(c.hobby, this.nav(c)?.color) : null;
  }

  protected load(): void {
    clearTimeout(this.debounce);
    this.debounce = setTimeout(() => this.search(), 250);
  }

  private search(): void {
    this.api
      .invoke(searchCommunities, {
        hobby: this.hobby(),
        section: this.section(),
        q: this.q() || undefined,
        size: PAGE,
      })
      .then((p) => {
        this.results.set(p.content);
        this.total.set(p.totalElements);
        this.loaded.set(true);
      });
  }

  /** Abre el alta; con {@code place}, ya puesta en ese hobby. */
  protected open(place: string | null = null): void {
    this.place.set(place);
    this.creating.set(true);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  protected create(): void {
    if (!this.name.trim() || this.saving()) return;
    const place = this.places().find((p) => p.id === this.place());
    this.saving.set(true);
    this.api
      .invoke(createCommunity, {
        body: {
          name: this.name.trim(),
          description: this.description.trim() || undefined,
          visibility: this.visibility,
          hobby: this.hobby() ?? place?.hobby,
          section: this.hobby() ? this.section() : place?.section,
        },
      })
      .then((c) => this.router.navigate(['/c', c.slug]))
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      )
      .finally(() => this.saving.set(false));
  }
}
