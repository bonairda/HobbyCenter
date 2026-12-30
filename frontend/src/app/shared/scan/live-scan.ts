import { DestroyRef, effect, inject, Injectable, signal, untracked } from '@angular/core';
import { Api } from '../../api/api';
import { getScanSession } from '../../api/fn/scan-sessions-controller/get-scan-session';
import { listScanSessions } from '../../api/fn/scan-sessions-controller/list-scan-sessions';
import { ScanSessionDetail } from '../../api/models/scan-session-detail';
import { NotificationService } from '../../core/notifications/notification.service';
import { ScanPlace } from './scan-sessions';

/** Sin cartas nuevas en este tiempo, ya no se está escaneando. */
export const LIVE_MS = 3 * 60_000;

/** La tanda que se está haciendo ahora mismo en ese sitio, si hay alguna. */
export async function currentScan(api: Api, { hobby, section }: ScanPlace): Promise<string | null> {
  const [last] = (await api.invoke(listScanSessions, { hobby, section })).content;
  return last && Date.now() - Date.parse(last.lastAt) < LIVE_MS ? last.id : null;
}

/** Las cartas que va leyendo otro dispositivo, al día una a una (ADR-374). */
@Injectable()
export class LiveScan {
  private readonly api = inject(Api);
  private readonly notifications = inject(NotificationService);
  /** De dónde; null, no se mira. */
  readonly place = signal<ScanPlace | null>(null, {
    equal: (a, b) => a?.hobby === b?.hobby && a?.section === b?.section,
  });
  readonly detail = signal<ScanSessionDetail | null>(null);
  private id: string | null = null;
  private asked = 0;
  private soon: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.soon);
      this.asked++;
    });
    effect(() => {
      this.place();
      untracked(() => {
        this.id = null;
        this.detail.set(null);
        void this.load();
      });
    });
    let before = this.notifications.scans();
    effect(() => {
      const scan = this.notifications.scans();
      if (!scan || scan === before) return;
      before = scan;
      const place = untracked(this.place);
      if (scan.hobby !== place?.hobby || (scan.section ?? null) !== (place.section ?? null)) return;
      if (scan.added) this.id = scan.session;
      if (scan.session !== this.id) return;
      // Varias cartas seguidas, una sola petición
      clearTimeout(this.soon);
      this.soon = setTimeout(() => void this.load(), 250);
    });
    effect(() => {
      if (this.notifications.reconnected()) untracked(() => void this.load());
    });
  }

  private async load(): Promise<void> {
    const mine = ++this.asked;
    const place = this.place();
    if (!place) return;
    try {
      const id = this.id ?? (await currentScan(this.api, place));
      if (!id || mine !== this.asked) return;
      const got = await this.api.invoke(getScanSession, { id });
      if (mine !== this.asked) return;
      this.id = id;
      this.detail.set(got);
    } catch {
      // La cámara se sigue viendo; se vuelve a pedir con la siguiente carta
    }
  }
}
