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

  it('la vuelta de Google al servidor no es una pantalla: se pregunta cómo acabó', () => {
    const back = 'https://hobbycenter.app/api/v1/auth/oauth/google/callback';
    expect(NativeApp.pathOf(back + '?state=a%2Bb&code=4/0A&scope=email')).toBe(
      '/auth/app-callback?state=a%2Bb',
    );
    expect(NativeApp.pathOf(back)).toBe('/auth/app-callback?error=oauth-failed');
  });

  it('is not native in a browser', () => {
    expect(isNativeApp()).toBe(false);
    (globalThis as { Capacitor?: unknown }).Capacitor = { isNativePlatform: () => true };
    expect(isNativeApp()).toBe(true);
    delete (globalThis as { Capacitor?: unknown }).Capacitor;
  });
});
