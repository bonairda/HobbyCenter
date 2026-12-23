import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { TranslocoDirective } from '@jsverse/transloco';
import { AuthService } from '../../core/auth/auth.service';
import { NavigationService } from '../../core/navigation/navigation.service';

/** «Añadir» de la barra inferior: qué se puede añadir desde aquí. Sale en todas las pantallas (ADR-217). */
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
          @if (cards()) {
            <a mat-menu-item [routerLink]="['/h', h, 'fair']">
              <mat-icon>handshake</mat-icon>{{ t('fair.title') }}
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
          <mat-icon>receipt_long</mat-icon>{{ t('addMenu.purchase') }}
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
  /** Dividido en juegos: es de cartas. */
  protected readonly cards = computed(
    () => !!this.navigation.nav().hobbies.find((h) => h.slug === this.hobby())?.sections?.length,
  );
  protected readonly canScan = computed(
    () => !!this.hobby() && this.navigation.hobbyHas(this.hobby()!, '/scan'),
  );
}
