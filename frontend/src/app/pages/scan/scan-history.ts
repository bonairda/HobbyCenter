import { DatePipe } from '@angular/common';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { listScanSessions } from '../../api/fn/scan-sessions-controller/list-scan-sessions';
import { ScanSessionView } from '../../api/models/scan-session-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { keepList, pagesUpTo } from '../../core/navigation/back.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { BackLink } from '../../shared/back-link';
import { Loading } from '../../shared/loading';
import { money } from '../../shared/money';
import { MoneyDelta } from '../../shared/money-delta';
import { SmallImage } from '../../shared/small-image';

/** Lo escaneado, tanda a tanda: sobres abiertos y cartas sueltas (ADR-357). */
@Component({
  selector: 'hc-scan-history',
  imports: [
    BackLink,
    DatePipe,
    Loading,
    MatButtonModule,
    MatIconModule,
    MoneyDelta,
    RouterLink,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <a class="back" [hcBack]="['/h', hobby(), 'scan']">
        <mat-icon>arrow_back</mat-icon>{{ t('scan.title') }}
      </a>
      <h1 class="page-title">{{ t('scan.history.title') }}</h1>
      @if (error(); as e) {
        <p class="notice error" role="alert">
          {{ t(e) }}
          <button mat-button (click)="load(0)">{{ t('common.retry') }}</button>
        </p>
      }
      @if (sessions(); as all) {
        @if (!all.length) {
          <div class="none">
            <mat-icon>inventory_2</mat-icon>
            <p>{{ t('scan.history.empty') }}</p>
            <a mat-flat-button [routerLink]="['/h', hobby(), 'scan']">
              <mat-icon>photo_camera</mat-icon>{{ t('scan.title') }}
            </a>
          </div>
        }
        <ul>
          @for (s of all; track s.id) {
            <li class="hc-rise">
              <a [routerLink]="[s.id]">
                @if (s.best?.coverUrl; as url) {
                  <img [src]="url | smallImage" alt="" loading="lazy" />
                } @else {
                  <span class="nocover"
                    ><mat-icon>{{ s.opening ? 'inventory_2' : 'style' }}</mat-icon></span
                  >
                }
                <span class="info">
                  <strong>{{
                    s.name || t(s.opening ? 'scan.history.packs' : 'scan.history.loose')
                  }}</strong>
                  <small>{{ s.startedAt | date: 'd MMM y, HH:mm' : undefined : lang() }}</small>
                  <small>
                    @if (s.opening) {
                      {{ t('scan.packs.packs', { count: s.packs }) }} ·
                    }
                    {{ t('scan.packs.cards', { count: s.cards }) }}
                  </small>
                </span>
                <span class="value">
                  <strong>{{ euros(s.valueCents) }}</strong>
                  @if (s.costCents; as cost) {
                    <hc-money-delta gain [before]="cost" [now]="s.valueCents" currency="EUR" />
                  }
                </span>
              </a>
            </li>
          }
        </ul>
        @if (more()) {
          <button mat-stroked-button [disabled]="loading()" (click)="load(page() + 1)">
            {{ t('catalog.more') }}
          </button>
        }
      } @else if (!error()) {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    ul {
      list-style: none;
      margin: 0 0 16px;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 340px), 1fr));
      gap: 12px;
    }
    li a {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 10px 14px 10px 10px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      color: inherit;
      text-decoration: none;
      &:hover {
        border-color: var(--mat-sys-primary);
      }
    }
    img,
    .nocover {
      flex: none;
      width: 50px;
      height: 70px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
    }
    .nocover {
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
    }
    .info,
    .value {
      display: flex;
      flex-direction: column;
      min-width: 0;
    }
    .info {
      flex: 1;
      strong {
        overflow-wrap: anywhere;
      }
    }
    .value {
      flex: none;
      align-items: end;
    }
    small {
      color: var(--mat-sys-on-surface-variant);
    }
    .none {
      display: grid;
      justify-items: center;
      gap: 8px;
      padding: 48px 16px;
      text-align: center;
      > mat-icon {
        width: 48px;
        height: 48px;
        font-size: 48px;
        color: var(--mat-sys-primary);
      }
    }
  `,
})
export class ScanHistory {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  protected readonly lang = inject(LanguageService).current;

  readonly hobby = input.required<string>();

  protected readonly sessions = signal<ScanSessionView[] | null>(null);
  protected readonly page = signal(0);
  protected readonly more = signal(false);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    let page = 0;
    keepList(
      'scan-history',
      { sessions: this.sessions, more: this.more },
      { read: this.page, restore: (p) => (page = p) },
    );
    effect(() => {
      this.hobby();
      untracked(() => {
        void this.load(0, page);
        page = 0;
      });
    });
  }

  protected euros(cents: number): string {
    return money(cents, 'EUR', this.lang());
  }

  /** @param last hasta qué página, al volver a una lista que ya tenía varias */
  protected async load(page: number, last = page): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      const hobby = this.hobby();
      const section = this.sections.current(hobby)?.code;
      const fetch = (n: number) => this.api.invoke(listScanSessions, { hobby, section, page: n });
      const got = page ? await fetch(page) : await pagesUpTo(last, fetch);
      this.sessions.update((all) => (page ? [...(all ?? []), ...got.content] : got.content));
      this.page.set(last);
      this.more.set(got.hasMore);
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.loading.set(false);
    }
  }
}
