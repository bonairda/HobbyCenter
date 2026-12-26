import { keepList, keepSignals, pagesUpTo } from '../../core/navigation/back.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createList } from '../../api/fn/lists-controller/create-list';
import { exploreSets } from '../../api/fn/sets-controller/explore-sets';
import { listMySets } from '../../api/fn/sets-controller/list-my-sets';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { SetGroupView } from '../../api/models/set-group-view';
import { SetSummaryView } from '../../api/models/set-summary-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { Dialogs } from '../../shared/dialogs';
import { EmptyState, SkeletonGrid } from '../../shared/states';
import { PeopleLists } from './people-lists';
import { SetCard } from './set-card';

const PAGE = 24;

type Tab = 'mine' | 'explore' | 'people';

/**
 * Listas de un hobby (/h/:hobby/lists, ADR-177): «Lo mío» (mis listas, y las expansiones y series que
 * sigo o he empezado), «Explorar» (todas las expansiones y series) y «De la gente» (listas públicas, ADR-330).
 */
@Component({
  selector: 'hc-sets-page',
  imports: [
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    EmptyState,
    SkeletonGrid,
    SetCard,
    PeopleLists,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="head">
        <h1 class="page-title">
          {{ t(auth.isAuthenticated() ? 'sets.title' : 'sets.titlePublic') }}
        </h1>
        @if (auth.isAuthenticated()) {
          <button mat-flat-button type="button" (click)="create()">
            <mat-icon>add</mat-icon>{{ t('sets.create') }}
          </button>
        }
      </div>
      @if (auth.isAuthenticated()) {
        <mat-button-toggle-group
          class="tabs"
          [value]="tab()"
          (change)="setTab($event.value)"
          [attr.aria-label]="t('sets.title')"
        >
          <mat-button-toggle value="mine">{{ t('sets.mine') }}</mat-button-toggle>
          <mat-button-toggle value="explore">{{ t('sets.explore') }}</mat-button-toggle>
          <mat-button-toggle value="people">{{ t('sets.people') }}</mat-button-toggle>
        </mat-button-toggle-group>
      }

      @if (tab() === 'mine') {
        @if (loading()) {
          <hc-skeleton-grid [count]="4" />
        } @else {
          @if (goals().length) {
            <h2>{{ t('sets.goals') }}</h2>
            <div class="grid">
              @for (s of goals(); track s.key) {
                <hc-set-card [set]="s" />
              }
            </div>
          }
          @if (lists().length) {
            <h2>{{ t('sets.myLists') }}</h2>
            <div class="grid">
              @for (s of lists(); track s.key) {
                <hc-set-card [set]="s" />
              }
            </div>
          }
          @if (others().length) {
            <h2>{{ t('sets.others') }}</h2>
            <div class="grid">
              @for (s of others(); track s.key) {
                <hc-set-card [set]="s" />
              }
            </div>
          }
          @if (!mine().length) {
            <hc-empty-state
              icon="style"
              [title]="t('sets.emptyTitle')"
              [text]="t('sets.emptyText')"
            >
              <button mat-stroked-button type="button" (click)="setTab('explore')">
                {{ t('sets.explore') }}
              </button>
            </hc-empty-state>
          }
        }
      } @else if (tab() === 'people') {
        <hc-people-lists [hobby]="hobby()" [section]="section()" />
      } @else {
        <form class="filters" (submit)="$event.preventDefault(); search(q.value)">
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('sets.search') }}</mat-label>
            <mat-icon matPrefix>search</mat-icon>
            <input #q matInput type="search" [value]="query()" (search)="search(q.value)" />
          </mat-form-field>
          @if (groups().length > 1 && !section()) {
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('sets.group') }}</mat-label>
              <mat-select [value]="group()" (selectionChange)="setGroup($event.value)">
                <mat-option [value]="null">{{ t('sets.allGroups') }}</mat-option>
                @for (g of groups(); track g.code) {
                  <mat-option [value]="g.code">{{ g.label }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
        </form>
        @if (loading() && !found().length) {
          <hc-skeleton-grid [count]="6" />
        } @else if (!found().length) {
          <hc-empty-state icon="search_off" [title]="t('sets.noneFound')" />
        } @else {
          <p class="total">{{ t('sets.found', { count: total() }) }}</p>
          <div class="grid">
            @for (s of found(); track s.key) {
              <hc-set-card [set]="s" />
            }
          </div>
          @if (found().length < total()) {
            <div class="more">
              <button mat-stroked-button type="button" [disabled]="loading()" (click)="more()">
                {{ t('sets.more') }}
              </button>
            </div>
          }
        }
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      .page-title {
        margin-bottom: 0;
      }
    }
    .lead {
      color: var(--mat-sys-on-surface-variant);
      margin: 8px 0 16px;
    }
    .tabs {
      margin-bottom: 16px;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 16px 0 8px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr));
      gap: 12px;
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: 12px;
      margin-bottom: 12px;
      mat-form-field {
        flex: 1 1 220px;
        max-width: 400px;
      }
    }
    .total {
      color: var(--mat-sys-on-surface-variant);
      margin: 0 0 8px;
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
  `,
})
export class SetsPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly snack = inject(MatSnackBar);
  private readonly dialogs = inject(Dialogs);
  private readonly transloco = inject(TranslocoService);
  protected readonly auth = inject(AuthService);
  private readonly sections = inject(HobbySections);
  readonly hobby = input.required<string>();
  /** Sección elegida del hobby (p. ej. un juego de cartas, ADR-124). */
  protected readonly section = computed(() => this.sections.current(this.hobby())?.code);
  /** Pestaña de la URL (`?tab=explore`); sin sesión, siempre «Explorar». */
  readonly tabParam = input<string | undefined>(undefined, { alias: 'tab' });

  protected readonly tab = computed<Tab>(() => {
    const asked = this.tabParam();
    if (!this.auth.isAuthenticated()) return 'explore';
    return asked === 'explore' || asked === 'people' ? asked : 'mine';
  });
  protected readonly loading = signal(true);
  protected readonly mine = signal<SetSummaryView[]>([]);
  protected readonly goals = computed(() =>
    this.mine().filter((s) => s.follow?.goal && s.owned !== s.total),
  );
  /** Mis listas (las normales y las que se completan) y, aparte, expansiones y series. */
  protected readonly lists = computed(() => this.rest().filter((s) => s.kind === 'LIST' && s.mine));
  protected readonly others = computed(() =>
    this.rest().filter((s) => s.kind !== 'LIST' || !s.mine),
  );
  private readonly rest = computed(() => {
    const goals = new Set(this.goals());
    return this.mine().filter((s) => !goals.has(s));
  });
  protected readonly found = signal<SetSummaryView[]>([]);
  protected readonly total = signal(0);
  protected readonly groups = signal<SetGroupView[]>([]);
  protected readonly query = signal('');
  protected readonly group = signal<string | null>(null);
  private page = 0;

  /** Páginas vistas antes de irse (al volver atrás). */
  private restorePage = 0;

  constructor() {
    keepSignals('sets', { query: this.query, group: this.group });
    let restored = keepList(
      'sets',
      { found: this.found, total: this.total, groups: this.groups },
      { read: () => this.page, restore: (p) => (this.restorePage = p) },
    );
    effect(() => {
      const hobby = this.hobby();
      const tab = this.tab();
      this.section();
      untracked(() => {
        if (tab === 'mine') this.loadMine(hobby);
        else if (tab === 'explore') this.loadExplore(true, restored);
        restored = false;
      });
    });
  }

  protected setTab(tab: Tab): void {
    this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { tab: tab === 'mine' ? null : tab },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected search(q: string): void {
    this.query.set(q.trim());
    this.loadExplore(true);
  }

  protected setGroup(group: string | null): void {
    this.group.set(group);
    this.loadExplore(true);
  }

  protected more(): void {
    this.page++;
    this.loadExplore(false);
  }

  /** Un set propio: se crea como una lista que se sigue como set; se le añaden cartas desde el set. */
  protected async create(): Promise<void> {
    const name = await this.dialogs.prompt({
      title: this.transloco.translate('sets.createTitle'),
      label: this.transloco.translate('sets.createName'),
      maxLength: 100,
      confirmKey: 'sets.create',
    });
    if (!name) return;
    try {
      const list = await this.api.invoke(createList, {
        body: { name, ranked: false, visibility: 'PRIVATE', hobby: this.hobby(), set: true },
      });
      await this.router.navigate(['/h', this.hobby(), 'lists', 'list:' + list.id]);
    } catch (e) {
      this.snack.open(this.transloco.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }

  private async loadMine(hobby: string): Promise<void> {
    this.loading.set(true);
    try {
      this.mine.set(await this.api.invoke(listMySets, { hobby, section: this.section() }));
    } catch {
      this.mine.set([]);
    } finally {
      this.loading.set(false);
    }
  }

  private async loadExplore(reset: boolean, restored = false): Promise<void> {
    if (reset) {
      this.page = this.restorePage;
      this.restorePage = 0;
      if (!restored) this.found.set([]);
    }
    this.loading.set(true);
    try {
      const get = (page: number) =>
        this.api.invoke(exploreSets, {
          hobby: this.hobby(),
          q: this.query() || undefined,
          group: this.section() ?? this.group() ?? undefined,
          page,
          size: PAGE,
        });
      const r = await (reset ? pagesUpTo(this.page, get) : get(this.page));
      this.found.update((f) => (reset ? r.content : [...f, ...r.content]));
      this.total.set(r.totalElements);
      this.groups.set(r.groups);
    } catch {
      if (reset && !restored) this.found.set([]);
    } finally {
      this.loading.set(false);
    }
  }
}
