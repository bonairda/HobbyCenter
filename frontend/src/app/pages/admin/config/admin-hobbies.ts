import { CdkDrag, CdkDropList, moveItemInArray } from '@angular/cdk/drag-drop';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { listHobbyMenu } from '../../../api/fn/hobby-menu-controller/list-hobby-menu';
import { updateHobbyMenuEntry } from '../../../api/fn/hobby-menu-controller/update-hobby-menu-entry';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../../api/api';
import { createHobby } from '../../../api/fn/admin-config-controller/create-hobby';
import { listHobbies } from '../../../api/fn/admin-config-controller/list-hobbies';
import { orderHobbies } from '../../../api/fn/admin-config-controller/order-hobbies';
import { AdminHobbyView } from '../../../api/models/admin-hobby-view';
import { AuthService } from '../../../core/auth/auth.service';
import { LanguageService } from '../../../core/i18n/language.service';
import { NavigationService } from '../../../core/navigation/navigation.service';
import { problemCode, problemKey } from '../../../core/errors/problem';
import { Grip } from '../../../shared/grip';
import { I18nInput, I18nText, i18nText } from '../../../shared/i18n-input';

import { EmptyState } from '../../../shared/states';
@Component({
  selector: 'hc-admin-hobbies',
  imports: [
    CdkDrag,
    CdkDropList,
    Grip,
    MatCheckboxModule,
    EmptyState,
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
    I18nInput,
  ],
  template: `
    <ng-container *transloco="let t">
      <div class="title-row">
        <h1 class="page-title">{{ t('admin.hobbies.title') }}</h1>
        @if (canWrite && !creating()) {
          <button mat-flat-button (click)="creating.set(true)">
            <mat-icon>add</mat-icon>{{ t('admin.hobbies.new') }}
          </button>
        }
      </div>

      @if (creating()) {
        <mat-card appearance="outlined" class="create">
          <mat-card-content>
            <h2>{{ t('admin.hobbies.new') }}</h2>
            @if (error(); as code) {
              <div class="notice error" role="alert">{{ t('errors.' + code) }}</div>
            }
            <mat-form-field class="full-width">
              <mat-label>{{ t('admin.common.slug') }}</mat-label>
              <input matInput [(ngModel)]="slug" placeholder="gaming" />
              <mat-hint>{{ t('admin.common.slugHint') }}</mat-hint>
            </mat-form-field>
            <hc-i18n-input [label]="t('admin.common.name')" [(value)]="name" />
            <!-- Escanear solo donde los productos llevan código de barras o se reconocen (ADR-114) -->
            <mat-checkbox [(ngModel)]="scannable">{{ t('admin.hobbies.scannable') }}</mat-checkbox>
            <p class="hint">{{ t('admin.hobbies.scannableHint') }}</p>
            <div class="actions">
              <button mat-flat-button (click)="create()" [disabled]="!slug || !name['es']">
                {{ t('admin.common.create') }}
              </button>
              <button mat-button (click)="creating.set(false)">{{ t('common.cancel') }}</button>
            </div>
          </mat-card-content>
        </mat-card>
      }

      <div
        class="list"
        cdkDropList
        cdkDropListLockAxis="y"
        [cdkDropListDisabled]="!canWrite"
        (cdkDropListDropped)="place($event.previousIndex, $event.currentIndex)"
      >
        @for (h of hobbies(); track h.id; let i = $index) {
          <div class="row link" cdkDrag>
            @if (canWrite) {
              <button
                hcGrip
                (step)="place(i, i + $event)"
                [attr.aria-label]="t('common.drag', { name: label(h.name) })"
              ></button>
            }
            <mat-icon [style.color]="h.color">{{ h.icon || 'interests' }}</mat-icon>
            <div class="info">
              <a [routerLink]="[h.id]">{{ label(h.name) }}</a>
              <span class="slug">/{{ h.slug }}</span>
            </div>
            @if (h.status === 'ACTIVE' && h.hidden) {
              <span class="status">{{
                t('admin.hobbies.' + (h.visibility === 'HIDDEN' ? 'hiddenNow' : 'emptyNow'))
              }}</span>
            }
            <span class="status" [class]="h.status">{{
              t('admin.hobbies.status.' + h.status)
            }}</span>
            <mat-icon>chevron_right</mat-icon>
          </div>
        } @empty {
          <hc-empty-state icon="interests" [title]="t('admin.hobbies.empty')" />
        }
      </div>
    </ng-container>
  `,
  styleUrl: './admin-config.scss',
})
export class AdminHobbies {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly navigation = inject(NavigationService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly language = inject(LanguageService);
  protected readonly canWrite = inject(AuthService).hasPermission('config.write');

  protected readonly hobbies = signal<AdminHobbyView[]>([]);
  protected readonly creating = signal(false);
  protected readonly error = signal<string | null>(null);
  protected slug = '';
  protected name: I18nText = {};
  /** Si no, «Escanear» se oculta en su menú al crearlo (se cambia luego en su pestaña Menú). */
  protected scannable = false;
  private saving: Promise<unknown> = Promise.resolve();

  constructor() {
    void this.load();
  }

  protected label(texts: I18nText): string {
    return i18nText(texts, this.language.current());
  }

  /** El orden de los hobbies en los menús (ADR-381): se ve al momento y se guarda detrás. */
  protected place(from: number, to: number): void {
    if (from === to || to < 0 || to >= this.hobbies().length) return;
    const list = [...this.hobbies()];
    moveItemInArray(list, from, to);
    this.hobbies.set(list);
    this.saving = this.saving.then(async () => {
      try {
        await this.api.invoke(orderHobbies, { body: { ids: list.map((h) => h.id) } });
        void this.navigation.refresh();
      } catch (e) {
        this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 5000 });
        await this.load();
      }
    });
  }

  async load(): Promise<void> {
    this.hobbies.set(await this.api.invoke(listHobbies));
  }

  async create(): Promise<void> {
    this.error.set(null);
    try {
      const hobby = await this.api.invoke(createHobby, {
        body: {
          slug: this.slug.trim().toLowerCase(),
          name: this.name,
          sortOrder: (this.hobbies().length + 1) * 10,
        },
      });
      if (!this.scannable) {
        const menu = await this.api.invoke(listHobbyMenu, { id: hobby.id });
        const scan = menu.find((m) => m.route.endsWith('/scan'));
        if (scan?.visible) {
          await this.api.invoke(updateHobbyMenuEntry, {
            id: hobby.id,
            itemId: scan.id,
            body: { visible: false },
          });
        }
      }
      await this.router.navigate(['/admin/hobbies', hobby.id]);
    } catch (e) {
      this.error.set(problemCode(e));
    }
  }
}
