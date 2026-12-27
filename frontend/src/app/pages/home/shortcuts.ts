import { Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Places } from '../../core/navigation/places.service';
import { ShortcutsService } from '../../core/navigation/shortcuts.service';

/** Accesos rápidos de Inicio (ADR-347): los sitios que cada uno elige, en su orden. */
@Component({
  selector: 'hc-shortcuts',
  imports: [RouterLink, MatButtonModule, MatIconModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      @if (places().length) {
        <nav [attr.aria-label]="t('shortcuts.title')">
          @for (p of places(); track p.route + p.section) {
            <a
              class="tile hc-rise"
              [routerLink]="p.route"
              [queryParams]="p.section ? { section: p.section } : {}"
            >
              <mat-icon aria-hidden="true" class="hc-hobby-icon" [style.--hc-icon]="p.color">{{
                p.icon
              }}</mat-icon>
              <span class="name">{{ p.title }}</span>
              @if (p.of) {
                <small>{{ p.of }}</small>
              }
            </a>
          }
          <button type="button" class="tile edit hc-rise" (click)="edit()">
            <mat-icon aria-hidden="true">edit</mat-icon>
            <span class="name">{{ t('common.edit') }}</span>
          </button>
        </nav>
      } @else {
        <button mat-stroked-button class="first" (click)="edit()">
          <mat-icon>add</mat-icon>{{ t('shortcuts.title') }}
        </button>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      margin-bottom: 16px;
    }
    nav {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(68px, 1fr));
      gap: 8px;
    }
    .tile {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 2px;
      box-sizing: border-box;
      min-width: 0;
      min-height: 78px;
      padding: 8px 2px;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--hc-control-radius);
      background: var(--mat-sys-surface-container-low);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-label-medium);
      text-align: center;
      text-decoration: none;
      cursor: pointer;
      &:hover {
        background: var(--mat-sys-surface-container-high);
      }
      &:focus-visible {
        outline: 2px solid var(--mat-sys-primary);
        outline-offset: 2px;
      }
    }
    .tile mat-icon {
      margin-bottom: 4px;
    }
    .name,
    small {
      max-width: 100%;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .name {
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 2;
      overflow-wrap: anywhere;
    }
    small {
      font: var(--mat-sys-label-small);
      color: var(--mat-sys-on-surface-variant);
      white-space: nowrap;
    }
    .edit {
      border-style: dashed;
      background: none;
      color: var(--mat-sys-on-surface-variant);
    }
    @media (min-width: 960px) {
      nav {
        grid-template-columns: repeat(auto-fill, 104px);
      }
    }
  `,
})
export class Shortcuts {
  private readonly start = inject(ShortcutsService);
  private readonly menu = inject(Places);
  private readonly dialog = inject(MatDialog);

  protected readonly places = computed(() =>
    this.start.shortcuts().map((s) => this.menu.resolve(s)),
  );

  protected async edit(): Promise<void> {
    const { ShortcutsDialog } = await import('./shortcuts-dialog');
    this.dialog.open(ShortcutsDialog, { width: '520px', maxWidth: '96vw' });
  }
}
