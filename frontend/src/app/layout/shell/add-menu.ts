import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { TranslocoDirective } from '@jsverse/transloco';
import { AuthService } from '../../core/auth/auth.service';
import { NavigationService } from '../../core/navigation/navigation.service';

/** Dentro de un hobby, las pantallas que no son para añadir o ya tienen su propio formulario. */
const HOBBY_WITHOUT_ADD =
  /^\/h\/[^/]+\/(choose|scan|items|community|news|marketplace|collection\/import)(\/|$)/;

/**
 * Dónde sale «Añadir» en la barra inferior (ADR-147): donde se miran hobbies, items o listas. En la
 * ficha de un item no: allí se añade con sus propios botones.
 */
export function canAddAt(url: string): boolean {
  const path = url.split(/[?#]/)[0];
  if (path.startsWith('/h/')) return !HOBBY_WITHOUT_ADD.test(path);
  return path === '/' || /^\/(search|explore|lists)(\/|$)/.test(path);
}

/** «Añadir» de la barra inferior: qué se puede añadir desde aquí. */
@Component({
  selector: 'hc-add-menu',
  imports: [RouterLink, MatIconModule, MatMenuModule, TranslocoDirective],
  template: `
    <ng-container *transloco="let t">
      <button type="button" [matMenuTriggerFor]="menu">
        <mat-icon>add_circle</mat-icon>
        <span>{{ t('nav.add') }}</span>
      </button>
      <mat-menu #menu yPosition="above" xPosition="before">
        @if (hobby(); as h) {
          <a mat-menu-item [routerLink]="['/h', h, 'catalog']">
            <mat-icon>search</mat-icon>{{ t('addMenu.fromCatalog') }}
          </a>
          @if (canScan()) {
            <a mat-menu-item [routerLink]="['/h', h, 'scan']">
              <mat-icon>qr_code_scanner</mat-icon>{{ t('addMenu.scan') }}
            </a>
          }
        } @else {
          <a mat-menu-item routerLink="/search">
            <mat-icon>search</mat-icon>{{ t('addMenu.search') }}
          </a>
        }
        <a mat-menu-item routerLink="/import">
          <mat-icon>cloud_download</mat-icon>{{ t('addMenu.import') }}
        </a>
        <a mat-menu-item routerLink="/ledger" [queryParams]="{ buy: 1 }">
          <mat-icon>shopping_bag</mat-icon>{{ t('addMenu.purchase') }}
        </a>
        <a mat-menu-item routerLink="/ledger/trades" [queryParams]="{ new: 1 }">
          <mat-icon>swap_horiz</mat-icon>{{ t('addMenu.trade') }}
        </a>
        <a mat-menu-item routerLink="/lists">
          <mat-icon>playlist_add</mat-icon>{{ t('addMenu.list') }}
        </a>
        @if (canPropose() && hobby(); as h) {
          <a mat-menu-item [routerLink]="['/h', h, 'items', 'new']">
            <mat-icon>post_add</mat-icon>{{ t('addMenu.propose') }}
          </a>
        }
      </mat-menu>
    </ng-container>
  `,
  styles: `
    :host {
      display: grid;
    }
    button {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 3px;
      padding: 0;
      border: 0;
      background: none;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-small);
      cursor: pointer;
    }
    /* Mismo hueco que los iconos de la barra inferior, que llevan la píldora de la activa */
    button mat-icon {
      box-sizing: content-box;
      padding: 3px 16px;
    }
  `,
})
export class AddMenu {
  private readonly navigation = inject(NavigationService);
  private readonly auth = inject(AuthService);
  /** Hobby de la página actual, si hay. */
  readonly hobby = input<string | null>(null);
  protected readonly canPropose = computed(() => this.auth.hasFeature('content.propose'));
  protected readonly canScan = computed(
    () => !!this.hobby() && this.navigation.hobbyHas(this.hobby()!, '/scan'),
  );
}
