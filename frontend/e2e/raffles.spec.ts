import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

const ADMIN = {
  username: '',
  email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
};
const PIXEL =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';

/** Sorteos, anuncios secundarios, fechas y zonas de rendimiento (ADR-323, ADR-324). */
test('sorteo: se prepara en administración, sale al entrar una vez y se participa', async ({
  page,
  request,
}) => {
  const title = 'Sorteo E2E ' + Date.now().toString(36);
  const headers = await memberHeaders(request, ADMIN);
  // Solo para quien usa inglés y sigue LEGO: no estorba a las demás pruebas
  const me = await registerVerified(request);
  const own = await memberHeaders(request, me);
  const { settings } = await (await request.get('/api/v1/me', { headers: own })).json();
  const { theme, timezone, privacy } = settings;
  const saved = await request.patch('/api/v1/me/settings', {
    headers: own,
    data: { language: 'en', theme, timezone, privacy },
  });
  expect(saved.ok()).toBeTruthy();
  expect((await request.put('/api/v1/me/hobbies/lego', { headers: own })).ok()).toBeTruthy();

  await login(page, ADMIN);
  await page.goto('/admin/raffles');
  await page.getByRole('button', { name: 'Nuevo sorteo' }).click();
  await page
    .getByRole('textbox', { name: /Título/ })
    .first()
    .fill(title);
  await page
    .getByRole('textbox', { name: /^Texto/ })
    .first()
    .fill('Una caja de sobres');
  await page.locator('input[type=file]').setInputFiles({
    name: 'caja.png',
    mimeType: 'image/png',
    buffer: Buffer.from(PIXEL, 'base64'),
  });
  await expect(page.locator('aside img')).toBeVisible();
  for (const [segment, value] of [
    ['Idioma', 'English'],
    ['Siguen un hobby', 'LEGO'],
  ]) {
    await page.getByRole('button', { name: 'Añadir segmento' }).click();
    await page.getByRole('combobox', { name: 'Segmento' }).last().click();
    await page.getByRole('option', { name: segment }).click();
    await page
      .getByRole('combobox', { name: segment === 'Idioma' ? 'Idioma' : 'Hobby' })
      .last()
      .click();
    await page.getByRole('option', { name: value }).click();
  }
  await expect(page.getByRole('status').filter({ hasText: 'Personas: ' })).toBeVisible();
  await page.getByRole('checkbox', { name: 'Publicado' }).check();
  await page.evaluate(() => scrollTo(0, 0));
  await page.waitForTimeout(300);
  await page.screenshot({ path: 'test-results/raffle-admin.png' });
  await page.getByRole('button', { name: 'Guardar' }).click();
  const row = page.getByRole('listitem').filter({ hasText: title });
  await expect(row).toContainText('Abierto');
  const all = await (await request.get('/api/v1/admin/raffles', { headers })).json();
  const raffle = all.find((r: { title: { es: string } }) => r.title.es === title);

  try {
    await page.context().clearCookies();
    await page.evaluate(() => localStorage.clear());
    await login(page, me);
    const popup = page.getByRole('dialog').filter({ hasText: title });
    await expect(popup).toBeVisible();
    await page.waitForTimeout(500);
    await page.screenshot({ path: 'test-results/raffle-popup.png' });
    await popup.getByRole('link', { name: 'See more' }).click();
    await expect(page).toHaveURL(/\/raffles$/);
    await page.getByRole('button', { name: 'Join' }).click();
    await expect(page.getByText('You are in')).toBeVisible();
    await page.screenshot({ path: 'test-results/raffle-page.png' });
    await expect(page.getByRole('link', { name: 'Raffles' }).first()).toBeAttached();
    // La ventana no vuelve a salir
    const asked = page.waitForResponse('**/api/v1/raffles/popup');
    await page.goto('/');
    expect(await (await asked).json()).toEqual([]);
    await expect(page.getByRole('dialog')).toHaveCount(0);
  } finally {
    await request.delete('/api/v1/admin/raffles/' + raffle.id, { headers });
  }
});

test('un anuncio secundario y fijo sale en Inicio y no se puede cerrar', async ({
  page,
  request,
}) => {
  const text = 'Fijo E2E ' + Date.now().toString(36);
  await login(page, ADMIN);
  await page.goto('/admin/announcements');
  await page.getByRole('button', { name: 'Nuevo anuncio' }).click();
  await page
    .getByRole('textbox', { name: /Texto del anuncio/ })
    .first()
    .fill(text);
  await page.getByRole('radio', { name: /Secundario/ }).check();
  await page.getByRole('checkbox', { name: 'No se puede cerrar' }).check();
  await page.screenshot({ path: 'test-results/announcement-editor.png', fullPage: true });
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: text })).toContainText('fijo');
  await page.screenshot({ path: 'test-results/announcement-list.png' });
  const headers = await memberHeaders(request, ADMIN);
  const all = await (await request.get('/api/v1/admin/announcements', { headers })).json();
  const made = all.find((a: { message: { es: string } }) => a.message.es === text);
  try {
    await page.goto('/');
    const card = page.getByRole('list', { name: 'Anuncios' }).getByText(text);
    await expect(card).toBeVisible();
    await expect(
      page.getByRole('listitem').filter({ hasText: text }).getByRole('button'),
    ).toHaveCount(0);
    await page.screenshot({ path: 'test-results/announcement-home.png' });
    await page.goto('/explore');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expect(page.getByText(text)).toHaveCount(0);
  } finally {
    await request.delete('/api/v1/admin/announcements/' + made.id, { headers });
  }
});

test('rendimiento por zonas y sesiones de una alerta', async ({ page }) => {
  await login(page, ADMIN);
  await page.goto('/admin/performance');
  const paths = page.locator('table tbody tr');
  await expect(paths.first()).toBeVisible();
  await expect(page.getByRole('cell', { name: /^[A-Z]+ \/admin/ })).toHaveCount(0);
  await page.getByRole('option', { name: 'Administración' }).click();
  await expect(page.getByRole('cell', { name: /^[A-Z]+ \/admin/ }).first()).toBeVisible();
  await page.screenshot({ path: 'test-results/performance.png' });
});
