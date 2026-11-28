import { HttpErrorResponse } from '@angular/common/http';
import { KNOWN_PROBLEMS, problemCode, problemKey } from './problem';
import en from '../../../../public/i18n/en.json';
import es from '../../../../public/i18n/es.json';

describe('problemCode', () => {
  it('extracts the short code from a Problem Details type', () => {
    const error = new HttpErrorResponse({
      status: 401,
      error: { type: 'https://hobbycenter.app/problems/invalid-credentials' },
    });
    expect(problemCode(error)).toBe('invalid-credentials');
    expect(problemKey(error)).toBe('errors.invalid-credentials');
  });

  it('maps unknown types and non-HTTP errors to generic', () => {
    const error = new HttpErrorResponse({
      status: 500,
      error: { type: 'https://x/problems/boom' },
    });
    expect(problemCode(error)).toBe('generic');
    expect(problemCode(new Error('x'))).toBe('generic');
  });

  it('detects network and rate-limit errors without a body', () => {
    expect(problemCode(new HttpErrorResponse({ status: 0 }))).toBe('network');
    expect(problemCode(new HttpErrorResponse({ status: 429 }))).toBe('rate-limited');
  });
});

describe('KNOWN_PROBLEMS', () => {
  it('matches the error texts of every language', () => {
    for (const texts of [es.errors, en.errors] as Record<string, string>[]) {
      const translated = Object.keys(texts).filter((k) => k !== 'generic');
      expect([...KNOWN_PROBLEMS].sort()).toEqual(translated.sort());
    }
  });
});
