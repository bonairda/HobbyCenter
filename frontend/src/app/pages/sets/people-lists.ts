import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { discoverLists } from '../../api/fn/lists-controller/discover-lists';
import { saveOthersList } from '../../api/fn/lists-controller/save-others-list';
import { unsaveOthersList } from '../../api/fn/lists-controller/unsave-others-list';
import { DiscoveredListView } from '../../api/models/discovered-list-view';
import { problemKey } from '../../core/errors/problem';
import { keepList, pagesUpTo } from '../../core/navigation/back.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { SmallImage } from '../../shared/small-image';
import { EmptyState, SkeletonGrid } from '../../shared/states';

const PAGE = 24;

/** «De la gente» (ADR-330): listas públicas de otras personas sobre el hobby, para verlas y guardarlas. */
@Component({
  selector: 'hc-people-lists',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
    CoverPlaceholder,
    EmptyState,
    SkeletonGrid,
    SmallImage,
  ],
  template: `
    <ng-container *transloco="let t">
      @if (loading() && !lists().length) {
        <hc-skeleton-grid [count]="6" />
      } @else if (!lists().length) {
        <hc-empty-state icon="group" [title]="t('sets.peopleEmpty')" />
      } @else {
        <div class="grid">
          @for (l of lists(); track l.id) {
            <article class="card hc-rise">
              <a class="covers" [routerLink]="['/lists', l.id]" tabindex="-1" aria-hidden="true">
                @for (c of l.covers; track c) {
                  <img [src]="c | smallImage" alt="" loading="lazy" />
                } @empty {
                  <div class="blank">
                    <hc-cover-placeholder [title]="l.name" icon="style" [hobby]="hobby()" />
                  </div>
                }
              </a>
              <div class="body">
                <a class="name" [routerLink]="['/lists', l.id]">{{ l.name }}</a>
                <span class="meta">
                  <a [routerLink]="['/u', l.ownerUsername]">{{
                    l.ownerDisplayName || l.ownerUsername
                  }}</a>
                  · {{ t('sets.size', { count: l.itemCount }) }}
                </span>
                <button
                  mat-button
                  type="button"
                  [attr.aria-pressed]="l.saved"
                  [attr.aria-label]="
                    t(l.saved ? 'sets.unsaveNamed' : 'sets.saveNamed', {
                      name: l.name,
                      count: l.saves,
                    })
                  "
                  (click)="toggle(l)"
                >
                  <mat-icon>{{ l.saved ? 'bookmark_added' : 'bookmark_border' }}</mat-icon>{{
                    l.saves
                  }}
                </button>
              </div>
            </article>
          }
        </div>
        @if (lists().length < total()) {
          <div class="more">
            <button mat-stroked-button type="button" [disabled]="loading()" (click)="more()">
              {{ t('sets.more') }}
            </button>
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr));
      gap: 12px;
    }
    /* Las portadas a la izquierda y los datos al lado: sin franjas vacías */
    .card {
      display: flex;
      gap: 12px;
      min-width: 0;
      padding: 12px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
    }
    /* Unas detrás de otras, como cartas en la mano */
    .covers {
      display: flex;
      flex: none;
      img,
      .blank {
        width: 72px;
        height: 101px;
        object-fit: contain;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-surface-container-high);
        box-shadow: 0 0 0 2px var(--mat-sys-surface-container-low);
      }
      .blank {
        position: relative;
        overflow: hidden;
      }
      img + img {
        margin-left: -50px;
      }
    }
    .body {
      display: flex;
      flex: 1;
      flex-direction: column;
      gap: 4px;
      min-width: 0;
      button {
        align-self: flex-end;
        margin: auto -8px -8px 0;
      }
    }
    .name {
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
      overflow-wrap: anywhere;
      color: inherit;
      font: var(--mat-sys-title-small);
      text-decoration: none;
      &:hover {
        text-decoration: underline;
      }
    }
    .meta {
      overflow-wrap: anywhere;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      a {
        color: inherit;
      }
    }
    .more {
      display: flex;
      justify-content: center;
      margin: 16px 0;
    }
  `,
})
export class PeopleLists {
  private readonly api = inject(Api);
  private readonly snack = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);
  readonly hobby = input.required<string>();
  readonly section = input<string | undefined>();
  protected readonly lists = signal<DiscoveredListView[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  private page = 0;
  private restorePage = 0;

  constructor() {
    let restored = keepList(
      'people-lists',
      { lists: this.lists, total: this.total },
      { read: () => this.page, restore: (p) => (this.restorePage = p) },
    );
    effect(() => {
      this.hobby();
      this.section();
      untracked(() => {
        if (!restored) this.lists.set([]);
        restored = false;
        this.page = this.restorePage;
        this.restorePage = 0;
        void this.load(true);
      });
    });
  }

  protected more(): void {
    this.page++;
    void this.load(false);
  }

  protected async toggle(l: DiscoveredListView): Promise<void> {
    const saved = !l.saved;
    const show = (on: boolean) =>
      this.lists.update((all) =>
        all.map((x) =>
          x.id === l.id
            ? { ...x, saved: on, saves: l.saves + (on === l.saved ? 0 : on ? 1 : -1) }
            : x,
        ),
      );
    show(saved);
    try {
      await this.api.invoke(saved ? saveOthersList : unsaveOthersList, { id: l.id });
      if (saved) this.say('lists.savedDone');
    } catch (e) {
      show(l.saved);
      this.say(problemKey(e));
    }
  }

  private async load(reset: boolean): Promise<void> {
    const [hobby, section] = [this.hobby(), this.section()];
    this.loading.set(true);
    try {
      const get = (page: number) =>
        this.api.invoke(discoverLists, { hobby, section, page, size: PAGE });
      const r = await (reset ? pagesUpTo(this.page, get) : get(this.page));
      if (hobby !== this.hobby() || section !== this.section()) return;
      this.lists.update((all) => (reset ? r.content : [...all, ...r.content]));
      this.total.set(r.totalElements);
    } catch (e) {
      this.say(problemKey(e));
    } finally {
      this.loading.set(false);
    }
  }

  private say(key: string): void {
    this.snack.open(this.transloco.translate(key), undefined, { duration: 4000 });
  }
}
