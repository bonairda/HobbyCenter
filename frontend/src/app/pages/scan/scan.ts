import { HobbySections } from '../../core/navigation/hobby-sections.service';
import { MyItems } from '../../core/collection/my-items.service';
import {
  Component,
  computed,
  effect,
  ElementRef,
  inject,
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

/** Zona del fotograma donde se busca: franja central (códigos) o franja alta (nombre de la carta). */
const CROPS = {
  code: { x: 0.05, y: 0.3, w: 0.9, h: 0.4 },
  text: { x: 0.06, y: 0.08, w: 0.88, h: 0.2 },
};

/**
 * Añadir items escaneando (/h/:hobby/scan, Fase 17, ADR-059). Código de barras: la cámara
 * lee el código continuamente (o se escribe, o se elige una foto) y se buscan los items con
 * ese código. Carta: se reconoce el texto del recuadro (OCR en el dispositivo) y se buscan
 * los títulos parecidos. El usuario confirma siempre; al añadir un item tras escanear un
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
        <section class="camera" [class.on]="cameraOn()">
          <video #video playsinline muted [attr.aria-label]="t('scan.camera')"></video>
          @if (cameraOn()) {
            <div class="frame" [class.text]="mode() === 'text'"></div>
          } @else {
            <div class="placeholder"><mat-icon>photo_camera</mat-icon></div>
          }
        </section>
        <p class="hint">{{ mode() === 'code' ? t('scan.hintCode') : t('scan.hintText') }}</p>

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
          <form class="manual" (submit)="$event.preventDefault(); lookupText(textInput.value)">
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('scan.recognized') }}</mat-label>
              <textarea matInput #textInput rows="3" maxlength="2000" [value]="text()"></textarea>
              <mat-hint>{{ t('scan.recognizedHint') }}</mat-hint>
            </mat-form-field>
            <button mat-stroked-button type="submit">{{ t('scan.search') }}</button>
          </form>
        }
      }

      @if (searched()) {
        <section class="results" aria-live="polite">
          <h2>
            @if (mode() === 'code' && code()) {
              {{ t('scan.resultsCode', { code: code() }) }}
            } @else {
              {{ t('scan.results') }}
            }
          </h2>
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
            <hc-external-import [hobby]="hobby()" [initialQuery]="eq" />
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
              >{{ i.contentTypeName
              }}{{ i.releaseDate ? ' · ' + i.releaseDate.substring(0, 4) : '' }}</small
            >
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
        left: 6%;
        right: 6%;
        top: 8%;
        height: 20%;
      }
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
      gap: 8px 12px;
      align-items: center;
      max-width: 560px;
      mat-form-field {
        flex: 1;
        min-width: 200px;
      }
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
      object-fit: cover;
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

  private readonly video = viewChild<ElementRef<HTMLVideoElement>>('video');
  protected readonly detail = signal<HobbyDetailView | null>(null);
  protected readonly mode = signal<Mode>('code');
  protected readonly cameraOn = signal(false);
  protected readonly cameraError = signal(false);
  protected readonly busy = signal(false);
  protected readonly progress = signal(0);
  protected readonly code = signal<string | null>(null);
  protected readonly text = signal('');
  protected readonly searched = signal(false);
  protected readonly results = signal<ItemCardView[]>([]);
  protected readonly picks = signal<ItemCardView[]>([]);
  protected readonly adding = signal<string | null>(null);
  protected readonly returnUrl = computed(() => `/h/${this.hobby()}/scan`);
  /** Búsqueda en los proveedores externos: el ISBN si no está en el catálogo, o la primera línea leída. */
  protected readonly externalQuery = computed(() => {
    if (!this.auth.isAuthenticated() || this.results().length > 0) return null;
    if (this.mode() === 'code') {
      const c = this.code();
      return c && isIsbn(c) ? `isbn:${c}` : null;
    }
    return (
      this.text()
        .split('\n')
        .map((l) => l.trim())
        .find((l) => /[a-zA-Z]{3}/.test(l)) ?? null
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
          width: { ideal: 1280 },
          height: { ideal: 720 },
        },
        audio: false,
      });
      const video = this.video()?.nativeElement;
      if (!video) return;
      video.srcObject = this.stream;
      await video.play();
      this.cameraOn.set(true);
      this.watch();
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
      const code = await (await this.reader)(toCanvas(video, CROPS.code, 960));
      if (code && this.cameraOn()) {
        navigator.vibrate?.(80);
        this.stopCamera();
        await this.lookupCode(code);
      }
    } finally {
      this.decoding = false;
    }
  }

  /** Modo carta: reconoce el texto del recuadro del fotograma actual. */
  protected async readText(): Promise<void> {
    const video = this.video()?.nativeElement;
    if (!video) return;
    await this.recognize(toCanvas(video, CROPS.text, 1600));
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
          (await read(toCanvas(img, CROPS.code, 1600)));
        this.busy.set(false);
        if (code) {
          await this.lookupCode(code);
        } else {
          this.snack.open(this.i18n.translate('scan.noBarcode'), undefined, { duration: 4000 });
        }
      } else {
        await this.recognize(toCanvas(img, undefined, 2000));
      }
    } catch {
      this.busy.set(false);
      this.snack.open(this.i18n.translate('scan.noBarcode'), undefined, { duration: 4000 });
    }
  }

  private async recognize(canvas: HTMLCanvasElement): Promise<void> {
    this.busy.set(true);
    this.progress.set(0);
    try {
      const { recognizeText } = await import('../../shared/scan/ocr');
      const text = await recognizeText(canvas, (p) => this.progress.set(p));
      this.text.set(text.trim());
      this.busy.set(false);
      await this.lookupText(text);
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

  protected async lookupText(raw: string): Promise<void> {
    const text = raw.trim();
    this.text.set(text);
    if (!text) return;
    await this.run(() =>
      this.api.invoke(findItemsByText, {
        body: { hobby: this.hobby(), section: this.section()?.code, text },
      }),
    );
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

  private async run(search: () => Promise<ItemCardView[]>): Promise<void> {
    this.busy.set(true);
    try {
      this.results.set(await search());
      this.searched.set(true);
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
