import { emptyDraft, keepDraft, restoreDraft } from './fair-draft';
import { draft } from './ledger-lines';

describe('Lo que queda a medias en el modo feria (ADR-227)', () => {
  beforeEach(() => localStorage.clear());

  it('vuelve entero el mismo día, con claves nuevas para no chocar', () => {
    const line = draft({ title: 'Carta', price: 5, scan: 's1' });
    keepDraft('k', { ...emptyDraft('2026-12-22'), given: [line], cashGiven: 3, place: 'Feria' });
    const back = restoreDraft('k', '2026-12-22');
    expect(back.given[0]).toMatchObject({ title: 'Carta', price: 5, scan: 's1' });
    expect(back.given[0].key).not.toBe(line.key);
    expect(back.cashGiven).toBe(3);
    expect(back.place).toBe('Feria');
  });

  it('otro día, el sitio ya no vale', () => {
    keepDraft('k', { ...emptyDraft('2026-12-22'), place: 'Feria' });
    expect(restoreDraft('k', '2026-12-23').place).toBe('');
  });

  it('con algo roto guardado, empieza de cero', () => {
    localStorage.setItem('k', '{no');
    expect(restoreDraft('k', '2026-12-22')).toEqual(emptyDraft('2026-12-22'));
  });
});
