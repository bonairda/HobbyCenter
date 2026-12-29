import { DatePipe } from '@angular/common';
import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { deleteScanSession } from '../../api/fn/scan-sessions-controller/delete-scan-session';
import { editScanSession } from '../../api/fn/scan-sessions-controller/edit-scan-session';
import { getScanSession } from '../../api/fn/scan-sessions-controller/get-scan-session';
import { getPublicSettings } from '../../api/fn/public-config-controller/get-public-settings';
import { listScanSessions } from '../../api/fn/scan-sessions-controller/list-scan-sessions';
import { ScanSessionCardView } from '../../api/models/scan-session-card-view';
import { ScanSessionDetail } from '../../api/models/scan-session-detail';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { NotificationService } from '../../core/notifications/notification.service';
import { BackLink } from '../../shared/back-link';
import { Dialogs } from '../../shared/dialogs';
import { Loading } from '../../shared/loading';
import { money } from '../../shared/money';
import { MoneyDelta } from '../../shared/money-delta';
import { CameraMirror, CameraPicture } from '../../shared/scan/camera-mirror';
import { CameraView } from '../../shared/scan/camera-view';
import { ScanSessions } from '../../shared/scan/scan-sessions';
import { SmallImage } from '../../shared/small-image';

/** Sin cartas nuevas en este tiempo, ya no se está escaneando. */
const LIVE_MS = 3 * 60_000;

/**
 * Una tanda del escáner (ADR-357): qué salió en cada sobre y lo que valía y vale. Se pone al día sola
 * mientras se escanea con otro dispositivo; con «live» sigue a la que se esté haciendo ahora (ADR-358).
 */
