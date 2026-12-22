import { Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { Api } from '../../api/api';
import { updateMyPreferences } from '../../api/fn/me-controller/update-my-preferences';
import { AuthService } from '../../core/auth/auth.service';
import { problemKey } from '../../core/errors/problem';
import { NavigationService } from '../../core/navigation/navigation.service';
import { AppearanceService, HOME_BLOCKS, HomeBlock } from '../../core/theme/appearance.service';
import { primarySections } from '../../layout/shell/hobby-tabs';

/** Personalizar el inicio y las pestañas de un hobby (ADR-201). Los bloques valen para todos los hobbies. */
@Component({
  selector: 'hc-hobby-customize',
  imports: [MatButtonModule, MatCheckboxModule, MatDialogModule, RouterLink, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('customize.title') }}</h2>
      <mat-dialog-content>
        <h3>{{ t('customize.tabs', { name: nav()?.name }) }}</h3>
        <p class="muted">{{ t('customize.tabsHint') }}</p>
        <div class="checks">
          @for (i of sections(); track i.id) {
            <mat-checkbox [checked]="tabs().has(i.route)" (change)="tab(i.route, $event.checked)">{{
              i.label
            }}</mat-checkbox>
          }
        </div>
        <h3>{{ t('customize.blocks') }}</h3>
        <p class="muted">{{ t('customize.blocksHint') }}</p>
        <div class="checks">
          @for (b of blocks; track b) {
            <mat-checkbox [checked]="!hidden().has(b)" (change)="block(b, $event.checked)">{{
              t('customize.block.' + b)
            }}</mat-checkbox>
          }
        </div>
        <p class="muted">
          <a routerLink="/settings/appearance" mat-dialog-close>{{ t('customize.more') }}</a>
        </p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button (click)="reset()">{{ t('customize.reset') }}</button>
        <button mat-button mat-dialog-close>{{ t('common.cancel') }}</button>
        <button mat-flat-button [disabled]="saving()" (click)="save()">
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    h3 {
      margin: 16px 0 0;
      font: var(--mat-sys-title-small);
    }
    h3:first-child {
      margin-top: 0;
    }
    .muted {
      margin: 0 0 4px;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .checks {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(200px, 100%), 1fr));
    }
  `,
})
export class HobbyCustomize {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly look = inject(AppearanceService);
  private readonly navigation = inject(NavigationService);
  private readonly snack = inject(MatSnackBar);
  private readonly i18n = inject(TranslocoService);
  private readonly ref = inject(MatDialogRef<HobbyCustomize>);
  private readonly slug = inject<string>(MAT_DIALOG_DATA);

  protected readonly blocks = HOME_BLOCKS;
  protected readonly saving = signal(false);
  protected readonly nav = computed(() =>
    this.navigation.nav().hobbies.find((h) => h.slug === this.slug),
  );
  /** Todas menos el inicio, que está siempre. */
  protected readonly sections = computed(() => this.nav()?.items.slice(1) ?? []);
  protected readonly hidden = signal(new Set<string>(this.look.current().hiddenBlocks));
  protected readonly tabs = signal(
    new Set(this.look.current().hobbyTabs[this.slug] ?? this.standard()),
  );

  private standard(): string[] {
    return primarySections(this.nav()?.items ?? [], this.nav()?.primary).map((i) => i.route);
  }

  protected tab(route: string, on: boolean): void {
    this.tabs.update((s) => toggled(s, route, on));
  }

  protected block(block: HomeBlock, shown: boolean): void {
    this.hidden.update((s) => toggled(s, block, !shown));
  }

  protected reset(): void {
    this.hidden.set(new Set());
    this.tabs.set(new Set(this.standard()));
  }

  protected async save(): Promise<void> {
    const now = this.look.current();
    const hobbyTabs = { ...now.hobbyTabs };
    const home = '/h/' + this.slug;
    const chosen = [...new Set([home, ...this.tabs()])];
    const standard = new Set([home, ...this.standard()]);
    // Las de siempre no se guardan: si la administración las cambia, siguen al día
    if (chosen.length === standard.size && chosen.every((r) => standard.has(r))) {
      delete hobbyTabs[this.slug];
    } else {
      hobbyTabs[this.slug] = chosen;
    }
    this.saving.set(true);
    try {
      const appearance = { ...now, hiddenBlocks: [...this.hidden()], hobbyTabs };
      const settings = await this.api.invoke(updateMyPreferences, { body: { appearance } });
      this.look.apply(settings.appearance);
      const me = this.auth.me();
      if (me) this.auth.me.set({ ...me, settings });
      this.ref.close();
    } catch (e) {
      this.snack.open(this.i18n.translate(problemKey(e)), undefined, { duration: 4000 });
    } finally {
      this.saving.set(false);
    }
  }
}

function toggled(set: Set<string>, value: string, on: boolean): Set<string> {
  const next = new Set(set);
  if (on) next.add(value);
  else next.delete(value);
  return next;
}
