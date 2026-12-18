import { TestBed } from '@angular/core/testing';
import { Activity } from './activity';

describe('Activity', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('shows only what takes a while, and until the last one ends', () => {
    const activity = TestBed.inject(Activity);
    activity.start();
    expect(activity.busy()).toBe(false);
    vi.advanceTimersByTime(300);
    expect(activity.busy()).toBe(true);
    activity.start();
    activity.end();
    expect(activity.busy()).toBe(true);
    activity.end();
    expect(activity.busy()).toBe(false);
  });
});
