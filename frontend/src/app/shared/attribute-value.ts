import { AttributeView } from '../api/models/attribute-view';

/** Importe de un atributo de dinero ({amount: céntimos, currency}); vacío si no lo es. */
export function formatMoney(value: unknown, lang: string): string {
  const money = value as { amount?: number; currency?: string } | null | undefined;
  if (typeof money?.amount !== 'number') return '';
  return (money.amount / 100).toLocaleString(lang, {
    style: 'currency',
    currency: money.currency || 'EUR',
  });
}

/**
 * Texto legible del valor de un atributo según su definición (etiquetas de las
 * opciones, importes, fechas). Formato de los valores: ADR-030.
 */
/** Más de esto y la lista se corta: una carta de Yu-Gi-Oh! puede estar en cien ediciones. */
const LISTED = 15;

function listed(values: string[]): string {
  const rest = values.length - LISTED;
  return rest > 0 ? `${values.slice(0, LISTED).join(', ')}… (+${rest})` : values.join(', ');
}

export function formatAttribute(
  attr: AttributeView,
  value: unknown,
  lang: string,
  yes: string,
  no: string,
): string {
  if (value === null || value === undefined || value === '') return '';
  const option = (v: unknown) => attr.options.find((o) => o.value === v)?.label ?? String(v);
  switch (attr.type) {
    case 'ENUM':
      return option(value);
    case 'MULTI_ENUM':
      return Array.isArray(value) ? listed(value.map(option)) : String(value);
    case 'BOOLEAN':
      return value === true ? yes : no;
    case 'DATE':
      return new Date(`${value}T00:00:00`).toLocaleDateString(lang);
    case 'INTEGER':
    case 'DECIMAL':
      return typeof value === 'number' ? value.toLocaleString(lang) : String(value);
    case 'MONEY':
      return formatMoney(value, lang);
    default:
      return String(value);
  }
}
