import { effect, inject, Injectable, signal, untracked } from '@angular/core';
import { listMyItemIds } from '../../api/fn/collection-controller/list-my-item-ids';
import { UserItemView } from '../../api/models/user-item-view';
import { AuthService } from '../auth/auth.service';
import { SavedCopies } from '../network/saved-copies';

/**
 * Qué items tengo en la colección o en la wishlist (y cómo voy con los que sigo), para marcar las
 * tarjetas del catálogo («En tu colección»). Se carga al iniciar sesión y se refresca al cambiar algo.
 */
@Injectable({ providedIn: 'root' })
export class MyItems {
  private readonly saved = inject(SavedCopies);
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

  /** Lo cambiado aquí mientras se recarga: la respuesta puede venir de antes (ADR-282). */
  private edits: (() => void)[] = [];

  async reload(): Promise<void> {
    this.edits = [];
    try {
      await this.saved.load(listMyItemIds, {}, (ids) => {
        if (!this.auth.isAuthenticated()) return;
        this.collection.set(new Set(ids.collection));
        this.wishlist.set(new Set(ids.wishlist));
        this.quantities.set(ids.quantities ?? {});
        this.tracking.set(ids.tracking ?? {});
        this.reminders.set(new Set(ids.reminders ?? []));
        this.toReview.set(new Set(ids.toReview ?? []));
        for (const again of this.edits) again();
      });
    } catch {
      // Sin marcas si falla
    }
  }

  private edit(change: () => void): void {
    this.edits.push(change);
    change();
  }

  /** Deja las marcas de un item como dice su ficha. */
  apply(u: UserItemView): void {
    this.setQuantity(u.itemId, u.inCollection ? u.quantity : 0);
    this.setWished(u.itemId, u.inWishlist);
    this.setTracking(u.itemId, u.trackingStatus ?? null);
    if (!u.inCollection) this.setToReview(u.itemId, false);
  }

  /** Copias que tengo; 0 si no está en la colección. */
  quantity(itemId: string): number {
    return this.collection().has(itemId) ? (this.quantities()[itemId] ?? 1) : 0;
  }

  /** Apunta al momento cuántas copias tengo (0, ninguna), sin esperar a recargar. */
  setQuantity(itemId: string, copies: number): void {
    this.edit(() => {
      this.collection.update((all) => withItem(all, itemId, copies > 0));
      this.quantities.update((all) => {
        const next = { ...all };
        if (copies > 1) next[itemId] = copies;
        else delete next[itemId];
        return next;
      });
    });
  }

  setWished(itemId: string, on: boolean): void {
    this.edit(() => this.wishlist.update((all) => withItem(all, itemId, on)));
  }

  setToReview(itemId: string, on: boolean): void {
    this.edit(() => this.toReview.update((all) => withItem(all, itemId, on)));
  }

  setReminder(itemId: string, on: boolean): void {
    this.edit(() => this.reminders.update((all) => withItem(all, itemId, on)));
  }

  /** Apunta al momento un estado nuevo (o lo quita), sin esperar a recargar. */
  setTracking(itemId: string, status: string | null): void {
    this.edit(() =>
      this.tracking.update((all) => {
        const next = { ...all };
        if (status) next[itemId] = status;
        else delete next[itemId];
        return next;
      }),
    );
  }
}

function withItem(all: ReadonlySet<string>, itemId: string, on: boolean): ReadonlySet<string> {
  const next = new Set(all);
  if (on) next.add(itemId);
  else next.delete(itemId);
  return next;
}
