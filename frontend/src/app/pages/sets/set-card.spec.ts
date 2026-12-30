import { memberNumber, pickNumbers, readNumbers, setPercent } from './set-card';

describe('setPercent', () => {
  it('rounds the share of the set that is owned', () => {
    expect(setPercent({ owned: 1, total: 3 })).toBe(33);
    expect(setPercent({ owned: 3, total: 3 })).toBe(100);
  });

  it('is zero for an empty set or without a session', () => {
    expect(setPercent({ owned: 0, total: 0 })).toBe(0);
    expect(setPercent({ total: 5 })).toBe(0);
  });
});

describe('pickNumbers', () => {
  const numbers = ['1', '2', '10', '10a', '35', 'TG01', '120'];

  it('reads ranges by their leading number and single values as they are', () => {
    expect([...pickNumbers('1-10, 35', numbers)].sort()).toEqual(['1', '10', '10a', '2', '35']);
    expect([...pickNumbers('tg01; 120', numbers)].sort()).toEqual(['120', 'TG01']);
  });

  it('accepts reversed ranges and ignores what does not exist', () => {
    expect([...pickNumbers('2–1 99', numbers)].sort()).toEqual(['1', '2']);
    expect(pickNumbers('', numbers).size).toBe(0);
  });
});

describe('readNumbers', () => {
  const numbers = ['007', '14', '15', 'TG01'];

  it('reads copies written as 14x3 and numbers with or without zeros', () => {
    const r = readNumbers('14x3, 15 x 2 #7 tg01x2', numbers);
    expect([...r.picks]).toEqual([
      ['14', 3],
      ['15', 2],
      ['007', 1],
      ['TG01', 2],
    ]);
    expect(r.unknown).toEqual([]);
  });

  it('reads the cards added from another expansion by their code (ADR-379)', () => {
    const r = readNumbers('30c12 x2, mep103', ['12', '30C12', 'MEP103']);
    expect([...r.picks]).toEqual([
      ['30C12', 2],
      ['MEP103', 1],
    ]);
  });

  it('says which bits match nothing', () => {
    const r = readNumbers('14, 99, abc, 200 - 210', numbers);
    expect([...r.picks.keys()]).toEqual(['14']);
    expect(r.unknown).toEqual(['99', 'abc', '200-210']);
  });
});

describe('memberNumber', () => {
  it('uses the position when the item has no number', () => {
    expect(memberNumber({ number: '7' }, 0)).toBe('7');
    expect(memberNumber({}, 4)).toBe('5');
  });
});
