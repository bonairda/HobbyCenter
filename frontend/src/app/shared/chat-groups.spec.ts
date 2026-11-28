import { continuesGroup, endsGroup } from './chat-groups';

const at = (min: number) => new Date(Date.UTC(2026, 10, 28, 10, min)).toISOString();
const msgs = [
  { who: 'ana', createdAt: at(0) },
  { who: 'ana', createdAt: at(1) },
  { who: 'ana', createdAt: at(2) },
  { who: 'bob', createdAt: at(3) },
  { who: 'bob', createdAt: at(20) },
];
const author = (m: { who: string }) => m.who;

describe('chat-groups', () => {
  it('agrupa los mensajes seguidos de la misma persona', () => {
    expect(msgs.map((_, i) => continuesGroup(msgs, i, author))).toEqual([
      false,
      true,
      true,
      false,
      false,
    ]);
  });

  it('muestra quién y la hora solo en el último de cada bloque', () => {
    expect(msgs.map((_, i) => endsGroup(msgs, i, author))).toEqual([
      false,
      false,
      true,
      true,
      true,
    ]);
  });
});
