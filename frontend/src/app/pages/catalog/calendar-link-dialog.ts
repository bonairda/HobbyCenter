import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { createMyCalendarFeed } from '../../api/fn/calendar-feed-controller/create-my-calendar-feed';
import { deleteMyCalendarFeed } from '../../api/fn/calendar-feed-controller/delete-my-calendar-feed';
import { getMyCalendarFeed } from '../../api/fn/calendar-feed-controller/get-my-calendar-feed';
import { CalendarFeedView } from '../../api/models/calendar-feed-view';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';

/** Enlace privado para ver el calendario en el del móvil (ADR-340): se crea, se cambia o se quita. */
@Component({
  selector: 'hc-calendar-link-dialog',
  imports: [DatePipe, MatButtonModule, MatDialogModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('calendarLink.title') }}</h2>
      <mat-dialog-content aria-live="polite">
        @if (url(); as link) {
          <p>{{ t('calendarLink.once') }}</p>
          <code>{{ link }}</code>
          <div class="ways">
            <button mat-flat-button type="button" (click)="copy(link)">
              <mat-icon>{{ copied() ? 'check' : 'content_copy' }}</mat-icon>{{
                t(copied() ? 'calendarLink.copied' : 'calendarLink.copy')
              }}
            </button>
            <a mat-stroked-button [href]="webcal(link)">
              <mat-icon>calendar_month</mat-icon>{{ t('calendarLink.open') }}
            </a>
            <a mat-stroked-button [href]="google(link)" target="_blank" rel="noopener noreferrer">
              <mat-icon>open_in_new</mat-icon>Google Calendar
            </a>
          </div>
          <p class="muted">{{ t('calendarLink.google') }}</p>
        } @else if (feed(); as f) {
          @if (f.active) {
            <p>
              {{
                f.readAt
                  ? t('calendarLink.read', {
                      day: f.readAt | date: 'medium' : undefined : language.current(),
                    })
                  : t('calendarLink.unread')
              }}
            </p>
          } @else {
            <p>{{ t('calendarLink.about') }}</p>
          }
        }
        @if (error(); as e) {
          <p class="bad" role="alert">{{ t(e) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.close') }}</button>
        @if (feed(); as f) {
          @if (f.active) {
            <button mat-button type="button" [disabled]="busy()" (click)="remove()">
              {{ t('calendarLink.remove') }}
            </button>
          }
          @if (!url()) {
            <button mat-flat-button type="button" [disabled]="busy()" (click)="create()">
              {{ t(f.active ? 'calendarLink.replace' : 'calendarLink.create') }}
            </button>
          }
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    p {
      margin: 0 0 12px;
    }
    code {
      display: block;
      padding: 8px 12px;
      border-radius: var(--hc-radius-sm);
      background: var(--mat-sys-surface-container);
      overflow-wrap: anywhere;
      user-select: all;
    }
    .ways {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 12px 0;
    }
    .muted {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .bad {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class CalendarLinkDialog {
  private readonly api = inject(Api);
  protected readonly language = inject(LanguageService);
  protected readonly feed = signal<CalendarFeedView | null>(null);
  protected readonly url = signal<string | null>(null);
  protected readonly copied = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    void this.run(async () => this.feed.set(await this.api.invoke(getMyCalendarFeed)));
  }

  protected create(): void {
    void this.run(async () => {
      const { path } = await this.api.invoke(createMyCalendarFeed);
      this.url.set(location.origin + path);
      this.feed.set({ active: true });
    });
  }

  protected remove(): void {
    void this.run(async () => {
      await this.api.invoke(deleteMyCalendarFeed);
      this.url.set(null);
      this.feed.set({ active: false });
    });
  }

  /** Lo abre la app de calendario del dispositivo. */
  protected webcal(link: string): string {
    return link.replace(/^https?:/, 'webcal:');
  }

  protected google(link: string): string {
    return 'https://calendar.google.com/calendar/r?cid=' + encodeURIComponent(this.webcal(link));
  }

  protected async copy(link: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(link);
      this.copied.set(true);
      setTimeout(() => this.copied.set(false), 2500);
    } catch {
      // Sin permiso para el portapapeles: el enlace se selecciona a mano
    }
  }

  private async run(work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await work();
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }
}
