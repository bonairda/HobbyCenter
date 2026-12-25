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

/** ADR-307: nada que guardar a mano en las preferencias, y todas sus páginas a la vista. */
test('ajustes: privacidad, registro y avisos se guardan solos, y «Mis datos» se ve @mobile', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/settings/privacy');
  const saved = (url: string) =>
    page.waitForResponse((r) => r.url().includes(url) && r.request().method() !== 'GET' && r.ok());
  let done = saved('/me/settings');
  await page.getByRole('switch', { name: 'Mostrar mis listas' }).click();
  await done;
  await page.reload();
  await expect(page.getByRole('switch', { name: 'Mostrar mis listas' })).not.toBeChecked();

  // Salir justo después de tocar no pierde el cambio
  await page.goto('/settings/record');
  const trades = page.getByRole('switch', { name: /Contar los intercambios/ });
  await expect(trades).toBeChecked();
  done = saved('/me/');
  await trades.click();
  await page.getByRole('link', { name: 'Avisos' }).click();
  await done;
  await page.getByRole('link', { name: 'Al registrar' }).click();
  await expect(trades).not.toBeChecked();

  await page.goto('/settings/notifications');
  const mail = page
    .getByRole('row', { name: /Nuevos seguidores/ })
    .getByRole('checkbox')
    .nth(1);
  await expect(mail).not.toBeChecked();
  done = saved('/me/notification');
  await mail.click();
  await done;
  await page.reload();
  await expect(mail).toBeChecked();

  await page.goto('/settings/account');
  const data = page.getByRole('link', { name: 'Mis datos' });
  await expect(data).toBeInViewport({ ratio: 1 });
  await data.click();
  await expect(page.getByRole('button', { name: 'Descargar datos' })).toBeVisible();
});
