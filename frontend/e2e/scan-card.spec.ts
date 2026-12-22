import { expect, Page, test } from '@playwright/test';
import { fakeCamera, login, registerVerified } from './support';

/**
 * Escanear cartas seguidas (ADR-213 a 215): se hace la foto, entra sola en la colección por revisar y
 * se sigue.
 */
/** Sin la ventana de cada carta: muchas seguidas. */
const inARow = (page: Page) =>
  page.addInitScript(() => {
    if (!localStorage.getItem('hc.scan.cards'))
      localStorage.setItem('hc.scan.cards', JSON.stringify({ confirm: false }));
  });

const CARD = ['R 0284', 'EEE • EN   © 2026 Wizards of the Coast'];

test('cada carta se confirma en medio de la pantalla @mobile', async ({ page, request }) => {
  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true);
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  if (test.info().project.name !== 'mobile') {
    await page.getByRole('button', { name: 'Activar cámara' }).click();
  }
  await expect(page.locator('.outline .good')).toBeVisible();
  await page.getByRole('button', { name: 'Hacer foto' }).click();
  const popup = page.getByRole('dialog');
  await expect(popup).toContainText('¿Es esta carta?', { timeout: 45_000 });
  await expect(popup).toContainText('Carta MAGIC E2E');
  await popup.getByRole('combobox', { name: 'Estado' }).click();
  await page.getByRole('option', { name: 'Casi nuevo' }).click();
  await popup.getByRole('combobox', { name: 'Idioma' }).click();
  await page.getByRole('option', { name: 'Inglés' }).click();
  await expect(popup.getByRole('combobox', { name: 'Idioma' })).toContainText('Inglés');
  await page.screenshot({ path: `test-results/scan-confirm-${test.info().project.name}.png` });
  const reviewed = page.waitForResponse((r) => r.url().endsWith('/me/scans/reviewed') && r.ok());
  await popup.getByRole('button', { name: 'Confirmar' }).click();
  await reviewed;
  await expect(popup).toHaveCount(0);
  await expect(page.locator('.camera.on')).toBeVisible();
  await page.goto('/h/tcg/scan/review?section=MAGIC');
  await expect(page.getByText('No queda ninguna carta por revisar')).toBeVisible();

  // «Quitar» la saca de la colección
  await page.goto('/h/tcg/scan?section=MAGIC');
  if (test.info().project.name !== 'mobile') {
    await page.getByRole('button', { name: 'Activar cámara' }).click();
  }
  await expect(page.locator('.outline .good')).toBeVisible();
  await page.getByRole('button', { name: 'Hacer foto' }).click();
  await expect(popup).toContainText('2 copias', { timeout: 45_000 });
  await popup.getByRole('button', { name: 'Quitar' }).click();
  await expect(popup).toHaveCount(0);
  await expect(page.locator('.tray > li')).toHaveCount(0);
});

test('escanear y revisar: entra sola, con su idioma, y se da por buena @mobile', async ({
  page,
  request,
}) => {
  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true);
  await inARow(page);
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  // En un móvil se abre sola (ADR-151)
  if (test.info().project.name !== 'mobile') {
    await page.getByRole('button', { name: 'Activar cámara' }).click();
  }
  await expect(page.locator('.outline .good')).toBeVisible();
  await page.getByRole('button', { name: 'Hacer foto' }).click();
  const tray = page.locator('.tray > li');
  await expect(tray).toHaveCount(1);
  // La cámara sigue abierta para la siguiente
  await expect(page.locator('.camera.on')).toBeVisible();
  await expect(tray.first()).toContainText('Carta MAGIC E2E', { timeout: 45_000 });
  await expect(tray.first()).toContainText('Español', { timeout: 30_000 });
  await page.screenshot({ path: `test-results/scan-tray-${test.info().project.name}.png` });

  // En un móvil la cámara tapa la lista: se cierra (ADR-217)
  await page.getByRole('button', { name: 'Detener' }).click();

  // Otra copia, y deshacerla
  await tray.first().getByRole('button', { name: 'Añadir otra copia' }).click();
  await expect(tray).toHaveCount(2);
  await expect(tray.first()).toContainText('2 copias');
  await tray.first().getByRole('button', { name: 'Quitarla de la colección' }).click();
  await expect(tray).toHaveCount(1);

  await page.getByRole('link', { name: 'Revisar (1)' }).click();
  await expect(page.getByRole('heading', { name: 'Revisar lo escaneado' })).toBeVisible();
  const row = page.locator('main li', { hasText: 'Carta MAGIC E2E' });
  await expect(row).toHaveCount(1);
  await row.getByRole('combobox', { name: 'Idioma' }).click();
  await page.getByRole('option', { name: 'Inglés' }).click();
  await expect(row.getByRole('combobox', { name: 'Idioma' })).toContainText('Inglés');
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
  ).toBeLessThanOrEqual(0);
  await page.screenshot({ path: `test-results/scan-review-${test.info().project.name}.png` });

  // En su ficha se ve que falta revisarla
  await row.getByRole('link', { name: 'Carta MAGIC E2E' }).click();
  await expect(page.getByText('Añadida con el escáner')).toBeVisible();
  await page.getByRole('button', { name: 'Está bien' }).click();
  await expect(page.getByText('Añadida con el escáner')).toHaveCount(0);
  await page.goto('/h/tcg/scan/review?section=MAGIC');
  await expect(page.getByText('No queda ninguna carta por revisar')).toBeVisible();
});

