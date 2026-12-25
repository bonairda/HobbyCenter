import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { autocompleteItems } from '../../api/fn/items-controller/autocomplete-items';
import { searchCommunities } from '../../api/fn/community-controller/search-communities';
import { listRecentTopics } from '../../api/fn/community-controller/list-recent-topics';
import { listMyDashboards } from '../../api/fn/dashboards-controller/list-my-dashboards';
import { searchEverything } from '../../api/fn/global-search-controller/search-everything';
import { listMyLists } from '../../api/fn/lists-controller/list-my-lists';
import { searchListings } from '../../api/fn/marketplace-controller/search-listings';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { LINK_ICONS } from '../../core/links/link-cards.service';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService } from '../../core/theme/appearance.service';
import { Choice, PickOne } from '../../shared/pick-one';
import { SmallImage } from '../../shared/small-image';

const LAST = 'hc.chat.hobby';

/** Lo elegido: un item del catálogo o la ruta de otra cosa de la app, que va como enlace. */
export interface Sending {
  item?: ItemSuggestionView;
  route?: string;
}

interface Row extends Sending {
  key: string;
  title: string;
  detail?: string;
  imageUrl?: string;
}

const KINDS = ['ITEM', 'LISTING', 'COMMUNITY', 'TOPIC', 'LIST', 'DASHBOARD', 'SHOP', 'PERSON'];
/** No son de ningún hobby. */
const ANYWHERE = ['SHOP', 'PERSON'];
/** Sin escribir nada no hay qué enseñar. */
const TYPED = ['ITEM', 'SHOP', 'PERSON'];

/**
 * Elegir qué se envía en un chat: un item, un anuncio, una comunidad, una lista… (ADR-315). Lo que es
 * de un hobby, siempre dentro de uno (y de su juego). De lo mío, solo lo que otra persona puede ver.
 */
