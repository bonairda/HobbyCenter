import { inject, Injectable, signal } from '@angular/core';
import { Api } from '../../api/api';
import { getRecordPreferences } from '../../api/fn/item-prices-controller/get-record-preferences';
import { saveRecordPreferences } from '../../api/fn/item-prices-controller/save-record-preferences';
import { RecordPreferencesRequest } from '../../api/models/record-preferences-request';
import { RecordPreferencesView } from '../../api/models/record-preferences-view';

const DEFAULTS: RecordPreferencesView = {
  currency: 'EUR',
  updateCollection: true,
  tradesInAccounts: true,
  splitBy: 'VALUE',
  keepWished: false,
  currencies: ['EUR', 'USD', 'GBP', 'JPY'],
  cardLanguages: ['ES', 'EN', 'JA', 'FR', 'DE', 'IT', 'PT', 'KO', 'ZH'],
};

/** Lo que la persona quiere ya puesto al apuntar algo (ADR-206). Se pide la primera vez que hace falta. */
@Injectable({ providedIn: 'root' })
export class RecordPreferences {
  private readonly api = inject(Api);
  readonly value = signal<RecordPreferencesView>(DEFAULTS);
  private asked: Promise<RecordPreferencesView> | null = null;

  /** Si no se pueden leer, las de siempre: no impiden apuntar. */
  load(): Promise<RecordPreferencesView> {
    return (this.asked ??= this.api
      .invoke(getRecordPreferences, {})
      .then((p) => {
        this.value.set(p);
        return p;
      })
      .catch(() => {
        this.asked = null;
        return this.value();
      }));
  }

  async save(body: RecordPreferencesRequest): Promise<void> {
    const saved = await this.api.invoke(saveRecordPreferences, { body });
    this.value.set(saved);
    this.asked = Promise.resolve(saved);
  }
}
