import { DestroyRef, Injectable, inject } from '@angular/core';
import { MatPaginatorIntl } from '@angular/material/paginator';
import { TranslocoService } from '@jsverse/transloco';

/** Los textos del paginador de Material en el idioma de la web, también al cambiarlo. */
@Injectable()
export class PaginatorIntl extends MatPaginatorIntl {
  private readonly i18n = inject(TranslocoService);

  constructor() {
    super();
    const sub = this.i18n
      .selectTranslateObject<Record<string, string>>('paginator')
      .subscribe(() => {
        this.itemsPerPageLabel = this.i18n.translate('paginator.items');
        this.nextPageLabel = this.i18n.translate('paginator.next');
        this.previousPageLabel = this.i18n.translate('paginator.previous');
        this.firstPageLabel = this.i18n.translate('paginator.first');
        this.lastPageLabel = this.i18n.translate('paginator.last');
        this.changes.next();
      });
    inject(DestroyRef).onDestroy(() => sub.unsubscribe());
  }

  override getRangeLabel = (page: number, size: number, total: number): string => {
    const lang = this.i18n.getActiveLang();
    const n = (v: number) => v.toLocaleString(lang);
    const from = total === 0 ? 0 : page * size + 1;
    return this.i18n.translate('paginator.range', {
      from: n(from),
      to: n(Math.min((page + 1) * size, total)),
      total: n(total),
    });
  };
}
