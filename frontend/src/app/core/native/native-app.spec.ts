import { NativeApp } from './native-app';
import { isNativeApp } from './platform';

describe('NativeApp', () => {
  it('turns app links into routes of the web', () => {
    expect(NativeApp.pathOf('https://hobbycenter.app/marketplace/123?x=1#top')).toBe(
      '/marketplace/123?x=1#top',
    );
    expect(NativeApp.pathOf('https://hobbycenter.app/auth/app-callback?code=abc')).toBe(
      '/auth/app-callback?code=abc',
    );
    expect(NativeApp.pathOf('no es una url')).toBeNull();
  });

  it('is not native in a browser', () => {
    expect(isNativeApp()).toBe(false);
    (globalThis as { Capacitor?: unknown }).Capacitor = { isNativePlatform: () => true };
    expect(isNativeApp()).toBe(true);
    delete (globalThis as { Capacitor?: unknown }).Capacitor;
  });
});
