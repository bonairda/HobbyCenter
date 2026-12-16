import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * OCR en el navegador (ADR-059): una foto con un nombre se lee en el propio dispositivo con
 * Tesseract servido desde /ocr. Con la build de producción (`E2E_BASE_URL`) comprueba además que
 * tesseract.js se carga bien (ADR-112: llegaba envuelto en `default`) y que la política de
 * contenido deja funcionar el worker y el WebAssembly.
 */
test('escanear: lee el nombre de una carta desde una foto', async ({ page, request }) => {
  test.setTimeout(90_000);
  const blocked: string[] = [];
  page.on('console', (m) => {
    if (m.type() === 'error' && /Content Security Policy/i.test(m.text())) blocked.push(m.text());
  });
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/scan');
  await page.getByRole('radio', { name: /Carta/ }).click();

  // Una «foto» con texto grande y nítido, dibujada en el navegador
  const png = await page.evaluate(() => {
    const canvas = document.createElement('canvas');
    canvas.width = 900;
    canvas.height = 260;
    const ctx = canvas.getContext('2d')!;
    ctx.fillStyle = '#fff';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = '#000';
    ctx.font = 'bold 96px Arial, sans-serif';
    ctx.fillText('DRAGON', 60, 170);
    return canvas.toDataURL('image/png').split(',')[1];
  });
  await page.locator('input[type="file"]').setInputFiles({
    name: 'carta.png',
    mimeType: 'image/png',
    buffer: Buffer.from(png, 'base64'),
  });
  await expect(page.getByLabel('Nombre', { exact: true })).toHaveValue(/DRAGON/i, {
    timeout: 75_000,
  });
  expect(blocked).toEqual([]);
});
