import { HttpErrorResponse } from '@angular/common/http';
import { mfaStepToken } from './auth.service';

describe('mfaStepToken', () => {
  const error = (status: number, body: unknown) =>
    new HttpErrorResponse({ status, error: body, url: '/api/v1/auth/login' });

  it('reads the challenge token of the 401 mfa-step', () => {
    expect(
      mfaStepToken(
        error(401, { type: 'https://hobbycenter.app/problems/mfa-step', mfaToken: 'abc' }),
      ),
    ).toBe('abc');
  });

  it('ignores other errors', () => {
    expect(
      mfaStepToken(error(401, { type: 'https://hobbycenter.app/problems/invalid-credentials' })),
    ).toBeNull();
    expect(
      mfaStepToken(
        error(403, { type: 'https://hobbycenter.app/problems/mfa-step', mfaToken: 'x' }),
      ),
    ).toBeNull();
    expect(mfaStepToken(new Error('boom'))).toBeNull();
  });
});
