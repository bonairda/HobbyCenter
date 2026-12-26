import { DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, model, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { countAudience } from '../../api/fn/broadcasts-controller/count-audience';
import { listAudienceSegments } from '../../api/fn/broadcasts-controller/list-audience-segments';
import { listActiveHobbies } from '../../api/fn/public-config-controller/list-active-hobbies';
import { BroadcastAudienceView } from '../../api/models/broadcast-audience-view';
import { BroadcastSegment } from '../../api/models/broadcast-segment';
import { HobbyView } from '../../api/models/hobby-view';
import { SegmentInfo } from '../../api/models/segment-info';
import { LanguageService } from '../../core/i18n/language.service';

/**
 * Para quién es algo (ADR-091): grupos que se combinan y cuántas personas salen. Lo usan los envíos y los
 * sorteos. `valid` es falso mientras a un grupo le falte elegir algo.
 */
@Component({
  selector: 'hc-audience-editor',
  imports: [
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  template: `
    <fieldset *transloco="let t">
      <legend>{{ t('admin.broadcasts.who') }}</legend>
      <p class="muted">{{ t('admin.broadcasts.whoLead') }}</p>
      @for (s of segments(); track $index; let i = $index) {
        <div class="segment">
          <mat-form-field subscriptSizing="dynamic">
            <mat-label>{{ t('admin.broadcasts.segment') }}</mat-label>
            <mat-select
              [ngModel]="s.key"
              (ngModelChange)="set(i, { key: $event })"
              name="key{{ i }}"
            >
              @for (o of infos(); track o.key) {
                <mat-option [value]="o.key">{{
                  t('admin.broadcasts.segments.' + o.key)
                }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (paramOf(s.key); as kind) {
            <mat-form-field subscriptSizing="dynamic">
              <mat-label>{{ t('admin.broadcasts.param.' + kind) }}</mat-label>
              <mat-select
                [ngModel]="s.param"
                (ngModelChange)="set(i, { key: s.key, param: $event })"
                name="param{{ i }}"
              >
                @switch (kind) {
                  @case ('HOBBY') {
                    @for (h of hobbies(); track h.slug) {
                      <mat-option [value]="h.slug">{{ h.name }}</mat-option>
                    }
                  }
                  @case ('LANGUAGE') {
                    <mat-option value="es">Español</mat-option>
                    <mat-option value="en">English</mat-option>
                  }
                  @case ('DAYS') {
                    @for (d of ['7', '30', '90']; track d) {
                      <mat-option [value]="d">{{
                        t('admin.broadcasts.lastDays', { days: d })
                      }}</mat-option>
                    }
                  }
                }
              </mat-select>
            </mat-form-field>
          }
          <button
            mat-icon-button
            type="button"
            (click)="remove(i)"
            [attr.aria-label]="t('admin.broadcasts.removeSegment')"
          >
            <mat-icon>close</mat-icon>
          </button>
        </div>
      }
      <button mat-button type="button" (click)="add()">
        <mat-icon>add</mat-icon>{{ t('admin.broadcasts.addSegment') }}
      </button>
      @if (audience(); as a) {
        <p class="count" role="status">
          <mat-icon aria-hidden="true">groups</mat-icon>
          {{
            t('admin.broadcasts.people', { n: (a.recipients | number: undefined : lang.current()) })
          }}
        </p>
      }
    </fieldset>
  `,
  styles: `
    fieldset {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-radius);
      padding: 8px 12px 12px;
      margin: 8px 0 0;
      legend {
        font: var(--mat-sys-label-large);
        padding: 0 4px;
      }
      p {
        margin: 4px 0;
      }
    }
    .muted {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .segment {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      align-items: center;
      margin: 6px 0;
    }
    .count {
      display: flex;
      align-items: center;
      gap: 8px;
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-primary);
    }
  `,
})
export class AudienceEditor {
  private readonly api = inject(Api);
  protected readonly lang = inject(LanguageService);

  readonly segments = model.required<BroadcastSegment[]>();
  protected readonly infos = signal<SegmentInfo[]>([]);
  protected readonly hobbies = signal<HobbyView[]>([]);
  readonly audience = signal<BroadcastAudienceView | null>(null);
  readonly valid = computed(() => this.segments().every((s) => !this.paramOf(s.key) || !!s.param));
  private debounce: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    this.api
      .invoke(listAudienceSegments)
      .then((s) => this.infos.set(s.filter((x) => x.key !== 'ALL')))
      .catch(() => this.infos.set([]));
    this.api
      .invoke(listActiveHobbies)
      .then((h) => this.hobbies.set(h))
      .catch(() => this.hobbies.set([]));
    effect(() => {
      const segments = this.segments();
      const valid = this.valid();
      untracked(() => this.count(valid ? segments : null));
    });
  }

  protected paramOf(key: string): string | null {
    return this.infos().find((s) => s.key === key)?.param ?? null;
  }

  protected set(index: number, segment: BroadcastSegment): void {
    this.segments.update((list) => list.map((s, i) => (i === index ? segment : s)));
  }

  protected add(): void {
    this.segments.update((list) => [...list, { key: 'NEW_ACCOUNTS' }]);
  }

  protected remove(index: number): void {
    this.segments.update((list) => list.filter((_, i) => i !== index));
  }

  private count(segments: BroadcastSegment[] | null): void {
    clearTimeout(this.debounce);
    if (!segments) return this.audience.set(null);
    this.debounce = setTimeout(() => {
      this.api
        .invoke(countAudience, { body: segments })
        .then((a) => this.audience.set(a))
        .catch(() => this.audience.set(null));
    }, 250);
  }
}
