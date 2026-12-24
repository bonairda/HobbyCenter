import { SavedCopies } from '../network/saved-copies';
import { effect, inject, Injectable, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { followHobby } from '../../api/fn/collection-controller/follow-hobby';
import { listFollowedHobbies } from '../../api/fn/collection-controller/list-followed-hobbies';
import { unfollowHobby } from '../../api/fn/collection-controller/unfollow-hobby';
import { AuthService } from '../auth/auth.service';

/**
 * Hobbies que sigue el usuario (ADR-074): el menú lateral muestra solo estos (con «Ver todos»
 * para el resto) y Explorar y la portada de cada hobby los marcan con una estrella.
 */
@Injectable({ providedIn: 'root' })
export class FollowedHobbies {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly saved = inject(SavedCopies);
  /** Slugs en el orden del usuario. */
  readonly slugs = signal<readonly string[]>([]);
  readonly loaded = signal(false);

  constructor() {
    effect(() => {
      const user = this.auth.me()?.id;
      untracked(() => {
        if (user) void this.reload();
        else {
          this.slugs.set([]);
          this.loaded.set(false);
        }
      });
    });
  }

  async reload(): Promise<void> {
    try {
      await this.saved.load(listFollowedHobbies, {}, (list) =>
        this.slugs.set(list.map((h) => h.slug)),
      );
    } catch {
      this.slugs.set([]);
    } finally {
      this.loaded.set(true);
    }
  }

  has(slug: string): boolean {
    return this.slugs().includes(slug);
  }

  /** Seguir o dejar de seguir; el cambio se ve al momento y se deshace si falla. */
  async toggle(slug: string): Promise<boolean> {
    const next = !this.has(slug);
    const before = this.slugs();
    this.slugs.set(next ? [...before, slug] : before.filter((s) => s !== slug));
    try {
      await this.api.invoke(next ? followHobby : unfollowHobby, { slug });
      return next;
    } catch (e) {
      this.slugs.set(before);
      throw e;
    }
  }
}
