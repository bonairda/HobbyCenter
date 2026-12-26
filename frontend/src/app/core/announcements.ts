import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Api } from '../api/api';
import { listActiveAnnouncements } from '../api/fn/announcements-controller/list-active-announcements';
import { ActiveAnnouncementView } from '../api/models/active-announcement-view';
import { AuthService } from './auth/auth.service';
import { LanguageService } from './i18n/language.service';
import { NetworkQuality } from './network/network-quality';

const DISMISSED_KEY = 'hc-dismissed-announcements';

/**
 * Anuncios vigentes para quien mira (ADR-091, ADR-324): los principales van en la barra de arriba y los
 * secundarios, en Inicio. Los que se pueden cerrar, cerrados quedan en este navegador.
 */
@Injectable({ providedIn: 'root' })
export class Announcements {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly language = inject(LanguageService);
  private readonly quality = inject(NetworkQuality);

  private readonly all = signal<ActiveAnnouncementView[]>([]);
  private readonly dismissed = signal<Set<string>>(readDismissed());
  private readonly visible = computed(() =>
    this.all().filter((a) => !a.dismissible || !this.dismissed().has(a.id)),
  );
  readonly main = computed(() => this.visible().filter((a) => a.placement !== 'SECONDARY'));
  readonly secondary = computed(() => this.visible().filter((a) => a.placement === 'SECONDARY'));

  constructor() {
    effect(() => {
      this.language.current();
      const member = this.auth.isAuthenticated();
      untracked(() => {
        if (!member) return this.all.set([]);
        this.quality.later(
          () =>
            void this.api
              .invoke(listActiveAnnouncements)
              .then((a) => this.all.set(a))
              .catch(() => this.all.set([])),
        );
      });
    });
  }

  dismiss(id: string): void {
    this.dismissed.update((s) => new Set(s).add(id));
    try {
      localStorage.setItem(DISMISSED_KEY, JSON.stringify([...this.dismissed()].slice(-50)));
    } catch {
      // Sin almacenamiento, se cierra solo hasta recargar
    }
  }
}

function readDismissed(): Set<string> {
  try {
    return new Set(JSON.parse(localStorage.getItem(DISMISSED_KEY) ?? '[]') as string[]);
  } catch {
    return new Set();
  }
}
