import { TranslocoService } from '@jsverse/transloco';
import { BulkOutcome } from '../../api/models/bulk-outcome';
import { KNOWN_PROBLEMS } from '../../core/errors/problem';

/**
 * «4 hechos · 1 no se pudo (ya estaba publicado)»: resumen de una acción en bloque (ADR-088),
 * con el motivo de los fallos agrupado por código de error.
 */
export function bulkSummary(i18n: TranslocoService, results: BulkOutcome[]): string {
  const ok = results.filter((r) => r.ok).length;
  const failed = results.filter((r) => !r.ok);
  const parts = [i18n.translate('admin.table.done', { count: ok })];
  if (failed.length) {
    const reasons = [...new Set(failed.map((r) => r.error ?? 'generic'))]
      .map((code) => i18n.translate('errors.' + (KNOWN_PROBLEMS.has(code) ? code : 'generic')))
      .join(', ');
    parts.push(i18n.translate('admin.table.failed', { count: failed.length, reasons }));
  }
  return parts.join(' · ');
}
