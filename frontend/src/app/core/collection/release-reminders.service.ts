import { inject, Injectable } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { addReleaseReminder } from '../../api/fn/collection-controller/add-release-reminder';
import { removeReleaseReminder } from '../../api/fn/collection-controller/remove-release-reminder';
import { problemKey } from '../errors/problem';
import { MyItems } from './my-items.service';

/**
 * «Avísame cuando salga» (ADR-178): lo pone o lo quita, y lo enseña al momento. Queda en el calendario de
 * su hobby (ADR-301).
 */
@Injectable({ providedIn: 'root' })
export class ReleaseReminders {
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  has(itemId: string): boolean {
    return this.mine.reminders().has(itemId);
  }

  /** @param at hobby y día en que sale: para ir a verlo en el calendario */
  async toggle(itemId: string, at?: { hobby: string; date?: string | null }): Promise<void> {
    const on = !this.has(itemId);
    this.mine.setReminder(itemId, on);
    try {
      await this.api.invoke(on ? addReleaseReminder : removeReleaseReminder, { itemId });
      const see = on && at?.date ? this.i18n.translate('reminder.see') : undefined;
      this.snack
        .open(this.i18n.translate(on ? 'reminder.on' : 'reminder.off'), see, {
          duration: see ? 6000 : 3000,
        })
        .onAction()
        .subscribe(
          () =>
            void this.router.navigate(['/h', at!.hobby, 'releases'], {
              queryParams: { month: at!.date!.slice(0, 7) },
            }),
        );
    } catch (e) {
      this.mine.setReminder(itemId, !on);
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }
}
