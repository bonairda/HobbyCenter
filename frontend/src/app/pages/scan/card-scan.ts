import { SmallImage } from '../../shared/small-image';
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
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { countCardScans } from '../../api/fn/card-scans-controller/count-card-scans';
import { listScanSessions } from '../../api/fn/scan-sessions-controller/list-scan-sessions';
import { ScanSessionView } from '../../api/models/scan-session-view';
import { NotificationService } from '../../core/notifications/notification.service';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';
import { NativePhoto } from '../../shared/native-photo';
import { loadImage } from '../../shared/scan/barcode';
import { CameraMirror } from '../../shared/scan/camera-mirror';
import { CardCamera, TakeCard } from '../../shared/scan/card-camera';
import {
  CardCondition,
  CardScans,
  MAX_WAITING,
  ScanCard,
  ScanEntry,
} from '../../shared/scan/card-scans.service';
import { ScanLink } from '../../shared/scan/scan-link';
import { DESK, LENS } from '../../shared/scan/lens';
import { LiveCards } from '../../shared/scan/live-cards';
import { PhoneCamera } from '../../shared/scan/phone-camera';
import { photoShot } from '../../shared/scan/card-shot';
import { ScanSessions } from '../../shared/scan/scan-sessions';
import { money } from '../../shared/money';
import { CardConfirm, CardConfirmData } from './card-confirm';
import { CardChoice } from '../../shared/scan/card-choice';
import { openCardSearch } from '../../shared/scan/card-result';
import { Loading } from '../../shared/loading';

export const CARD_CONDITIONS = ['MINT', 'NEAR_MINT', 'GOOD', 'PLAYED', 'POOR'] as const;
const STORED = 'hc.scan.cards';

interface Choices {
  auto: boolean;
  /** Cada carta detectada se confirma en una ventana antes de seguir (ADR-216). */
  confirm: boolean;
  language: string | null;
  condition: CardCondition | null;
}

/**
 * Escanear cartas, una detrás de otra (ADR-213 a 218). El vídeo guía (dibuja el contorno de la carta,
 * verde cuando se ve bien) y va reconociendo el dibujo mientras la carta está delante. La foto se hace con el botón o, si se quiere, sola. No hay que
 * esperar: la carta se reconoce en segundo plano, entra en la colección por revisar y sale debajo. Con «Confirmar
 * cada carta», además se enseña en medio de la pantalla para darla por buena (ADR-216). Abriendo sobres lee sin
 * parar y sin preguntar (ADR-357).
 */
