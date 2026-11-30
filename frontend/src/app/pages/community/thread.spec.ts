import { MAX_DEPTH, threadPosts } from './thread';

const post = (id: string, replyToId?: string) => ({ id, replyToId });

describe('threadPosts', () => {
  it('puts each reply under the message it answers, keeping loose messages in order', () => {
    const rows = threadPosts(
      [post('q'), post('a', 'q'), post('b'), post('c', 'a'), post('d', 'c'), post('e', 'b')],
      'q',
    );
    expect(rows.map((r) => `${r.post.id}${r.depth}`)).toEqual(['q0', 'a0', 'c1', 'd2', 'b0', 'e1']);
    expect(rows.every((r) => !r.quote)).toBe(true);
  });

  it('caps the depth and quotes when the answered message is elsewhere', () => {
    const chain = [post('a'), post('b', 'a'), post('c', 'b'), post('d', 'c'), post('e', 'd')];
    const rows = threadPosts([...chain, post('f', 'other-page')]);
    expect(rows.map((r) => r.depth)).toEqual([0, 1, 2, MAX_DEPTH, MAX_DEPTH, 0]);
    expect(rows.find((r) => r.post.id === 'e')?.quote).toBe(true);
    expect(rows.find((r) => r.post.id === 'd')?.quote).toBe(false);
    expect(rows.find((r) => r.post.id === 'f')?.quote).toBe(true);
  });

  it('ignores replies to later messages (no cycles)', () => {
    const rows = threadPosts([post('a', 'b'), post('b', 'a')]);
    expect(rows.map((r) => `${r.post.id}${r.depth}`)).toEqual(['a0', 'b1']);
  });
});
