import { SmallImage } from '../../shared/small-image';
import { keepSignals } from '../../core/navigation/back.service';
import {
  CardResult,
  CardResultAnswer,
  CardResultData,
  footerOf,
} from '../../shared/scan/card-result';
import { MatDialog } from '@angular/material/dialog';
import { printOf } from '../../shared/distinction';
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
import { Loading } from '../../shared/loading';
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
import { ScanTextView } from '../../api/models/scan-text-view';
import { cutCard } from '../../shared/scan/card-photo';
import { discard, GUIDE } from '../../shared/scan/card-shot';
import { DESK, LENS } from '../../shared/scan/lens';
import { ScanCamera } from '../../shared/scan/scan-camera';
import { CardScan } from './card-scan';
import type { TextTone } from '../../shared/scan/ocr';
import { ScanReadingView } from '../../api/models/scan-reading-view';
import { UserItemRequest } from '../../api/models/user-item-request';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { ExternalImport } from '../../shared/external-import';
import { NativePhoto } from '../../shared/native-photo';
import {
  BarcodeReader,
  createBarcodeReader,
  isIsbn,
  loadImage,
  toCanvas,
} from '../../shared/scan/barcode';

type Mode = 'code' | 'text';

/** Franja central de una foto, donde suele estar el código de barras. */
const CODE_STRIP = { x: 0.05, y: 0.3, w: 0.9, h: 0.4 };

/**
 * Franjas de abajo a arriba donde puede caer el pie de una carta en una foto, según el margen que
 * quede alrededor. Finas y por separado: cada una con su contraste, sin el dibujo ni el texto.
 */
const FOOTER_STRIPS = [0.9, 0.82, 0.74].map((y) => ({ x: 0, y, w: 1, h: 0.1 }));

function clean(text: string, max: number): string {
  return text
    .trim()
    .replace(/\n{2,}/g, '\n')
    .substring(0, max);
}

/**
 * Añadir items escaneando (/h/:hobby/scan, Fase 17, ADR-059). Código de barras: la cámara
 * lee el código continuamente (o se escribe, o se elige una foto) y se buscan los items con
 * ese código. Las cartas tienen su propia pantalla, para escanear muchas seguidas ({@link CardScan});
 * en los demás hobbies, el nombre se lee de una foto. El usuario confirma siempre; al añadir un item
 * tras escanear un código, el código queda asociado para los siguientes.
 */
