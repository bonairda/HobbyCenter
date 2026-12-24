import { itemPatch } from '../core/network/unsent';
import { inOrder } from '../core/collection/in-order';
import { Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../api/api';
import { patchMyItem } from '../api/fn/collection-controller/patch-my-item';
import { AuthService } from '../core/auth/auth.service';
import { MyItems } from '../core/collection/my-items.service';
import { otherState, QuickState, QuickTracking } from '../core/collection/quick-tracking.service';
import { ReleaseReminders } from '../core/collection/release-reminders.service';
import { problemKey } from '../core/errors/problem';
import { isSavedForLater } from '../core/network/outbox';
import { isUpcoming } from './release';

/**
 * Botones rápidos sobre la portada de una tarjeta: en curso, completado y pendiente, con los nombres
 * de cada hobby («Viendo», «Jugando»…). Solo en hobbies con seguimiento y en lo que se sigue.
 * Pulsar el estado que ya tiene lo quita. Lo que aún no ha salido no se puede empezar ni terminar:
 * ahí salen «Avísame cuando salga» y pendiente (ADR-178).
 */
@Component({
  selector: 'hc-quick-track',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective],
  template: `
    @if (upcoming() || states()) {
      <div class="quick" role="group" *transloco="let t" [attr.aria-label]="t('quickTrack.group')">
        @if (upcoming()) {
          @let on = reminders.has(itemId());
          <button
            mat-icon-button
            type="button"
            [class.on]="on"
            [attr.aria-pressed]="on"
            [attr.aria-label]="t('reminder.for', { title: title() })"
            [matTooltip]="t(on ? 'reminder.active' : 'reminder.add')"
            (click)="reminders.toggle(itemId(), { hobby: hobby(), date: releaseDate() })"
          >
            <mat-icon>{{ on ? 'notifications_active' : 'notification_add' }}</mat-icon>
          </button>
        }
        @for (s of states() ?? []; track s.code) {
          <button
            mat-icon-button
            type="button"
            [class.on]="current() === s.code"
            [attr.aria-pressed]="current() === s.code"
            [attr.aria-label]="t('quickTrack.mark', { state: s.label, title: title() })"
            [matTooltip]="s.label"
            (click)="mark(s)"
          >
            <mat-icon>{{ s.icon }}</mat-icon>
          </button>
        }
      </div>
    }
  `,
  styles: `
    .quick {
      display: flex;
      gap: 4px;
      padding: 2px;
      border-radius: var(--hc-control-radius);
      background: color-mix(in srgb, var(--mat-sys-surface) 88%, transparent);
      box-shadow: var(--mat-sys-level1);
    }
    button {
      --mat-icon-button-state-layer-size: 32px;
      width: 32px;
      height: 32px;
      padding: 4px;
      color: var(--mat-sys-on-surface-variant);
      mat-icon {
        font-size: 20px;
        width: 20px;
        height: 20px;
      }
    }
    button.on {
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
    }
  `,
})
export class QuickTrack {
  readonly itemId = input.required<string>();
  readonly hobby = input.required<string>();
  readonly contentType = input<string | null | undefined>(null);
  readonly title = input('');
  readonly releaseDate = input<string | null | undefined>(null);
  protected readonly reminders = inject(ReleaseReminders);
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly mine = inject(MyItems);
  private readonly tracking = inject(QuickTracking);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  protected readonly upcoming = computed(
    () => this.auth.isAuthenticated() && isUpcoming(this.releaseDate()),
  );
  protected readonly states = computed(() => {
    const type = this.contentType();
    const all =
      this.auth.isAuthenticated() && type ? this.tracking.forType(this.hobby(), type)() : null;
    const current = this.current();
    if (all && type && current && !all.some((s) => s.code === current)) {
      const other = otherState(this.tracking.offer(this.hobby(), type)()?.states ?? [], current);
      if (other) return [...all, other];
    }
    return this.upcoming() ? (all?.filter((s) => s.kind === 'PLANNED') ?? null) : all;
  });
  protected readonly current = computed(() => this.mine.tracking()[this.itemId()] ?? null);

  protected async mark(s: QuickState): Promise<void> {
    const before = this.current();
    const next = before === s.code ? null : s.code;
    this.mine.setTracking(this.itemId(), next);
    try {
      // PATCH: solo cambia el estado; vacío lo quita (como las acciones en bloque)
      const itemId = this.itemId();
      const body = { trackingStatus: next ?? '' };
      await inOrder(
        itemId,
        () => this.api.invoke(patchMyItem, { itemId, body }),
        itemPatch(itemId, body),
      );
      this.snack.open(
        this.i18n.translate(next ? 'quickTrack.done' : 'quickTrack.cleared', { state: s.label }),
        undefined,
        { duration: 2500 },
      );
    } catch (e) {
      if (!isSavedForLater(e)) this.mine.setTracking(this.itemId(), before);
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }
}
