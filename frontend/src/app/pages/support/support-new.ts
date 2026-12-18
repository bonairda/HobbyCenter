import { BackLink } from '../../shared/back-link';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { createSupportTicket } from '../../api/fn/support-controller/create-support-ticket';
import { SupportContext } from '../../api/models/support-context';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { isNativeApp } from '../../core/native/platform';
import { KIND_ICONS, isIdea, SUPPORT_KINDS, SupportKind } from './support-bits';

const MAX_IMAGES = 3;

/** Nueva idea, error o petición de ayuda (/support/new?kind=, ADR-122). */
@Component({
  selector: 'hc-support-new',
  imports: [
    BackLink,
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  template: `
    <form *transloco="let t" (ngSubmit)="send()">
      <a mat-button hcBack="/support" class="back">
        <mat-icon>arrow_back</mat-icon>{{ t('support.title') }}
      </a>
      <h1 class="page-title">{{ t('support.newTitle') }}</h1>
      <mat-button-toggle-group
        name="kind"
        [value]="selected()"
        (change)="selected.set($event.value)"
        [attr.aria-label]="t('support.kind')"
        hideSingleSelectionIndicator
      >
        @for (k of kinds; track k) {
          <mat-button-toggle [value]="k">
            <mat-icon aria-hidden="true">{{ icons[k] }}</mat-icon> {{ t('support.kinds.' + k) }}
          </mat-button-toggle>
        }
      </mat-button-toggle-group>
      <p class="hint">{{ t('support.kindHint.' + selected()) }}</p>

      <mat-form-field>
        <mat-label>{{ t('support.subject') }}</mat-label>
        <input matInput name="title" [(ngModel)]="title" maxlength="120" required />
      </mat-form-field>
      <mat-form-field>
        <mat-label>{{ t('support.details') }}</mat-label>
        <textarea
          matInput
          name="body"
          [(ngModel)]="body"
          rows="7"
          maxlength="4000"
          required
        ></textarea>
        <mat-hint>{{ t('support.detailsHint.' + selected()) }}</mat-hint>
      </mat-form-field>

      <div class="images">
        @for (image of images(); track image.id) {
          <div class="image">
            <img [src]="image.url" [alt]="t('support.image', { n: $index + 1 })" />
            <button
              mat-icon-button
              type="button"
              (click)="removeImage(image.id)"
              [attr.aria-label]="t('support.removeImage', { n: $index + 1 })"
            >
              <mat-icon>close</mat-icon>
            </button>
          </div>
        }
        @if (images().length < max) {
          <button mat-stroked-button type="button" (click)="file.click()" [disabled]="uploading()">
            <mat-icon>add_photo_alternate</mat-icon>{{ t('support.addImage') }}
          </button>
        }
        <input #file type="file" accept="image/*" hidden (change)="upload(file)" />
      </div>
      <p class="hint">{{ t('support.privacyHint') }}</p>

      @if (!idea()) {
        <mat-checkbox name="context" [(ngModel)]="withContext">{{
          t('support.context')
        }}</mat-checkbox>
        <p class="hint">
          {{ context.page }} · {{ context.screen }} · {{ context.language }} ·
          {{ t(context.app ? 'support.fromApp' : 'support.fromBrowser') }}
        </p>
      }
      <div class="save-bar">
        <button
          mat-flat-button
          type="submit"
          [disabled]="sending() || uploading() || !title.trim() || !body.trim()"
        >
          <mat-icon>send</mat-icon>{{ t('messages.send') }}
        </button>
      </div>
    </form>
  `,
  styles: `
    form {
      display: flex;
      flex-direction: column;
      max-width: 720px;
    }
    mat-form-field {
      margin-bottom: 12px;
    }
    .back {
      align-self: flex-start;
      margin-left: -12px;
    }
    mat-button-toggle-group {
      flex-wrap: wrap;
      align-self: flex-start;
    }
    .hint {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
      margin: 8px 0 16px;
      overflow-wrap: anywhere;
    }
    .images {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
      margin-top: 12px;
    }
    .image {
      position: relative;
      img {
        height: 96px;
        max-width: 160px;
        object-fit: cover;
        border-radius: var(--hc-radius-sm);
      }
      button {
        position: absolute;
        top: 0;
        right: 0;
        background: var(--mat-sys-surface-container-high);
      }
    }
    .actions {
      display: flex;
      justify-content: flex-end;
    }
  `,
})
export class SupportNew {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  /** ?kind=FEATURE|IMPROVEMENT|BUG|HELP */
  readonly kind = input<string | undefined>();
  protected readonly kinds = SUPPORT_KINDS;
  protected readonly icons = KIND_ICONS;
  protected readonly max = MAX_IMAGES;
  protected readonly selected = signal<SupportKind>('FEATURE');
  protected readonly images = signal<{ id: string; url: string }[]>([]);
  protected readonly uploading = signal(false);
  protected readonly sending = signal(false);
  protected title = '';
  protected body = '';
  protected withContext = true;
  protected readonly context: SupportContext;

  constructor() {
    this.context = {
      page: this.previousPage(),
      screen: `${window.innerWidth}×${window.innerHeight}`,
      language: inject(LanguageService).current(),
      app: isNativeApp(),
      browser: navigator.userAgent.slice(0, 400),
    };
    effect(() => {
      const kind = SUPPORT_KINDS.find((k) => k === this.kind());
      untracked(() => kind && this.selected.set(kind));
    });
  }

  protected idea(): boolean {
    return isIdea(this.selected());
  }

  protected async upload(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.uploading.set(true);
    try {
      const saved = await this.api.invoke(uploadFile, { purpose: 'SUPPORT', body: { file } });
      this.images.update((list) => [...list, { id: saved.id, url: saved.url }]);
    } catch (e) {
      this.error(e);
    } finally {
      this.uploading.set(false);
    }
  }

  protected removeImage(id: string): void {
    this.images.update((list) => list.filter((i) => i.id !== id));
  }

  protected async send(): Promise<void> {
    if (this.sending() || !this.title.trim() || !this.body.trim()) return;
    this.sending.set(true);
    try {
      const { id } = await this.api.invoke(createSupportTicket, {
        body: {
          kind: this.selected(),
          title: this.title.trim(),
          body: this.body.trim(),
          imageIds: this.images().map((i) => i.id),
          context: !this.idea() && this.withContext ? this.context : undefined,
        },
      });
      this.snack.open(this.i18n.translate('support.sent'), undefined, { duration: 4000 });
      await this.router.navigate(['/support', id], { replaceUrl: true });
    } catch (e) {
      this.error(e);
    } finally {
      this.sending.set(false);
    }
  }

  /** La pantalla en la que estaba antes de venir a Ayuda (sin parámetros: pueden ser privados). */
  private previousPage(): string {
    let nav = this.router.currentNavigation() ?? this.router.lastSuccessfulNavigation();
    while (nav) {
      const path = (nav.finalUrl ?? nav.initialUrl).toString().split(/[?#]/)[0];
      if (!path.startsWith('/support')) return path.slice(0, 300);
      nav = nav.previousNavigation;
    }
    return '/support';
  }

  private error(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
  }
}