@Component({
  selector: 'hc-send-dialog',
  imports: [
    FormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    PickOne,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('links.send') }}</h2>
      <mat-dialog-content class="content">
        <hc-pick-one
          [label]="t('links.what')"
          [choices]="kinds"
          [value]="kind()"
          (picked)="kind.set($event)"
        />
        @if (inHobby()) {
          <hc-pick-one
            [label]="t('common.hobby')"
            [choices]="hobbies()"
            [value]="hobby()"
            (picked)="pick($event)"
          />
          @if (sections().length) {
            <hc-pick-one
              [label]="t('messages.section')"
              [choices]="sections()"
              [value]="section()"
              (picked)="section.set($event)"
            />
          }
        }
        <mat-form-field class="hc-search" subscriptSizing="dynamic">
          <mat-label>{{ t('links.search') }}</mat-label>
          <mat-icon matPrefix aria-hidden="true">search</mat-icon>
          <input
            matInput
            name="q"
            autocomplete="off"
            maxlength="100"
            [ngModel]="query()"
            (ngModelChange)="query.set($event)"
            cdkFocusInitial
          />
        </mat-form-field>
        @if (found(); as list) {
          <ul>
            @for (r of list; track r.key) {
              <li>
                <button type="button" (click)="ref.close({ item: r.item, route: r.route })">
                  @if (r.imageUrl) {
                    <img [src]="r.imageUrl | smallImage" alt="" />
                  } @else {
                    <span class="cover" aria-hidden="true"
                      ><mat-icon>{{ icon() }}</mat-icon></span
                    >
                  }
                  <span class="what">
                    <strong>{{ r.title }}</strong>
                    <small>{{ r.detail }}</small>
                  </span>
                </button>
              </li>
            } @empty {
              <li class="none">{{ t('links.none') }}</li>
            }
          </ul>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: 10px;
      width: min(460px, 78vw);
      height: min(520px, 60dvh);
    }
    .content > * {
      flex: none;
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li button {
      display: flex;
      align-items: center;
      gap: 12px;
      width: 100%;
      padding: 6px 8px;
      border: 0;
      border-radius: var(--hc-radius-sm);
      background: none;
      color: inherit;
      font: inherit;
      text-align: start;
      cursor: pointer;
    }
    li button:hover,
    li button:focus-visible {
      background: color-mix(in srgb, var(--mat-sys-primary) 12%, transparent);
    }
    img,
    .cover {
      flex: none;
      width: 40px;
      height: 56px;
      object-fit: contain;
    }
    .cover {
      display: grid;
      place-items: center;
      color: var(--mat-sys-on-surface-variant);
    }
    .what {
      min-width: 0;
      display: flex;
      flex-direction: column;
      overflow-wrap: anywhere;
    }
    small {
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 1;
      overflow: hidden;
    }
    small,
    .none {
      color: var(--mat-sys-on-surface-variant);
    }
    .none {
      padding: 16px 8px;
    }
  `,
})
export class SendDialog {
  private readonly api = inject(Api);
  private readonly navigation = inject(NavigationService);
  private readonly appearance = inject(AppearanceService);
  protected readonly ref = inject(MatDialogRef<SendDialog, Sending>);
  private readonly i18n = inject(TranslocoService);
  protected readonly query = signal('');
  protected readonly kinds: Choice[] = KINDS.map((code) => ({
    code,
    label: this.i18n.translate('links.kinds.' + code),
    icon: LINK_ICONS[code],
  }));
  protected readonly kind = signal('ITEM');
  protected readonly icon = computed(() => LINK_ICONS[this.kind()]);
  protected readonly inHobby = computed(() => !ANYWHERE.includes(this.kind()));
  protected readonly found = signal<Row[] | null>(null);
  private readonly offered = computed(() => this.navigation.nav().hobbies.filter((h) => !h.hidden));
  protected readonly hobbies = computed<Choice[]>(() =>
    this.offered().map((h) => ({
      code: h.slug,
      label: h.name,
      icon: h.icon ?? 'interests',
      color: this.appearance.hobbyColor(h.slug, h.color) ?? undefined,
    })),
  );
  private readonly chosen = signal(localStorage.getItem(LAST));
  protected readonly hobby = computed(() => {
    const list = this.offered();
    return (list.find((h) => h.slug === this.chosen()) ?? list[0])?.slug ?? null;
  });
  protected readonly sections = computed<Choice[]>(
    () => this.offered().find((h) => h.slug === this.hobby())?.sections ?? [],
  );
  private readonly chosenSection = signal<string | null>(null);
  protected readonly section = Object.assign(
    computed(() => {
      const list = this.sections();
      return (list.find((s) => s.code === this.chosenSection()) ?? list[0])?.code;
    }),
    { set: (code: string) => this.chosenSection.set(code) },
  );

  constructor() {
    effect((onCleanup) => {
      const q = this.query().trim();
      const kind = this.kind();
      const hobby = this.inHobby() ? (this.hobby() ?? undefined) : undefined;
      const section = this.inHobby() ? this.section() : undefined;
      const idle = TYPED.includes(kind) && q.length < 2;
      if (idle || (this.inHobby() && !hobby)) return untracked(() => this.found.set(null));
      let stale = false;
      const wait = setTimeout(
        () => {
          this.search(kind, q, hobby, section)
            .then((r) => !stale && this.found.set(r))
            .catch(() => !stale && this.found.set([]));
        },
        q ? 250 : 0,
      );
      onCleanup(() => {
        stale = true;
        clearTimeout(wait);
      });
    });
  }

  private async search(kind: string, q: string, hobby?: string, section?: string): Promise<Row[]> {
    const has = (title: string) => title.toLowerCase().includes(q.toLowerCase());
    /** De este hobby, o de ninguno en concreto. */
    const here = (x: { hobby?: string }) => !x.hobby || x.hobby === hobby;
    switch (kind) {
      case 'ITEM':
        return (await this.api.invoke(autocompleteItems, { q, hobby, section, limit: 12 })).map(
          (i) => ({
            key: i.id,
            title: i.title,
            detail: i.detail || i.contentTypeName,
            imageUrl: i.coverUrl,
            item: i,
          }),
        );
      case 'LISTING':
        return (
          await this.api.invoke(searchListings, { hobby, section, q: q || undefined })
        ).content.map((l) => ({
          key: l.id,
          title: l.item.title,
          detail: l.item.detail || '@' + l.seller.username,
          imageUrl: l.photoUrl ?? l.item.coverUrl,
          route: '/marketplace/' + l.id,
        }));
      case 'COMMUNITY':
        return (
          await this.api.invoke(searchCommunities, { hobby, section, q: q || undefined })
        ).content.map((c) => ({
          key: c.id,
          title: c.name,
          detail: c.description,
          imageUrl: c.avatarUrl,
          route: '/c/' + c.slug,
        }));
      case 'TOPIC':
        if (q.length < 2) {
          return (await this.api.invoke(listRecentTopics, { hobby, section, limit: 12 })).map(
            (x) => ({
              key: x.id,
              title: x.title,
              detail: x.communityName,
              route: `/c/${x.communitySlug}/t/${x.id}`,
            }),
          );
        }
        break;
      case 'LIST':
        return (await this.api.invoke(listMyLists))
          .filter((l) => l.visibility !== 'PRIVATE' && here(l) && has(l.name))
          .map((l) => ({
            key: l.id,
            title: l.name,
            detail: l.description,
            route: '/lists/' + l.id,
          }));
      case 'DASHBOARD':
        return (await this.api.invoke(listMyDashboards))
          .filter((d) => d.visibility === 'PUBLIC' && here(d) && has(d.name))
          .map((d) => ({ key: d.id, title: d.name, detail: d.hobbyName, route: '/d/' + d.id }));
    }
    const r = await this.api.invoke(searchEverything, { q, types: [kind], hobby, limit: 12 });
    return r.groups.flatMap((g) =>
      g.hits.map((h) => ({
        key: h.id,
        title: h.title,
        detail: h.subtitle,
        imageUrl: h.imageUrl,
        route: h.route,
      })),
    );
  }

  protected pick(hobby: string): void {
    this.chosen.set(hobby);
    localStorage.setItem(LAST, hobby);
  }
}
