import { inOrder } from './in-order';

describe('inOrder', () => {
  it('sends the changes of an item one after another, without holding up the others', async () => {
    const log: string[] = [];
    let finish = () => {};
    const slow = inOrder('a', () => {
      log.push('a1');
      return new Promise<void>((_, reject) => (finish = () => reject(new Error('offline'))));
    });
    const second = inOrder('a', async () => log.push('a2'));
    await inOrder('b', async () => log.push('b1'));
    expect(log).toEqual(['a1', 'b1']);
    finish();
    await expect(slow).rejects.toThrow();
    await second;
    expect(log).toEqual(['a1', 'b1', 'a2']);
  });
});
