import { Component, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { RecordPreferences } from '../../core/collection/record-preferences.service';
import { problemKey } from '../../core/errors/problem';
import { LanguageService } from '../../core/i18n/language.service';
import { cardLanguageName } from '../../shared/card-language';
import { autoSave } from '../../shared/auto-save';

/** Lo que sale ya puesto al apuntar compras, ventas, intercambios y cartas (ADR-206). */
@Component({
  selector: 'hc-record-settings',
  imports: [
    MatFormFieldModule,
    MatSelectModule,
    MatSlideToggleModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  template: `
    <form class="form-grid" [formGroup]="form" *transloco="let t">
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
      <mat-slide-toggle formControlName="keepWished">{{
        t('settings.record.keepWished')
      }}</mat-slide-toggle>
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
  protected readonly form = inject(FormBuilder).nonNullable.group({
    currency: 'EUR',
    cardLanguage: '',
    splitBy: 'VALUE',
    updateCollection: true,
    tradesInAccounts: true,
    keepWished: false,
  });

  constructor() {
    const changed = autoSave(() => this.save());
    const watch = this.form.valueChanges.pipe(takeUntilDestroyed());
    void this.preferences.load().then((p) => {
      this.form.reset({
        currency: p.currency,
        cardLanguage: p.cardLanguage ?? '',
        splitBy: p.splitBy,
        updateCollection: p.updateCollection,
        tradesInAccounts: p.tradesInAccounts,
        keepWished: p.keepWished,
      });
      watch.subscribe(changed);
    });
  }

  protected currencyName(code: string): string {
    return new Intl.DisplayNames([this.language.current()], { type: 'currency' }).of(code) ?? code;
  }

  protected languageName(code: string): string {
    return cardLanguageName(code, this.language.current());
  }

  private async save(): Promise<void> {
    try {
      const v = this.form.getRawValue();
      await this.preferences.save({ ...v, cardLanguage: v.cardLanguage || undefined });
      this.say('common.saved');
    } catch (e) {
      this.say(problemKey(e));
    }
  }

  private say(key: string): void {
    this.snack.open(this.i18n.translate(key), undefined, { duration: 3000 });
  }
}
