import { Component, computed, input } from '@angular/core';
import { MatTabsModule } from '@angular/material/tabs';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

/** Las dos partes de las cuentas: compras y ventas, e intercambios. */
@Component({
  selector: 'hc-ledger-nav',
  imports: [MatTabsModule, RouterLink, RouterLinkActive, TranslocoDirective],
  template: `
    <nav mat-tab-nav-bar [tabPanel]="panel" mat-stretch-tabs="false" *transloco="let t">
      @for (p of pages(); track p.key) {
        <a
          mat-tab-link
          [routerLink]="p.path"
          routerLinkActive
          #here="routerLinkActive"
          [routerLinkActiveOptions]="{
            paths: 'exact',
            queryParams: 'ignored',
            matrixParams: 'ignored',
            fragment: 'ignored',
          }"
          [active]="here.isActive"
          >{{ t(p.key) }}</a
        >
      }
    </nav>
    <mat-tab-nav-panel #panel />
  `,
  styles: `
    :host {
      display: block;
      margin-bottom: 12px;
    }
  `,
})
export class LedgerNav {
  readonly slug = input<string>();
  protected readonly pages = computed(() => {
    const base = this.slug() ? `/shop/${this.slug()}/ledger` : '/ledger';
    return [
      { key: 'ledger.title', path: base },
      { key: 'ledger.trades.title', path: base + '/trades' },
    ];
  });
}
