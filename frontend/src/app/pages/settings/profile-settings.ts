import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { updateMyProfile } from '../../api/fn/me-controller/update-my-profile';
import { ProfileView } from '../../api/models/profile-view';
import { AuthService } from '../../core/auth/auth.service';
import { ProfileCover } from '../profile/profile-cover';
import { problemKey } from '../../core/errors/problem';

@Component({
  selector: 'hc-profile-settings',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    ProfileCover,
  ],
  template: `
    <hc-profile-cover class="cover" [name]="form.controls.displayName.value" editable />
    <form class="form-grid" [formGroup]="form" (ngSubmit)="save()" *transloco="let t">
      <mat-form-field>
        <mat-label>{{ t('settings.profile.displayName') }}</mat-label>
        <input matInput formControlName="displayName" maxlength="60" required />
      </mat-form-field>
      <mat-form-field>
        <mat-label>{{ t('settings.profile.bio') }}</mat-label>
        <textarea matInput formControlName="bio" rows="4" maxlength="500"></textarea>
        <mat-hint align="end">{{ form.controls.bio.value.length }}/500</mat-hint>
      </mat-form-field>
      <mat-form-field>
        <mat-label>{{ t('settings.profile.location') }}</mat-label>
        <input matInput formControlName="location" maxlength="100" />
      </mat-form-field>
      <mat-form-field>
        <mat-label>{{ t('settings.profile.visibility') }}</mat-label>
        <mat-select formControlName="visibility">
          @for (v of visibilities; track v) {
            <mat-option [value]="v">{{ t('settings.profile.visibilities.' + v) }}</mat-option>
          }
        </mat-select>
      </mat-form-field>
      <a mat-button class="public" [routerLink]="['/u', username]">{{
        t('settings.profile.viewPublic')
      }}</a>
      <!-- Solo cuando hay algo que guardar (ADR-306) -->
      @if (form.dirty) {
        <div class="save-bar">
          <button mat-flat-button type="submit" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </div>
      }
    </form>
  `,
  styles: `
    .cover {
      display: block;
      margin-bottom: 20px;
      overflow: hidden;
      border-radius: var(--hc-radius);
    }
  `,
})
export class ProfileSettings {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);

  protected readonly visibilities: ProfileView['visibility'][] = ['PUBLIC', 'FRIENDS', 'PRIVATE'];
  protected readonly username = this.auth.me()!.username;
  private readonly profile = this.auth.me()!.profile;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    displayName: [this.profile.displayName, [Validators.required, Validators.maxLength(60)]],
    bio: [this.profile.bio ?? '', Validators.maxLength(500)],
    location: [this.profile.location ?? '', Validators.maxLength(100)],
    visibility: [this.profile.visibility],
  });
  protected readonly saving = signal(false);

  async save(): Promise<void> {
    if (this.form.invalid) return;
    this.saving.set(true);
    try {
      const v = this.form.getRawValue();
      const profile = await this.api.invoke(updateMyProfile, {
        body: { ...v, bio: v.bio || undefined, location: v.location || undefined },
      });
      const me = this.auth.me()!;
      this.auth.me.set({ ...me, profile });
      this.form.markAsPristine();
      this.snack.open(this.i18n.translate('common.saved'), undefined, { duration: 2500 });
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.saving.set(false);
    }
  }
}
