import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;
const EXPANSION_TITLE = process.env['E2E_EXPANSION_TITLE']!;

/** Fase 26 (ADR-103): lo que sale este mes aparece en el calendario y en la lista. */
test('lanzamientos: calendario y lista del mes', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  // El día en que se creó, aunque ya haya pasado la medianoche
  await page.clock.setFixedTime(new Date(process.env['E2E_RELEASED_AT']!));
  await page.goto('/h/gaming/releases');
  await expect(page.getByRole('heading', { name: 'Calendario', level: 1 })).toBeVisible();
  await page.getByRole('radio', { name: /Calendario/ }).click();
  await expect(page.locator('table.calendar td.today')).toContainText(EXPANSION_TITLE);
  await page.getByRole('radio', { name: /Lista/ }).click();
  await expect(page.locator('hc-item-card', { hasText: EXPANSION_TITLE })).toBeVisible();
  await page.screenshot({ path: 'test-results/releases.png', fullPage: true });
});

/** Fase 26 (ADR-103): una partida anotada como pública sale en «Tu año»; se puede compartir. */
test('tu año: cuenta lo anotado y lo ven los demás', async ({ page, request, browser }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await page.locator('hc-item-journal').getByRole('button', { name: 'Anotar' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Minutos').fill('50');
  await dialog.getByRole('switch', { name: 'Que salga en mi actividad' }).click();
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();

  // Desde las estadísticas se llega a «Tu año»
  await page.goto(`/u/${account.username}/stats`);
  await page.getByRole('link', { name: /Tu \d{4} en HobbyCenter/ }).click();
  await expect(page.locator('.big')).toContainText('entradas en el diario');
  await expect(page.getByRole('heading', { name: 'Lo más anotado' })).toBeVisible();
  await expect(page.locator('ol')).toContainText(ITEM_TITLE);
  await page.screenshot({ path: 'test-results/year-review.png', fullPage: true });

  // Otra persona con cuenta también lo ve (es para compartir)
  const other = await browser.newPage();
  await login(other, await registerVerified(request));
  await other.goto(`/u/${account.username}/year/${new Date().getFullYear()}`);
  await expect(other.locator('ol')).toContainText(ITEM_TITLE);
  await other.close();
});

/** La campanita avisa y además queda en el calendario como pendiente (ADR-301). */
test('campanita: lo que espero está en mi calendario @mobile', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto(`/h/gaming/items/${process.env['E2E_UPCOMING_ID']}`);
  const saved = page.waitForResponse((r) => r.url().endsWith('/release-reminder') && r.ok());
  await page.getByRole('button', { name: 'Avísame cuando salga' }).click();
  await saved;
  await page.getByRole('button', { name: 'Ver', exact: true }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/releases\?month=/);
  const awaited = page.getByRole('region', { name: 'Pendientes de salir' });
  await expect(awaited).toContainText('Próximo E2E');
  await expect(awaited).toContainText('En 60 días');
  await page.getByRole('radio', { name: 'Calendario' }).click();
  await expect(page.locator('table.calendar .release.bell')).toContainText('Próximo E2E');
  await page.screenshot({
    path: `test-results/awaited-${test.info().project.name}.png`,
    fullPage: true,
  });
  // Al quitarla, se va del calendario
  await awaited.getByRole('button', { name: /No avisarme de Próximo E2E/ }).click();
  await expect(awaited).toHaveCount(0);
  await expect(page.locator('table.calendar .release.bell')).toHaveCount(0);
});

/** Pulsar cualquier parte de un día añade un recordatorio, en el calendario y en la lista (ADR-255). */
test('calendario: pulsar un día añade un recordatorio @mobile', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.clock.setFixedTime(new Date(process.env['E2E_RELEASED_AT']!));
  await page.goto('/h/gaming/releases');
  const today = page.locator('table.calendar td.today');
  for (const [view, title] of [
    ['Lista', 'Feria'],
    ['Calendario', 'Torneo'],
  ]) {
    await page.getByRole('radio', { name: view }).click();
    const box = (await today.boundingBox())!;
    await today.click({ position: { x: box.width - 5, y: box.height - 5 } });
    const dialog = page.getByRole('dialog', { name: 'Nuevo recordatorio' });
    await dialog.getByLabel('Qué es').fill(title);
    await dialog.getByRole('button', { name: 'Guardar' }).click();
    await expect(dialog).toBeHidden();
    await page.screenshot({ path: `test-results/calendar-${view}-${box.width | 0}.png` });
  }
  // Lo apuntado se abre para cambiarlo; no añade otro
  await today.getByRole('button', { name: 'Torneo' }).click();
  await expect(page.getByRole('dialog', { name: 'Cambiar recordatorio' })).toBeVisible();
  await page.keyboard.press('Escape');
  await page.getByRole('radio', { name: 'Lista' }).click();
  await expect(page.locator('.note-row')).toHaveCount(2);
});
