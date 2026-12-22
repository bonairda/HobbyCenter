import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';

/** Lo que sale ya puesto al apuntar compras, ventas, intercambios y cartas (ADR-206). */
@Component({
  selector: 'hc-record-settings',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    MatSlideToggleModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  template: `
    <form class="form-grid" [formGroup]="form" (ngSubmit)="save()" *transloco="let t">
      <p class="lead">{{ t('settings.record.lead') }}</p>
      <mat-form-field>
        <mat-label>{{ t('attributeForm.currency') }}</mat-label>
        <mat-select formControlName="currency">
          @for (c of preferences.value().currencies; track c) {
            <mat-option [value]="c">{{ c }} · {{ currencyName(c) }}</mat-option>
          }
        </mat-select>
        <mat-hint>{{ t('settings.record.currencyHint') }}</mat-hint>
      </mat-form-field>
      <mat-form-field>
        <mat-label>{{ t('settings.record.cardLanguage') }}</mat-label>
        <mat-select formControlName="cardLanguage">
          <mat-option value="">{{ t('cardLanguage.none') }}</mat-option>
          @for (c of preferences.value().cardLanguages; track c) {
            <mat-option [value]="c">{{ languageName(c) }}</mat-option>
          }
        </mat-select>
        <mat-hint>{{ t('settings.record.cardLanguageHint') }}</mat-hint>
      </mat-form-field>
      <mat-form-field>
        <mat-label>{{ t('ledger.purchase.by') }}</mat-label>
        <mat-select formControlName="splitBy">
          <mat-option value="VALUE">{{ t('ledger.purchase.byValue') }}</mat-option>
          <mat-option value="EQUAL">{{ t('ledger.purchase.byEqual') }}</mat-option>
        </mat-select>
        <mat-hint>{{ t('settings.record.splitHint') }}</mat-hint>
      </mat-form-field>
      <mat-slide-toggle formControlName="updateCollection">{{
        t('settings.record.updateCollection')
      }}</mat-slide-toggle>
      <mat-slide-toggle formControlName="tradesInAccounts">{{
        t('settings.record.tradesInAccounts')
      }}</mat-slide-toggle>
      <div class="save-bar">
        <button mat-flat-button type="submit" [disabled]="saving() || form.pristine">
          {{ t('common.save') }}
        </button>
      </div>
    </form>
  `,
  styles: `
    .lead {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-form-field {
      max-width: 420px;
      margin-bottom: 12px;
    }
    mat-slide-toggle {
      margin: 8px 0;
    }
  `,
})
export class RecordSettings {
  protected readonly preferences = inject(RecordPreferences);
  private readonly language = inject(LanguageService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  protected readonly saving = signal(false);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    currency: 'EUR',
    cardLanguage: '',
    splitBy: 'VALUE',
    updateCollection: true,
    tradesInAccounts: true,
  });

  constructor() {
    void this.preferences.load().then((p) =>
      this.form.reset({
        currency: p.currency,
        cardLanguage: p.cardLanguage ?? '',
        splitBy: p.splitBy,
        updateCollection: p.updateCollection,
        tradesInAccounts: p.tradesInAccounts,
      }),
    );
  }

  protected currencyName(code: string): string {
    return new Intl.DisplayNames([this.language.current()], { type: 'currency' }).of(code) ?? code;
  }

  protected languageName(code: string): string {
    return cardLanguageName(code, this.language.current());
  }

  protected async save(): Promise<void> {
    this.saving.set(true);
    try {
      const v = this.form.getRawValue();
      await this.preferences.save({ ...v, cardLanguage: v.cardLanguage || undefined });
      this.form.markAsPristine();
      this.say('common.saved');
    } catch (e) {
      this.say(problemKey(e));
    } finally {
      this.saving.set(false);
    }
  }

  private say(key: string): void {
    this.snack.open(this.i18n.translate(key), undefined, { duration: 3000 });
  }
}
