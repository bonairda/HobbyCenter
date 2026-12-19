import { effect, inject, Injectable, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { listMyItemIds } from '../../api/fn/collection-controller/list-my-item-ids';
import { AuthService } from '../auth/auth.service';

/**
 * Qué items tengo en la colección o en la wishlist (y cómo voy con los que sigo), para marcar las
 * tarjetas del catálogo («En tu colección»). Se carga al iniciar sesión y se refresca al cambiar algo.
 */
@Injectable({ providedIn: 'root' })
export class MyItems {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  readonly collection = signal<ReadonlySet<string>>(new Set());
  readonly wishlist = signal<ReadonlySet<string>>(new Set());
  /** Estado de seguimiento de cada item que sigo (botones rápidos de las tarjetas). */
  readonly tracking = signal<Readonly<Record<string, string>>>({});
  /** Lo que aún no ha salido y pedí que me avisaran (ADR-178). */
  readonly reminders = signal<ReadonlySet<string>>(new Set());

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      untracked(() => {
        if (logged) {
          void this.reload();
        } else {
          this.collection.set(new Set());
          this.wishlist.set(new Set());
          this.tracking.set({});
          this.reminders.set(new Set());
        }
      });
    });
  }

  async reload(): Promise<void> {
    try {
      const ids = await this.api.invoke(listMyItemIds, {});
      this.collection.set(new Set(ids.collection));
      this.wishlist.set(new Set(ids.wishlist));
      this.tracking.set(ids.tracking ?? {});
      this.reminders.set(new Set(ids.reminders ?? []));
    } catch {
      // Sin marcas si falla
    }
  }

  setReminder(itemId: string, on: boolean): void {
    this.reminders.update((all) => {
      const next = new Set(all);
      if (on) next.add(itemId);
      else next.delete(itemId);
      return next;
    });
  }

  /** Apunta al momento un estado nuevo (o lo quita), sin esperar a recargar. */
  setTracking(itemId: string, status: string | null): void {
    this.tracking.update((all) => {
      const next = { ...all };
      if (status) next[itemId] = status;
      else delete next[itemId];
      return next;
    });
  }
}
