import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import {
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

/**
 * Añadir items escaneando (/h/:hobby/scan, Fase 17, ADR-059). Código de barras: la cámara
 * lee el código continuamente (o se escribe, o se elige una foto) y se buscan los items con
 * ese código. Carta: se encuadra entera y se leen (OCR en el dispositivo) el nombre, arriba, y la
 * colección, el número y el año, abajo, que dicen qué impresión es (ADR-127). El usuario confirma siempre; al añadir un item tras escanear un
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

      @if (mode() === 'text' && !auth.isAuthenticated()) {
        <p class="notice">
          <a mat-button routerLink="/login" [queryParams]="{ returnUrl: returnUrl() }"
            ><mat-icon>login</mat-icon>{{ t('scan.loginForText') }}</a
          >
        </p>
      } @else {
        <p class="hint">{{ mode() === 'code' ? t('scan.hintCode') : t('scan.hintText') }}</p>
        <section #camera class="camera" [class.on]="cameraOn()" [class.card]="mode() === 'text'">
          <video #video playsinline muted [attr.aria-label]="t('scan.camera')"></video>
          @if (cameraOn()) {
            @if (mode() === 'code') {
              <div class="frame" #codeZone></div>
            } @else {
              <div class="frame text">
                <div class="zone name" #nameZone>
                  <span>{{ t('scan.zoneName') }}</span>
                </div>
                <div class="zone footer" #footerZone>
                  <span>{{ t('scan.zoneFooter') }}</span>
                </div>
              </div>
            }
          } @else {
            <div class="placeholder"><mat-icon>photo_camera</mat-icon></div>
          }
        </section>

        <div class="buttons">
          @if (cameraOn()) {
            <button mat-stroked-button (click)="stopCamera()">
              <mat-icon>videocam_off</mat-icon>{{ t('scan.stop') }}
            </button>
            @if (mode() === 'text') {
              <button mat-flat-button (click)="readText()" [disabled]="busy()">
                <mat-icon>document_scanner</mat-icon>{{ t('scan.read') }}
              </button>
            }
          } @else {
            <button mat-flat-button (click)="startCamera()">
              <mat-icon>photo_camera</mat-icon>{{ t('scan.start') }}
            </button>
          }
          <button mat-stroked-button (click)="photo.click()">
            <mat-icon>image</mat-icon>{{ t('scan.photo') }}
          </button>
          <input
            #photo
            type="file"
            hidden
            hcNativePhoto
            accept="image/*"
            (change)="fromPhoto($event)"
          />
        </div>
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
        display: none;
      }
      &.on video {
        display: block;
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
        top: 2%;
        height: 96%;
        aspect-ratio: 63 / 88;
        translate: -50%;
      }
    }
    .zone {
      position: absolute;
      left: 3%;
      right: 3%;
      border: 2px dashed var(--mat-sys-primary);
      border-radius: var(--hc-radius-sm);
      span {
        position: absolute;
        right: 0;
        padding: 0 6px;
        border-radius: var(--hc-radius-sm);
        background: var(--mat-sys-primary);
        color: var(--mat-sys-on-primary);
        font: var(--mat-sys-label-small);
      }
      &.name {
        top: 2.5%;
        height: 10%;
        span {
          top: 100%;
        }
      }
      &.footer {
        bottom: 1%;
        height: 10%;
        span {
          bottom: 100%;
        }
      }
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
  private readonly nameZone = viewChild<ElementRef<HTMLElement>>('nameZone');
  private readonly footerZone = viewChild<ElementRef<HTMLElement>>('footerZone');
  protected readonly detail = signal<HobbyDetailView | null>(null);
  protected readonly mode = signal<Mode>('code');
  protected readonly cameraOn = signal(false);
  protected readonly cameraError = signal(false);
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

  constructor() {
    effect(() => {
      const slug = this.hobby();
      untracked(() => {
        this.api
          .invoke(getActiveHobby, { slug })
          .then((d) => this.detail.set(d))
          .catch(() => this.detail.set(null));
      });
    });
    // Un hobby dividido en juegos es de cartas: no llevan código de barras
    effect(() => {
      if (this.section()) untracked(() => this.mode.set('text'));
    });
  }

  ngOnDestroy(): void {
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
    this.cameraError.set(false);
    try {
      this.stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: { ideal: 'environment' },
          // El pie de una carta es letra de 1 mm: cuanta más resolución, mejor
          width: { ideal: 2560 },
          height: { ideal: 1440 },
        },
        audio: false,
      });
      const video = this.video()?.nativeElement;
      if (!video) return;
      video.srcObject = this.stream;
      await video.play();
      this.cameraOn.set(true);
      this.watch();
      this.show(this.camera);
    } catch {
      this.stopCamera();
      this.cameraError.set(true);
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

  /** En modo código, lee la franja central varias veces por segundo hasta encontrar uno. */
  private watch(): void {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    if (this.mode() !== 'code') return;
    this.reader ??= createBarcodeReader();
    this.timer = setInterval(() => void this.tick(), 300);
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

  /** Modo carta: lee el nombre y el pie en los recuadros del fotograma actual. */
  protected async readText(): Promise<void> {
    const video = this.video()?.nativeElement;
    if (!video) return;
    await this.recognize(
      toCanvas(video, this.zone(this.nameZone()), 2400),
      [toCanvas(video, this.zone(this.footerZone()), 2400)],
      'block',
    );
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
        await this.recognize(
          toCanvas(img, undefined, 2000),
          FOOTER_STRIPS.map((strip) => toCanvas(img, strip, 2400)),
          'page',
        );
      }
    } catch {
      this.busy.set(false);
      this.snack.open(this.i18n.translate('scan.noBarcode'), undefined, { duration: 4000 });
    }
  }

  private async recognize(
    name: HTMLCanvasElement,
    footers: HTMLCanvasElement[],
    layout: 'page' | 'block',
  ): Promise<void> {
    this.busy.set(true);
    this.progress.set(0);
    try {
      const { readable, recognizeText } = await import('../../shared/scan/ocr');
      const text = await recognizeText(
        readable(name, 1200),
        (p) => this.progress.set(p / 2),
        layout,
      );
      const lines: string[] = [];
      for (const [i, footer] of footers.entries()) {
        const part = await recognizeText(
          readable(footer, 2400),
          (p) => this.progress.set(0.5 + (i + p) / (2 * footers.length)),
          'block',
        );
        lines.push(part.trim());
      }
      const bottom = lines.join('\n');
      this.busy.set(false);
      await this.lookupText(text, bottom);
    } catch {
      this.busy.set(false);
      this.snack.open(this.i18n.translate('scan.ocrFailed'), undefined, { duration: 5000 });
    }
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

  protected async lookupText(rawText: string, rawFooter: string): Promise<void> {
    const text = rawText.trim().substring(0, 2000);
    const footer = rawFooter
      .trim()
      .replace(/\n{2,}/g, '\n')
      .substring(0, 1000);
    this.text.set(text);
    this.footer.set(footer);
    this.reading.set(null);
    this.exactId.set(null);
    if (!text && !footer) return;
    await this.run(async () => {
      const found = await this.api.invoke(findItemsByText, {
        body: { hobby: this.hobby(), section: this.section()?.code, text, footer },
      });
      this.reading.set(found.reading);
      this.exactId.set(found.exactItemId ?? null);
      return found.items;
    });
  }

  /** «Foundations · n.º 284», si el item es una carta. */
  protected printOf(item: ItemCardView): string {
    const { set, collectorNumber } = item.attributes as {
      set?: string;
      collectorNumber?: string;
    };
    return set ? set + (collectorNumber ? ' · n.º ' + collectorNumber : '') : '';
  }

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
  protected async add(item: ItemCardView): Promise<void> {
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
        return;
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
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
    } finally {
      this.adding.set(null);
    }
  }
}
