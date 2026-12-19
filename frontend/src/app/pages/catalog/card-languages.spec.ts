import { TestBed } from '@angular/core/testing';
import { LanguageService } from '../../core/i18n/language.service';
import { CardLanguages } from './card-languages';

describe('CardLanguages', () => {
  function create(quantity: number, value: Record<string, number>) {
    TestBed.configureTestingModule({
      providers: [{ provide: LanguageService, useValue: { current: () => 'es' } }],
    }).overrideComponent(CardLanguages, { set: { template: '', imports: [] } });
    const fixture = TestBed.createComponent(CardLanguages);
    fixture.componentRef.setInput('quantity', quantity);
    fixture.componentRef.setInput('value', value);
    fixture.componentRef.setInput('options', ['ES', 'EN', 'JA']);
    const sent: Record<string, number>[] = [];
    fixture.componentInstance.changed.subscribe((v) => sent.push(v));
    return { it: fixture.componentInstance, sent };
  }

  it('shows the copies of each language and how many have none', () => {
    const { it, sent } = create(4, { ES: 2, JA: 1 });
    expect(it['used']().map((l) => `${l.name} ${l.count}`)).toEqual(['Español 2', 'Japonés 1']);
    expect(it['rest']().map((l) => l.code)).toEqual(['EN']);
    expect(it['unset']()).toBe(1);

    it['set']('JA', 2);
    expect(sent).toEqual([{ ES: 2, JA: 2 }]);
  });

  it('with a single copy the language is just chosen or removed', () => {
    const { it, sent } = create(1, {});
    it['choose']('EN');
    it['choose'](null);
    expect(sent).toEqual([{ EN: 1 }, {}]);
  });
});
