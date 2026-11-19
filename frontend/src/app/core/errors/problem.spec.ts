import { HttpErrorResponse } from '@angular/common/http';
import { problemCode, problemKey } from './problem';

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
    const error = new HttpErrorResponse({ status: 500, error: { type: 'https://x/problems/boom' } });
    expect(problemCode(error)).toBe('generic');
    expect(problemCode(new Error('x'))).toBe('generic');
  });

  it('detects network and rate-limit errors without a body', () => {
    expect(problemCode(new HttpErrorResponse({ status: 0 }))).toBe('network');
    expect(problemCode(new HttpErrorResponse({ status: 429 }))).toBe('rate-limited');
  });
});
