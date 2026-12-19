import { keepSignals } from '../../core/navigation/back.service';
import { CardResult, CardResultAnswer, CardResultData } from './card-result';
import { Dialogs } from '../../shared/dialogs';
import { MatDialog } from '@angular/material/dialog';
import {
  CameraPermission,
  cameraPermission,
  isDenied,
  openCamera,
  openCameraSettings,
  requestCamera,
} from '../../shared/scan/camera-permission';
import { printOf } from '../../shared/distinction';
import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import {
  DestroyRef,
  afterNextRender,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  OnDestroy,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { addItemCode } from '../../api/fn/item-scan-controller/add-item-code';
import { findItemsByCode } from '../../api/fn/item-scan-controller/find-items-by-code';
import { findItemsByText } from '../../api/fn/item-scan-controller/find-items-by-text';
import { getActiveHobby } from '../../api/fn/public-config-controller/get-active-hobby';
import { getMyItem } from '../../api/fn/collection-controller/get-my-item';
import { saveMyItem } from '../../api/fn/collection-controller/save-my-item';
import { searchItems } from '../../api/fn/items-controller/search-items';
import { HobbyDetailView } from '../../api/models/hobby-detail-view';
import { ItemCardView } from '../../api/models/item-card-view';
import { HttpErrorResponse } from '@angular/common/http';
import { ScanTextView } from '../../api/models/scan-text-view';
import { findCardIn } from '../../shared/scan/card-finder';
import { CardCuts, cutCard, discard, takePhoto } from '../../shared/scan/card-photo';
import type { TextTone } from '../../shared/scan/ocr';
import { ScanReadingView } from '../../api/models/scan-reading-view';
import { UserItemRequest } from '../../api/models/user-item-request';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { ExternalImport } from '../../shared/external-import';
import { NativePhoto } from '../../shared/native-photo';
import {
  BarcodeReader,
  Box,
  createBarcodeReader,
  isIsbn,
  loadImage,
  toCanvas,
  visibleCrop,
} from '../../shared/scan/barcode';

type Mode = 'code' | 'text';

/** Franja central de una foto, donde suele estar el código de barras. */
const CODE_STRIP = { x: 0.05, y: 0.3, w: 0.9, h: 0.4 };

/**
 * Franjas de abajo a arriba donde puede caer el pie de una carta en una foto, según el margen que
 * quede alrededor. Finas y por separado: cada una con su contraste, sin el dibujo ni el texto.
 */
const FOOTER_STRIPS = [0.9, 0.82, 0.74].map((y) => ({ x: 0, y, w: 1, h: 0.1 }));

/** Recuadro guía de la pantalla (el mismo que el de los estilos), en proporción de lo que se ve. */
const GUIDE: Box = { x: 0.1, y: 0.08, w: 0.8, h: 0.84 };

/** Con una carta delante todo este tiempo sin reconocerla, se ofrece buscarla a mano (ADR-157). */
const GIVE_UP = 15_000;

/** Fotos que se hacen de una carta antes de decir lo que se ha podido saber (ADR-158). */
const MAX_SHOTS = 3;

/** Sin encontrar la carta, cada cuánto se hace una foto de todos modos: puede que esté y no se vea el borde. */
const BLIND_SHOT = 3000;

/** El número escrito a mano, como en el pie de una carta para que el servidor lo entienda. */
function footerOf(number: string): string {
  return /^\d+$/.test(number) ? 'C ' + number : number.toUpperCase();
}

function clean(text: string, max: number): string {
  return text
    .trim()
    .replace(/\n{2,}/g, '\n')
    .substring(0, max);
}

/**
 * Añadir items escaneando (/h/:hobby/scan, Fase 17, ADR-059). Código de barras: la cámara
 * lee el código continuamente (o se escribe, o se elige una foto) y se buscan los items con
 * ese código. Carta: se encuentra sola en la imagen (ADR-152) y se leen (OCR en el dispositivo) el nombre,
 * arriba, y la colección, el número y el año, abajo, que dicen qué impresión es (ADR-127). El usuario confirma siempre; al añadir un item tras escanear un
 * código, el código queda asociado para los siguientes.
 */
@Component({
  selector: 'hc-scan',
  imports: [
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
    ExternalImport,
    NativePhoto,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('scan.title') }}{{ placeName() ? ' · ' + placeName() : '' }}</h1>
      <p class="lead">{{ t('scan.lead') }}</p>

      <!-- Un hobby dividido en juegos es de cartas: no hay nada que elegir -->
      @if (!section()) {
        <mat-button-toggle-group
          [value]="mode()"
          (change)="setMode($event.value)"
          [attr.aria-label]="t('scan.mode')"
        >
          <mat-button-toggle value="code"
            ><mat-icon>barcode</mat-icon> {{ t('scan.modes.code') }}</mat-button-toggle
          >
          <mat-button-toggle value="text"
            ><mat-icon>style</mat-icon> {{ t('scan.modes.text') }}</mat-button-toggle
          >
        </mat-button-toggle-group>
      }

      @if (mode() === 'text' && !auth.isAuthenticated()) {
        <p class="notice">
          <a mat-button routerLink="/login" [queryParams]="{ returnUrl: returnUrl() }"
            ><mat-icon>login</mat-icon>{{ t('scan.loginForText') }}</a
          >
        </p>
      } @else {
        <p class="hint">{{ mode() === 'code' ? t('scan.hintCode') : t('scan.hintText') }}</p>
        <section #camera class="camera" [class.on]="cameraOn()" [class.card]="mode() === 'text'">
          <video #video playsinline muted autoplay [attr.aria-label]="t('scan.camera')"></video>
          @if (cameraOn()) {
            @if (mode() === 'code') {
              <div class="frame" #codeZone></div>
            } @else {
              @if (card(); as c) {
                <div
                  class="found-card"
                  [style.left.%]="c.x * 100"
                  [style.top.%]="c.y * 100"
                  [style.width.%]="c.w * 100"
                  [style.height.%]="c.h * 100"
                ></div>
              } @else {
                <div class="frame text"></div>
              }
              <p class="status" role="status">
                {{
                  t(
                    !ready()
                      ? 'scan.preparing'
                      : shooting()
                        ? 'scan.readingPhoto'
                        : card()
                          ? 'scan.found'
                          : passes() > 2
                            ? 'scan.closer'
                            : 'scan.looking'
                  )
                }}
              </p>
            }
          } @else {
            <div class="placeholder"><mat-icon>photo_camera</mat-icon></div>
          }
        </section>

        <!-- Con la cámara abierta, «Leer» siempre a la vista -->
        <div [class]="cameraOn() ? 'save-bar' : 'buttons'">
          @if (cameraOn()) {
            <button mat-icon-button (click)="stopCamera()" [attr.aria-label]="t('scan.stop')">
              <mat-icon>videocam_off</mat-icon>
            </button>
            @if (mode() === 'text') {
              <button mat-flat-button (click)="readText()" [disabled]="forced()">
                <mat-icon>document_scanner</mat-icon>{{ t('scan.read') }}
              </button>
            }
          } @else {
            <button mat-flat-button (click)="startCamera()">
              <mat-icon>photo_camera</mat-icon>{{ t(searched() ? 'scan.again' : 'scan.start') }}
            </button>
          }
          @if (cameraOn()) {
            <button mat-icon-button (click)="photo.click()" [attr.aria-label]="t('scan.photo')">
              <mat-icon>image</mat-icon>
            </button>
          } @else {
            <button mat-stroked-button (click)="photo.click()">
              <mat-icon>image</mat-icon>{{ t('scan.photo') }}
            </button>
          }
          <input
            #photo
            type="file"
            hidden
            hcNativePhoto
            accept="image/*"
            (change)="fromPhoto($event)"
          />
        </div>
        @if (blocked(); as b) {
          <div class="notice warning">
            <span>{{ t('scan.blocked.' + b) }}</span>
            <button mat-flat-button (click)="allowCamera()">{{ t('scan.allow.' + b) }}</button>
          </div>
        }
        @if (cameraError()) {
          <p class="notice error">{{ t('scan.cameraError') }}</p>
        }
        @if (busy()) {
          <mat-progress-bar
            [mode]="progress() > 0 ? 'determinate' : 'indeterminate'"
            [value]="progress() * 100"
          />
          <p class="hint">{{ mode() === 'text' ? t('scan.reading') : t('scan.searching') }}</p>
        }

        @if (mode() === 'code') {
          <form class="manual" (submit)="$event.preventDefault(); lookupCode(codeInput.value)">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('scan.manualCode') }}</mat-label>
              <input
                matInput
                #codeInput
                inputmode="numeric"
                maxlength="20"
                [value]="code() ?? ''"
              />
            </mat-form-field>
            <button mat-stroked-button type="submit">{{ t('scan.search') }}</button>
          </form>
        } @else {
          <form
            class="manual"
            (submit)="$event.preventDefault(); lookupText(textInput.value, footerInput.value)"
          >
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('scan.recognized') }}</mat-label>
              <textarea matInput #textInput rows="2" maxlength="2000" [value]="text()"></textarea>
            </mat-form-field>
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('scan.footer') }}</mat-label>
              <textarea
                matInput
                #footerInput
                rows="2"
                maxlength="1000"
                [value]="footer()"
              ></textarea>
            </mat-form-field>
            <p class="hint full">{{ t('scan.recognizedHint') }}</p>
            <button mat-stroked-button type="submit">{{ t('scan.search') }}</button>
          </form>
        }
      }

      @if (searched()) {
        <section #found class="results" aria-live="polite">
          <h2>
            @if (mode() === 'code' && code()) {
              {{ t('scan.resultsCode', { code: code() }) }}
            } @else {
              {{ t('scan.results') }}
            }
          </h2>
          @if (readSummary(); as read) {
            <p class="muted">{{ t('scan.readAs', { read }) }}</p>
          }
          @if (results().length > 0 && otherPrint()) {
            <p class="muted">{{ t('scan.otherPrint') }}</p>
          }
          @if (results().length === 0) {
            <p class="muted">{{ mode() === 'code' ? t('scan.noCode') : t('scan.noText') }}</p>
          }
          <ul class="list">
            @for (i of results(); track i.id) {
              <ng-container *ngTemplateOutlet="row; context: { $implicit: i }" />
            }
          </ul>

          @if (mode() === 'code' && code() && auth.isAuthenticated()) {
            <div class="pick">
              <h3>{{ results().length ? t('scan.notThese') : t('scan.findIt') }}</h3>
              <form class="manual" (submit)="$event.preventDefault(); searchCatalog(q.value)">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('scan.catalogSearch') }}</mat-label>
                  <input matInput #q maxlength="100" />
                </mat-form-field>
                <button mat-stroked-button type="submit">{{ t('scan.search') }}</button>
              </form>
              <ul class="list">
                @for (i of picks(); track i.id) {
                  <ng-container *ngTemplateOutlet="row; context: { $implicit: i, assign: true }" />
                }
              </ul>
            </div>
          }
          @if (externalQuery(); as eq) {
            <hc-external-import [hobby]="hobby()" [initialQuery]="eq" [print]="print()" />
          }
        </section>
      }

      <ng-template #row let-i let-assign="assign">
        <li>
          @if (i.coverUrl) {
            <img [src]="i.coverUrl" alt="" loading="lazy" />
          } @else {
            <span class="nocover"
              ><mat-icon>{{ i.contentTypeIcon || 'category' }}</mat-icon></span
            >
          }
          <div class="info">
            <a [routerLink]="['/h', i.hobby, 'items', i.id]">{{ i.title }}</a>
            <small
              >{{ printOf(i) || i.contentTypeName
              }}{{ i.releaseDate ? ' · ' + i.releaseDate.substring(0, 4) : '' }}</small
            >
            @if (i.id === exactId()) {
              <small class="exact"><mat-icon inline>verified</mat-icon>{{ t('scan.exact') }}</small>
            }
          </div>
          @if (auth.isAuthenticated()) {
            <button mat-flat-button (click)="add(i)" [disabled]="adding() !== null">
              <mat-icon>library_add</mat-icon>{{ assign ? t('scan.thisOne') : t('scan.add') }}
            </button>
          } @else {
            <a mat-button routerLink="/login" [queryParams]="{ returnUrl: returnUrl() }">{{
              t('scan.loginToAdd')
            }}</a>
          }
        </li>
      </ng-template>
    </ng-container>
  `,
  styles: `
    .lead,
    .hint,
    .muted {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-button-toggle-group {
      margin: 8px 0 16px;
    }
    .camera {
      position: relative;
      max-width: 560px;
      aspect-ratio: 4 / 3;
      border-radius: var(--hc-radius);
      overflow: hidden;
      background: var(--mat-sys-surface-container-high);
      video {
        width: 100%;
        height: 100%;
        object-fit: cover;
        display: block;
        /* Nunca con «display: none»: hay móviles que no arrancan un vídeo que no está en la página */
        opacity: 0;
      }
      &.on video {
        opacity: 1;
      }
      &.card.on {
        max-width: 440px;
        aspect-ratio: 3 / 4;
      }
    }
    .placeholder {
      position: absolute;
      inset: 0;
      display: grid;
      place-items: center;
      color: var(--mat-sys-on-surface-variant);
      mat-icon {
        font-size: 48px;
        width: 48px;
        height: 48px;
      }
    }
    .frame {
      position: absolute;
      left: 5%;
      right: 5%;
      top: 30%;
      height: 40%;
      border: 3px solid var(--mat-sys-primary);
      border-radius: var(--hc-radius);
      box-shadow: 0 0 0 100vmax rgb(0 0 0 / 35%);
      &.text {
        /* La carta entera: 63 × 88 mm */
        left: 50%;
        right: auto;
        top: 8%;
        height: 84%;
        aspect-ratio: 63 / 88;
        translate: -50%;
      }
    }
    .found-card {
      position: absolute;
      border: 3px solid var(--mat-sys-primary);
      border-radius: var(--hc-radius-sm);
      box-shadow: 0 0 0 100vmax rgb(0 0 0 / 35%);
      transition: all 120ms linear;
    }
    .status {
      position: absolute;
      left: 8px;
      right: 8px;
      top: 8px;
      margin: 0 auto;
      width: fit-content;
      padding: 4px 12px;
      border-radius: var(--hc-control-radius);
      background: rgb(0 0 0 / 70%);
      color: #fff;
      font: var(--mat-sys-label-large);
      text-align: center;
    }
    .full {
      flex-basis: 100%;
      margin: 0;
    }
    .exact {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      font-weight: 600;
    }
    .save-bar {
      max-width: 440px;
      justify-content: space-between;
    }
    .buttons {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin: 8px 0 16px;
    }
    .manual {
      display: flex;
      flex-wrap: wrap;
      gap: 16px 12px;
      align-items: center;
      max-width: 560px;
      mat-form-field {
        flex: 1;
        min-width: 200px;
      }
    }
    .camera,
    .results {
      scroll-margin-top: 72px;
    }
    .results {
      margin-top: 24px;
      h2 {
        font: var(--mat-sys-title-medium);
      }
      h3 {
        font: var(--mat-sys-title-small);
        margin: 24px 0 8px;
      }
    }
    .list {
      list-style: none;
      padding: 0;
      margin: 0;
      max-width: 720px;
      li {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 8px 0;
        border-top: 1px solid var(--mat-sys-outline-variant);
      }
    }
    img,
    .nocover {
      width: 45px;
      height: 60px;
      object-fit: contain;
      border-radius: var(--hc-radius-sm);
      flex: none;
      background: var(--mat-sys-surface-container);
      display: grid;
      place-items: center;
      color: var(--mat-sys-on-surface-variant);
    }
    .info {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      small {
        color: var(--mat-sys-on-surface-variant);
      }
      small.exact {
        color: var(--mat-sys-primary);
      }
    }
    .notice.error {
      color: var(--mat-sys-error);
    }
  `,
})
export class Scan implements OnDestroy {
  private readonly myItems = inject(MyItems);
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  private readonly section = computed(() => this.sections.current(this.hobby()));
  /** El nombre del hobby o, si se divide, el del juego elegido. */
  protected readonly placeName = computed(
    () => this.section()?.label ?? this.detail()?.hobby.name ?? '',
  );
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);

  readonly hobby = input.required<string>();

  private readonly injector = inject(Injector);
  private readonly video = viewChild<ElementRef<HTMLVideoElement>>('video');
  private readonly camera = viewChild<ElementRef<HTMLElement>>('camera');
  private readonly found = viewChild<ElementRef<HTMLElement>>('found');
  private readonly codeZone = viewChild<ElementRef<HTMLElement>>('codeZone');
  /** Carta encontrada en la imagen de la cámara, en proporción de lo que se ve (ADR-152). */
  protected readonly card = signal<Box | null>(null);
  /** Fotos leídas con esta cámara abierta. */
  protected readonly passes = signal(0);
  /** Se está leyendo una foto de la carta. */
  protected readonly shooting = signal(false);
  /** Se ha pulsado «Leer la carta»: se enseña lo que salga, aunque no sea seguro. */
  protected readonly forced = signal(false);
  /** El lector de texto está cargado. */
  protected readonly ready = signal(false);
  private readingCard = false;
  /** Veces seguidas que ha salido la misma edición. */
  private repeated = { id: '', times: 0 };
  protected readonly detail = signal<HobbyDetailView | null>(null);
  protected readonly mode = signal<Mode>('code');
  protected readonly cameraOn = signal(false);
  protected readonly cameraError = signal(false);
  /** Sin permiso para la cámara, y dónde se da. */
  protected readonly blocked = signal<CameraPermission | null>(null);
  protected readonly busy = signal(false);
  protected readonly progress = signal(0);
  protected readonly code = signal<string | null>(null);
  protected readonly text = signal('');
  /** Pie de la carta: colección, número y año. */
  protected readonly footer = signal('');
  protected readonly reading = signal<ScanReadingView | null>(null);
  protected readonly exactId = signal<string | null>(null);
  /** Lo entendido del pie, para ver si se ha leído bien: «FDN · n.º 284/350 · 2024». */
  protected readonly readSummary = computed(() => {
    const r = this.mode() === 'text' ? this.reading() : null;
    if (!r) return '';
    const number = r.number ? 'n.º ' + r.number + (r.total ? '/' + r.total : '') : r.passcode;
    return [r.setCode, number, r.year].filter(Boolean).join(' · ');
  });
  /** Se ha leído el número pero ninguno de los resultados es esa impresión. */
  protected readonly otherPrint = computed(
    () => this.mode() === 'text' && !!this.reading()?.number && !this.exactId(),
  );
  protected readonly print = computed(() => {
    const r = this.mode() === 'text' ? this.reading() : null;
    return r && (r.number || r.passcode) ? r : null;
  });
  protected readonly searched = signal(false);
  protected readonly results = signal<ItemCardView[]>([]);
  protected readonly picks = signal<ItemCardView[]>([]);
  protected readonly adding = signal<string | null>(null);
  protected readonly returnUrl = computed(() => `/h/${this.hobby()}/scan`);
  /** Búsqueda en los proveedores externos: el ISBN si no está en el catálogo, o la primera línea leída. */
  protected readonly externalQuery = computed(() => {
    if (!this.auth.isAuthenticated() || (this.results().length > 0 && !this.otherPrint())) {
      return null;
    }
    if (this.mode() === 'code') {
      const c = this.code();
      return c && isIsbn(c) ? `isbn:${c}` : null;
    }
    return (
      this.text()
        .split('\n')
        .map((l) => l.trim())
        .find((l) => /[a-zA-Z]{3}/.test(l)) ?? (this.print() ? this.readSummary() : null)
    );
  });

  private stream: MediaStream | null = null;
  private reader: Promise<BarcodeReader> | null = null;
  private timer: ReturnType<typeof setInterval> | null = null;
  private decoding = false;
  private starting = false;
  private destroyed = false;
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);

  constructor() {
    // Al volver de una ficha siguen los resultados, sin encender la cámara (ADR-154)
    const restored = keepSignals('scan', {
      mode: this.mode,
      code: this.code,
      text: this.text,
      footer: this.footer,
      reading: this.reading,
      exactId: this.exactId,
      searched: this.searched,
      results: this.results,
      picks: this.picks,
    });
    effect(() => {
      const slug = this.hobby();
      untracked(() => {
        this.api
          .invoke(getActiveHobby, { slug })
          .then((d) => {
            this.detail.set(d);
            // Donde hay cartas se viene a leer cartas: no llevan código de barras
            if (!restored && !this.searched() && d.contentTypes.some((c) => c.code === 'CARD')) {
              if (this.mode() !== 'text') this.setMode('text');
            }
          })
          .catch(() => this.detail.set(null));
      });
    });
    // En un móvil se entra a escanear: la cámara se abre sola (ADR-151)
    if (matchMedia('(pointer: coarse)').matches && !(restored && this.searched())) {
      let opened = false;
      effect(() => {
        if (!this.video() || opened) return;
        opened = true;
        untracked(() => void this.startCamera());
      });
    }
    const resume = () => void this.resume();
    document.addEventListener('visibilitychange', resume);
    inject(DestroyRef).onDestroy(() => document.removeEventListener('visibilitychange', resume));
    // Un hobby dividido en juegos es de cartas: no llevan código de barras
    effect(() => {
      if (this.section()) {
        untracked(() => {
          if (this.mode() !== 'text') this.setMode('text');
        });
      }
    });
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    this.stopCamera();
    void import('../../shared/scan/ocr').then((m) => m.releaseOcr());
  }

  protected setMode(mode: Mode): void {
    this.mode.set(mode);
    this.searched.set(false);
    this.results.set([]);
    this.picks.set([]);
    if (this.cameraOn()) this.watch();
  }

  // --- Cámara ---------------------------------------------------------------------------

  protected async startCamera(): Promise<void> {
    if (this.starting || this.cameraOn()) return;
    this.starting = true;
    this.cameraError.set(false);
    this.blocked.set(null);
    try {
      const permission = await requestCamera();
      if (permission === 'settings') return this.askPermission(permission);
      const stream = await openCamera();
      const video = this.video()?.nativeElement;
      if (!video || this.destroyed) {
        stream.getTracks().forEach((t) => t.stop());
        return;
      }
      this.stream = stream;
      video.srcObject = stream;
      this.cameraOn.set(true);
      // Sin esperar: hay móviles en los que no termina hasta que el vídeo se ve
      void video.play().catch(() => undefined);
      this.watch();
      this.show(this.camera);
    } catch (e) {
      this.stopCamera();
      if (this.destroyed) return;
      if (isDenied(e)) {
        const state = await cameraPermission();
        this.askPermission(state === 'granted' ? 'prompt' : state);
      } else {
        this.cameraError.set(true);
      }
    } finally {
      this.starting = false;
    }
  }

  /** Sin permiso: se avisa y se ofrece volver a darlo, donde toque según quién lo negó (ADR-151). */
  private askPermission(state: CameraPermission): void {
    this.blocked.set(state);
    void this.dialogs
      .confirm(this.i18n.translate('scan.blocked.' + state), {
        confirmKey: 'scan.allow.' + state,
      })
      .then((ok) => {
        if (ok) return this.allowCamera();
        return undefined;
      });
  }

  protected async allowCamera(): Promise<void> {
    if (this.blocked() === 'settings') {
      // Al volver de los ajustes se enciende sola (resume)
      await openCameraSettings().catch(() => this.cameraError.set(true));
    } else {
      await this.startCamera();
    }
  }

  /**
   * Al volver a la pantalla: el aviso de permiso de Android, los ajustes u otra app dejan el vídeo en
   * pausa o sin cámara, y se quedaba en negro.
   */
  private async resume(): Promise<void> {
    if (document.visibilityState !== 'visible') return;
    if (this.blocked()) {
      if ((await cameraPermission()) === 'granted') {
        this.dialog.closeAll();
        await this.startCamera();
      }
    } else if (this.cameraOn()) {
      if (this.stream?.getVideoTracks().some((t) => t.readyState === 'live')) {
        void this.video()
          ?.nativeElement.play()
          .catch(() => undefined);
      } else {
        this.stopCamera();
        await this.startCamera();
      }
    }
  }

  protected stopCamera(): void {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;
    const video = this.video()?.nativeElement;
    if (video) video.srcObject = null;
    this.cameraOn.set(false);
  }

  /**
   * Con la cámara abierta se lee solo: un código, en la franja central; una carta, en cuanto se
   * encuentra en la imagen (ADR-152).
   */
  private watch(): void {
    if (this.timer) clearInterval(this.timer);
    this.card.set(null);
    this.passes.set(0);
    this.forced.set(false);
    this.repeated = { id: '', times: 0 };
    if (this.mode() === 'code') {
      this.reader ??= createBarcodeReader();
      this.timer = setInterval(() => void this.tick(), 300);
    } else {
      this.seen = this.named = this.failures = this.shots = 0;
      this.lastLook = Date.now();
      this.heard = { text: '', footer: '' };
      this.best = null;
      this.timer = setInterval(() => this.look(), 150);
      void this.prepare();
    }
  }

  /** El lector (unos 7 MB la primera vez) se carga al abrir la cámara, no con la primera carta. */
  private async prepare(): Promise<void> {
    if (!this.auth.isAuthenticated()) return;
    const stream = this.stream;
    try {
      const { warmUpOcr } = await import('../../shared/scan/ocr');
      await warmUpOcr();
      this.lastLook = Date.now();
      this.ready.set(true);
    } catch {
      this.ready.set(false);
      if (this.stream === stream && this.cameraOn() && this.mode() === 'text') {
        this.finish(null, 'scan.ocrFailed');
      }
    }
  }

  /** Lo que se ve de la cámara, en proporción del fotograma. */
  private view(): Box | undefined {
    return this.zone(this.video());
  }

  /**
   * Varias veces por segundo se busca la carta en el vídeo (barato). En cuanto está quieta, se le
   * hace una foto y se lee esa foto (ADR-158): el vídeo solo sirve para encontrarla.
   */
  private look(): void {
    const video = this.video()?.nativeElement;
    const view = this.view();
    if (!video || !view || video.readyState < 2) return;
    // Mientras se lee una foto el recuadro se queda donde estaba la carta
    if (this.readingCard) return;
    const before = this.card();
    const card = findCardIn(toCanvas(video, view, 480));
    this.card.set(card);
    if (!this.auth.isAuthenticated() || !this.ready()) return;
    // El tiempo cuenta mientras hay una carta delante: con el móvil en la mano aún no se ha empezado
    const now = Date.now();
    if (card) this.seen += Math.min(1000, now - this.lastLook);
    this.lastLook = now;
    // Por si la carta no se llega a ver en ninguna foto: no se sigue sin fin
    if (this.seen > GIVE_UP && this.passes() >= MAX_SHOTS) return this.finish(this.best);
    // Quieta: en dos miradas seguidas está en el mismo sitio
    const still =
      !!card && !!before && Math.abs(card.x - before.x) + Math.abs(card.y - before.y) < 0.04;
    const rested = now - this.lastPass > 300;
    if ((still && rested) || this.forced() || now - this.lastPass > BLIND_SHOT) {
      void this.readCard(video, view);
    }
  }

  private lastPass = 0;
  private lastLook = 0;
  /** Cuánto lleva una carta delante de la cámara. */
  private seen = 0;
  /** Lo último leído: cada lectura se busca junto con la anterior, que una pilla lo que otra no. */
  private heard = { text: '', footer: '' };
  /** Lecturas en las que ya se sabía el nombre. */
  private named = 0;
  /** Fotos leídas en las que se ha encontrado la carta. */
  private shots = 0;
  private best: ScanTextView | null = null;
  /** Huella del dibujo de la última foto (ADR-159): se manda con cada búsqueda de esa foto. */
  private picture: string | null = null;

  /**
   * Una foto de la carta, leída y borrada (ADR-158). Termina en cuanto se sabe qué carta es
   * (ADR-157); si no, tras {@link MAX_SHOTS} fotos se enseña lo que se ha podido saber.
   */
  private async readCard(video: HTMLVideoElement, view: Box): Promise<void> {
    this.readingCard = true;
    this.shooting.set(true);
    // Una de cada tres, sin fiarse de los bordes: a veces lo encontrado es otra cosa
    const trust = this.passes() % 3 !== 2;
    const guide = (trust && this.card()) || GUIDE;
    const stream = this.stream;
    const stale = () => this.stream !== stream || this.mode() !== 'text';
    let cuts: CardCuts | null = null;
    try {
      // La primera, el fotograma (al momento); si con él no basta, la foto de la cámara (ADR-158)
      const photo = await takePhoto(video, stream, view, this.passes() > 0 || this.forced());
      try {
        cuts = cutCard(photo, guide, trust);
      } finally {
        discard(photo);
      }
      if (stale()) return;
      // Antes de leer nada, el dibujo (ADR-159): si se reconoce con seguridad, no hace falta el texto
      this.picture = cuts.picture;
      if (this.picture) {
        const drawn = await this.identify({ text: '', footer: '' });
        if (stale()) return;
        if (this.isSure(drawn)) return this.finish(drawn);
      }
      // Primero el nombre y la franja del número: casi siempre basta, y en un móvil cada una cuesta
      // El nombre, como letra oscura (la mayoría); si no basta, también como letra blanca (ADR-158)
      const first = await this.ocr(
        [{ image: cuts.name, tone: 'dark' }],
        cuts.footers.slice(0, 1),
        'block',
      );
      if (stale()) return;
      let found = await this.identify(first);
      if (stale()) return;
      let sure = this.isSure(found);
      if (!sure) {
        // Si no basta: el nombre como letra blanca y en una franja más alta, y el resto del pie
        const rest = await this.ocr(
          [
            { image: cuts.name, tone: 'light' },
            { image: cuts.title, tone: 'dark' },
          ],
          cuts.footers.slice(1),
          'block',
        );
        if (stale()) return;
        const read = {
          text: clean(first.text + '\n' + rest.text, 2000),
          footer: clean(first.footer + '\n' + rest.footer, 1000),
        };
        found = await this.identify(read);
        if (stale()) return;
        this.heard = read;
        sure = this.isSure(found);
        if (found?.nameFound) this.named++;
        const exact = found?.exactItemId ?? '';
        this.repeated = {
          id: exact,
          times: exact && exact === this.repeated.id ? this.repeated.times + 1 : 1,
        };
        // Sin el nombre, dos fotos con la misma. Si solo se sabe el nombre, se intenta leer el número
        // en otra foto y se pregunta cuál es
        sure ||= (!!exact && this.repeated.times >= 2) || this.named >= 2;
      }
      if (sure) this.finish(found);
      // Solo cuentan las fotos en las que estaba la carta: con el móvil aún en el aire no se ha empezado
      else if (this.forced() || (cuts.exact && ++this.shots >= MAX_SHOTS)) this.finish(this.best);
    } catch (e) {
      if (stale()) return;
      // El lector o la conexión no van: decirlo, en vez de seguir intentándolo sin fin
      if (this.forced() || ++this.failures >= 2) {
        this.finish(null, e instanceof HttpErrorResponse ? problemKey(e) : 'scan.ocrFailed');
      }
    } finally {
      // La foto no se guarda: se borran también sus recortes
      if (cuts) discard(cuts.name, cuts.title, ...cuts.footers);
      this.passes.update((n) => n + 1);
      this.lastPass = Date.now();
      this.readingCard = false;
      this.shooting.set(false);
    }
  }

  private failures = 0;

  /** Busca lo leído, junto con lo de la lectura anterior. */
  private async identify(read: { text: string; footer: string }): Promise<ScanTextView | null> {
    // Sin letras, números ni dibujo no hay nada que buscar (y las búsquedas por minuto tienen límite)
    const empty = !/[a-z]{3}/i.test(read.text) && !/\d{2}/.test(read.footer);
    if (empty && !this.picture) return this.best;
    const found = await this.findText(
      clean(read.text + '\n' + this.heard.text, 2000),
      clean(read.footer + '\n' + this.heard.footer, 1000),
      this.picture,
    );
    if (read.text || read.footer) {
      this.text.set(read.text);
      this.footer.set(read.footer);
    }
    if (
      found?.items.length &&
      (found.seen || found.nameFound || !(this.best?.nameFound || this.best?.seen))
    ) {
      this.best = found;
    }
    return found;
  }

  /** La edición, y además se llama como lo leído o su dibujo es ese con seguridad (ADR-159). */
  private isSure(found: ScanTextView | null): boolean {
    return !!found?.exactItemId && (found.nameFound || found.seen);
  }

  /**
   * Se deja de leer y se enseña lo que haya: la carta, las que pueden ser o que no se ha podido. La
   * cámara se queda abierta, en pausa: volver a abrirla en un móvil cuesta casi un segundo (ADR-158).
   */
  private finish(found: ScanTextView | null, error: string | null = null): void {
    navigator.vibrate?.(80);
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    this.video()?.nativeElement.pause();
    if (found?.items.length) this.showFound(this.text(), this.footer(), found, false);
    this.openResult(found, error);
  }

  private openResult(found: ScanTextView | null, error: string | null = null): void {
    if (this.destroyed) return;
    this.dialog
      .open<CardResult, CardResultData, CardResultAnswer>(CardResult, {
        width: '480px',
        maxWidth: '96vw',
        autoFocus: 'dialog',
        data: {
          items: found?.items ?? [],
          exactId: found?.exactItemId ?? null,
          error,
          signedIn: this.auth.isAuthenticated(),
          search: async (name, number) =>
            (await this.findText(name, footerOf(number)))?.items ?? [],
          add: (item) => this.add(item),
        },
      })
      .afterClosed()
      .subscribe((answer) => {
        if (this.destroyed) return;
        if (answer !== 'again') return this.stopCamera();
        // La siguiente carta, con la cámara que ya estaba abierta si sigue en marcha
        const video = this.video()?.nativeElement;
        if (video && this.stream?.getVideoTracks().some((t) => t.readyState === 'live')) {
          void video.play().catch(() => undefined);
          this.watch();
        } else {
          this.stopCamera();
          void this.startCamera();
        }
      });
  }

  private async tick(): Promise<void> {
    const video = this.video()?.nativeElement;
    if (this.decoding || !video || video.readyState < 2 || !this.reader) return;
    this.decoding = true;
    try {
      const code = await (await this.reader)(toCanvas(video, this.zone(this.codeZone()), 960));
      if (code && this.cameraOn()) {
        navigator.vibrate?.(80);
        this.stopCamera();
        await this.lookupCode(code);
      }
    } finally {
      this.decoding = false;
    }
  }

  /** Parte del fotograma que se ve dentro de un recuadro de la pantalla. */
  private zone(element: ElementRef<HTMLElement> | undefined): Box | undefined {
    const video = this.video()?.nativeElement;
    if (!video || !element) return undefined;
    const box = (e: HTMLElement): Box => {
      const r = e.getBoundingClientRect();
      return { x: r.left, y: r.top, w: r.width, h: r.height };
    };
    return visibleCrop(
      { w: video.videoWidth, h: video.videoHeight },
      box(video),
      box(element.nativeElement),
    );
  }

  /** «Leer la carta»: la siguiente lectura, o la que está en marcha, se enseña tal cual. */
  protected readText(): void {
    this.forced.set(true);
  }

  protected async fromPhoto(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    try {
      const img = await loadImage(file);
      if (this.mode() === 'code') {
        this.busy.set(true);
        this.reader ??= createBarcodeReader();
        const read = await this.reader;
        // Toda la foto y, si no, la franja central (fotos con mucho fondo)
        const code =
          (await read(toCanvas(img, undefined, 1600))) ??
          (await read(toCanvas(img, CODE_STRIP, 1600)));
        this.busy.set(false);
        if (code) {
          await this.lookupCode(code);
        } else {
          this.snack.open(this.i18n.translate('scan.noBarcode'), undefined, { duration: 4000 });
        }
      } else {
        // La carta recortada, como una foto de la cámara (ADR-158); si no se encuentra, la foto
        // entera y las franjas de abajo
        const photo = toCanvas(img, undefined, 3200);
        const cuts = cutCard(photo, GUIDE);
        discard(photo);
        if (cuts.exact) {
          try {
            await this.recognize(
              [
                { image: cuts.name, tone: 'dark' },
                { image: cuts.name, tone: 'light' },
                { image: cuts.title, tone: 'dark' },
              ],
              cuts.footers,
              'block',
              cuts.picture,
            );
          } finally {
            discard(cuts.name, cuts.title, ...cuts.footers);
          }
        } else {
          discard(cuts.name, cuts.title, ...cuts.footers);
          await this.recognize(
            [{ image: toCanvas(img, undefined, 2000), tone: 'gray' }],
            FOOTER_STRIPS.map((strip) => toCanvas(img, strip, 2400)),
            'page',
          );
        }
      }
    } catch {
      this.busy.set(false);
      this.snack.open(this.i18n.translate('scan.noBarcode'), undefined, { duration: 4000 });
    }
  }

  private async recognize(
    names: { image: HTMLCanvasElement | null; tone: TextTone }[],
    footers: HTMLCanvasElement[],
    layout: 'page' | 'block',
    picture: string | null = null,
  ): Promise<void> {
    this.busy.set(true);
    this.progress.set(0);
    try {
      const read = await this.ocr(names, footers, layout, (p) => this.progress.set(p));
      this.busy.set(false);
      const found = await this.lookupText(read.text, read.footer, picture);
      if (found !== undefined) this.openResult(found);
    } catch {
      this.busy.set(false);
      this.snack.open(this.i18n.translate('scan.ocrFailed'), undefined, { duration: 5000 });
    }
  }

  /**
   * Texto del nombre y del pie (una línea tras otra), leído en el dispositivo. Con dos lectores, el
   * nombre y el pie a la vez (ADR-158). Cada recorte del nombre se lee con su color de letra.
   */
  private async ocr(
    names: { image: HTMLCanvasElement | null; tone: TextTone }[],
    footers: HTMLCanvasElement[],
    layout: 'page' | 'block',
    progress?: (p: number) => void,
  ): Promise<{ text: string; footer: string }> {
    const { FOOTER_CONFIDENCE, ocrSlots, readable, recognizeText } =
      await import('../../shared/scan/ocr');
    const slots = ocrSlots();
    const parts = names.filter((n) => n.image);
    const readName = async () => {
      const read: string[] = [];
      for (const [i, { image, tone }] of parts.entries()) {
        const part = await recognizeText(
          readable(image!, 1200, tone),
          (p) => progress?.((i + p) / (2 * parts.length)),
          layout,
          0,
        );
        read.push(part.trim());
      }
      return read.join('\n');
    };
    const readFooters = async () => {
      const lines: string[] = [];
      for (const [i, footer] of footers.entries()) {
        const part = await recognizeText(
          readable(footer, 1600),
          (p) => progress?.(0.5 + (i + p) / (2 * footers.length)),
          'block',
          slots - 1,
          FOOTER_CONFIDENCE,
        );
        lines.push(part.trim());
      }
      return lines.join('\n');
    };
    // Con un solo lector, una tras otra: cada lectura cambia su forma de leer
    const [text, footer] =
      slots > 1
        ? await Promise.all([readName(), readFooters()])
        : [await readName(), await readFooters()];
    return { text: clean(text, 2000), footer: clean(footer, 1000) };
  }

  // --- Búsqueda -------------------------------------------------------------------------

  protected async lookupCode(raw: string): Promise<void> {
    const code = raw.replace(/[\s-]/g, '').toUpperCase();
    if (!code) return;
    this.code.set(code);
    this.picks.set([]);
    await this.run(() =>
      this.api.invoke(findItemsByCode, {
        hobby: this.hobby(),
        section: this.section()?.code,
        code,
      }),
    );
  }

  /** @returns lo encontrado; null si no había nada que buscar; undefined si ha fallado (ya avisado) */
  protected async lookupText(
    rawText: string,
    rawFooter: string,
    picture: string | null = null,
  ): Promise<ScanTextView | null | undefined> {
    const text = clean(rawText, 2000);
    const footer = clean(rawFooter, 1000);
    this.text.set(text);
    this.footer.set(footer);
    this.reading.set(null);
    this.exactId.set(null);
    if (!text && !footer && !picture) return null;
    let result: ScanTextView | undefined;
    await this.run(async () => {
      const found = await this.api.invoke(findItemsByText, this.textQuery(text, footer, picture));
      result = found;
      this.reading.set(found.reading);
      this.exactId.set(found.exactItemId ?? null);
      return found.items;
    });
    return result;
  }

  private textQuery(text: string, footer: string, picture: string | null = null) {
    return {
      body: {
        hobby: this.hobby(),
        section: this.section()?.code,
        text,
        footer,
        ...(picture ? { picture } : {}),
      },
    };
  }

  private async findText(
    text: string,
    footer: string,
    picture: string | null = null,
  ): Promise<ScanTextView | null> {
    return text || footer || picture
      ? this.api.invoke(findItemsByText, this.textQuery(text, footer, picture))
      : null;
  }

  private showFound(text: string, footer: string, found: ScanTextView, scroll = true): void {
    this.text.set(text);
    this.footer.set(footer);
    this.reading.set(found.reading);
    this.exactId.set(found.exactItemId ?? null);
    this.results.set(found.items);
    this.searched.set(true);
    if (scroll) this.show(this.found);
  }

  protected readonly printOf = printOf;

  protected async searchCatalog(q: string): Promise<void> {
    if (!q.trim()) return;
    const s = this.section();
    const page = await this.api.invoke(searchItems, {
      hobby: this.hobby(),
      type: s?.contentType,
      attr: s ? [`${s.attribute}:${s.code}`] : undefined,
      q: q.trim(),
      size: 10,
    });
    this.picks.set(page.content);
  }

  /** Lleva la pantalla a una parte: en un móvil, la carta entera y sus botones casi la llenan. */
  private show(part: () => ElementRef<HTMLElement> | undefined): void {
    afterNextRender(
      () => part()?.nativeElement.scrollIntoView({ block: 'start', behavior: 'smooth' }),
      { injector: this.injector },
    );
  }

  private async run(search: () => Promise<ItemCardView[]>): Promise<void> {
    this.busy.set(true);
    try {
      this.results.set(await search());
      this.searched.set(true);
      this.show(this.found);
    } catch (e) {
      this.results.set([]);
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.busy.set(false);
    }
  }

  // --- Confirmación ---------------------------------------------------------------------

  /** Añade el item a la colección y, si vino de un código, recuerda el código para ese item. */
  protected async add(item: ItemCardView): Promise<boolean> {
    this.adding.set(item.id);
    try {
      const code = this.mode() === 'code' ? this.code() : null;
      if (code) {
        await this.api.invoke(addItemCode, { id: item.id, body: { code } }).catch(() => undefined);
      }
      const s = await this.api.invoke(getMyItem, { itemId: item.id });
      if (s.inCollection) {
        this.snack.open(this.i18n.translate('scan.already', { title: item.title }), undefined, {
          duration: 3000,
        });
        return true;
      }
      const body: UserItemRequest = {
        inCollection: true,
        inWishlist: s.inWishlist,
        wishlistPriority: s.wishlistPriority ?? undefined,
        trackingStatus: s.trackingStatus ?? undefined,
        progress: s.progress,
        quantity: Math.max(1, s.quantity ?? 1),
        condition: (s.condition ?? undefined) as UserItemRequest['condition'],
        acquiredAt: s.acquiredAt ?? undefined,
        purchasePriceCents: s.purchasePriceCents ?? undefined,
        currency: s.currency ?? undefined,
        personalRating: s.personalRating ?? undefined,
        notes: s.notes ?? undefined,
        visibility: (s.visibility ?? undefined) as UserItemRequest['visibility'],
        startedAt: s.startedAt ?? undefined,
        finishedAt: s.finishedAt ?? undefined,
        customAttributes: s.customAttributes,
      };
      await this.api.invoke(saveMyItem, { itemId: item.id, body });
      void this.myItems.reload();
      this.snack.open(this.i18n.translate('scan.added', { title: item.title }), undefined, {
        duration: 3000,
      });
      if (code && !this.results().some((r) => r.id === item.id)) {
        this.results.update((list) => [item, ...list]);
        this.picks.set([]);
      }
      return true;
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
      return false;
    } finally {
      this.adding.set(null);
    }
  }
}
