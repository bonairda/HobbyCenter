import { csvCell, spanDays } from './ledger-report';

describe('Balance de compras y ventas', () => {
  it('los atajos cubren los días que dicen', () => {
    const sunday = new Date(2026, 2, 1, 23, 30);
    expect(spanDays('today', sunday)).toEqual({ from: '2026-03-01', to: '2026-03-01' });
    expect(spanDays('yesterday', sunday)).toEqual({ from: '2026-02-28', to: '2026-02-28' });
    expect(spanDays('week', sunday)).toEqual({ from: '2026-02-23', to: '2026-03-01' });
    expect(spanDays('month', sunday)).toEqual({ from: '2026-03-01', to: '2026-03-01' });
  });

  it('una celda no puede romper el fichero ni ser una fórmula', () => {
    expect(csvCell('Caja "Élite"; 2')).toBe('"Caja ""Élite""; 2"');
    expect(csvCell('=SUMA(A1)')).toBe('"\'=SUMA(A1)"');
    expect(csvCell(3)).toBe('"3"');
  });
});
