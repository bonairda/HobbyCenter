import { inject, Injectable, signal } from '@angular/core';
import { Api } from '../../api/api';
import { getMyItemStats } from '../../api/fn/collection-controller/get-my-item-stats';

/** Sitios donde guardo cosas (ADR-249), de los que más tienen a los que menos: para no escribirlos dos veces. */
@Injectable({ providedIn: 'root' })
export class MyLocations {
  private readonly api = inject(Api);
  readonly names = signal<string[]>([]);

  async load(): Promise<void> {
    try {
      const { byLocation } = await this.api.invoke(getMyItemStats, {});
      this.names.set(
        Object.entries(byLocation)
          .sort((a, b) => b[1] - a[1])
          .map(([name]) => name),
      );
    } catch {
      // Sin sugerencias: se puede escribir igual
    }
  }
}
