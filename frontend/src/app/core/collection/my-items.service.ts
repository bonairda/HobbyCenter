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
  /** Copias de lo que tengo repetido; de lo demás, una. */
  private readonly quantities = signal<Readonly<Record<string, number>>>({});
  readonly wishlist = signal<ReadonlySet<string>>(new Set());
  /** Estado de seguimiento de cada item que sigo (botones rápidos de las tarjetas). */
  readonly tracking = signal<Readonly<Record<string, string>>>({});
  /** Lo que aún no ha salido y pedí que me avisaran (ADR-178). */
  readonly reminders = signal<ReadonlySet<string>>(new Set());

  /** Añadidos con el escáner, por revisar (ADR-214). */
  readonly toReview = signal<ReadonlySet<string>>(new Set());

  constructor() {
    effect(() => {
      const logged = this.auth.isAuthenticated();
      untracked(() => {
        if (logged) {
          void this.reload();
        } else {
          this.collection.set(new Set());
          this.wishlist.set(new Set());
          this.quantities.set({});
          this.tracking.set({});
          this.reminders.set(new Set());
          this.toReview.set(new Set());
        }
      });
    });
  }

  async reload(): Promise<void> {
    try {
      const ids = await this.api.invoke(listMyItemIds, {});
      this.collection.set(new Set(ids.collection));
      this.wishlist.set(new Set(ids.wishlist));
      this.quantities.set(ids.quantities ?? {});
      this.tracking.set(ids.tracking ?? {});
      this.reminders.set(new Set(ids.reminders ?? []));
      this.toReview.set(new Set(ids.toReview ?? []));
    } catch {
      // Sin marcas si falla
    }
  }

  /** Copias que tengo; 0 si no está en la colección. */
  quantity(itemId: string): number {
    return this.collection().has(itemId) ? (this.quantities()[itemId] ?? 1) : 0;
  }

  /** Apunta al momento cuántas copias tengo (0, ninguna), sin esperar a recargar. */
  setQuantity(itemId: string, copies: number): void {
    this.collection.update((all) => withItem(all, itemId, copies > 0));
    this.quantities.update((all) => {
      const next = { ...all };
      if (copies > 1) next[itemId] = copies;
      else delete next[itemId];
      return next;
    });
  }

  setWished(itemId: string, on: boolean): void {
    this.wishlist.update((all) => withItem(all, itemId, on));
  }

  setToReview(itemId: string, on: boolean): void {
    this.toReview.update((all) => withItem(all, itemId, on));
  }

  setReminder(itemId: string, on: boolean): void {
    this.reminders.update((all) => withItem(all, itemId, on));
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

function withItem(all: ReadonlySet<string>, itemId: string, on: boolean): ReadonlySet<string> {
  const next = new Set(all);
  if (on) next.add(itemId);
  else next.delete(itemId);
  return next;
}
