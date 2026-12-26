import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { patchMyItem } from '../../api/fn/collection-controller/patch-my-item';
import { pickMyNextItem } from '../../api/fn/collection-controller/pick-my-next-item';
import { UserItemView } from '../../api/models/user-item-view';
import { MyItems } from '../../core/collection/my-items.service';
import { QuickTracking } from '../../core/collection/quick-tracking.service';
import { problemKey } from '../../core/errors/problem';
import { CoverPlaceholder } from '../../shared/cover-placeholder';

interface Data {
  hobby: string;
  section?: string;
}

/** «¿Qué toca ahora?» (ADR-336): propone algo de lo pendiente o en pausa; se empieza aquí o se pide otra cosa. */
@Component({
  selector: 'hc-next-up-dialog',
  imports: [
    CoverPlaceholder,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('hobbyHome.next') }}</h2>
      <mat-dialog-content aria-live="polite">
        @if (picked(); as p) {
          <a
            class="picked"
            [routerLink]="['/h', data.hobby, 'items', p.itemId]"
            mat-dialog-close
            cdkFocusInitial
          >
            <span class="cover">
              @if (p.item?.coverUrl; as src) {
                <img [src]="src" alt="" />
              } @else {
                <hc-cover-placeholder [title]="p.item?.title ?? ''" [hobby]="data.hobby" />
              }
            </span>
            <small>{{ t('hobbyHome.nextIs') }}</small>
            <strong>{{ p.item?.title }}</strong>
            <span class="muted">{{ about() }}</span>
          </a>
        } @else if (empty()) {
          <p>{{ t('hobbyHome.nextNone') }}</p>
        } @else if (!error()) {
          <mat-progress-bar mode="indeterminate" [attr.aria-label]="t('common.loading')" />
        }
        @if (error(); as e) {
          <p class="bad" role="alert">{{ t(e) }}</p>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ t('common.close') }}</button>
        @if (!empty()) {
          <button mat-stroked-button type="button" [disabled]="busy()" (click)="another()">
            <mat-icon>casino</mat-icon>{{ t('hobbyHome.nextOther') }}
          </button>
        }
        @if (picked()) {
          <button
            mat-flat-button
            type="button"
            [disabled]="busy() || !starting()"
            (click)="start()"
          >
            <mat-icon>play_circle</mat-icon>{{ t('hobbyHome.nextStart') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .picked {
      display: grid;
      justify-items: center;
      gap: 4px;
      color: inherit;
      text-align: center;
      text-decoration: none;
      overflow-wrap: anywhere;
    }
    .cover {
      position: relative;
      display: block;
      width: min(180px, 60%);
      aspect-ratio: 3 / 4;
      margin-bottom: 8px;
      overflow: hidden;
      border-radius: var(--hc-radius);
      img {
        width: 100%;
        height: 100%;
        object-fit: contain;
      }
    }
    strong {
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-title-large);
    }
    small,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    .bad {
      color: light-dark(#b3261e, #ffb4ab);
    }
  `,
})
export class NextUpDialog {
  protected readonly data = inject<Data>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<NextUpDialog, UserItemView>);
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly tracking = inject(QuickTracking);
  protected readonly picked = signal<UserItemView | null>(null);
  protected readonly empty = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** El «en curso» de su tipo («Viendo», «Jugando»…). */
  protected readonly starting = computed(() => {
    const type = this.picked()?.item?.contentType;
    return type
      ? this.tracking
          .forType(this.data.hobby, type)()
          ?.find((s) => s.kind === 'IN_PROGRESS')
      : undefined;
  });
  /** «Anime · En pausa». */
  protected readonly about = computed(() => {
    const p = this.picked();
    const type = p?.item?.contentType;
    const state =
      type &&
      this.tracking
        .offer(this.data.hobby, type)()
        ?.states.find((s) => s.code === p.trackingStatus)?.label;
    return [p?.item?.contentTypeName, state].filter(Boolean).join(' · ');
  });

  constructor() {
    void this.another();
  }

  protected async another(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const next = (await this.api.invoke(pickMyNextItem, {
        ...this.data,
        not: this.picked()?.itemId,
      })) as UserItemView | null;
      this.picked.set(next);
      this.empty.set(!next);
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }

  protected async start(): Promise<void> {
    const p = this.picked();
    const state = this.starting();
    if (!p || !state) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      const saved = await this.api.invoke(patchMyItem, {
        itemId: p.itemId,
        body: { trackingStatus: state.code },
      });
      this.mine.setTracking(p.itemId, saved.trackingStatus ?? null);
      this.ref.close(saved);
    } catch (e) {
      this.error.set(problemKey(e));
      this.busy.set(false);
    }
  }
}

/** Lo que se ha empezado; undefined si nada. */
export function openNextUp(dialog: MatDialog, data: Data): Promise<UserItemView | undefined> {
  return firstValueFrom(
    dialog
      .open<NextUpDialog, Data, UserItemView>(NextUpDialog, {
        data,
        width: '420px',
        maxWidth: '96vw',
      })
      .afterClosed(),
  );
}