@Component({
  selector: 'hc-card-scan',
  imports: [
    SmallImage,
    CardCamera,
    CardChoice,
    LiveCards,
    PhoneCamera,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatMenuModule,
    Loading,
    MatSelectModule,
    MatSlideToggleModule,
    NativePhoto,
    TranslocoDirective,
  ],
  template: `
    <ng-container *transloco="let t">
      <nav class="links">
        <a mat-button [routerLink]="['/h', hobby(), 'scan', 'history']">
          <mat-icon>history</mat-icon>{{ t('scan.history.title') }}
        </a>
        <a mat-button class="phone" [routerLink]="['/h', hobby(), 'scan', 'history', 'live']">
          <mat-icon>smartphone</mat-icon>{{ t('scan.live.withPhone') }}
        </a>
        <a mat-button [routerLink]="['/h', hobby(), 'fair']">
          <mat-icon>handshake</mat-icon>{{ t('fair.title') }}
        </a>
      </nav>
      <div class="desk">
        <section class="eye">
          <div class="choices">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('cardLanguage.label') }}</mat-label>
              <mat-select
                [value]="language() ?? ''"
                (selectionChange)="language.set($event.value || null); keep()"
              >
                <mat-option value="">{{ t('scan.cards.anyLanguage') }}</mat-option>
                @for (l of languages(); track l.code) {
                  <mat-option [value]="l.code">{{ l.name }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('itemActions.condition') }}</mat-label>
              <mat-select
                [value]="condition()"
                (selectionChange)="condition.set($event.value); keep()"
              >
                <mat-option [value]="null">—</mat-option>
                @for (c of conditions; track c) {
                  <mat-option [value]="c">{{ t('itemActions.conditions.' + c) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>

          <hc-phone-camera
            #phone
            invite
            [hobby]="hobby()"
            [section]="section() ?? null"
            [on]="!camera.on()"
          />

          <!-- En un móvil, con la cámara abierta, solo se ve esto (styles/mobile, ADR-217) -->
          <div class="hc-scan-stage" [class.full]="camera.full()">
            <hc-card-camera
              #camera
              [hobby]="hobby()"
              [section]="section()"
              [auto]="auto() || !!opening()"
              [paused]="!!asking()"
              [confirm]="confirm() && !opening()"
              [take]="push"
            >
              @if (entries()[0]; as last) {
                <div class="last" [class.ok]="last.state === 'added'">
                  <button type="button" [disabled]="!canAsk(last)" (click)="ask(last)">
                    @if (last.state === 'waiting' || last.state === 'reading') {
                      <hc-loading small />
                    } @else {
                      <mat-icon>{{ icon(last) }}</mat-icon>
                    }
                    <span>{{
                      last.card?.title ??
                        t(
                          last.state === 'choose' && mirror.watched()
                            ? 'scan.cards.onComputer'
                            : 'scan.cards.state.' + last.state
                        )
                    }}</span>
                    @if (last.copies > 1) {
                      <b>×{{ last.copies }}</b>
                    } @else if (last.card?.detail; as d) {
                      <small>{{ d }}</small>
                    }
                  </button>
                  @if (last.state === 'added' || last.state === 'repeated') {
                    <button
                      type="button"
                      class="more"
                      (click)="scans.another(last)"
                      [attr.aria-label]="t('scan.cards.another', { title: last.card?.title })"
                    >
                      +1
                    </button>
                  }
                </div>
              }
            </hc-card-camera>

            @if (opening(); as o) {
              <div class="opening">
                <p aria-live="polite">
                  <strong>{{ t('scan.packs.pack', { n: o.pack }) }}</strong>
                  @if (openingTotal(); as total) {
                    <span
                      >{{ t('scan.packs.cards', { count: total.cards }) }} · {{ total.value }}</span
                    >
                  }
                </p>
                <button mat-flat-button (click)="sessions.nextPack()" [disabled]="!o.inPack">
                  {{ t('scan.packs.next') }}
                </button>
                <button mat-stroked-button (click)="finish()">{{ t('scan.packs.finish') }}</button>
              </div>
            }

            <div [class]="camera.on() ? 'save-bar' : phone.seen() ? 'buttons' : 'idle lens'">
              @if (camera.on()) {
                <button mat-icon-button (click)="camera.stop()" [attr.aria-label]="t('scan.stop')">
                  <mat-icon>videocam_off</mat-icon>
                </button>
                <button
                  mat-flat-button
                  class="shoot"
                  (click)="camera.shoot()"
                  [disabled]="scans.full()"
                >
                  <mat-icon>photo_camera</mat-icon>{{ t('scan.cards.shoot') }}
                </button>
                <button
                  mat-icon-button
                  (click)="photos.click()"
                  [attr.aria-label]="t('scan.cards.photos')"
                >
                  <mat-icon>photo_library</mat-icon>
                </button>
              } @else {
                @if (phone.seen()) {
                  <button mat-stroked-button (click)="camera.start()">
                    <mat-icon>photo_camera</mat-icon>{{ t('scan.start') }}
                  </button>
                } @else {
                  <mat-icon aria-hidden="true">center_focus_weak</mat-icon>
                  <button mat-flat-button (click)="camera.start()">
                    <mat-icon>photo_camera</mat-icon>{{ t('scan.start') }}
                  </button>
                }
                <button mat-stroked-button (click)="photos.click()">
                  <mat-icon>photo_library</mat-icon>{{ t('scan.cards.photos') }}
                </button>
                <button mat-button (click)="byHand(null)">
                  <mat-icon>search</mat-icon>{{ t('scan.popup.byHand') }}
                </button>
              }
              <input
                #photos
                type="file"
                hidden
                multiple
                hcNativePhoto
                accept="image/*"
                (change)="fromPhotos($event)"
              />
            </div>
            <div class="modes" [hidden]="!!opening() || phone.seen()">
              <button mat-stroked-button (click)="openPacks(); camera.on() || camera.start()">
                <mat-icon>inventory_2</mat-icon>{{ t('scan.packs.open') }}
              </button>
              @if (camera.on()) {
                <mat-slide-toggle [checked]="auto()" (change)="auto.set($event.checked); keep()">{{
                  t('scan.cards.auto')
                }}</mat-slide-toggle>
              }
              <mat-slide-toggle
                [checked]="confirm()"
                (change)="confirm.set($event.checked); keep()"
                >{{ t('scan.confirm.each') }}</mat-slide-toggle
              >
              @if (touch) {
                <mat-slide-toggle [checked]="!!link.on()" (change)="link.set($event.checked)">{{
                  t('scan.link.toggle')
                }}</mat-slide-toggle>
              }
            </div>
            @if (pendingPhotos(); as n) {
              <p class="muted" role="status">{{ t('scan.cards.photosLeft', { count: n }) }}</p>
            }
          </div>
        </section>
        <section class="out">
          @if (phone.detail(); as d) {
            @if (!phone.full()) {
              <hc-card-choice [hobby]="hobby()" [scan]="d" [all]="phone.all()" />
            }
            <hc-live-cards [hobby]="hobby()" [detail]="d" />
          } @else if (!toReview() && !entries().length) {
            <p class="none"><mat-icon>style</mat-icon>{{ t('scan.live.empty') }}</p>
          }
          @if (toReview() || entries().length) {
            <div class="head">
              @if (entries().length) {
                <h2 aria-live="polite">{{ t('scan.cards.added', { count: added() }) }}</h2>
              }
              @if (toReview(); as n) {
                <a mat-stroked-button [routerLink]="['/h', hobby(), 'scan', 'review']">
                  <mat-icon>fact_check</mat-icon>{{ t('scan.cards.review', { count: n }) }}
                </a>
              }
            </div>
          }
          <ul class="tray" [attr.aria-label]="t('scan.cards.tray')">
            @for (e of entries(); track e.id) {
              <li animate.enter="hc-unfold" animate.leave="hc-leave-row" [class]="e.state">
                @if (e.card?.coverUrl; as url) {
                  <img [src]="url" alt="" />
                } @else {
                  <span class="nocover">
                    @if (e.state === 'waiting' || e.state === 'reading') {
                      <hc-loading small />
                    } @else {
                      <mat-icon>{{ icon(e) }}</mat-icon>
                    }
                  </span>
                }
                <div class="info">
                  @if (e.card; as c) {
                    <a [routerLink]="['/h', c.hobby, 'items', c.id]">{{ c.title }}</a>
                    <small>{{ c.detail }}</small>
                  }
                  @if (e.state !== 'added') {
                    <span class="what">{{ t(e.error ?? 'scan.cards.state.' + e.state) }}</span>
                  } @else {
                    <span class="what">
                      <button
                        type="button"
                        class="tagged"
                        [matMenuTriggerFor]="tongues"
                        [disabled]="e.confirmed"
                      >
                        <mat-icon inline>translate</mat-icon
                        >{{ e.language ? languageName(e.language) : t('scan.cards.noLanguage') }}
                      </button>
                      <mat-menu #tongues="matMenu">
                        @for (l of languages(); track l.code) {
                          <button mat-menu-item (click)="scans.setLanguage(e.id, l.code)">
                            {{ l.name }}
                          </button>
                        }
                      </mat-menu>
                      @if (e.copies > 1) {
                        <span>{{ t('scan.cards.copies', { count: e.copies }) }}</span>
                      }
                      @if (e.confirmed) {
                        <span>{{ t('scan.confirm.done') }}</span>
                      } @else if (!e.sure) {
                        <span class="doubt">{{ t('scan.cards.reprint') }}</span>
                      }
                      @if (e.error; as error) {
                        <span class="doubt">{{ t(error) }}</span>
                      }
                    </span>
                  }
                  @if (e.state === 'choose') {
                    <div class="options">
                      @for (c of e.alternatives.slice(0, 6); track c.id) {
                        <button
                          type="button"
                          (click)="scans.choose(e.id, c)"
                          [attr.aria-label]="c.title + ' ' + (c.detail ?? '')"
                        >
                          @if (c.coverUrl) {
                            <img [src]="c.coverUrl | smallImage" alt="" />
                          } @else {
                            <span class="nocover small">{{ c.title }}</span>
                          }
                        </button>
                      }
                    </div>
                  }
                </div>
                <div class="acts">
                  @if (e.state === 'failed') {
                    <button
                      mat-icon-button
                      (click)="scans.retry(e.id)"
                      [attr.aria-label]="t('common.retry')"
                    >
                      <mat-icon>refresh</mat-icon>
                    </button>
                  }
                  @if (e.state === 'added' || e.state === 'repeated') {
                    <button
                      mat-icon-button
                      (click)="scans.another(e)"
                      [attr.aria-label]="t('scan.cards.another', { title: e.card?.title })"
                    >
                      <mat-icon>plus_one</mat-icon>
                    </button>
                  }
                  @if (e.state !== 'waiting' && e.state !== 'reading' && !e.confirmed) {
                    <button
                      mat-icon-button
                      (click)="byHand(e)"
                      [attr.aria-label]="t('scan.cards.other')"
                    >
                      <mat-icon>search</mat-icon>
                    </button>
                  }
                  @if (!e.confirmed) {
                    <button
                      mat-icon-button
                      (click)="remove(e)"
                      [attr.aria-label]="
                        t(e.state === 'added' ? 'scan.cards.undo' : 'scan.cards.dismiss')
                      "
                    >
                      <mat-icon>{{ e.state === 'added' ? 'undo' : 'close' }}</mat-icon>
                    </button>
                  }
                </div>
              </li>
            }
          </ul>
        </section>
      </div>
    </ng-container>
  `,
  styles: [
    LENS,
    DESK,
    `
      .muted {
        color: var(--mat-sys-on-surface-variant);
      }
      hc-phone-camera {
        display: block;
        margin-bottom: 12px;
      }
      .choices {
        display: flex;
        gap: 8px;
        max-width: 440px;
        margin: 0 0 12px;
        mat-form-field {
          flex: 1 1 0;
          min-width: 0;
        }
      }
      .last {
        position: absolute;
        border-radius: var(--hc-control-radius);
        background: rgb(0 0 0 / 70%);
        color: #fff;
        font: var(--mat-sys-label-large);
        left: 8px;
        right: 8px;
        bottom: 8px;
        display: flex;
        overflow: hidden;
        button {
          flex: 1;
          min-width: 0;
          min-height: 44px;
          display: flex;
          align-items: center;
          gap: 8px;
          padding: 8px 12px;
          border: 0;
          background: none;
          color: inherit;
          font: inherit;
          text-align: start;
          cursor: pointer;
          &:disabled {
            cursor: default;
          }
        }
        .more {
          flex: none;
          padding-inline: 18px;
          border-left: 1px solid rgb(255 255 255 / 25%);
          font-weight: 700;
        }
        span,
        small {
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }
        small {
          flex: 0 1 auto;
          min-width: 0;
          opacity: 0.85;
        }
        mat-icon {
          flex: none;
        }
        &.ok mat-icon {
          color: #45e07f;
        }
        hc-loading {
          flex: none;
        }
      }
      .links {
        display: flex;
        flex-wrap: wrap;
        margin: 0 0 8px -8px;
      }
      /* El propio móvil no se escanea a sí mismo */
      @media (pointer: coarse) {
        .phone {
          display: none;
        }
      }
      .opening {
        display: flex;
        align-items: center;
        gap: 8px;
        box-sizing: border-box;
        width: 100%;
        max-width: 440px;
        margin: 8px auto;
        padding: 0 16px;
        p {
          flex: 1;
          min-width: 0;
          display: flex;
          flex-direction: column;
          margin: 0;
        }
        strong {
          font: var(--mat-sys-title-medium);
        }
        span {
          font: var(--mat-sys-body-small);
        }
        button {
          flex: none;
        }
      }
      .save-bar {
        max-width: 440px;
        margin-inline: auto;
        justify-content: space-between;
        flex-wrap: nowrap;
      }
      .save-bar .shoot {
        flex: 1 1 0;
        min-width: 0;
        max-width: 220px;
        height: 48px;
      }
      .modes[hidden] {
        display: none;
      }
      .modes {
        display: flex;
        align-items: center;
        flex-wrap: wrap;
        justify-content: center;
        gap: 8px 24px;
        margin: 8px auto 12px;
        max-width: 440px;
      }
      .buttons {
        display: flex;
        flex-wrap: wrap;
        gap: 8px;
        margin: 12px 0 16px;
      }
      .head {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        margin: 0 0 12px;
        h2 {
          margin: 0;
          font: var(--mat-sys-title-medium);
        }
      }
      hc-live-cards {
        margin-bottom: 20px;
      }
      .tray {
        display: grid;
        gap: 8px;
        list-style: none;
        margin: 0;
        padding: 0;
        > li {
          display: flex;
          align-items: center;
          gap: 12px;
          padding: 8px 12px;
          border-radius: var(--hc-radius);
          background: var(--hc-piece);
          box-shadow: var(--hc-piece-edge);
          &.choose {
            box-shadow:
              var(--hc-piece-edge),
              inset 4px 0 0 var(--mat-sys-tertiary);
          }
        }
        img,
        .nocover {
          flex: none;
          width: 46px;
          height: 64px;
          object-fit: contain;
          border-radius: var(--hc-radius-sm);
        }
      }
      .nocover {
        display: grid;
        place-items: center;
        overflow: hidden;
        background: var(--mat-sys-surface-container);
        color: var(--mat-sys-on-surface-variant);
        &.small {
          font: var(--mat-sys-label-small);
        }
      }
      .info {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        gap: 2px;
        a {
          font-weight: 600;
          overflow-wrap: anywhere;
        }
        small,
        .what {
          color: var(--mat-sys-on-surface-variant);
          font: var(--mat-sys-body-small);
        }
        .what {
          display: flex;
          flex-wrap: wrap;
          align-items: center;
          gap: 2px 8px;
        }
        .doubt {
          color: var(--mat-sys-tertiary);
        }
      }
      .tagged {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        min-height: 28px;
        padding: 0 10px;
        border: 1px solid var(--mat-sys-outline-variant);
        border-radius: var(--hc-control-radius);
        background: none;
        color: inherit;
        font: var(--mat-sys-label-medium);
        cursor: pointer;
      }
      .options {
        display: flex;
        gap: 4px;
        flex-wrap: wrap;
        max-height: 260px;
        overflow: hidden auto;
        padding: 4px 0;
        button {
          flex: none;
          padding: 0;
          border: 0;
          background: none;
          cursor: pointer;
        }
        img,
        .nocover {
          width: 60px;
          height: 84px;
        }
      }
      .acts {
        display: flex;
        flex: none;
      }
      @media (max-width: 420px) {
        .acts {
          flex-wrap: wrap;
          max-width: 96px;
          justify-content: end;
        }
        .save-bar {
          gap: 4px;
        }
      }
    `,
  ],
})
export class CardScan {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly ui = inject(LanguageService);
  private readonly preferences = inject(RecordPreferences);
  protected readonly scans = inject(CardScans);
  protected readonly sessions = inject(ScanSessions);
  protected readonly mirror = inject(CameraMirror);
  private readonly router = inject(Router);
  private readonly news = inject(NotificationService);

