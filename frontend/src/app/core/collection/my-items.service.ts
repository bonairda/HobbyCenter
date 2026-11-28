import { effect, inject, Injectable, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { listMyItemIds } from '../../api/fn/collection-controller/list-my-item-ids';
import { AuthService } from '../auth/auth.service';

/**
 * Qué items tengo en la colección o en la wishlist, para marcar las tarjetas del catálogo
 * («En tu colección»). Se carga al iniciar sesión y se refresca al cambiar algo.
 */
@Injectable({ providedIn: 'root' })
export class MyItems {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  readonly collection = signal<ReadonlySet<string>>(new Set());
  readonly wishlist = signal<ReadonlySet<string>>(new Set());

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      untracked(() => {
        if (logged) {
          void this.reload();
        } else {
          this.collection.set(new Set());
          this.wishlist.set(new Set());
        }
      });
    });
  }

  async reload(): Promise<void> {
    try {
      const ids = await this.api.invoke(listMyItemIds, {});
      this.collection.set(new Set(ids.collection));
      this.wishlist.set(new Set(ids.wishlist));
    } catch {
      // Sin marcas si falla
    }
  }
}
