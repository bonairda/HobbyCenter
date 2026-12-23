import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { confirmMfaSetup } from '../../api/fn/security-controller/confirm-mfa-setup';
import { getMyMfa } from '../../api/fn/security-controller/get-my-mfa';
import { listMySecurityEvents } from '../../api/fn/security-controller/list-my-security-events';
import { listMySessions } from '../../api/fn/security-controller/list-my-sessions';
import { listMyTrustedDevices } from '../../api/fn/security-controller/list-my-trusted-devices';
import { AuthService } from '../../core/auth/auth.service';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { SecuritySettings } from './security-settings';

interface SecurityInternals {
  codeForm: { setValue: (v: { code: string }) => void };
  confirm: () => Promise<void>;
  codes: () => string[] | null;
  codesSaved: () => Promise<void>;
  grouped: (s: string) => string;
}

describe('SecuritySettings', () => {
  it('after enabling it where it is required, renews the session and goes back', async () => {
    let enabled = false;
    const api = new FakeApi()
      .on(getMyMfa, () => ({
        enabled,
        recoveryCodesLeft: enabled ? 10 : 0,
        required: true,
        sessionVerified: enabled,
      }))
      .on(listMySessions, () => [])
      .on(listMyTrustedDevices, () => [])
      .on(listMySecurityEvents, () => ({ content: [], totalPages: 1 }))
      .on(confirmMfaSetup, () => {
        enabled = true;
        return { codes: ['aaaaa-bbbbb'] };
      });
    const refresh = vi.fn(async () => true);
    TestBed.configureTestingModule({
      imports: [SecuritySettings],
      providers: [
        provideRouter([]),
        ...commonProviders(api),
        { provide: AuthService, useValue: { refresh, me: () => null } },
      ],
    }).overrideComponent(SecuritySettings, { set: { template: '', imports: [] } });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(SecuritySettings);
    fixture.componentRef.setInput('required', '1');
    fixture.componentRef.setInput('returnUrl', '/admin');
    await fixture.componentInstance.ngOnInit();
    const c = fixture.componentInstance as unknown as SecurityInternals;

    c.codeForm.setValue({ code: ' 123456 ' });
    await c.confirm();
    expect(api.callsTo(confirmMfaSetup)).toEqual([{ body: { code: '123456' } }]);
    expect(c.codes()).toEqual(['aaaaa-bbbbb']);
    await c.codesSaved();
    expect(refresh).toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith('/admin');
    expect(c.grouped('ABCDEFGHIJ')).toBe('ABCD EFGH IJ');
  });
});
