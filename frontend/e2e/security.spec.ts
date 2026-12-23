import { createHmac } from 'node:crypto';
import { expect, test } from '@playwright/test';
import { login, PASSWORD, registerVerified } from './support';

/** Código TOTP (RFC 6238) de la clave Base32, como el de una app de códigos. */
function totp(secret: string, offsetSteps = 0): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let bits = 0;
  let value = 0;
  const bytes: number[] = [];
  for (const c of secret.replace(/\s/g, '').toUpperCase()) {
    value = (value << 5) | alphabet.indexOf(c);
    bits += 5;
    if (bits >= 8) {
      bytes.push((value >>> (bits - 8)) & 255);
      bits -= 8;
    }
  }
  const step = Math.floor(Date.now() / 30_000) + offsetSteps;
  const counter = Buffer.alloc(8);
  counter.writeBigInt64BE(BigInt(step));
  const h = createHmac('sha1', Buffer.from(bytes)).update(counter).digest();
  const o = h[h.length - 1] & 15;
  const n = ((h[o] & 127) << 24) | (h[o + 1] << 16) | (h[o + 2] << 8) | h[o + 3];
  return String(n % 1_000_000).padStart(6, '0');
}

/** Fase 24 (ADR-093): activar la verificación en dos pasos y entrar con el código. */
test('seguridad: verificación en dos pasos, código al entrar y sesiones', async ({
  page,
  request,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/settings/security');
  await page.getByRole('button', { name: 'Activar' }).click();
  const secret = (await page.locator('code.secret').textContent())!.replace(/\s/g, '');
  await page.getByLabel('Código', { exact: true }).fill(totp(secret));
  await page.getByRole('button', { name: 'Confirmar' }).click();
  await expect(page.getByRole('heading', { name: 'Códigos de recuperación' })).toBeVisible();
  const codes = await page.locator('ul.codes code').allTextContents();
  expect(codes).toHaveLength(10);
  await page.screenshot({ path: 'test-results/security-recovery-codes.png' });
  await page.getByRole('button', { name: 'Ya los he guardado' }).click();
  await expect(page.getByText('Con verificación')).toBeVisible();

  // Cerrar sesión y volver a entrar: la contraseña ya no basta
  await page.evaluate(() => fetch('/api/v1/auth/logout', { method: 'POST' }));
  await page.goto('/login');
  await page.locator('input[formcontrolname="identifier"]').fill(account.email);
  await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
  await page.locator('button[type="submit"]').click();
  await expect(page.getByRole('heading', { name: 'Verificación en dos pasos' })).toBeVisible();
  await page.getByLabel('Código', { exact: true }).fill('000000');
  await page.getByRole('button', { name: 'Verificar' }).click();
  await expect(page.getByRole('alert')).toContainText('El código no es válido');
  // Con un código de recuperación
  await page.getByRole('button', { name: /usar un código de recuperación/ }).click();
  await page.getByLabel('Código de recuperación').fill(codes[0]);
  await page.getByRole('button', { name: 'Verificar' }).click();
  await expect(page).not.toHaveURL(/\/login/);

  await page.goto('/settings/security');
  await expect(page.getByText('Te quedan 9 códigos de recuperación.')).toBeVisible();
  await expect(page.getByText('Se usó un código de recuperación')).toBeVisible();
  await page.screenshot({ path: 'test-results/security-settings.png', fullPage: true });

  // Recordar el dispositivo (ADR-258): la siguiente vez basta la contraseña, hasta que se olvida
  const signIn = async () => {
    await page.evaluate(() => fetch('/api/v1/auth/logout', { method: 'POST' }));
    await page.goto('/login');
    await page.locator('input[formcontrolname="identifier"]').fill(account.email);
    await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
    await page.locator('button[type="submit"]').click();
  };
  await signIn();
  await page.getByRole('button', { name: /usar un código de recuperación/ }).click();
  await page.getByLabel('Código de recuperación').fill(codes[1]);
  await page.getByRole('checkbox', { name: 'Recordar este dispositivo 30 días' }).check();
  await page.screenshot({ path: 'test-results/security-remember.png' });
  await page.getByRole('button', { name: 'Verificar' }).click();
  await expect(page).not.toHaveURL(/\/login/);
  await signIn();
  await expect(page).not.toHaveURL(/\/login/);
  await page.goto('/settings/security');
  await expect(page.getByRole('heading', { name: 'Dispositivos recordados' })).toBeVisible();
  await page.screenshot({ path: 'test-results/security-trusted.png', fullPage: true });
  await page.getByRole('button', { name: 'Olvidar todos' }).click();
  await expect(page.getByRole('heading', { name: 'Dispositivos recordados' })).toHaveCount(0);
  await signIn();
  await expect(page.getByRole('heading', { name: 'Verificación en dos pasos' })).toBeVisible();
});

test.describe('app', () => {
  // Las respuestas simuladas no pasan por el service worker
  test.use({ serviceWorkers: 'block' });

  /** En la app, Android la abre antes de que el navegador termine: se pregunta al servidor (ADR-229). */
  test('app: volver de Google con la verificación en dos pasos pide el código', async ({
    page,
  }) => {
    await page.addInitScript(() => {
      // El puente de la app: lo mira la web al arrancar y, después, la propia librería de Capacitor
      Object.assign(window, {
        Capacitor: { isNativePlatform: () => true },
        androidBridge: { postMessage: () => {} },
      });
    });
    let asked = 0;
    await page.route('**/api/v1/auth/app-return', (route) =>
      route.fulfill({
        json: { path: asked++ ? '/auth/app-callback?mfa=reto&returnUrl=%2F' : null },
      }),
    );
    await page.goto('/auth/app-callback?state=intento');
    await expect(page.getByRole('heading', { name: 'Verificación en dos pasos' })).toBeVisible();
    await expect(page.locator('input[formcontrolname="code"]')).toBeVisible();
    expect(asked).toBe(2);
  });
});
