import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * Aparte y sin grabar la traza: con una imagen rota, la grabadora de Playwright vuelve a pedir su
 * dirección `blob:` desde la página, y la política de contenido la bloquea. La web no la pide.
 */
test.use({ trace: 'off' });

test('una foto de la galería que no se puede abrir se avisa', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.locator('hc-card-scan input[type=file]').setInputFiles({
    name: 'rota.jpg',
    mimeType: 'image/jpeg',
    buffer: Buffer.from('no'),
  });
  await expect(page.getByText('1 foto no se ha podido abrir')).toBeVisible();
  await expect(page.locator('.tray > li')).toHaveCount(0);
});