  readonly hobby = input.required<string>();
  /** El juego, en un hobby dividido en ellos (ADR-124). */
  readonly section = input<string>();
  protected readonly touch = matchMedia('(pointer: coarse)').matches;
  protected readonly link = inject(ScanLink);

  private readonly stored = restore();
  protected readonly auto = signal(this.stored.auto);
  protected readonly confirm = signal(this.stored.confirm);
  protected readonly language = signal(this.stored.language);
  protected readonly condition = signal(this.stored.condition);
  protected readonly conditions = CARD_CONDITIONS;
  protected readonly languages = computed(() =>
    this.preferences.value().cardLanguages.map((code) => ({ code, name: this.languageName(code) })),
  );

  protected readonly entries = computed(() =>
    this.scans
      .entries()
      .filter(
        (e) => !e.side && e.hobby === this.hobby() && (e.section ?? '') === (this.section() ?? ''),
      ),
  );
  protected readonly added = computed(
    () => this.entries().filter((e) => e.state === 'added').length,
  );
  /** De esta visita y de antes; lo cuenta el servidor. */
  protected readonly toReview = signal(0);

  protected readonly pendingPhotos = signal(0);

  /** Sobres que se están abriendo aquí. */
  protected readonly opening = computed(() =>
    this.sessions.openingAt({ hobby: this.hobby(), section: this.section() }),
  );
  private readonly summary = signal<ScanSessionView | null>(null);
  protected readonly openingTotal = computed(() => {
    const s = this.summary();
    if (!s || s.id !== this.opening()?.id) return null;
    return { cards: s.cards, value: money(s.valueCents, 'EUR', this.ui.current()) };
  });

