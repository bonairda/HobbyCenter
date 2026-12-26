import { forgetDrafts, readDraft, writeDraft } from './drafts';
import { savedFor } from './saved-copies';

describe('borradores', () => {
  beforeEach(() => localStorage.clear());
  afterEach(() => savedFor(null));

  it('cada persona tiene los suyos y sin sesión no se guarda nada', () => {
    writeDraft('review:1', { body: 'nadie' });
    expect(localStorage.length).toBe(0);
    savedFor('ana');
    writeDraft('review:1', { body: 'a medias' });
    expect(readDraft('review:1')).toEqual({ body: 'a medias' });
    savedFor('bob');
    expect(readDraft('review:1')).toBeNull();
  });

  it('se borran al enviarlo y al cerrar sesión, sin tocar lo demás', () => {
    savedFor('ana');
    localStorage.setItem('otra', '1');
    writeDraft('review:1', { body: 'x' });
    writeDraft('review:2', { body: 'y' });
    writeDraft('review:1', null);
    expect(readDraft('review:1')).toBeNull();
    forgetDrafts();
    expect(readDraft('review:2')).toBeNull();
    expect(localStorage.getItem('otra')).toBe('1');
  });
});
