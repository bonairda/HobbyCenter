import { expect, test } from '@playwright/test';
import { fakeCamera, login, registerVerified } from './support';

const CARD = ['R 0284', 'EEE • EN   © 2026 Wizards of the Coast'];

/** Modo feria (ADR-227): lo que doy y lo que recibo, y apuntarlo. */
test('modo feria: escanear lo que recibo y apuntar el intercambio @mobile', async ({
  page,
  request,
}) => {
  const mobile = test.info().project.name === 'mobile';
  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true);
  await login(page, await registerVerified(request));

  // La busco: tiene que avisarme cuando me la ofrezcan
  await page.goto('/h/tcg/catalog?section=MAGIC&q=Carta%20MAGIC%20E2E');
  // En local puede haber una por cada vez que se han lanzado las pruebas
  const wish = page.getByRole('button', { name: 'Lo quiero: Carta MAGIC E2E' });
  await expect(wish.first()).toBeVisible();
  for (let n = 0; n < (await wish.count()); n++) await wish.nth(n).click();
  await expect(page.locator('.tag.wished')).toHaveCount(await wish.count());

  await page.goto('/h/tcg/fair?section=MAGIC');
  // Ni en un móvil se abre la cámara sola (ADR-277)
  await expect(page.getByRole('combobox', { name: 'Añadir lo que doy' })).toBeVisible();
  await expect(page.locator('.camera.on')).toHaveCount(0);
  if (mobile) await expect(page.locator('.shell__toolbar')).toBeVisible();
  await page.screenshot({ path: `test-results/fair-start-${test.info().project.name}.png` });
  await page.getByRole('button', { name: 'Escanear cartas' }).click();
  await expect(page.locator('.camera.on')).toBeVisible();
  if (mobile) await expect(page.locator('.shell__toolbar')).toBeHidden();
  await page.getByRole('radio', { name: /Recibo/ }).click();
  await expect(page.locator('.outline .good')).toBeVisible();
  await page.getByRole('button', { name: 'Hacer foto' }).click();
  const last = page.locator('.last');
  await expect(last).toContainText('Carta MAGIC E2E', { timeout: 45_000 });
  await expect(last).toContainText('¡La buscas!');
  await page.screenshot({ path: `test-results/fair-scan-${test.info().project.name}.png` });
  await page.getByRole('button', { name: 'Ver', exact: true }).click();

  // Lo que no está en el catálogo se escribe
  // En el móvil se ve un lado cada vez (ADR-300)
  await page.getByRole('radio', { name: /Doy/ }).click();
  const given = page.getByRole('combobox', { name: 'Añadir lo que doy' });
  await given.fill('Carta vieja');
  await given.press('Enter');
  await page.getByLabel('Precio de Carta vieja').fill('5');
  await page.getByRole('radio', { name: /Recibo/ }).click();
  await page.getByLabel('Precio de Carta MAGIC E2E').fill('8');
  await expect(page.locator('form .verdict')).toContainText('3,00');
  await page.getByRole('button', { name: 'Más datos' }).click();
  await page.getByLabel('Evento o lugar').fill('Feria E2E');

  // A medias no se pierde
  await page.reload();
  await expect(page.locator('form .verdict')).toContainText('3,00');
  await page.screenshot({
    path: `test-results/fair-table-${test.info().project.name}.png`,
    fullPage: true,
  });
  await page.getByRole('button', { name: 'Registrar intercambio' }).click();
  await expect(page.getByText('Hoy: 1 operación')).toBeVisible();
  await expect(page.locator('hc-ledger-lines li')).toHaveCount(0);

  await page.goto('/ledger/trades');
  await expect(page.getByText('Feria E2E')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Modo feria' })).toBeVisible();
});

/** Sin permiso de cámara tampoco se ve el resto de la web (ADR-226). */
test('escanear sin permiso: solo el escáner, y se puede cerrar @mobile', async ({
  page,
  request,
}) => {
  test.skip(test.info().project.name !== 'mobile', 'en un ordenador no ocupa la pantalla');
  await page.addInitScript(() => {
    navigator.mediaDevices.getUserMedia = () =>
      Promise.reject(new DOMException('no', 'NotAllowedError'));
  });
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click();
  await expect(page.locator('.shell__toolbar')).toBeHidden();
  await expect(page.locator('.hc-scan-stage.full')).toBeVisible();
  await page.screenshot({ path: 'test-results/scan-blocked.png' });
  await page.getByRole('button', { name: 'Cerrar' }).click();
  await expect(page.locator('.shell__toolbar')).toBeVisible();
});