@Component({
  selector: 'hc-scan-session',
  imports: [
    BackLink,
    CameraView,
    DatePipe,
    Loading,
    MatButtonModule,
    MatIconModule,
    MoneyDelta,
    RouterLink,
    SmallImage,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <a class="back" [hcBack]="['/h', hobby(), 'scan', 'history']">
        <mat-icon>arrow_back</mat-icon>{{ t('scan.history.title') }}
      </a>
      @if (detail(); as d) {
        <div class="head">
          <h1 class="page-title">
            {{
              d.session.name || t(d.session.opening ? 'scan.history.packs' : 'scan.history.loose')
            }}
          </h1>
          @if (live()) {
            <span class="now"><i></i>{{ t('scan.live.now') }}</span>
          }
        </div>
        <p class="muted">
          {{ d.session.startedAt | date: 'd MMM y, HH:mm' : undefined : lang() }}
        </p>
        <div class="now-seen" [class.with-camera]="image() || lost()">
          @if (image() || lost()) {
            <hc-camera-view [view]="image()" />
          }
          @if (live() && last(); as c) {
            <section class="last" aria-live="polite">
              @if (c.item; as i) {
                @if (i.coverUrl) {
                  @for (one of [c]; track one.id) {
                    <img [src]="i.coverUrl" alt="" animate.enter="hc-swap-in" />
                  }
                }
                <div>
                  <strong>{{ i.title }}</strong>
                  <span>{{ i.detail }}</span>
                  @if (c.nowCents; as cents) {
                    <b>{{ euros(cents) }}</b>
                  }
                </div>
              } @else {
                <strong>{{ t('scan.history.unknown') }}</strong>
              }
            </section>
          }
        </div>
        <dl>
          @if (d.session.opening) {
            <div>
              <dt>{{ t('scan.history.packCount') }}</dt>
              <dd>{{ d.session.packs }}</dd>
            </div>
          }
          <div>
            <dt>{{ t('scan.history.cardCount') }}</dt>
            <dd>{{ d.session.cards }}</dd>
          </div>
          <div>
            <dt>{{ t('scan.history.then') }}</dt>
            <dd>{{ euros(d.session.valueCents) }}</dd>
          </div>
          <div>
            <dt>{{ t('scan.history.today') }}</dt>
            <dd>{{ euros(today()) }}</dd>
          </div>
          @if (d.session.costCents; as cost) {
            <div>
              <dt>{{ t('scan.history.cost') }}</dt>
              <dd>
                {{ euros(cost) }}
                @if (today()) {
                  <hc-money-delta gain [before]="cost" [now]="today()" currency="EUR" />
                }
              </dd>
            </div>
          }
        </dl>
        <div class="acts">
          @if (d.session.opening) {
            <button mat-stroked-button (click)="cost(d)">
              <mat-icon>euro</mat-icon>{{ t('scan.history.setCost') }}
            </button>
          }
          <button mat-stroked-button (click)="rename(d)">
            <mat-icon>edit</mat-icon>{{ t('scan.history.rename') }}
          </button>
          <button mat-stroked-button (click)="remove(d)">
            <mat-icon>delete</mat-icon>{{ t('common.delete') }}
          </button>
        </div>
        @if (error(); as e) {
          <p class="notice error" role="alert">{{ t(e) }}</p>
        }

        @for (p of packs(); track p.n) {
          @if (d.session.opening) {
            <h2>
              {{ t('scan.packs.pack', { n: p.n }) }}
              <small
                >{{ t('scan.packs.cards', { count: p.cards.length }) }} ·
                {{ euros(p.value) }}</small
              >
            </h2>
          }
          <ul>
            @for (c of p.cards; track c.id) {
              <li animate.enter="hc-swap-in" [class.best]="c.id === best()">
                @if (c.item; as i) {
                  <a [routerLink]="['/h', i.hobby, 'items', i.id]">
                    @if (i.coverUrl) {
                      <img [src]="i.coverUrl | smallImage" alt="" loading="lazy" />
                    } @else {
                      <span class="nocover"><mat-icon>style</mat-icon></span>
                    }
                    <span class="name">{{ i.title }}</span>
                    <small>{{ i.detail }}</small>
                    @if (c.nowCents; as cents) {
                      <b>{{ euros(cents) }}</b>
                    }
                  </a>
                } @else {
                  <a [routerLink]="['/h', hobby(), 'scan', 'review']">
                    <span class="nocover"><mat-icon>help</mat-icon></span>
                    <span class="name">{{ t('scan.history.unknown') }}</span>
                  </a>
                }
              </li>
            }
          </ul>
        }
      } @else if (error(); as e) {
        <p class="notice error" role="alert">
          {{ t(e) }}
          <button mat-button (click)="reload()">{{ t('common.retry') }}</button>
        </p>
      } @else if (waiting()) {
        <div class="wait">
          <h1 class="page-title">{{ t('scan.live.withPhone') }}</h1>
          @if (image() || lost()) {
            <hc-camera-view [view]="image()" />
          } @else if (qr(); as svg) {
            <div
              class="qr"
              role="img"
              [attr.aria-label]="t('scan.live.qr')"
              [innerHTML]="svg"
            ></div>
          }
          @if (!image() && !lost()) {
            <p>{{ t(qr() ? 'scan.live.waitQr' : 'scan.live.wait') }}</p>
          }
          <hc-loading small />
        </div>
      } @else {
        <hc-loading />
      }
    </ng-container>
  `,
  styles: `
    .muted {
      margin: 0 0 12px;
      color: var(--mat-sys-on-surface-variant);
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 12px;
    }
    .now {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 2px 10px;
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
      font: var(--mat-sys-label-medium);
      i {
        width: 8px;
        height: 8px;
        border-radius: 50%;
        background: currentColor;
      }
    }
    dl {
      display: flex;
      flex-wrap: wrap;
      gap: 12px 28px;
      margin: 0 0 12px;
      dt {
        color: var(--mat-sys-on-surface-variant);
        font: var(--mat-sys-label-medium);
      }
      dd {
        margin: 0;
        font: var(--mat-sys-title-large);
      }
    }
    .acts {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-bottom: 16px;
    }
    .last {
      display: flex;
      align-items: center;
      gap: 20px;
      padding: 16px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      background: var(--mat-sys-surface-container-low);
      img {
        flex: none;
        width: min(40%, 230px);
        aspect-ratio: 63 / 88;
        object-fit: contain;
      }
      div {
        display: flex;
        flex-direction: column;
        gap: 4px;
        min-width: 0;
        overflow-wrap: anywhere;
      }
      strong {
        font: var(--mat-sys-headline-small);
      }
      b {
        font: var(--mat-sys-title-large);
      }
    }
    /* El vídeo no tiene medida propia: se la da esto */
    hc-camera-view {
      width: 300px;
      max-width: 100%;
    }
    .now-seen:not(:empty) {
      margin-bottom: 16px;
    }
    .now-seen {
      display: grid;
      gap: 16px;
      @media (min-width: 768px) {
        &.with-camera {
          grid-template-columns: auto minmax(0, 1fr);
        }
      }
    }
    h2 {
      margin: 20px 0 8px;
      font: var(--mat-sys-title-medium);
      small {
        margin-left: 8px;
      }
    }
    small {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    ul {
      list-style: none;
      margin: 12px 0 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(104px, 1fr));
      gap: 12px;
    }
    li a {
      display: flex;
      flex-direction: column;
      gap: 2px;
      color: inherit;
      text-decoration: none;
    }
    li img,
    .nocover {
      width: 100%;
      aspect-ratio: 63 / 88;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
    }
    .best img {
      outline: 3px solid var(--hc-spark);
      outline-offset: 2px;
    }
    .nocover {
      display: grid;
      place-items: center;
      background: var(--mat-sys-surface-container);
    }
    .name {
      overflow-wrap: anywhere;
      font: var(--mat-sys-label-large);
    }
    .wait {
      display: grid;
      justify-items: center;
      gap: 8px;
      padding: 16px;
      text-align: center;
    }
    .qr {
      padding: 8px;
      border-radius: var(--hc-radius);
      background: #fff;
      line-height: 0;
    }
  `,
})
export class ScanSession {
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly notifications = inject(NotificationService);
  private readonly dialogs = inject(Dialogs);
  private readonly here = inject(ScanSessions);
  private readonly mirror = inject(CameraMirror);
  private readonly i18n = inject(TranslocoService);
  private readonly router = inject(Router);
  private readonly sanitizer = inject(DomSanitizer);
  protected readonly lang = inject(LanguageService).current;

  readonly hobby = input.required<string>();
  /** Su id o «live». */
  readonly id = input.required<string>();

  protected readonly detail = signal<ScanSessionDetail | null>(null);
  protected readonly waiting = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly qr = signal<SafeHtml | null>(null);
  /** Lo que ve ahora la cámara del móvil (ADR-359). */
  protected readonly image = signal<CameraPicture | null>(null);
  private readonly had = signal(false);
  private readonly now = signal(Date.now());
  /** La que se está viendo, también cuando se sigue la de ahora. */
  private shown: string | null = null;
  private asked = 0;

  /** Se está haciendo ahora, con otro dispositivo. */
  protected readonly live = computed(() => {
    const d = this.detail();
    return (
      !!d && !this.here.isHere(d.session.id) && this.now() - Date.parse(d.session.lastAt) < LIVE_MS
    );
  });
  /** Se estaba viendo la cámara y se ha parado (ADR-365). */
  protected readonly lost = computed(
    () => this.had() && !this.image() && (this.id() === 'live' || this.live()),
  );
  protected readonly today = computed(
    () => this.detail()?.cards.reduce((sum, c) => sum + (c.nowCents ?? 0), 0) ?? 0,
  );
  protected readonly last = computed(() =>
    this.detail()?.cards.reduce<ScanSessionCardView | null>(
      (a, b) => (!a || b.createdAt >= a.createdAt ? b : a),
      null,
    ),
  );
  protected readonly best = computed(() => {
    const cards = this.detail()?.cards ?? [];
    const top = cards.reduce<ScanSessionCardView | null>(
      (a, b) => ((b.nowCents ?? 0) > (a?.nowCents ?? 0) ? b : a),
      null,
    );
    return cards.length > 1 ? top?.id : undefined;
  });
  /** El último sobre y la última carta, primero. */
  protected readonly packs = computed(() => {
    const by = new Map<number, ScanSessionCardView[]>();
    for (const c of this.detail()?.cards ?? []) by.set(c.pack, [c, ...(by.get(c.pack) ?? [])]);
    return [...by]
      .sort(([a], [b]) => b - a)
      .map(([n, cards]) => ({
        n,
        cards,
        value: cards.reduce((sum, c) => sum + (c.nowCents ?? 0), 0),
      }));
  });

  constructor() {
    let soon: ReturnType<typeof setTimeout> | undefined;
    const clock = setInterval(() => this.now.set(Date.now()), 30_000);
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(soon);
      clearInterval(clock);
      this.asked++;
    });
    effect(() => {
      this.id();
      this.hobby();
      untracked(() => {
        this.shown = null;
        this.had.set(false);
        this.detail.set(null);
        void this.reload();
      });
    });
    // Mientras se escanea con el móvil, o esperando a que empiece
    const watching = computed(() => this.id() === 'live' || this.live() || !!this.image());
    effect((stop) => {
      if (!watching()) return;
      const where =
        this.id() === 'live'
          ? {
              hobby: this.hobby(),
              section: untracked(() => this.sections.current(this.hobby())?.code ?? null),
            }
          : undefined;
      stop(
        this.mirror.watch((view) => {
          if (view) this.had.set(true);
          this.image.set(view);
        }, where),
      );
    });
    const first = this.notifications.scans();
    effect(() => {
      const scan = this.notifications.scans();
      if (!scan || scan === first) return;
      untracked(() => {
        if (this.id() === 'live') {
          const section = this.sections.current(this.hobby())?.code ?? null;
          if (scan.hobby !== this.hobby() || scan.section !== section) return;
          if (scan.added) this.shown = scan.session;
        }
        if (scan.session !== (this.shown ?? this.id())) return;
        // Varias cartas seguidas, una sola petición
        clearTimeout(soon);
        soon = setTimeout(() => void this.reload(), 250);
      });
    });
    effect(() => {
      if (this.notifications.reconnected()) untracked(() => void this.reload());
    });
  }

  protected euros(cents: number): string {
    return money(cents, 'EUR', this.lang());
  }

  protected async reload(): Promise<void> {
    const mine = ++this.asked;
    try {
      const id = this.shown ?? (this.id() === 'live' ? await this.current() : this.id());
      if (mine !== this.asked) return;
      if (!id) {
        this.waiting.set(true);
        void this.drawQr();
        return;
      }
      const got = await this.api.invoke(getScanSession, { id });
      if (mine !== this.asked) return;
      this.shown = id;
      this.now.set(Date.now());
      this.error.set(null);
      this.detail.set(got);
    } catch (e) {
      if (mine === this.asked) this.error.set(problemKey(e));
    }
  }

  /** La que se está haciendo ahora mismo, si hay alguna. */
  private async current(): Promise<string | null> {
    const hobby = this.hobby();
    const [last] = (
      await this.api.invoke(listScanSessions, {
        hobby,
        section: this.sections.current(hobby)?.code,
      })
    ).content;
    return last && Date.now() - Date.parse(last.lastAt) < LIVE_MS ? last.id : null;
  }

  /** Para abrir el escáner en el móvil. En la propia máquina la dirección no le sirve al móvil. */
  private async drawQr(): Promise<void> {
    const local = (url: string) =>
      ['localhost', '127.0.0.1', '[::1]'].includes(new URL(url).hostname);
    // Entrando por localhost, la dirección que sí le sirve al móvil la sabe el servidor
    const web = local(location.origin)
      ? (await this.api.invoke(getPublicSettings).catch(() => null))?.webUrl
      : location.origin;
    if (!web || local(web)) return;
    const hobby = this.hobby();
    const section = this.sections.current(hobby)?.code;
    const to = `/h/${hobby}/scan${section ? '?section=' + encodeURIComponent(section) : ''}`;
    const url = new URL('/open?to=' + encodeURIComponent(to), web).href;
    const qrcode = (await import('qrcode-generator')).default;
    const qr = qrcode(0, 'M');
    qr.addData(url);
    qr.make();
    // SVG generado por la librería a partir de esa dirección
    this.qr.set(
      this.sanitizer.bypassSecurityTrustHtml(qr.createSvgTag({ cellSize: 5, margin: 2 })),
    );
  }

  protected async rename(d: ScanSessionDetail): Promise<void> {
    const name = await this.dialogs.prompt({
      label: this.i18n.translate('scan.history.name'),
      value: d.session.name ?? '',
      maxLength: 120,
      optional: true,
    });
    if (name !== null) await this.save(d, { name });
  }

  protected async cost(d: ScanSessionDetail): Promise<void> {
    const { costCents } = d.session;
    const text = await this.dialogs.prompt({
      label: this.i18n.translate('scan.history.cost'),
      value: costCents === undefined ? '' : String(costCents / 100),
      type: 'number',
      optional: true,
      suffix: '€',
    });
    if (text === null) return;
    const euros = Number(text.replace(',', '.'));
    if (text && (!Number.isFinite(euros) || euros < 0)) return;
    await this.save(d, { costCents: text ? Math.round(euros * 100) : undefined });
  }

  private async save(
    d: ScanSessionDetail,
    change: { name?: string; costCents?: number },
  ): Promise<void> {
    const { id, name, costCents } = d.session;
    try {
      const session = await this.api.invoke(editScanSession, {
        id,
        body: { name, costCents, ...change },
      });
      this.detail.update((now) => now && { ...now, session });
      this.error.set(null);
    } catch (e) {
      this.error.set(problemKey(e));
    }
  }

  protected async remove(d: ScanSessionDetail): Promise<void> {
    const sure = await this.dialogs.confirm(this.i18n.translate('scan.history.deleteConfirm'), {
      confirmKey: 'common.delete',
      danger: true,
    });
    if (!sure) return;
    try {
      await this.api.invoke(deleteScanSession, { id: d.session.id });
      await this.router.navigate(['/h', this.hobby(), 'scan', 'history']);
    } catch (e) {
      this.error.set(problemKey(e));
    }
  }
}
