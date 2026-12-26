import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { AppearanceService, HOME_BLOCKS, HomeBlock } from '../../core/theme/appearance.service';

/** Qué sale en el inicio de los hobbies (ADR-201). El menú no se toca aquí: es el de la administración (ADR-321). */
@Component({
  selector: 'hc-hobby-customize',
  imports: [MatButtonModule, MatCheckboxModule, MatDialogModule, RouterLink, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('customize.title') }}</h2>
      <mat-dialog-content>
        <p class="muted">{{ t('customize.blocksHint') }}</p>
        <div class="checks">
          @for (b of blocks; track b) {
            <mat-checkbox [checked]="!hidden().has(b)" (change)="block(b, $event.checked)">{{
              t('customize.block.' + b)
            }}</mat-checkbox>
          }
        </div>
        <p class="muted">
          <a routerLink="/settings/appearance" mat-dialog-close>{{ t('customize.more') }}</a>
        </p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button (click)="reset()">{{ t('customize.reset') }}</button>
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button [disabled]="saving()" (click)="save()">
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .muted {
      margin: 0 0 4px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .checks {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(200px, 100%), 1fr));
    }
  `,
})
export class HobbyCustomize {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly look = inject(AppearanceService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly ref = inject(MatDialogRef<HobbyCustomize>);

  protected readonly blocks = HOME_BLOCKS;
  protected readonly saving = signal(false);
  protected readonly hidden = signal(new Set<string>(this.look.current().hiddenBlocks));

  protected block(block: HomeBlock, shown: boolean): void {
    this.hidden.update((s) => toggled(s, block, !shown));
  }

  protected reset(): void {
    this.hidden.set(new Set());
  }

  protected async save(): Promise<void> {
    const now = this.look.current();
    this.saving.set(true);
    try {
      const appearance = { ...now, hiddenBlocks: [...this.hidden()] };
      const settings = await this.api.invoke(updateMyPreferences, { body: { appearance } });
      this.look.apply(settings.appearance);
      const me = this.auth.me();
      if (me) this.auth.me.set({ ...me, settings });
      this.ref.close();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.saving.set(false);
    }
  }
}

function toggled(set: Set<string>, value: string, on: boolean): Set<string> {
  const next = new Set(set);
  if (on) next.add(value);
  else next.delete(value);
  return next;
}
