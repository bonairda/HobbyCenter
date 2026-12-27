import { leaveSplash } from './splash';

describe('leaveSplash', () => {
  let splash: HTMLElement;

  beforeEach(() => {
    vi.useFakeTimers();
    splash = document.createElement('div');
    splash.className = 'hc-splash';
    document.body.append(splash);
  });
  afterEach(() => {
    splash.remove();
    vi.useRealTimers();
  });

  it('si la app abre enseguida, deja que el logo termine de montarse', () => {
    leaveSplash(document, 300);
    vi.advanceTimersByTime(440);
    expect(splash.classList).not.toContain('leaving');
    vi.advanceTimersByTime(20);
    expect(splash.classList).toContain('leaving');
    vi.advanceTimersByTime(400);
    expect(splash.isConnected).toBe(false);
  });

  it('si ha tardado, se va sin esperar más', () => {
    leaveSplash(document, 5000);
    vi.advanceTimersByTime(1);
    expect(splash.classList).toContain('leaving');
  });
});