@Component({
  selector: 'hc-scan',
  imports: [
    Loading,
    SmallImage,
    NgTemplateOutlet,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
    CardScan,
    ExternalImport,
    NativePhoto,
    ScanCamera,
  ],
  template: `
    <ng-container *transloco="let t">
      <h1 class="page-title">{{ t('scan.title') }}{{ placeName() ? ' · ' + placeName() : '' }}</h1>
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
      } @else if (cards() && mode() === 'text') {
        <hc-card-scan [hobby]="hobby()" [section]="section()?.code" />
      } @else if (detail() || section() === null) {
        <div class="desk">
          <div class="hc-scan-stage eye" [class.full]="camera.full()">
            <hc-scan-camera
              #camera
              [portrait]="mode() === 'text'"
              [autoOpen]="!searched()"
              (opened)="watch()"
            >
              <div class="frame" #codeZone [class.text]="mode() === 'text'"></div>
            </hc-scan-camera>

            <!-- Con la cámara abierta, «Leer» siempre a la vista -->
            <div [class]="camera.on() ? 'save-bar' : 'idle lens'">
              @if (camera.on()) {
                <button mat-icon-button (click)="camera.stop()" [attr.aria-label]="t('scan.stop')">
                  <mat-icon>videocam_off</mat-icon>
                </button>
                @if (mode() === 'text') {
                  <button mat-flat-button (click)="readFrame()" [disabled]="busy()">
                    <mat-icon>document_scanner</mat-icon>{{ t('scan.read') }}
                  </button>
                }
                <button mat-icon-button (click)="photo.click()" [attr.aria-label]="t('scan.photo')">
                  <mat-icon>image</mat-icon>
                </button>
              } @else {
                <mat-icon aria-hidden="true">{{
                  mode() === 'code' ? 'barcode_scanner' : 'center_focus_weak'
                }}</mat-icon>
                <button mat-flat-button (click)="camera.start()">
                  <mat-icon>photo_camera</mat-icon>{{ t(searched() ? 'scan.again' : 'scan.start') }}
                </button>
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
            @if (busy()) {
              @if (progress() > 0) {
                <mat-progress-bar
                  [value]="progress() * 100"
                  [attr.aria-label]="t('common.loading')"
                />
              } @else {
                <hc-loading />
              }
              <p class="hint">{{ mode() === 'text' ? t('scan.reading') : t('scan.searching') }}</p>
            }
          </div>

          <div class="out">
            <p class="hint">{{ mode() === 'code' ? t('scan.hintCode') : t('scan.hintText') }}</p>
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
                  <textarea
                    matInput
                    #textInput
                    rows="2"
                    maxlength="2000"
                    [value]="text()"
                  ></textarea>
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
            <ng-container [ngTemplateOutlet]="finds" />
          </div>
        </div>
      } @else {
        <ng-container [ngTemplateOutlet]="finds" />
      }

      <ng-template #finds>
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
                    <ng-container
                      *ngTemplateOutlet="row; context: { $implicit: i, assign: true }"
                    />
                  }
                </ul>
              </div>
            }
            @if (externalQuery(); as eq) {
              <hc-external-import [hobby]="hobby()" [initialQuery]="eq" [print]="print()" />
            }
          </section>
        }
      </ng-template>

      <ng-template #row let-i let-assign="assign">
        <li>
          @if (i.coverUrl) {
            <img [src]="i.coverUrl | smallImage" alt="" loading="lazy" />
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
  styles: [
    LENS,
    DESK,
    `
      .hint,
      .muted {
        color: var(--mat-sys-on-surface-variant);
      }
      mat-button-toggle-group {
        margin: 8px 0 16px;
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
      .out > .hint {
        margin-top: 0;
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
    `,
  ],
})
export class Scan implements OnDestroy {
  private readonly camera = viewChild(ScanCamera);
  private readonly myItems = inject(MyItems);
  private readonly api = inject(Api);
  private readonly sections = inject(HobbySections);
  protected readonly section = computed(() => this.sections.current(this.hobby()));
  /** El nombre del hobby o, si se divide, el del juego elegido. */
  protected readonly placeName = computed(
    () => this.section()?.label ?? this.detail()?.hobby.name ?? '',
  );
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly auth = inject(AuthService);

  readonly hobby = input.required<string>();

  private readonly injector = inject(Injector);
  private readonly found = viewChild<ElementRef<HTMLElement>>('found');
  private readonly codeZone = viewChild<ElementRef<HTMLElement>>('codeZone');
  protected readonly detail = signal<HobbyDetailView | null>(null);
  /** El hobby es de cartas: se escanean seguidas. */
  protected readonly cards = computed(
    () => !!this.section() || !!this.detail()?.contentTypes.some((c) => c.code === 'CARD'),
  );
  protected readonly mode = signal<Mode>('code');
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

  private reader: Promise<BarcodeReader> | null = null;
  private timer: ReturnType<typeof setInterval> | null = null;
  private decoding = false;
  private destroyed = false;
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
    if (this.timer) clearInterval(this.timer);
    void import('../../shared/scan/ocr').then((m) => m.releaseOcr());
  }

  protected setMode(mode: Mode): void {
    this.mode.set(mode);
    this.searched.set(false);
    this.results.set([]);
    this.picks.set([]);
    this.watch();
  }

  // --- Cámara ---------------------------------------------------------------------------

  /** Con la cámara abierta, un código de barras se lee solo, en la franja central. */
  protected watch(): void {
    if (this.timer) clearInterval(this.timer);
    this.timer = null;
    if (this.mode() !== 'code' || !this.camera()?.on()) return;
    this.reader ??= createBarcodeReader();
    this.timer = setInterval(() => void this.tick(), 300);
  }

  private openResult(found: ScanTextView | null): void {
    if (this.destroyed) return;
    let listed = found?.items ?? [];
    this.dialog
      .open<CardResult, CardResultData, CardResultAnswer>(CardResult, {
        width: '480px',
        maxWidth: '96vw',
        autoFocus: 'dialog',
        data: {
          items: listed,
          exactId: found?.exactItemId ?? null,
          error: null,
          hobby: this.hobby(),
          search: async (name, number) =>
            (listed = (await this.findText(name, footerOf(number)))?.items ?? []),
          add: async (card) => {
            const item = listed.find((i) => i.id === card.id);
            return !!item && this.add(item);
          },
        },
      })
      .afterClosed()
      .subscribe((answer) => {
        if (this.destroyed) return;
        if (answer === 'again') void this.camera()?.start();
        else this.camera()?.stop();
      });
  }

  private async tick(): Promise<void> {
    const camera = this.camera();
    const video = camera?.video;
    if (this.decoding || !camera || !video || !this.reader) return;
    this.decoding = true;
    try {
      const zone = camera.crop(this.codeZone()?.nativeElement);
      const code = await (await this.reader)(toCanvas(video, zone, 960));
      if (code && camera.on()) {
        navigator.vibrate?.(80);
        camera.stop();
        await this.lookupCode(code);
      }
    } finally {
      this.decoding = false;
    }
  }

  /** «Leer la carta»: lo que se ve en este momento. */
  protected async readFrame(): Promise<void> {
    const camera = this.camera();
    if (camera?.video) await this.readPhoto(toCanvas(camera.video, camera.crop(), 3200));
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
        await this.readPhoto(toCanvas(img, undefined, 3200));
      }
    } catch {
      this.busy.set(false);
      this.snack.open(this.i18n.translate('scan.noBarcode'), undefined, { duration: 4000 });
    }
  }

  /** La carta recortada; si no se encuentra, la foto entera y las franjas de abajo. */
  private async readPhoto(photo: HTMLCanvasElement): Promise<void> {
    const cuts = cutCard(photo, GUIDE);
    try {
      if (cuts.exact) {
        await this.recognize(
          [
            { image: cuts.name, tone: 'dark' },
            { image: cuts.name, tone: 'light' },
            { image: cuts.title, tone: 'dark' },
          ],
          cuts.footers,
          'block',
        );
      } else {
        await this.recognize(
          [{ image: toCanvas(photo, undefined, 2000), tone: 'gray' }],
          FOOTER_STRIPS.map((strip) => toCanvas(photo, strip, 2400)),
          'page',
        );
      }
    } finally {
      discard(photo, cuts.name, cuts.title, ...cuts.footers);
    }
  }

  private async recognize(
    names: { image: HTMLCanvasElement | null; tone: TextTone }[],
    footers: HTMLCanvasElement[],
    layout: 'page' | 'block',
  ): Promise<void> {
    this.busy.set(true);
    this.progress.set(0);
    try {
      const read = await this.ocr(names, footers, layout, (p) => this.progress.set(p));
      this.busy.set(false);
      const found = await this.lookupText(read.text, read.footer);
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
  ): Promise<ScanTextView | null | undefined> {
    const text = clean(rawText, 2000);
    const footer = clean(rawFooter, 1000);
    this.text.set(text);
    this.footer.set(footer);
    this.reading.set(null);
    this.exactId.set(null);
    if (!text && !footer) return null;
    let result: ScanTextView | undefined;
    await this.run(async () => {
      const found = await this.api.invoke(findItemsByText, this.textQuery(text, footer));
      result = found;
      this.reading.set(found.reading);
      this.exactId.set(found.exactItemId ?? null);
      return found.items;
    });
    return result;
  }

  private textQuery(text: string, footer: string) {
    return {
      body: {
        hobby: this.hobby(),
        section: this.section()?.code,
        text,
        footer,
      },
    };
  }

  private async findText(text: string, footer: string): Promise<ScanTextView | null> {
    return text || footer ? this.api.invoke(findItemsByText, this.textQuery(text, footer)) : null;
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
