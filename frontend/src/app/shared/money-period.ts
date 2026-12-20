export type MoneyPeriod = 'WEEK' | 'MONTH' | 'YEAR';

export const MONEY_PERIODS: MoneyPeriod[] = ['WEEK', 'MONTH', 'YEAR'];

const day = (iso: string) => {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
};

/** «14–20 dic 2026», «diciembre de 2026» o «2026», a partir de su primer día. */
export function periodLabel(start: string, period: MoneyPeriod, lang: string): string {
  const from = day(start);
  if (period === 'YEAR') return String(from.getFullYear());
  if (period === 'MONTH')
    return new Intl.DateTimeFormat(lang, { month: 'long', year: 'numeric' }).format(from);
  const to = new Date(from.getFullYear(), from.getMonth(), from.getDate() + 6);
  return new Intl.DateTimeFormat(lang, {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).formatRange(from, to);
}

/** La del eje: «14/12», «dic» o «2026». */
export function periodShort(start: string, period: MoneyPeriod, lang: string): string {
  if (period === 'YEAR') return start.slice(0, 4);
  return new Intl.DateTimeFormat(
    lang,
    period === 'MONTH' ? { month: 'short' } : { day: 'numeric', month: 'numeric' },
  ).format(day(start));
}