test('sola y torcida: hace la foto cuando está quieta y no repite la misma', async ({
  page,
  request,
}) => {
  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true, { x: 190, y: 560, scale: 0.85, tilt: -4 });
  await inARow(page);
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('switch', { name: 'Automático' }).waitFor({ state: 'detached' });
  await page.getByRole('button', { name: 'Activar cámara' }).click();
  await page.getByRole('switch', { name: 'Automático' }).click();
  const tray = page.locator('.tray > li');
  await expect(tray.first()).toContainText('Carta MAGIC E2E', { timeout: 45_000 });
  await page.waitForTimeout(1500);
  await expect(tray).toHaveCount(1);
  // La elección se recuerda, y al volver de la ficha sigue lo escaneado
  await tray.first().getByRole('link', { name: 'Carta MAGIC E2E' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/items\//);
  await page.locator('main a.back', { hasText: 'Volver' }).click();
  await expect(tray).toHaveCount(1);
  await page.getByRole('button', { name: 'Activar cámara' }).click();
  await expect(page.getByRole('switch', { name: 'Automático' })).toBeChecked();
});

test('una que no se reconoce no se añade: se busca a mano', async ({ page, request }) => {
  await fakeCamera(page, '~ ~ ~', ['- - -']);
  await inARow(page);
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('button', { name: 'Activar cámara' }).click();
  await page.getByRole('button', { name: 'Hacer foto' }).click();
  const tray = page.locator('.tray > li');
  await expect(tray.first()).toContainText(/No se ha reconocido|¿Cuál es\?/, { timeout: 45_000 });
  await tray.first().getByRole('button', { name: 'Es otra carta' }).click();
  const popup = page.getByRole('dialog');
  if (await popup.getByRole('button', { name: 'Buscar a mano' }).isVisible()) {
    await popup.getByRole('button', { name: 'Buscar a mano' }).click();
  }
  await popup.getByLabel('Nombre de la carta').fill('zzzzqqqq');
  await popup.getByRole('button', { name: 'Buscar', exact: true }).first().click();
  await expect(popup).toContainText('No hay ninguna carta así');
  await popup.getByLabel('Nombre de la carta').fill('Carta MAGIC E2E');
  await popup.getByLabel('Número').fill('284');
  await popup.getByRole('button', { name: 'Buscar', exact: true }).first().click();
  await expect(popup.locator('.chosen')).toContainText('Carta MAGIC E2E');
  await popup.getByRole('button', { name: 'Es este' }).click();
  await expect(popup).toHaveCount(0);
  await expect(tray.first()).toHaveClass(/added/);
  await expect(tray.first()).toContainText('Carta MAGIC E2E');
});

test('varias fotos de la galería a la vez, y descartar deja la colección como estaba', async ({
  page,
  request,
}) => {
  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true);
  await inARow(page);
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  const photo = await page.evaluate(async () => {
    const video = document.createElement('video');
    video.muted = true;
    video.srcObject = await navigator.mediaDevices.getUserMedia({ video: true });
    await video.play();
    const canvas = document.createElement('canvas');
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    canvas.getContext('2d')!.drawImage(video, 0, 0);
    return canvas.toDataURL('image/jpeg', 0.92).split(',')[1];
  });
  const file = (name: string) => ({
    name,
    mimeType: 'image/jpeg',
    buffer: Buffer.from(photo, 'base64'),
  });
  await page.locator('hc-card-scan input[type=file]').setInputFiles([file('1.jpg'), file('2.jpg')]);
  const tray = page.locator('.tray > li');
  await expect(tray.filter({ hasText: 'Carta MAGIC E2E' })).toHaveCount(2, { timeout: 60_000 });
  for (const left of [1, 0]) {
    await tray.first().getByRole('button', { name: 'Quitarla de la colección' }).click();
    await expect(tray).toHaveCount(left);
  }
  await page.goto('/h/tcg/collection?section=MAGIC');
  await expect(page.locator('hc-item-card')).toHaveCount(0);
});
