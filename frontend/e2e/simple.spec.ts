import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Menos cosas en cada pantalla, sobre todo para quien empieza (ADR-306). */
test('recién llegado: cada pantalla enseña solo por dónde empezar @mobile', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/');
  await expect(page.getByText('Empieza por tus hobbies')).toBeVisible();
  await expect(page.locator('hc-dashboard-view')).toHaveCount(0);

  for (const [url, title] of [
    ['/h/gaming/collection', 'Tu colección está vacía'],
    ['/h/gaming/wishlist', 'Tu lista de deseos está vacía'],
    ['/h/gaming/tracking', 'Aún no sigues nada'],
  ] as const) {
    await page.goto(url);
    const main = page.getByRole('main');
    await expect(main.getByText(title)).toBeVisible();
    await expect(main.getByRole('link', { name: 'Explora el catálogo' })).toBeVisible();
    // Nada que buscar, ordenar ni arrastrar
    await expect(main.locator('.filters')).toBeHidden();
    await expect(main.locator('.board .column:visible')).toHaveCount(0);
  }
});

test('proponer está en el menú del catálogo, no en la cabecera @mobile', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/catalog');
  await expect(page.locator('hc-item-card').first()).toBeVisible();
  await expect(page.getByText('Proponer algo que falta')).toHaveCount(0);
  await page.getByRole('button', { name: 'Opciones del catálogo' }).click();
  await page.getByRole('menuitem', { name: 'Proponer algo que falta' }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/items\/new/);
});

test('ajustes: guardar sale al cambiar algo y las preferencias se guardan solas', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/settings/profile');
  const bar = page.locator('.save-bar');
  await expect(page.getByLabel('Ubicación')).toBeVisible();
  await expect(bar).toHaveCount(0);
  await page.getByLabel('Ubicación').fill('Madrid');
  await bar.getByRole('button', { name: 'Guardar' }).click();
  await expect(bar).toHaveCount(0);

  await page.goto('/settings/appearance');
  await page.getByRole('combobox', { name: 'Zona horaria' }).click();
  const saved = page.waitForResponse((r) => r.url().includes('/me/settings') && r.ok());
  await page.getByRole('option', { name: 'Europe/London' }).click();
  await saved;
  await page.reload();
  await expect(page.getByRole('combobox', { name: 'Zona horaria' })).toContainText('Europe/London');
});
