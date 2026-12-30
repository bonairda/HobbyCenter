import { HttpErrorResponse } from '@angular/common/http';
import { computed, effect, inject, Injectable, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { addCardScan } from '../../api/fn/card-scans-controller/add-card-scan';
import { changeCardScans } from '../../api/fn/card-scans-controller/change-card-scans';
import { reviewCardScans } from '../../api/fn/card-scans-controller/review-card-scans';
import { undoCardScan } from '../../api/fn/card-scans-controller/undo-card-scan';
import { findItemsByText } from '../../api/fn/item-scan-controller/find-items-by-text';
import { getScanSession } from '../../api/fn/scan-sessions-controller/get-scan-session';
import { CardScanRequest } from '../../api/models/card-scan-request';
import { CardScanView } from '../../api/models/card-scan-view';
import { ScanSessionRef } from '../../api/models/scan-session-ref';
import { ScanTextView } from '../../api/models/scan-text-view';
import { AuthService } from '../../core/auth/auth.service';
import { MyItems } from '../../core/collection/my-items.service';
import { problemKey } from '../../core/errors/problem';
import { NotificationService } from '../../core/notifications/notification.service';
import { NewVersion } from '../../core/updates/new-version.service';
import { CardReader } from './card-reader';
import { discard, Shot } from './card-shot';
import { ScanSessions } from './scan-sessions';
import { uuid } from './uuid';

export type CardCondition = NonNullable<CardScanRequest['condition']>;

/** Lo que hace falta de una carta para enseñarla. */
export interface ScanCard {
  id: string;
  title: string;
  hobby: string;
  coverUrl?: string;
  detail?: string;
  /** Lo que la distingue de otras parecidas. */
  rarity?: string;
  cardType?: string;
  artist?: string;
  market?: { amountCents?: number; currency?: string };
}

/**
 * waiting/reading: en cola; added: en la colección; repeated: la misma que la anterior, sin añadir;
 * found: reconocida para un intercambio, sin entrar en la colección (ADR-227);
 * choose: hay varias posibles; unknown: no se ha reconocido; failed: la conexión o el servidor.
 */
export type ScanState =
  'waiting' | 'reading' | 'added' | 'found' | 'repeated' | 'choose' | 'unknown' | 'failed';

export type TradeSide = 'GIVEN' | 'RECEIVED';

export interface ScanEntry {
  id: string;
  hobby: string;
  section?: string;
  /** La hizo sola la cámara: si es la misma carta que la anterior, se pregunta antes de sumar otra. */
  auto: boolean;
  state: ScanState;
  card: ScanCard | null;
  alternatives: ScanCard[];
  language: string | null;
  condition?: CardCondition;
  sure: boolean;
  copies: number;
  /** Dada por buena en la ventana: ya no queda por revisar. */
  confirmed: boolean;
  error: string | null;
  /** En un intercambio, de qué lado está: no se toca la colección. */
  side?: TradeSide;
  /** En qué tanda del historial entra, y de qué sobre ha salido (ADR-357). */
  session?: ScanSessionRef;
}

export interface ScanOptions {
  hobby: string;
  section?: string;
  auto: boolean;
  /** Idioma de todas; null: se lee en cada carta. */
  language: string | null;
  condition?: CardCondition;
  side?: TradeSide;
}

/** Fotos sin reconocer a la vez: más no caben en la memoria de un móvil. */
export const MAX_WAITING = 6;
/** Textos pendientes de los que sacar el idioma; si se acumulan, los más viejos se quedan sin leer. */
const MAX_TEXTS = 14;
const MAX_SHOWN = 100;

/**
 * Cartas escaneadas una detrás de otra (ADR-215). La cámara deja aquí cada foto y sigue: se
 * reconocen en segundo plano, se añaden a la colección por revisar y luego se lee su idioma. Vive
 * fuera de la pantalla, así que salir de ella no pierde las que faltan.
 */
@Injectable({ providedIn: 'root' })
export class CardScans {
  private readonly api = inject(Api);
  private readonly mine = inject(MyItems);
  private readonly reader = inject(CardReader);
  private readonly sessions = inject(ScanSessions);

  /** Las de esta visita, la última la primera. */
  readonly entries = signal<ScanEntry[]>([]);
  readonly waiting = computed(
    () => this.entries().filter((e) => e.state === 'waiting' || e.state === 'reading').length,
  );
  readonly full = computed(() => this.waiting() >= MAX_WAITING);

  private readonly shots = new Map<string, Shot>();
  /** Las que la cámara ya había reconocido en directo (ADR-218). */
  private readonly given = new Map<string, ScanTextView>();
  /** Lo que se leyó en cada una, para reconocerla al revisar (ADR-361). */
  private readonly heard = new Map<string, string>();
  /** Con el idioma ya decidido: elegido para todas o cambiado a mano. */
  private readonly fixed = new Set<string>();
  /** Peticiones que se repiten tal cual si fallan: el servidor reconoce el id y no añade otra copia. */
  private readonly bodies = new Map<string, CardScanRequest>();
  private texts: { id: string; image: HTMLCanvasElement }[] = [];
  private working = false;
  private readingTexts = false;
  /** De la que se está leyendo el idioma. */
  private readingText: string | null = null;

  /** De las que se acaba de decir aquí cuál son: el aviso del servidor no trae nada nuevo. */
  private readonly told = new Set<string>();

  constructor() {
    const news = inject(NotificationService);
    effect(() => {
      const scan = news.scans();
      if (scan?.chosen && !this.told.delete(scan.chosen)) {
        untracked(() => void this.chosenElsewhere(scan.session, scan.chosen!));
      }
    });
    inject(NewVersion).waitFor(() => this.waiting() > 0);
    const auth = inject(AuthService);
    effect(() => {
      if (!auth.isAuthenticated()) untracked(() => this.forget());
    });
  }

  /** Qué carta es la de ese dibujo, sin guardar nada: lo que pregunta la cámara en directo. */
  see(place: { hobby: string; section?: string }, picture: string): Promise<ScanTextView> {
    return this.search(place, '', '', picture);
  }

  /**
   * Una foto nueva.
   * @param known lo que ya se sabe de ella
   * @returns su id; null si hay demasiadas esperando
   */
  push(shot: Shot, options: ScanOptions, known?: ScanTextView | null): string | null {
    if (this.full()) {
      discard(shot.photo);
      return null;
    }
    const entry = this.entry(options);
    this.shots.set(entry.id, shot);
    if (known) this.given.set(entry.id, known);
    if (options.language) this.fixed.add(entry.id);
    this.show(entry);
    void this.work();
    return entry.id;
  }

  /** Una buscada a mano, sin foto. */
  add(card: ScanCard, options: ScanOptions): Promise<boolean> {
    const entry = { ...this.entry(options), card, sure: true, state: 'reading' as const };
    this.fixed.add(entry.id);
    this.show(entry);
    return this.save(entry.id, card, [], true);
  }

  /** Otra copia de la misma. */
  async another(from: ScanEntry): Promise<void> {
    if (!from.card) return;
    if (from.state === 'repeated') {
      await this.save(from.id, from.card, from.alternatives, from.sure);
      return;
    }
    const entry = {
      ...this.entry({ ...from, auto: false }),
      card: from.card,
      sure: from.sure,
      state: 'reading' as const,
    };
    this.fixed.add(entry.id);
    this.show(entry);
    await this.save(entry.id, from.card, from.alternatives, from.sure);
  }

  /** Es esta: la persona ha elegido o corregido la carta. @returns false si no se ha podido */
  async choose(id: string, card: ScanCard): Promise<boolean> {
    const entry = this.find(id);
    if (!entry) return false;
    if (!this.bodies.has(id) || entry.state === 'failed') {
      const others = [entry.card, ...entry.alternatives].filter((c) => c !== null);
      return this.save(id, card, others, true);
    }
    return this.change(id, { itemId: card.id }, entry.card);
  }

  async setLanguage(id: string, language: string): Promise<boolean> {
    this.fixed.add(id);
    return this.change(id, { language });
  }

  async setCondition(id: string, condition: CardCondition): Promise<boolean> {
    const ok = await this.change(id, { condition });
    if (ok) this.patch(id, { condition });
    return ok;
  }

  /** En el ordenador han dicho cuál es (ADR-377): aquí se da por buena. */
  private async chosenElsewhere(session: string, id: string): Promise<void> {
    if (!this.find(id)) return;
    try {
      const { cards } = await this.api.invoke(getScanSession, { id: session });
      for (const { id: other, item } of cards) {
        const entry = this.find(other);
        // También las que se eligieron antes, si se perdió su aviso
        if (!item || !entry || entry.confirmed || (other !== id && entry.state !== 'choose'))
          continue;
        this.patch(other, { state: 'added', card: item, sure: true, error: null });
        if (item.id !== entry.card?.id) void this.mine.reload();
        this.confirm(other);
      }
    } catch {
      // Queda por revisar
    }
  }

  /** Está bien. Si aún se está leyendo su idioma, se da por revisada al terminar. */
  confirm(id: string): void {
    this.patch(id, { confirmed: true });
    void this.settle(id);
  }

  private async settle(id: string): Promise<void> {
    const entry = this.find(id);
    if (!entry?.confirmed || entry.state !== 'added' || !entry.card) return;
    if (this.readingText === id || this.texts.some((t) => t.id === id)) return;
    try {
      await this.api.invoke(reviewCardScans, { body: { ids: [id] } });
    } catch {
      // Sigue en la colección, por revisar
      return this.patch(id, { confirmed: false });
    }
    const item = entry.card.id;
    if (this.entries().some((e) => e.id !== id && e.card?.id === item && !e.confirmed)) return;
    // Con más copias puede quedar otra por revisar de otro día: lo dice el servidor
    if (this.mine.quantity(item) > 1) void this.mine.reload();
    else this.mine.setToReview(item, false);
  }

  /** Fuera: si había entrado en la colección, sale esa copia. */
  async remove(id: string): Promise<boolean> {
    const entry = this.find(id);
    if (!entry) return true;
    try {
      if (this.bodies.has(id)) await this.api.invoke(undoCardScan, { id });
    } catch (e) {
      this.patch(id, { error: problemKey(e) });
      return false;
    }
    if (entry.state === 'added' && entry.card) this.less(entry.card.id);
    this.release(id);
    this.entries.update((all) => all.filter((e) => e.id !== id));
    return true;
  }

  retry(id: string): void {
    const entry = this.find(id);
    if (!entry) return;
    const body = this.bodies.get(id);
    this.patch(id, { state: body ? 'reading' : 'waiting', error: null });
    if (body) void this.send(id, body);
    else void this.work();
  }

  // --- Reconocer ------------------------------------------------------------------------

  private async work(): Promise<void> {
    if (this.working) return;
    this.working = true;
    try {
      for (let next = this.next(); next; next = this.next()) await this.read(next);
    } finally {
      this.working = false;
    }
  }

  /** La que más lleva esperando. */
  private next(): ScanEntry | undefined {
    return this.entries()
      .filter((e) => e.state === 'waiting')
      .at(-1);
  }

  private async read(entry: ScanEntry): Promise<void> {
    const shot = this.shots.get(entry.id);
    if (!shot) return this.patch(entry.id, { state: 'unknown' });
    this.patch(entry.id, { state: 'reading' });
    let found: { view: ScanTextView; quad: number } | null;
    try {
      found = await this.recognise(entry, shot);
    } catch (e) {
      // La foto se queda para volver a intentarlo
      if (this.answered(entry.id)) return this.release(entry.id);
      const error = e instanceof HttpErrorResponse ? problemKey(e) : 'scan.ocrFailed';
      return this.patch(entry.id, { state: 'failed', error });
    }
    // La han quitado, o ya han dicho cuál es mientras se leía
    if (this.answered(entry.id)) {
      const now = this.find(entry.id);
      if (now && found && !now.confirmed && !this.fixed.has(entry.id)) {
        this.keepText(entry.id, shot, found.quad);
        void this.readTexts();
      }
      return this.release(entry.id);
    }
    const items = found?.view.items ?? [];
    if (!found || !items.length) {
      this.release(entry.id);
      return this.patch(entry.id, { state: 'unknown' });
    }
    if (!this.fixed.has(entry.id)) this.keepText(entry.id, shot, found.quad);
    this.release(entry.id);

    const { view } = found;
    const known = view.seen || view.nameFound ? view.exactItemId : undefined;
    const card = known ? items.find((i) => i.id === known) : view.sameArt ? items[0] : undefined;
    const others = items.filter((i) => i !== card);
    const before = this.previous(entry.id);
    if (card && entry.auto && before?.card?.id === card.id && before.side === entry.side) {
      return this.patch(entry.id, {
        state: 'repeated',
        card,
        alternatives: others,
        sure: !!known,
      });
    }
    await this.save(entry.id, card ?? null, others, !!known);
  }

  private answered(id: string): boolean {
    const entry = this.find(id);
    return !entry || entry.state === 'found' || this.bodies.has(id);
  }

  /**
   * Primero el dibujo, con cada sitio donde puede estar la carta; casi siempre basta con el primero.
   * El texto (lento) solo si lo llevan varias cartas, o si no se ha reconocido.
   */
  private async recognise(
    entry: ScanEntry,
    shot: Shot,
  ): Promise<{ view: ScanTextView; quad: number } | null> {
    let best: { view: ScanTextView; quad: number } | null = null;
    let picture: string | null = null;
    const given = this.given.get(entry.id);
    if (given) best = { view: given, quad: 0 };
    for (let quad = 0; !given && quad < shot.quads.length; quad++) {
      const drawn = this.reader.picture(shot, quad);
      if (!drawn) continue;
      const view = await this.search(entry, '', '', drawn);
      if (!best || view.exactItemId || view.sameArt) {
        best = { view, quad };
        picture = drawn;
      }
      if (view.exactItemId || view.sameArt) break;
    }
    if (best?.view.exactItemId) return best;
    const quad = best?.quad ?? 0;
    // Mientras se lee el texto ya se puede elegir entre las que más se parecen
    if (best?.view.items.length) this.patch(entry.id, { alternatives: best.view.items });
    picture ??= this.reader.picture(shot, quad);
    const read = await this.reader.texts(shot, quad, !best?.view.sameArt);
    if (!/[a-z]{3}/i.test(read.text) && !/\d{2}/.test(read.footer)) return best;
    const view = await this.search(entry, read.text, read.footer, picture);
    const heard = readSummary(read.text, view.reading);
    if (heard) this.heard.set(entry.id, heard);
    return view.items.length ? { view, quad } : best;
  }

  private search(
    entry: { hobby: string; section?: string },
    text: string,
    footer: string,
    picture: string | null,
  ): Promise<ScanTextView> {
    return this.api.invoke(findItemsByText, {
      body: {
        hobby: entry.hobby,
        section: entry.section,
        text,
        footer,
        ...(picture ? { picture } : {}),
      },
    });
  }

  // --- Guardar --------------------------------------------------------------------------

  private save(
    id: string,
    card: ScanCard | null,
    others: ScanCard[],
    sure: boolean,
  ): Promise<boolean> {
    const entry = this.find(id);
    if (!entry) return Promise.resolve(false);
    const alternatives = others.filter((c) => c.id !== card?.id).slice(0, 10);
    if (entry.side) {
      const state = card ? 'found' : 'choose';
      this.patch(id, { state, card, alternatives, sure, error: null });
      void this.readTexts();
      return Promise.resolve(true);
    }
    const body: CardScanRequest = {
      id,
      itemId: card?.id,
      alternatives: alternatives.map((c) => c.id),
      language: entry.language ?? undefined,
      condition: entry.condition,
      sure,
      session: entry.session,
      read: this.heard.get(id),
    };
    this.bodies.set(id, body);
    this.patch(id, { state: 'reading', card, alternatives, sure });
    return this.send(id, body);
  }

  private async send(id: string, body: CardScanRequest): Promise<boolean> {
    try {
      const saved = await this.api.invoke(addCardScan, { body });
      if (!this.find(id)) {
        // La quitaron mientras se enviaba
        await this.api.invoke(undoCardScan, { id }).catch(() => undefined);
        void this.mine.reload();
        return false;
      }
      this.saved(id, saved);
      void this.readTexts();
      return true;
    } catch (e) {
      this.patch(id, { state: 'failed', error: problemKey(e) });
      return false;
    }
  }

  private async change(
    id: string,
    change: { itemId?: string; language?: string; condition?: CardCondition },
    before: ScanCard | null = null,
  ): Promise<boolean> {
    if (this.find(id)?.side) {
      this.patch(id, { language: change.language });
      return true;
    }
    if (change.itemId) this.told.add(id);
    try {
      const [saved] = await this.api.invoke(changeCardScans, { body: { ids: [id], ...change } });
      if (!saved) return false;
      if (before && before.id !== saved.item?.id) {
        this.less(before.id);
      }
      // La quitaron mientras tanto
      if (this.find(id)) this.saved(id, saved);
      return true;
    } catch (e) {
      this.told.delete(id);
      this.patch(id, { error: problemKey(e) });
      return false;
    }
  }

  private saved(id: string, view: CardScanView): void {
    this.patch(id, {
      state: view.item ? 'added' : 'choose',
      card: view.item ?? null,
      alternatives: view.alternatives,
      language: view.language ?? null,
      sure: view.sure,
      copies: view.copies,
      error: null,
    });
    if (!view.item) return;
    this.mine.setQuantity(view.item.id, view.copies);
    this.mine.setToReview(view.item.id, true);
  }

  private less(itemId: string): void {
    const copies = this.mine.quantity(itemId) - 1;
    this.mine.setQuantity(itemId, copies);
    if (copies <= 0) this.mine.setToReview(itemId, false);
  }

  // --- Idioma ---------------------------------------------------------------------------

  private keepText(id: string, shot: Shot, quad: number): void {
    this.texts.push({ id, image: this.reader.rules(shot, quad) });
    while (this.texts.length > MAX_TEXTS) {
      const left = this.texts.shift()!;
      discard(left.image);
      void this.settle(left.id);
    }
  }

  /** Uno a uno y sin prisa: la carta ya está añadida. */
  private async readTexts(): Promise<void> {
    if (this.readingTexts) return;
    this.readingTexts = true;
    try {
      for (let next = this.texts.shift(); next; next = this.texts.shift()) {
        const { id, image } = next;
        this.readingText = id;
        // Primero, reconocer: el idioma no hace esperar a la carta siguiente
        while (this.waiting()) await new Promise((r) => setTimeout(r, 100));
        try {
          const state = this.find(id)?.state;
          if (this.fixed.has(id) || !state || state === 'unknown') continue;
          const language = await this.reader.language(image);
          const entry = this.find(id);
          if (!language || !entry || this.fixed.has(id) || entry.language === language) continue;
          if (entry.state === 'added' || entry.state === 'choose') {
            await this.change(id, { language });
          } else {
            this.patch(id, { language });
          }
        } catch {
          // Sin idioma: se pone al revisarla
        } finally {
          discard(image);
          this.readingText = null;
          void this.settle(id);
        }
      }
    } finally {
      this.readingTexts = false;
    }
  }

  // --- Lista ----------------------------------------------------------------------------

  private entry(o: ScanOptions): ScanEntry {
    return {
      id: uuid(),
      hobby: o.hobby,
      section: o.section,
      auto: o.auto,
      state: 'waiting',
      card: null,
      alternatives: [],
      language: o.language,
      condition: o.condition,
      side: o.side,
      session: o.side ? undefined : this.sessions.take(o),
      sure: false,
      copies: 0,
      confirmed: false,
      error: null,
    };
  }

  private show(entry: ScanEntry): void {
    this.entries.update((all) => [entry, ...all].slice(0, MAX_SHOWN));
  }

  private find(id: string): ScanEntry | undefined {
    return this.entries().find((e) => e.id === id);
  }

  /** La de justo antes, sin contar las que no se reconocieron. */
  private previous(id: string): ScanEntry | undefined {
    const all = this.entries();
    return all.slice(all.findIndex((e) => e.id === id) + 1).find((e) => e.card);
  }

  private patch(id: string, change: Partial<ScanEntry>): void {
    this.entries.update((all) => all.map((e) => (e.id === id ? { ...e, ...change } : e)));
  }

  /** La foto se borra en cuanto deja de hacer falta. */
  private release(id: string): void {
    discard(this.shots.get(id)?.photo);
    this.shots.delete(id);
    this.given.delete(id);
  }

  private forget(): void {
    for (const id of [...this.shots.keys()]) this.release(id);
    this.texts.splice(0).forEach((t) => discard(t.image));
    this.bodies.clear();
    this.heard.clear();
    this.fixed.clear();
    this.told.clear();
    this.entries.set([]);
  }
}

/** Lo leído, en una línea: el renglón que parece el nombre y lo entendido del pie. */
export function readSummary(text: string, r: ScanTextView['reading']): string {
  const name = text
    .split('\n')
    .map((l) =>
      l
        .replace(/[^\p{L}\p{N}' .-]/gu, ' ')
        .replace(/\s+/g, ' ')
        .trim(),
    )
    // Un renglón de ruido son letras sueltas
    .filter((l) => /\p{L}{4}/u.test(l))
    .sort((a, b) => b.length - a.length)[0];
  const number = r.number && r.number + (r.total ? '/' + r.total : '');
  return [name?.slice(0, 60), r.setCode, number, r.year].filter(Boolean).join(' · ').slice(0, 120);
}
