import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listActivityDay } from '../../api/fn/activity-controller/list-activity-day';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { ActivityView } from '../../api/models/activity-view';
import { LanguageService } from '../../core/i18n/language.service';
import { CoverPlaceholder } from '../../shared/cover-placeholder';
import { SmallImage } from '../../shared/small-image';

const VERBS = [
  'ADDED_TO_COLLECTION',
  'TRACKING_CHANGED',
  'LOGGED',
  'REVIEWED',
  'ADDED_TO_WISHLIST',
  'CREATED_LIST',
  'POSTED_TOPIC',
  'FOLLOWED',
];

interface Thing {
  key: string;
  title: string;
  link: string[];
  cover?: string;
  hobby?: string;
  icon?: string;
  /** Lo que se hizo con ello, al ordenar por tipo de elemento. */
  done: string[];
}

interface Group {
  name: string;
  things: Thing[];
}

/**
 * Todo lo que hizo esa persona ese día en el mismo hobby, por tipo de actividad o de elemento
 * (ADR-321). Si solo hizo lo que ya cuenta la actividad, no sale.
 */
@Component({
  selector: 'hc-activity-day',
  imports: [
    CoverPlaceholder,
    DatePipe,
    MatButtonToggleModule,
    MatIconModule,
    RouterLink,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    @if (all().length > 1) {
      <section *transloco="let t" aria-labelledby="day-title">
        <header>
          <h2 id="day-title">
            {{ activity().createdAt | date: 'longDate' : undefined : language.current() }}
            @if (hobbyName(); as name) {
              · {{ name }}
            }
          </h2>
          <mat-button-toggle-group
            [value]="by()"
            (change)="by.set($event.value)"
            [attr.aria-label]="t('activity.day.order')"
            hideSingleSelectionIndicator
          >
            <mat-button-toggle value="VERB">{{ t('activity.day.byVerb') }}</mat-button-toggle>
            <mat-button-toggle value="TYPE">{{ t('activity.day.byType') }}</mat-button-toggle>
          </mat-button-toggle-group>
        </header>
        @for (g of groups(); track g.name) {
          <h3>
            {{ g.name }} <span class="n">{{ g.things.length }}</span>
          </h3>
          <ul>
            @for (i of g.things; track i.key) {
              <li>
                <a [routerLink]="i.link">
                  <span class="cover">
                    @if (i.cover) {
                      <img [src]="i.cover | smallImage" alt="" loading="lazy" />
                    } @else if (i.icon) {
                      <mat-icon aria-hidden="true">{{ i.icon }}</mat-icon>
                    } @else {
                      <hc-cover-placeholder [title]="i.title" [hobby]="i.hobby" />
                    }
                  </span>
                  <span class="what">
                    <span class="title">{{ i.title }}</span>
                    @if (by() === 'TYPE') {
                      <small>{{ i.done.join(' · ') }}</small>
                    }
                  </span>
                </a>
              </li>
            }
          </ul>
        }
      </section>
    }
  `,
  styles: `
    section {
      margin-top: 24px;
    }
    header {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 8px 16px;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-large);
    }
    h3 {
      margin: 20px 0 8px;
      font: var(--mat-sys-title-medium);
    }
    .n,
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    ul {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(240px, 100%), 1fr));
      gap: 8px;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    a {
      display: flex;
      align-items: center;
      gap: 12px;
      box-sizing: border-box;
      height: 100%;
      padding: 6px 12px 6px 6px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      color: inherit;
      text-decoration: none;
      &:hover {
        border-color: var(--mat-sys-primary);
      }
    }
    .cover {
      position: relative;
      flex: none;
      display: grid;
      place-items: center;
      width: 40px;
      height: 54px;
      overflow: hidden;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container-high);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    .what {
      min-width: 0;
    }
    .title {
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    small {
      display: block;
      font: var(--mat-sys-body-small);
    }
  `,
})
export class ActivityDay {
  private readonly api = inject(Api);
  private readonly i18n = inject(TranslocoService);
  protected readonly language = inject(LanguageService);
  readonly activity = input.required<ActivityView>();
  protected readonly by = signal<'VERB' | 'TYPE'>('VERB');
  protected readonly all = signal<ActivityView[]>([]);
  protected readonly hobbyName = signal('');
  /** Nombre de cada tipo de contenido del hobby. */
  private readonly types = signal(new Map<string, string>());
  private readonly id = computed(() => this.activity().id);

  protected readonly groups = computed<Group[]>(() => {
    this.language.current();
    const byVerb = this.by() === 'VERB';
    const groups = new Map<string, Map<string, Thing>>();
    const sorted = [...this.all()].sort((a, b) => VERBS.indexOf(a.verb) - VERBS.indexOf(b.verb));
    for (const a of sorted) {
      const thing = this.thing(a);
      if (!thing) continue;
      const verb =
        a.verb === 'TRACKING_CHANGED' && a.statusLabel
          ? a.statusLabel
          : this.i18n.translate<string>('activity.day.verb.' + a.verb);
      const name = byVerb ? verb : this.type(a);
      const group = groups.get(name) ?? new Map<string, Thing>();
      groups.set(name, group);
      const known = group.get(thing.key) ?? thing;
      group.set(thing.key, known);
      if (!known.done.includes(verb)) known.done.push(verb);
    }
    return [...groups].map(([name, things]) => ({ name, things: [...things.values()] }));
  });

  constructor() {
    effect(() => {
      this.id();
      this.language.current();
      untracked(() => void this.load());
    });
  }

  private async load(): Promise<void> {
    const a = this.activity();
    this.all.set([]);
    const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    try {
      const all = await this.api.invoke(listActivityDay, { id: a.id, zone });
      const slug = all.find((x) => x.item)?.item?.hobby;
      const hobby = slug ? await this.api.invoke(getActiveHobby, { slug }).catch(() => null) : null;
      if (a.id !== this.id()) return;
      this.hobbyName.set(hobby?.hobby.name ?? '');
      this.types.set(new Map(hobby?.contentTypes.map((c) => [c.code, c.name]) ?? []));
      this.all.set(all);
    } catch {
      // Sin el resumen queda la actividad
    }
  }

  private type(a: ActivityView): string {
    if (a.item) return this.types().get(a.item.contentType) ?? a.item.contentType;
    return this.i18n.translate(
      'activity.day.type.' + (a.user ? 'USER' : a.list ? 'LIST' : 'TOPIC'),
    );
  }

  private thing(a: ActivityView): Thing | null {
    const done: string[] = [];
    if (a.item) {
      const { id, title, hobby, coverUrl } = a.item;
      return { key: id, title, hobby, cover: coverUrl, link: ['/h', hobby, 'items', id], done };
    }
    if (a.user) {
      const title = a.user.displayName || a.user.username;
      return { key: title, title, icon: 'person', link: ['/u', a.user.username], done };
    }
    if (a.list) {
      const { id, name } = a.list;
      return { key: id, title: name, icon: 'list', link: ['/lists', id], done };
    }
    if (a.topic) {
      const { id, title, communitySlug } = a.topic;
      return { key: id, title, icon: 'forum', link: ['/c', communitySlug, 't', id], done };
    }
    return null;
  }
}
