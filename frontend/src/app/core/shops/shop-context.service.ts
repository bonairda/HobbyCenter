import { SavedCopies } from '../network/saved-copies';
import { computed, effect, inject, Injectable, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { Api } from '../../api/api';
import { listMyShops } from '../../api/fn/shops-controller/list-my-shops';
import { MyShopView } from '../../api/models/my-shop-view';
import { AuthService } from '../auth/auth.service';
import { NavigationService } from '../navigation/navigation.service';

const KEY = 'hc.activeShop';

/**
 * Cuenta con la que actúas (ADR-076): tú mismo o una de tus tiendas. En modo tienda el menú
 * lateral es el de la tienda y la cabecera lleva su nombre. Se recuerda en este navegador;
 * el backend comprueba en cada petición que eres miembro, así que no hay «modo» en el servidor.
 */
@Injectable({ providedIn: 'root' })
export class ShopContext {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly saved = inject(SavedCopies);
  private readonly router = inject(Router);
  private readonly navigation = inject(NavigationService);

  readonly myShops = signal<MyShopView[]>([]);
  private readonly activeSlug = signal<string | null>(read());

  /** Tienda activa (solo si sigues siendo miembro). */
  readonly active = computed(() => {
    const slug = this.activeSlug();
    return slug ? (this.myShops().find((s) => s.slug === slug) ?? null) : null;
  });

  /** Menú de la tienda activa, con su slug en las rutas. */
  readonly menu = computed(() => {
    const shop = this.active();
    if (!shop) return [];
    return this.navigation.nav().shop.map((item) => ({
      ...item,
      route: item.route.replace(':shop', shop.slug),
    }));
  });

  constructor() {
    effect(() => {
      const user = this.auth.me()?.id;
      untracked(() => {
        if (user) void this.reload();
        else this.myShops.set([]);
      });
    });
  }

  async reload(): Promise<void> {
    try {
      await this.saved.load(listMyShops, {}, (list) => this.myShops.set(list));
    } catch {
      this.myShops.set([]);
    }
  }

  /** Cambiar a una tienda (o a tu cuenta con null) y llevar a su panel. */
  switchTo(slug: string | null, navigate = true): void {
    this.activeSlug.set(slug);
    try {
      if (slug) localStorage.setItem(KEY, slug);
      else localStorage.removeItem(KEY);
    } catch {
      // sin almacenamiento: solo para esta visita
    }
    if (navigate) void this.router.navigate(slug ? ['/shop', slug] : ['/']);
  }
}

function read(): string | null {
  try {
    return localStorage.getItem(KEY);
  } catch {
    return null;
  }
}