  /** Las que faltan por enseñar en la ventana, la más antigua la primera. */
  private readonly toAsk = signal<string[]>([]);
  protected readonly asking = signal<MatDialogRef<CardConfirm> | null>(null);

  constructor() {
    void this.preferences.load();
    let counting: ReturnType<typeof setTimeout> | undefined;
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(counting);
      this.asking()?.close();
    });
    effect(() => {
      if (this.asking()) return;
      // Con el ordenador delante se elige allí, y aquí se sigue escaneando (ADR-377)
      if (this.mirror.watched()) {
        // Si se cierra, solo se pregunta aquí por la que se tiene delante
        if (this.toAsk().length > 1) this.toAsk.update((all) => all.slice(-1));
        return;
      }
      const entries = this.entries();
      const next = this.toAsk()
        .map((id) => entries.find((e) => e.id === id))
        .find(
          (e) =>
            e &&
            !e.confirmed &&
            (this.settled(e) || (e.state === 'reading' && e.alternatives.length > 0)),
        );
      if (!next) return;
      // Sin saber qué ha visto y sin que nadie se lo pidiera: se queda en la lista, sin interrumpir
      if (next.state === 'unknown' && next.auto)
        this.toAsk.update((all) => all.filter((id) => id !== next.id));
      else untracked(() => this.ask(next));
    });
    // Al entrar y cuando cambia lo escaneado, sin preguntar por cada carta
    let first = true;
    const settled = computed(() =>
      this.entries()
        .filter((e) => e.state === 'added' || e.state === 'choose')
        .map((e) => e.id + e.confirmed)
        .join(),
    );
    effect(() => {
      const place = { hobby: this.hobby(), section: this.section() };
      settled();
      this.opening()?.id;
      // También lo que se lee con otro dispositivo
      this.news.scans();
      clearTimeout(counting);
      counting = setTimeout(() => void this.count(place), first ? 0 : 700);
      first = false;
    });
  }

  private async count(place: { hobby: string; section?: string }): Promise<void> {
    try {
      const opening = untracked(this.opening);
      const [pending, sessions] = await Promise.all([
        this.api.invoke(countCardScans, place),
        opening ? this.api.invoke(listScanSessions, place) : null,
      ]);
      this.toReview.set(pending.count);
      this.summary.set(sessions?.content.find((s) => s.id === opening?.id) ?? null);
    } catch {
      // Sin contador: se sigue escaneando igual
    }
  }

  protected languageName(code: string): string {
    return cardLanguageName(code, this.ui.current());
  }

  protected keep(): void {
    try {
      const choices: Choices = {
        auto: this.auto(),
        confirm: this.confirm(),
        language: this.language(),
        condition: this.condition(),
      };
      localStorage.setItem(STORED, JSON.stringify(choices));
    } catch {
      // Sin almacenamiento, solo esta vez
    }
  }

  protected openPacks(): void {
    this.toAsk.set([]);
    this.sessions.start({ hobby: this.hobby(), section: this.section() });
  }

  /** Se acabaron los sobres: a ver qué ha salido. */
  protected finish(): void {
    const id = this.opening()?.id;
    const some = !!this.summary()?.cards || this.entries().some((e) => e.session?.id === id);
    this.sessions.finish();
    if (id && some) void this.router.navigate(['/h', this.hobby(), 'scan', 'history', id]);
  }

  /** Una foto, de la cámara o de la galería. @returns false si hay demasiadas esperando */
  protected readonly push: TakeCard = (shot, auto, known, another = false) => {
    const id = this.scans.push(
      shot,
      {
        hobby: this.hobby(),
        section: this.section(),
        // Abriendo sobres, la misma otra vez es otra copia, no la que ya se ha leído (ADR-376)
        auto: auto && !(another && this.opening()),
        language: this.language(),
        condition: this.condition() ?? undefined,
      },
      known,
    );
    if (id && this.confirm() && !this.opening()) this.toAsk.update((all) => [...all, id]);
    return !!id;
  };

  private settled(e: ScanEntry): boolean {
    return e.state !== 'waiting' && e.state !== 'reading';
  }

  protected canAsk(e: ScanEntry): boolean {
    return !e.confirmed && e.state !== 'failed' && this.settled(e);
  }

  /** La carta, en medio de la pantalla. Mientras está abierta, la cámara no hace fotos sola. */
  protected ask(e: ScanEntry): void {
    const done = () => this.toAsk.update((all) => all.filter((id) => id !== e.id));
    // Sin conexión: se queda en la lista para volver a intentarlo
    if (e.state === 'failed') return done();
    const ref = this.dialog.open<CardConfirm, CardConfirmData>(CardConfirm, {
      width: '420px',
      maxWidth: '94vw',
      maxHeight: '92dvh',
      data: {
        id: e.id,
        languages: this.languages(),
        conditions: this.conditions,
        byHand: (now) => this.byHand(now),
      },
    });
    this.asking.set(ref);
    ref.afterClosed().subscribe(() => {
      done();
      this.asking.set(null);
    });
  }

  /** Varias fotos de la galería, cada una con su carta, por la misma cola. */
  protected async fromPhotos(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const files = [...(input.files ?? [])];
    input.value = '';
    this.pendingPhotos.update((n) => n + files.length);
    let wrong = 0;
    for (const file of files) {
      while (this.scans.waiting() >= MAX_WAITING - 1) await new Promise((r) => setTimeout(r, 150));
      try {
        this.push(photoShot(await loadImage(file)), false, null);
      } catch {
        wrong++;
      }
      this.pendingPhotos.update((n) => n - 1);
    }
    if (wrong) this.say('scan.cards.badPhotos', { count: wrong });
  }

  // --- Lo escaneado ---------------------------------------------------------------------

  protected icon(e: ScanEntry): string {
    switch (e.state) {
      case 'added':
        return 'check_circle';
      case 'repeated':
        return 'content_copy';
      case 'choose':
        return 'help';
      case 'failed':
        return 'cloud_off';
      default:
        return 'search_off';
    }
  }

  protected async remove(e: ScanEntry): Promise<void> {
    if ((await this.scans.remove(e.id)) && e.state === 'added') {
      this.say('scan.cards.undone', { title: e.card?.title });
    }
  }

  /** Buscarla por nombre y número: para corregir una o, sin {@code e}, para añadir otra. */
  protected byHand(e: ScanEntry | null): void {
    openCardSearch(
      this.dialog,
      this.api,
      { hobby: this.hobby(), section: this.section() },
      e,
      (c) => this.pick(e, c),
    );
  }

  private async pick(e: ScanEntry | null, card: ScanCard): Promise<boolean> {
    const ok = e
      ? await this.scans.choose(e.id, card)
      : await this.scans.add(card, {
          hobby: this.hobby(),
          section: this.section(),
          auto: false,
          language: this.language(),
          condition: this.condition() ?? undefined,
        });
    if (!ok) this.say('scan.cards.notSaved');
    return ok;
  }

  private say(key: string, params: Record<string, unknown> = {}): void {
    this.snack.open(this.i18n.translate(key, params), undefined, { duration: 3500 });
  }
}

function restore(): Choices {
  const none: Choices = { auto: false, confirm: true, language: null, condition: null };
  try {
    return { ...none, ...(JSON.parse(localStorage.getItem(STORED) ?? '{}') as Partial<Choices>) };
  } catch {
    return none;
  }
}
