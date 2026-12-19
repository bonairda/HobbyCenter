import { inject, Injectable } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { addReleaseReminder } from '../../api/fn/collection-controller/add-release-reminder';
import { removeReleaseReminder } from '../../api/fn/collection-controller/remove-release-reminder';
import { problemKey } from '../errors/problem';
import { MyItems } from './my-items.service';

/** «Avísame cuando salga» (ADR-178): lo pone o lo quita, y lo enseña al momento. */
@Injectable({ providedIn: 'root' })
export class ReleaseReminders {
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  has(itemId: string): boolean {
    return this.mine.reminders().has(itemId);
  }

  async toggle(itemId: string): Promise<void> {
    const on = !this.has(itemId);
    this.mine.setReminder(itemId, on);
    try {
      await this.api.invoke(on ? addReleaseReminder : removeReleaseReminder, { itemId });
      this.snack.open(this.i18n.translate(on ? 'reminder.on' : 'reminder.off'), undefined, {
        duration: 3000,
      });
    } catch (e) {
      this.mine.setReminder(itemId, !on);
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    }
  }
}
