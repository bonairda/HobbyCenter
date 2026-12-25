import { expect, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Foto, banner y marco desde el propio perfil (ADR-314). */
test('perfil: poner foto y banner y elegir un marco conseguido @mobile', async ({
  page,
  request,
}) => {
  const me = await registerVerified(request);
  const headers = await memberHeaders(request, me);
  const found = await request.get('/api/v1/items?hobby=tcg&q=Carta MAGIC E2E&size=1', { headers });
  const one = ((await found.json()) as { content: { id: string }[] }).content[0];
  const saved = await request.patch(`/api/v1/me/items/${one.id}`, {
    headers,
    data: { inCollection: true },
  });
  expect(saved.ok()).toBeTruthy();

  await login(page, me);
  await page.goto('/u/' + me.username);
  const cover = page.locator('hc-profile-cover');
  const image = {
    name: 'foto.png',
    mimeType: 'image/png',
    buffer: await page.screenshot(),
  };
  const files = cover.locator('input[type=file]');

  await files.first().setInputFiles(image);
  await page.getByRole('button', { name: 'Usar' }).click();
  await expect(cover.locator('.banner')).toHaveAttribute('style', /\/api\/v1\/files\//);

  await files.last().setInputFiles(image);
  const stage = page.getByRole('group', { name: 'Mueve la imagen con las flechas' });
  await stage.press('ArrowRight');
  await page.getByRole('button', { name: 'Usar' }).click();
  await expect(cover.locator('hc-avatar img')).toBeVisible();
  // La cabecera de la web cambia a la vez
  await expect(page.locator('.shell__avatar img')).toBeVisible();

  // «Primera pieza» ya está conseguido; el de cien piezas, no
  await page.getByRole('button', { name: 'Marco', exact: true }).click();
  const frames = page.getByRole('dialog');
  await expect(frames.getByRole('button', { name: /Gran coleccionista/ })).toBeDisabled();
  await frames.getByRole('button', { name: 'Primera pieza' }).click();
  await expect(cover.locator('hc-avatar .ring')).toBeVisible();

  await page.reload();
  await expect(cover.locator('hc-avatar .ring')).toBeVisible();
  await expect(cover.locator('hc-avatar img')).toBeVisible();
  const wide = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth);
  expect(wide).toBeLessThanOrEqual(0);

  // Quitar la foto deja la inicial
  await cover.getByRole('button', { name: 'Foto y marco' }).click();
  await page.getByRole('menuitem', { name: 'Quitar foto' }).click();
  await expect(cover.locator('hc-avatar img')).toHaveCount(0);
});
