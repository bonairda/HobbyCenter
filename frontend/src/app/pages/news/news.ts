import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { hideNews, listNews } from '../../api/functions';
import { NewsView } from '../../api/models/news-view';
import { PageResponseNewsView } from '../../api/models/page-response-news-view';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { NewsCard } from '../../shared/news-card';
import { Dialogs } from '../../shared/dialogs';

const PAGE = 20;

/** Noticias de un hobby (/h/:hobby/news), importadas de sus fuentes (ADR-048). */
@Component({
  selector: 'hc-news',
  imports: [MatButtonModule, TranslocoDirective, NewsCard],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('news.title') }}</h1>
      @if (notFound()) {
        <p class="muted">{{ t('news.unavailable') }}</p>
      } @else if (data(); as d) {
        <div class="list">
          @for (n of d.content; track n.id) {
            <hc-news-card [news]="n" [canHide]="canHide()" (hide)="hide($event)" />
          } @empty {
            <p class="muted">{{ t('news.empty') }}</p>
          }
        </div>
        @if (d.totalPages > 1) {
          <div class="pager">
            <button mat-button [disabled]="d.page === 0" (click)="go(d.page - 1)">{{ t('community.previous') }}</button>
            <span>{{ d.page + 1 }} / {{ d.totalPages }}</span>
            <button mat-button [disabled]="d.page + 1 >= d.totalPages" (click)="go(d.page + 1)">{{ t('community.next') }}</button>
          </div>
        }
      }
    </ng-container>
  `,
  styles: `
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .list {
      max-width: 860px;
    }
    .pager {
      display: flex;
      align-items: center;
      gap: 12px;
      margin: 16px 0;
    }
  `,
})
export class News {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  readonly hobby = input.required<string>();
  protected readonly data = signal<PageResponseNewsView | null>(null);
  protected readonly notFound = signal(false);
  protected readonly canHide = computed(() => this.auth.isAuthenticated() && this.auth.hasPermission('news.manage'));

  constructor() {
    effect(() => {
      this.hobby();
      untracked(() => this.go(0));
    });
  }

  protected go(page: number): void {
    this.api
      .invoke(listNews, { hobby: this.hobby(), page, size: PAGE })
      .then((d) => {
        this.data.set(d);
        this.notFound.set(false);
        window.scrollTo({ top: 0 });
      })
      .catch(() => this.notFound.set(true));
  }

  protected async hide(n: NewsView): Promise<void> {
    if (!(await this.dialogs.confirm(this.i18n.translate('news.hideConfirm'), { danger: true }))) return;
    this.api
      .invoke(hideNews, { id: n.id })
      .then(() => this.go(this.data()?.page ?? 0))
      .catch((e) => this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 }));
  }
}
