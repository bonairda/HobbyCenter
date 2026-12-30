import { DatePipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Loading } from '../../shared/loading';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { takeSteamGamesOut } from '../../api/fn/steam-controller/take-steam-games-out';
import { addSteamGames } from '../../api/fn/steam-controller/add-steam-games';
import { confirmSteamLink } from '../../api/fn/steam-controller/confirm-steam-link';
import { getMySteam } from '../../api/fn/steam-controller/get-my-steam';
import { listMySteamGames } from '../../api/fn/steam-controller/list-my-steam-games';
import { listTrackingStates } from '../../api/fn/collection-controller/list-tracking-states';
import { startSteamLink } from '../../api/fn/steam-controller/start-steam-link';
import { syncMySteam } from '../../api/fn/steam-controller/sync-my-steam';
import { unlinkMySteam } from '../../api/fn/steam-controller/unlink-my-steam';
import { updateMySteam } from '../../api/fn/steam-controller/update-my-steam';
import { SteamConfigRequest } from '../../api/models/steam-config-request';
import { SteamAccountView } from '../../api/models/steam-account-view';
import { SteamGameView } from '../../api/models/steam-game-view';
import { knownCode, problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { isNativeApp } from '../../core/native/platform';
import { Dialogs } from '../../shared/dialogs';
import { hours, SteamAchievements } from '../../shared/steam';

type Filter = 'ALL' | 'TO_ADD' | 'UNPLAYED' | 'PERFECT' | 'NOT_FOUND';
type Sort = 'PLAYTIME' | 'RECENT' | 'NAME' | 'ACHIEVEMENTS';

const PAGE_SIZE = 50;

/**
 * Steam (/h/gaming/steam, ADR-133): vincular la cuenta, ver juegos, horas y logros, y revisar qué juegos se
 * les pone estado. Mientras se actualiza, la página se refresca sola.
 */
@Component({
  selector: 'hc-steam-page',
  imports: [
    Loading,
    DatePipe,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSelectModule,
    MatSlideToggleModule,
    RouterLink,
    SteamAchievements,
    TranslocoDirective,
  ],
  templateUrl: './steam-page.html',
  styleUrl: './steam-page.scss',
})
export class SteamPage implements OnInit {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly dialogs = inject(Dialogs);
  protected readonly language = inject(LanguageService);

  /** Vuelta de Steam: el código para terminar de vincular, o el error. */
  readonly steamCode = input<string>();
  readonly steamError = input<string>();

  protected readonly filters: Filter[] = ['ALL', 'TO_ADD', 'UNPLAYED', 'PERFECT', 'NOT_FOUND'];
  protected readonly sorts: Sort[] = ['PLAYTIME', 'RECENT', 'NAME', 'ACHIEVEMENTS'];

  protected readonly account = signal<SteamAccountView | null>(null);
  protected readonly failed = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly games = signal<SteamGameView[]>([]);
  protected readonly total = signal(0);
  protected readonly filter = signal<Filter>('ALL');
  protected readonly sort = signal<Sort>('PLAYTIME');
  protected readonly q = signal('');
  protected readonly selected = signal<ReadonlySet<string>>(new Set());
  protected readonly open = signal<string | null>(null);
  protected readonly states = signal<{ code: string; label: string }[]>([]);
  /** El estado para todos; null: según lo jugado (ADR-353). */
  protected readonly status = signal<string | null>(null);
  /** El elegido para algún juego, por su número de Steam. */
  protected readonly statuses = signal<Readonly<Record<string, string>>>({});

  protected readonly peak = computed(() =>
    Math.max(1, ...(this.account()?.stats?.history ?? []).map((d) => d.minutes)),
  );
  protected readonly recent = computed(() =>
    (this.account()?.stats?.history ?? []).reduce((sum, d) => sum + d.minutes, 0),
  );
  protected readonly progress = computed(() => {
    const a = this.account();
    return a && a.phaseTotal > 0 ? (100 * a.phaseDone) / a.phaseTotal : null;
  });

  private page = 0;
  private request = 0;
  private poll: ReturnType<typeof setTimeout> | undefined;
  private typing: ReturnType<typeof setTimeout> | undefined;
  private destroyed = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      clearTimeout(this.poll);
      clearTimeout(this.typing);
    });
  }

  async ngOnInit(): Promise<void> {
    this.api
      .invoke(listTrackingStates, { slug: 'gaming' })
      .then((l) => this.states.set(l))
      .catch(() => undefined);
    const code = this.steamCode();
    const failure = this.steamError();
    if (code || failure) {
      // El código es de un momento: fuera de la dirección, que se puede compartir o recargar
      void this.router.navigate(['/h/gaming/steam'], { replaceUrl: true });
    }
    if (failure) {
      this.error.set('errors.' + knownCode(failure));
    }
    if (code) {
      try {
        this.show(await this.api.invoke(confirmSteamLink, { body: { code } }));
        return;
      } catch (e) {
        this.error.set(problemKey(e));
      }
    }
    await this.load();
  }

  protected async load(): Promise<void> {
    this.failed.set(false);
    try {
      this.show(await this.api.invoke(getMySteam));
    } catch {
      this.failed.set(!this.account());
      this.schedule();
    }
  }

  /** Enseña el estado y, mientras se actualiza, vuelve a preguntar; al terminar, recarga los juegos. */
  private show(next: SteamAccountView): void {
    if (this.destroyed) return;
    const before = this.account();
    this.account.set(next);
    const changed =
      !before?.linked ||
      before.lastSyncAt !== next.lastSyncAt ||
      before.syncing !== next.syncing ||
      before.stats?.games !== next.stats?.games;
    if (next.linked && changed) void this.reload();
    this.schedule();
  }

  private schedule(): void {
    clearTimeout(this.poll);
    if (this.destroyed || !this.account()?.syncing) return;
    this.poll = setTimeout(() => void this.load(), 3000);
  }

  protected async link(): Promise<void> {
    this.error.set(null);
    this.busy.set(true);
    try {
      const native = isNativeApp();
      const { url } = await this.api.invoke(startSteamLink, { body: { app: native } });
      if (native) {
        // En el navegador del sistema, que se ve que es Steam y guarda su sesión; vuelve a la app
        const { Browser } = await import('@capacitor/browser');
        await Browser.open({ url });
      } else {
        window.location.href = url;
      }
    } catch (e) {
      this.error.set(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }

  protected async unlink(): Promise<void> {
    if (!(await this.dialogs.confirm(this.i18n.translate('steam.unlinkConfirm'), { danger: true })))
      return;
    await this.run(async () => {
      await this.api.invoke(unlinkMySteam);
      this.games.set([]);
      this.selected.set(new Set());
      this.show(await this.api.invoke(getMySteam));
    });
  }

  protected sync(): Promise<void> {
    return this.run(async () => this.show(await this.api.invoke(syncMySteam)));
  }

  protected configure(body: SteamConfigRequest): Promise<void> {
    return this.run(async () => this.account.set(await this.api.invoke(updateMySteam, { body })));
  }

  // --- Juegos ---------------------------------------------------------------------------

  protected search(text: string): void {
    this.q.set(text);
    clearTimeout(this.typing);
    this.typing = setTimeout(() => void this.reload(), 300);
  }

  protected filterBy(filter: Filter): void {
    this.filter.set(filter);
    void this.reload();
  }

  protected sortBy(sort: Sort): void {
    this.sort.set(sort);
    void this.reload();
  }

  protected reload(): Promise<void> {
    this.page = 0;
    return this.fetch();
  }

  protected more(): Promise<void> {
    this.page++;
    return this.fetch();
  }

  private async fetch(): Promise<void> {
    const request = ++this.request;
    const page = this.page;
    try {
      const result = await this.api.invoke(listMySteamGames, {
        q: this.q().trim() || undefined,
        filter: this.filter(),
        sort: this.sort(),
        page,
        size: PAGE_SIZE,
      });
      if (request !== this.request) return;
      this.games.update((list) => (page ? [...list, ...result.content] : result.content));
      this.total.set(result.totalElements);
    } catch (e) {
      if (request !== this.request) return;
      if (page) this.page--;
      this.notify(problemKey(e));
    }
  }

  protected canAdd(g: SteamGameView): boolean {
    return !!g.itemId && !g.tracked;
  }

  /** El que tiene o el que se le va a poner. */
  protected statusOf(g: SteamGameView): string {
    const code = g.tracked ? g.status : (this.statuses()[g.appId] ?? this.status() ?? g.status);
    return this.label(code);
  }

  protected label(code: string | null | undefined): string {
    return this.states().find((s) => s.code === code)?.label ?? '';
  }

  /** Elegir el de un juego lo marca: es para ponérselo. */
  protected choose(g: SteamGameView, code: string): void {
    this.statuses.update((s) => ({ ...s, [g.appId]: code }));
    this.toggle(g.appId, true);
  }

  protected chooseAll(code: string | null): void {
    this.status.set(code);
    this.statuses.set({});
  }

  protected toggle(appId: string, on: boolean): void {
    this.selected.update((s) => {
      const next = new Set(s);
      if (on) next.add(appId);
      else next.delete(appId);
      return next;
    });
  }

  /** Lo que entró en la colección cuando iba allí: fuera, con su estado (ADR-243). */
  protected async takeOut(): Promise<void> {
    if (!(await this.dialogs.confirm(this.i18n.translate('steam.takeOutConfirm')))) return;
    await this.run(async () => {
      const r = await this.api.invoke(takeSteamGamesOut);
      this.notify('steam.takenOut', { count: r.added });
      this.account.set(await this.api.invoke(getMySteam));
      await this.reload();
    });
  }

  /** @param all todos los que faltan, o solo los marcados */
  protected add(all: boolean): Promise<void> {
    const appIds = all ? undefined : [...this.selected()];
    const own = Object.entries(this.statuses()).filter(([id]) => all || this.selected().has(id));
    const statuses = own.length ? Object.fromEntries(own) : undefined;
    return this.run(async () => {
      const r = await this.api.invoke(addSteamGames, {
        body: { appIds, status: this.status() ?? undefined, statuses },
      });
      this.selected.set(new Set());
      this.statuses.set({});
      this.notify(
        r.failed ? 'steam.addedSome' : 'steam.added',
        {
          count: r.added,
          failed: r.failed,
          reason: r.error ? this.i18n.translate('errors.' + knownCode(r.error)) : '',
        },
        r.failed ? 8000 : 4000,
      );
      this.account.set(await this.api.invoke(getMySteam));
      await this.reload();
    });
  }

  protected readonly knownCode = knownCode;

  protected hours(minutes: number): string {
    return hours(minutes, this.language.current());
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (e) {
      this.notify(problemKey(e));
    } finally {
      this.busy.set(false);
    }
  }

  private notify(key: string, params?: Record<string, unknown>, duration = 5000): void {
    this.snack.open(this.i18n.translate(key, params), undefined, { duration });
  }
}
