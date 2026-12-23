import { TestBed } from '@angular/core/testing';
import { SwUpdate } from '@angular/service-worker';
import { Subject } from 'rxjs';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { NewVersion } from './new-version.service';

describe('NewVersion (ADR-265)', () => {
  let versions = new Subject<{ type: string }>();
  const checkForUpdate = vi.fn(() => Promise.resolve(false));
  let service: NewVersion;

  beforeEach(() => {
    vi.useFakeTimers();
    checkForUpdate.mockClear();
    versions = new Subject();
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(new FakeApi()),
        {
          provide: SwUpdate,
          useValue: { isEnabled: true, versionUpdates: versions, checkForUpdate },
        },
      ],
    });
    service = TestBed.inject(NewVersion);
    service.watch();
  });
  afterEach(() => vi.useRealTimers());

  it('avisa cuando está descargada, no antes', () => {
    versions.next({ type: 'VERSION_DETECTED' });
    expect(service.ready()).toBe(false);
    versions.next({ type: 'VERSION_READY' });
    expect(service.ready()).toBe(true);
  });

  it('la busca sola con la app abierta, cada cinco minutos', () => {
    vi.advanceTimersByTime(4 * 60_000);
    expect(checkForUpdate).not.toHaveBeenCalled();
    vi.advanceTimersByTime(2 * 60_000);
    expect(checkForUpdate).toHaveBeenCalledTimes(1);
  });

  it('sabe si se está leyendo algo', () => {
    let working = true;
    service.waitFor(() => working);
    expect(service.busy()).toBe(true);
    working = false;
    expect(service.busy()).toBe(false);
  });
});
