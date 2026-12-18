import { keepSignals } from '../../core/navigation/back.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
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
import { searchCommunities } from '../../api/fn/community-controller/search-communities';
import { CommunitySummaryView } from '../../api/models/community-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';

/**
 * Comunidades (/communities y /h/:hobby/community): búsqueda, mis comunidades y alta
 * (ADR-047).
 */
@Component({
  selector: 'hc-communities',
  imports: [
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
      <h1 class="page-title">{{ t('community.title') }}</h1>
      <p class="lead">{{ t(hobby() ? 'community.leadHobby' : 'community.lead') }}</p>

      <div class="search">
        <mat-form-field subscriptSizing="dynamic" class="hc-search">
          <mat-label>{{ t('community.search') }}</mat-label>
          <mat-icon matPrefix>search</mat-icon>
          <input matInput [ngModel]="q()" (ngModelChange)="q.set($event); load()" />
        </mat-form-field>
      </div>

      @if (mine().length) {
        <h2 class="section">{{ t('community.mine') }}</h2>
        <div class="grid">
          @for (c of mine(); track c.id) {
            <ng-container *ngTemplateOutlet="card; context: { $implicit: c }" />
          }
        </div>
      }

      <h2 class="section">{{ t('community.all', { count: total() }) }}</h2>
      <div class="grid">
        @for (c of results(); track c.id) {
          <ng-container *ngTemplateOutlet="card; context: { $implicit: c }" />
        } @empty {
          <p class="muted">{{ t('community.none') }}</p>
        }
      </div>

      @if (auth.hasFeature('community.create')) {
        <h2 class="section">{{ t('community.create') }}</h2>
        <form class="create" (submit)="$event.preventDefault(); create()">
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
          <button mat-flat-button type="submit">{{ t('community.createAction') }}</button>
        </form>
      }

      <ng-template #card let-c>
        <a class="card" [routerLink]="['/c', c.slug]">
          <div class="head">
            @if (c.avatarUrl) {
              <img class="avatar" [src]="c.avatarUrl" alt="" />
            } @else {
              <mat-icon>{{ c.visibility === 'PRIVATE' ? 'lock' : 'forum' }}</mat-icon>
            }
            <strong>{{ c.name }}</strong>
            @if (c.avatarUrl && c.visibility === 'PRIVATE') {
              <mat-icon class="small-icon">lock</mat-icon>
            }
          </div>
          @if (c.description) {
            <p class="desc">{{ c.description }}</p>
          }
          <div class="meta">
            <span>{{ t('community.members', { count: c.memberCount }) }}</span>
            @if (c.hobbyName) {
              <span>· {{ c.hobbyName }}</span>
            }
            @if (c.membership) {
              <span class="tag">{{
                t(
                  'community.role.' +
                    (c.membership.status === 'ACTIVE' ? c.membership.role : c.membership.status)
                )
              }}</span>
            }
          </div>
        </a>
      </ng-template>
    </ng-container>
  `,
  styles: `
    .lead,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .lead {
      margin: -8px 0 16px;
    }
    .search mat-form-field {
      width: min(420px, 100%);
    }
    .section {
      font: var(--mat-sys-title-medium);
      margin: 24px 0 12px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      gap: 12px;
    }
    .card {
      display: block;
      padding: 12px 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      color: inherit;
      text-decoration: none;
      background: var(--mat-sys-surface-container-low);
    }
    .card:hover {
      background: var(--mat-sys-surface-container);
    }
    .head {
      display: flex;
      gap: 8px;
      align-items: center;
    }
    .avatar {
      width: 28px;
      height: 28px;
      border-radius: var(--hc-radius-sm);
      object-fit: cover;
    }
    .small-icon {
      font-size: 18px;
      width: 18px;
      height: 18px;
    }
    .desc {
      margin: 6px 0;
      color: var(--mat-sys-on-surface-variant);
      overflow: hidden;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
    }
    .meta {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .tag {
      padding: 0 8px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
    }
    .create {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      align-items: center;
      max-width: 720px;
      mat-form-field {
        width: 240px;
      }
      .wide {
        width: 100%;
      }
    }
  `,
})
export class Communities {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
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
  protected readonly total = signal(0);
  protected readonly mine = signal<CommunitySummaryView[]>([]);
  protected name = '';
  protected description = '';
  protected visibility = 'PUBLIC';
  private debounce: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    keepSignals('communities', { q: this.q });
    effect(() => {
      this.hobby();
      this.section();
      untracked(() => {
        this.search();
        if (this.auth.isAuthenticated()) {
          this.api.invoke(listMyCommunities).then((m) => {
            const hobby = this.hobby();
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
        size: 48,
      })
      .then((p) => {
        this.results.set(p.content);
        this.total.set(p.totalElements);
      });
  }

  protected create(): void {
    if (!this.name.trim()) return;
    this.api
      .invoke(createCommunity, {
        body: {
          name: this.name.trim(),
          description: this.description.trim() || undefined,
          visibility: this.visibility,
          hobby: this.hobby(),
          section: this.section(),
        },
      })
      .then((c) => this.router.navigate(['/c', c.slug]))
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
