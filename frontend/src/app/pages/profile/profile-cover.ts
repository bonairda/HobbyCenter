import { booleanAttribute, Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../api/api';
import { uploadFile } from '../../api/fn/files-controller/upload-file';
import { updateMyProfileLook } from '../../api/fn/me-controller/update-my-profile-look';
import { ProfileLookRequest } from '../../api/models/profile-look-request';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { Avatar } from '../../shared/avatar';
import { CropData, CropDialog } from '../../shared/crop-dialog';
import { NativePhoto } from '../../shared/native-photo';
import { FramesDialog } from './frames-dialog';

/**
 * Banner y foto del perfil (ADR-314). En el propio se cambian ahí mismo; en ese caso lo que se
 * enseña sale de la sesión, así la cabecera de la web cambia a la vez.
 */
@Component({
  selector: 'hc-profile-cover',
  imports: [Avatar, MatButtonModule, MatIconModule, MatMenuModule, NativePhoto, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <div
        class="banner"
        [class.empty]="!look().bannerUrl"
        [style.background-image]="look().bannerUrl ? 'url(' + look().bannerUrl + ')' : null"
      >
        @if (editable()) {
          @if (look().bannerUrl) {
            <button
              mat-icon-button
              class="edit"
              [matMenuTriggerFor]="bannerMenu"
              [disabled]="busy()"
              [attr.aria-label]="t('profile.look.banner')"
            >
              <mat-icon>photo_camera</mat-icon>
            </button>
          } @else {
            <button mat-button class="edit" [disabled]="busy()" (click)="bannerFile.click()">
              <mat-icon>photo_camera</mat-icon>{{ t('profile.look.addBanner') }}
            </button>
          }
          <mat-menu #bannerMenu="matMenu">
            <button mat-menu-item (click)="bannerFile.click()">
              <mat-icon>photo_camera</mat-icon>{{ t('profile.look.changeBanner') }}
            </button>
            <button mat-menu-item (click)="save({ bannerFileId: undefined })">
              <mat-icon>delete</mat-icon>{{ t('profile.look.removeBanner') }}
            </button>
          </mat-menu>
          <input
            #bannerFile
            type="file"
            hcNativePhoto
            accept="image/png,image/jpeg,image/gif,image/webp"
            hidden
            (change)="pick($event, 'BANNER')"
          />
        }
      </div>
      <div class="head">
        @if (editable()) {
          <button
            type="button"
            class="photo"
            [matMenuTriggerFor]="photoMenu"
            [disabled]="busy()"
            [attr.aria-label]="t('profile.look.photo')"
          >
            <hc-avatar
              [url]="look().avatarUrl"
              [name]="name()"
              [frame]="look().avatarFrame"
              [size]="96"
            />
            <span class="cam"><mat-icon>photo_camera</mat-icon></span>
          </button>
          <mat-menu #photoMenu="matMenu">
            <button mat-menu-item (click)="photoFile.click()">
              <mat-icon>photo_camera</mat-icon>{{ t('profile.look.changePhoto') }}
            </button>
            <button mat-menu-item (click)="chooseFrame()">
              <mat-icon>military_tech</mat-icon>{{ t('profile.look.frame') }}
            </button>
            @if (look().avatarUrl) {
              <button mat-menu-item (click)="save({ avatarFileId: undefined })">
                <mat-icon>delete</mat-icon>{{ t('profile.look.removePhoto') }}
              </button>
            }
          </mat-menu>
          <input
            #photoFile
            type="file"
            hcNativePhoto
            accept="image/png,image/jpeg,image/gif,image/webp"
            hidden
            (change)="pick($event, 'AVATAR')"
          />
        } @else {
          <hc-avatar
            class="photo"
            [url]="look().avatarUrl"
            [name]="name()"
            [frame]="look().avatarFrame"
            [size]="96"
          />
        }
        <div class="names"><ng-content /></div>
      </div>
    </ng-container>
  `,
  styles: `
    .banner {
      position: relative;
      aspect-ratio: 4 / 1;
      min-height: 112px;
      max-height: 260px;
      width: 100%;
      background:
        center / cover no-repeat,
        var(--mat-sys-surface-container-highest);
    }
    /* Sin imagen, solo un toque de color: no hace falta que ocupe */
    .banner.empty {
      aspect-ratio: auto;
      min-height: 0;
      height: 88px;
      background: linear-gradient(
        135deg,
        var(--mat-sys-primary-container),
        var(--mat-sys-tertiary-container)
      );
    }
    .edit {
      position: absolute;
      top: 8px;
      right: 8px;
      color: var(--mat-sys-on-surface);
      background: color-mix(in srgb, var(--mat-sys-surface) 78%, transparent);
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: 4px 20px;
      padding: 0 24px;
    }
    .photo {
      position: relative;
      margin-top: -44px;
      flex: none;
    }
    button.photo {
      padding: 0;
      border: 0;
      border-radius: 50%;
      background: none;
      color: inherit;
      font: inherit;
      cursor: pointer;
      &:focus-visible {
        outline: 3px solid var(--mat-sys-primary);
        outline-offset: 8px;
      }
    }
    .cam {
      position: absolute;
      right: -2px;
      bottom: -2px;
      display: grid;
      place-items: center;
      width: 32px;
      height: 32px;
      border-radius: 50%;
      border: 2px solid var(--mat-sys-surface);
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      mat-icon {
        width: 18px;
        height: 18px;
        font-size: 18px;
      }
    }
    .names {
      flex: 1 1 180px;
      min-width: 0;
      padding-top: 8px;
      overflow-wrap: anywhere;
    }
    @media (max-width: 599px) {
      .head {
        padding: 0 16px;
      }
    }
  `,
})
export class ProfileCover {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  readonly name = input.required<string>();
  readonly avatarUrl = input<string | null | undefined>();
  readonly bannerUrl = input<string | null | undefined>();
  readonly frame = input<string | null | undefined>();
  readonly editable = input(false, { transform: booleanAttribute });
  protected readonly busy = signal(false);
  protected readonly look = computed(() =>
    this.editable()
      ? this.auth.me()!.profile
      : { avatarUrl: this.avatarUrl(), bannerUrl: this.bannerUrl(), avatarFrame: this.frame() },
  );

  protected async pick(event: Event, purpose: 'AVATAR' | 'BANNER'): Promise<void> {
    const input = event.target as HTMLInputElement;
    let file = input.files?.[0];
    input.value = '';
    if (!file) return;
    // Un GIF se sube entero: recortarlo lo dejaría quieto
    if (file.type !== 'image/gif') {
      const data: CropData =
        purpose === 'AVATAR'
          ? { file, width: 512, height: 512, round: true }
          : { file, width: 1600, height: 400 };
      file = await firstValueFrom(
        this.dialog.open<CropDialog, CropData, File>(CropDialog, { data }).afterClosed(),
      );
      if (!file) return;
    }
    this.busy.set(true);
    try {
      const { id } = await this.api.invoke(uploadFile, { purpose, body: { file } });
      await this.save(purpose === 'AVATAR' ? { avatarFileId: id } : { bannerFileId: id });
    } catch (e) {
      this.fail(e);
    } finally {
      this.busy.set(false);
    }
  }

  async chooseFrame(): Promise<void> {
    const frame = await firstValueFrom(
      this.dialog.open<FramesDialog, void, string>(FramesDialog, { width: '640px' }).afterClosed(),
    );
    if (frame !== undefined) await this.save({ avatarFrame: frame || undefined });
  }

  /** Cambia solo lo que se pasa; el servidor recibe siempre las tres cosas. */
  protected async save(change: ProfileLookRequest): Promise<void> {
    const { avatarFileId, bannerFileId, avatarFrame } = this.auth.me()!.profile;
    try {
      const profile = await this.api.invoke(updateMyProfileLook, {
        body: { avatarFileId, bannerFileId, avatarFrame, ...change },
      });
      this.auth.me.set({ ...this.auth.me()!, profile });
    } catch (e) {
      this.fail(e);
    }
  }

  private fail(e: unknown): void {
    this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
  }
}
