import { keepOnBack, keepSignals } from '../../core/navigation/back.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { hideNews } from '../../api/fn/news-controller/hide-news';
import { linkNewsItem } from '../../api/fn/news-controller/link-news-item';
import { listNews } from '../../api/fn/news-controller/list-news';
import { unlinkNewsItem } from '../../api/fn/news-controller/unlink-news-item';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { ItemPickDialog } from '../../shared/item-pick-dialog';
import { ItemSuggestionView } from '../../api/models/item-suggestion-view';
import { firstValueFrom } from 'rxjs';
import { NewsView } from '../../api/models/news-view';
import { PageResponseNewsView } from '../../api/models/page-response-news-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { EmptyState } from '../../shared/states';
import { NewsCard } from '../../shared/news-card';
import { Dialogs } from '../../shared/dialogs';
import { onPhone } from '../../shared/screen';
import { NetworkQuality } from '../../core/network/network-quality';
import { Pager } from '../../shared/pager';
import { Loading } from '../../shared/loading';
import { frontPage } from './top-news';

/** Cuatro principales y seis filas llenas, de tres o de dos. */
const PAGE = 22;

/** Noticias de un hobby (/h/:hobby/news), importadas de sus fuentes (ADR-048). */
@Component({
  selector: 'hc-news',
  imports: [
    Loading,
    Pager,
    MatButtonModule,
    MatButtonToggleModule,
    RouterLink,
    TranslocoDirective,
    EmptyState,
    NewsCard,
  ],
  template: `
    <ng-container *transloco="let t">
      <header class="head">
        <h1 class="page-title">{{ t('news.title') }}</h1>
        <mat-button-toggle-group
          [value]="lang()"
          (change)="lang.set($event.value); go(0)"
          [attr.aria-label]="t('news.language')"
        >
          <mat-button-toggle value="">{{ t('news.allLanguages') }}</mat-button-toggle>
          <mat-button-toggle value="es">ES</mat-button-toggle>
          <mat-button-toggle value="en">EN</mat-button-toggle>
        </mat-button-toggle-group>
      </header>
      @if (notFound()) {
        <p class="muted">{{ t('news.unavailable') }}</p>
      } @else if (data(); as d) {
        <div class="list" [class.mosaic]="front().main > 1">
          @for (n of front().news; track n.id) {
            <hc-news-card
              [class.lead]="$index < front().main"
              [lead]="$index < front().main || tiles()"
              [news]="n"
              [canHide]="canHide()"
              (hide)="hide($event)"
              (link)="link($event)"
              (unlink)="unlink($event.news, $event.itemIds)"
            />
          } @empty {
            <hc-empty-state
              icon="newspaper"
              [title]="t(lang() ? 'news.emptyLang' : 'news.empty')"
              [text]="t('news.emptyText')"
            >
              @if (lang()) {
                <button mat-stroked-button (click)="lang.set(''); go(0)">
                  {{ t('news.allLanguages') }}
                </button>
              } @else {
                <a mat-stroked-button [routerLink]="['/h', hobby(), 'releases']">{{
                  t('news.toReleases')
                }}</a>
              }
            </hc-empty-state>
          }
        </div>
        @if (d.totalPages > 1) {
          <hc-pager [page]="d.page" [pages]="d.totalPages" (pageChange)="go($event)" />
        }
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
    }
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    /* Como una portada (ADR-275): las principales a lo grande (ADR-351) y los demás titulares debajo */
    :host {
      display: block;
      container-type: inline-size;
    }
    .list {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      column-gap: 24px;
      margin-top: 8px;
    }
    @media (max-width: 599.98px) {
      .lead {
        margin-bottom: 16px;
      }
    }
    @media (min-width: 600px) {
      .list {
        row-gap: 16px;
        column-gap: 16px;
      }
      /* Las demás, con el mismo estilo y más pequeñas (ADR-363) */
      hc-news-card:not(.lead) {
        --news-height: 210px;
        --news-title: var(--mat-sys-title-medium);
      }
    }
    @container (min-width: 720px) {
      .list {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
      .list:not(.mosaic):has(.lead + hc-news-card) .lead {
        grid-row: span 2;
      }
    }
    @container (min-width: 1040px) {
      .list {
        grid-template-columns: repeat(3, minmax(0, 1fr));
      }
      .lead:nth-child(4n + 1),
      .lead:nth-child(4n) {
        grid-column: span 2;
      }
    }
    .list hc-empty-state {
      grid-column: 1 / -1;
    }
  `,
})
export class News {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly section = computed(() => this.sections.current(this.hobby())?.code);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  private readonly phone = onPhone();
  private readonly quality = inject(NetworkQuality);
  /** Todas a lo grande; en el móvil o ahorrando datos, las que no son principales van en lista. */
  protected readonly tiles = computed(() => !this.phone() && !this.quality.saver());
  readonly hobby = input.required<string>();
  protected readonly data = signal<PageResponseNewsView | null>(null);
  protected readonly front = computed(() => frontPage(this.data()?.content ?? []));
  protected readonly notFound = signal(false);
  /** Idioma de las noticias ('' = todos). */
  protected readonly lang = signal('');
  private readonly dialog = inject(MatDialog);
  protected readonly canHide = computed(
    () => this.auth.isAuthenticated() && this.auth.hasPermission('news.manage'),
  );

  constructor() {
    keepSignals('news', { lang: this.lang });
    let page = 0;
    keepOnBack(
      'news.page',
      () => this.data()?.page ?? 0,
      (p) => (page = p),
    );
    effect(() => {
      this.hobby();
      this.section();
      untracked(() => this.go(page));
      page = 0;
    });
  }

  protected go(page: number): void {
    this.api
      .invoke(listNews, {
        hobby: this.hobby(),
        section: this.section(),
        page,
        size: PAGE,
        language: this.lang() || undefined,
      })
      .then((d) => {
        this.data.set(d);
        this.notFound.set(false);
      })
      .catch(() => this.notFound.set(true));
  }

  protected async link(n: NewsView): Promise<void> {
    const ref = this.dialog.open<
      ItemPickDialog,
      { title: string; hobby?: string; section?: string },
      ItemSuggestionView | null
    >(ItemPickDialog, {
      data: {
        title: this.i18n.translate('news.link'),
        hobby: this.hobby(),
        section: this.section(),
      },
    });
    const item = await firstValueFrom(ref.afterClosed());
    if (!item) return;
    this.api
      .invoke(linkNewsItem, { id: n.id, itemId: item.id })
      .then(() => this.go(this.data()?.page ?? 0))
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }

  protected unlink(n: NewsView, itemIds: string[]): void {
    Promise.all(itemIds.map((itemId) => this.api.invoke(unlinkNewsItem, { id: n.id, itemId })))
      .then(() => this.go(this.data()?.page ?? 0))
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }

  protected async hide(n: NewsView): Promise<void> {
    if (!(await this.dialogs.confirm(this.i18n.translate('news.hideConfirm'), { danger: true })))
      return;
    this.api
      .invoke(hideNews, { id: n.id })
      .then(() => this.go(this.data()?.page ?? 0))
      .catch((e) =>
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }),
      );
  }
}
