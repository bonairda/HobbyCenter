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
  await expect(page.getByRole('heading', { name: 'Lanzamientos', level: 1 })).toBeVisible();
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
  await dialog.getByLabel('Duración (minutos)').fill('50');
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
