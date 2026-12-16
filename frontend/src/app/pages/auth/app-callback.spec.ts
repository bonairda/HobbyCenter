import { describe, expect, it } from 'vitest';
import { appIntent } from './app-callback';

describe('appIntent', () => {
  const location = {
    host: 'casa.red.ts.net',
    pathname: '/auth/app-callback',
    search: '?code=abc%2B1',
  };

  it('en Android abre esta misma dirección con la app, y solo con ella', () => {
    expect(appIntent(location, 'Mozilla/5.0 (Linux; Android 15) Chrome/140')).toBe(
      'intent://casa.red.ts.net/auth/app-callback?code=abc%2B1#Intent;scheme=https;package=app.hobbycenter;end',
    );
  });

  it('en un ordenador no hay app que abrir', () => {
    expect(appIntent(location, 'Mozilla/5.0 (Windows NT 10.0)')).toBeNull();
  });
});
