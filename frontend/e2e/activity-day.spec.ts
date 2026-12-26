import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** El día de una actividad, gastos en cualquier hobby y Steam en Videojuegos (ADR-321). */
test('pulsar una actividad resume lo de ese día', async ({ page, request }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  // Juegos propios: en el CI el catálogo está casi vacío y alguno aún no ha salido
  const admin = await memberHeaders(request, {
    username: '',
    email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
  });
  for (let n = 0; n < 5; n++) {
    const title = `Del día ${n} ${me.username}`;
    const game = await request.post('/api/v1/admin/items', {
      headers: admin,
      data: { hobby: 'gaming', type: 'GAME', title },
    });
    expect(game.ok()).toBeTruthy();
    const i = await game.json();
    const data =
      n < 3 ? { inCollection: true, trackingStatus: n ? 'PLAYING' : null } : { inWishlist: true };
    expect((await request.patch('/api/v1/me/items/' + i.id, { headers, data })).ok()).toBeTruthy();
  }
  await login(page, me);
  await page.goto('/u/' + me.username);
  const card = page.locator('hc-activity-card').first();
  await expect(card).toBeVisible();
  // Las actividades llegan por eventos: se espera a que estén
  await expect(async () => {
    await page.reload();
    await expect(page.locator('hc-activity-card')).toHaveCount(3, { timeout: 2000 });
  }).toPass({ timeout: 20000 });
  await card.locator('article').click({ position: { x: 200, y: 8 } });
  await expect(page).toHaveURL(/\/activity\//);
  const day = page.locator('hc-activity-day');
  await expect(day.getByRole('heading', { level: 2 })).toContainText('Videojuegos');
  await expect(day.getByRole('heading', { name: /En la colección 3/ })).toBeVisible();
  await expect(day.getByRole('heading', { name: /En la lista de deseos 2/ })).toBeVisible();
  await page.screenshot({ path: 'test-results/activity-day.png', fullPage: true });
  await day.getByRole('radio', { name: 'Por elemento' }).click();
  await expect(day.getByRole('heading', { level: 3 }).first()).not.toContainText('En la');
  await expect(day.locator('small').first()).toContainText('En la colección');
  await page.screenshot({ path: 'test-results/activity-type.png', fullPage: true });
});

test('gastos y valor deja elegir cualquier hobby; Steam solo está en Videojuegos', async ({
  page,
  request,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  // Gastos y valor es de Premium: administración se lo abre a esa persona
  const me = await registerVerified(request);
  const own = await memberHeaders(request, me);
  const { id } = await (await request.get('/api/v1/me', { headers: own })).json();
  const admin = await memberHeaders(request, {
    username: '',
    email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
  });
  const unlock = '/api/v1/admin/users/' + id + '/entitlements/all';
  expect((await request.put(unlock, { headers: admin })).ok()).toBeTruthy();
  await login(page, me);
  await page.goto('/money?hobby=books');
  await expect(page.getByRole('radio', { name: 'Semana' })).toBeVisible();
  await page.getByRole('button', { name: /^Hobby: / }).click();
  await page.getByRole('menuitemradio', { name: 'Videojuegos' }).click();
  await expect(page).toHaveURL(/hobby=gaming/);
  await expect(page.getByRole('radio', { name: 'Semana' })).toBeVisible();
  await page.screenshot({ path: 'test-results/money-any.png' });

  await page.goto('/steam');
  await expect(page).toHaveURL(/\/h\/gaming\/steam$/);
  await page.getByRole('button', { name: 'Menú de usuario' }).click();
  await page.getByRole('menuitem', { name: 'Mi colección' }).click();
  await expect(page.getByRole('menuitem', { name: 'Gastos y valor' })).toBeVisible();
  await expect(page.getByRole('menuitem', { name: 'Steam' })).toHaveCount(0);
});
