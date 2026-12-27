import { Injectable, computed, inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { ShortcutView } from '../../api/models/shortcut-view';
import { StartView } from '../../api/models/start-view';
import { AuthService } from '../auth/auth.service';
import { problemKey } from '../errors/problem';
import { HobbySections } from './hobby-sections.service';
import { StartService } from './start.service';

/** Los accesos rápidos que caben; el servidor no admite más. */
export const MAX_SHORTCUTS = 8;

/**
 * Cambiar por dónde se empieza y los accesos rápidos de Inicio (ADR-347). Aparte de StartService, que
 * va en la carga inicial.
 */
@Injectable({ providedIn: 'root' })
export class ShortcutsService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly sections = inject(HobbySections);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private saving: Promise<unknown> = Promise.resolve();
  readonly start = inject(StartService).start;
  readonly shortcuts = computed(() => this.start().shortcuts);

  /** Esa pantalla, como acceso rápido: sin parámetros y con la sección de su hobby. */
  shortcutOf(url: string): ShortcutView {
    const route = url.split(/[?#]/)[0].replace(/^(\/h\/[^/]+)\/choose$/, '$1');
    const slug = /^\/h\/([^/]+)/.exec(route)?.[1];
    return { route, section: slug ? this.sections.current(slug)?.code : undefined };
  }

  pinned(s: ShortcutView): boolean {
    return this.shortcuts().some((x) => same(x, s));
  }

  /** Lo pone el último o lo quita. */
  toggle(s: ShortcutView): boolean {
    const rest = this.shortcuts().filter((x) => !same(x, s));
    if (rest.length === this.shortcuts().length) {
      if (rest.length >= MAX_SHORTCUTS) {
        this.say('shortcuts.full', { max: MAX_SHORTCUTS });
        return false;
      }
      rest.push(s);
    }
    this.save({ shortcuts: rest });
    return true;
  }

  /** Se ve al momento y se guarda detrás, en orden; si falla, se vuelve a lo que había. */
  save(change: Partial<StartView>): void {
    const before = this.start();
    const next = { ...before, ...change };
    this.put(next);
    this.saving = this.saving.then(() =>
      this.api.invoke(updateMyPreferences, { body: { start: next } }).catch((e: unknown) => {
        if (this.start() === next) this.put(before);
        this.say(problemKey(e));
      }),
    );
  }

  private put(start: StartView): void {
    const me = this.auth.me();
    if (me) this.auth.me.set({ ...me, settings: { ...me.settings, start } });
  }

  say(key: string, params?: Record<string, unknown>): void {
    this.snack.open(this.i18n.translate(key, params), undefined, { duration: 4000 });
  }
}

export function same(a: ShortcutView, b: ShortcutView): boolean {
  return a.route === b.route && (a.section ?? '') === (b.section ?? '');
}
