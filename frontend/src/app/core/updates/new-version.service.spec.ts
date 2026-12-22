import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { NavigationEnd, Router } from '@angular/router';
import { SwUpdate } from '@angular/service-worker';
import { Subject } from 'rxjs';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { NewVersion } from './new-version.service';

describe('NewVersion (ADR-226)', () => {
  let versions = new Subject<{ type: string }>();
  let events = new Subject<unknown>();
  let pressed = new Subject<void>();
  const reload = vi.fn();
  let service: NewVersion;
  const go = (url: string) => events.next(new NavigationEnd(1, url, url));

  beforeEach(() => {
    reload.mockClear();
    versions = new Subject();
    events = new Subject();
    pressed = new Subject();
    TestBed.configureTestingModule({
      providers: [
        ...commonProviders(new FakeApi()),
        { provide: SwUpdate, useValue: { isEnabled: true, versionUpdates: versions } },
        { provide: Router, useValue: { url: '/a', events } },
        { provide: MatSnackBar, useValue: { open: () => ({ onAction: () => pressed }) } },
      ],
    });
    service = TestBed.inject(NewVersion);
    service.watch(reload);
  });

  it('sin versión nueva no recarga nunca', () => {
    go('/b');
    expect(reload).not.toHaveBeenCalled();
  });

  it('se pasa a ella al ir a otra pantalla, no al cambiar un filtro', () => {
    versions.next({ type: 'VERSION_READY' });
    go('/a?q=1');
    expect(reload).not.toHaveBeenCalled();
    go('/b');
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('espera a lo que se esté leyendo', () => {
    let working = true;
    service.waitFor(() => working);
    versions.next({ type: 'VERSION_READY' });
    go('/b');
    expect(reload).not.toHaveBeenCalled();
    working = false;
    go('/c');
    expect(reload).toHaveBeenCalled();
  });

  it('o al pulsar el aviso', () => {
    versions.next({ type: 'VERSION_READY' });
    pressed.next();
    expect(reload).toHaveBeenCalledTimes(1);
  });
});
