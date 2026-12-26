import { TestBed } from '@angular/core/testing';
import { DateFields } from './date-fields';

describe('campos de fecha (ADR-324)', () => {
  function field(type: string, disabled = false) {
    const input = document.createElement('input');
    input.type = type;
    input.disabled = disabled;
    let opened = 0;
    input.showPicker = () => void opened++;
    document.body.append(input);
    return { input, opened: () => opened };
  }

  it('abre el calendario al pulsar una fecha, y nada más', () => {
    const fields = TestBed.inject(DateFields);
    const day = field('date');
    day.input.click();
    expect(day.opened()).toBe(1);
    const moment = field('datetime-local');
    moment.input.click();
    expect(moment.opened()).toBe(1);
    const text = field('text');
    fields.open(text.input);
    expect(text.opened()).toBe(0);
    const off = field('date', true);
    fields.open(off.input);
    expect(off.opened()).toBe(0);
  });
});
