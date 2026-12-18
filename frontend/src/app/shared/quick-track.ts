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
import { QuickState, QuickTracking } from '../core/collection/quick-tracking.service';
import { problemKey } from '../core/errors/problem';

/**
 * Botones rápidos sobre la portada de una tarjeta: en curso, completado y pendiente, con los nombres
 * de cada hobby («Viendo», «Jugando»…). Solo en hobbies con seguimiento y en lo que se sigue.
 * Pulsar el estado que ya tiene lo quita.
 */
@Component({
  selector: 'hc-quick-track',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective],
  template: `
    @if (states(); as all) {
      <div class="quick" role="group" *transloco="let t" [attr.aria-label]="t('quickTrack.group')">
        @for (s of all; track s.code) {
          <button
            mat-icon-button
            type="button"
            [class.on]="current() === s.code"
            [disabled]="busy()"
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
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly mine = inject(MyItems);
  private readonly tracking = inject(QuickTracking);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly busy = signal(false);

  private readonly hobbyTracking = computed(() =>
    this.auth.isAuthenticated() && this.contentType()
      ? this.tracking.forHobby(this.hobby())()
      : null,
  );
  protected readonly states = computed(() => {
    const h = this.hobbyTracking();
    const type = this.contentType();
    return h && type && h.trackable.has(type) ? h.states : null;
  });
  protected readonly current = computed(() => this.mine.tracking()[this.itemId()] ?? null);

  protected async mark(s: QuickState): Promise<void> {
    const before = this.current();
    const next = before === s.code ? null : s.code;
    this.busy.set(true);
    this.mine.setTracking(this.itemId(), next);
    try {
      // PATCH: solo cambia el estado; vacío lo quita (como las acciones en bloque)
      await this.api.invoke(patchMyItem, {
        itemId: this.itemId(),
        body: { trackingStatus: next ?? '' },
      });
      this.snack.open(
        this.i18n.translate(next ? 'quickTrack.done' : 'quickTrack.cleared', { state: s.label }),
        undefined,
        { duration: 2500 },
      );
      void this.mine.reload();
    } catch (e) {
      this.mine.setTracking(this.itemId(), before);
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }
}
