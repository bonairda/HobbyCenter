import { TestBed } from '@angular/core/testing';
import { commonProviders, FakeApi } from '../../../testing/fakes';
import { NewVersion } from '../../core/updates/new-version.service';
import { RELOAD, UpdateButton } from './update-button';

describe('UpdateButton (ADR-265)', () => {
  const reload = vi.fn();
  const showModal = vi.fn();
  const close = vi.fn();

  async function press() {
    TestBed.configureTestingModule({
      providers: [...commonProviders(new FakeApi()), { provide: RELOAD, useValue: reload }],
    }).overrideComponent(UpdateButton, {
      set: {
        imports: [],
        template: '<button (click)="update()"></button><dialog #screen></dialog>',
      },
    });
    const fixture = TestBed.createComponent(UpdateButton);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    Object.assign(el.querySelector('dialog')!, { showModal, close });
    vi.useFakeTimers();
    el.querySelector('button')!.click();
  }

  beforeEach(() => [reload, showModal, close].forEach((f) => f.mockClear()));
  afterEach(() => vi.useRealTimers());

  it('al pulsarlo enseña «Actualizando» y recarga', async () => {
    await press();
    expect(showModal).toHaveBeenCalled();
    expect(reload).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1800);
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('no recarga con algo a medias', async () => {
    await press();
    TestBed.inject(NewVersion).waitFor(() => true);
    await vi.advanceTimersByTimeAsync(21_000);
    expect(reload).not.toHaveBeenCalled();
    expect(close).toHaveBeenCalled();
  });
});
