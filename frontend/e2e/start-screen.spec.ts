import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Pantalla de inicio a tu gusto (ADR-347): con qué se abre la app y los accesos rápidos. */
test('se abre con el hobby elegido y los accesos rápidos llevan a su sitio', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));

  // Fijar la pantalla en la que se está, desde el menú de la foto
  await page.goto('/h/gaming/catalog');
  await expect(page.locator('hc-catalog h1')).toBeVisible();
  await page.getByRole('button', { name: 'Menú de usuario' }).click();
  await page.getByRole('menuitem', { name: 'Fijar en Inicio' }).click();
  await expect(page.getByText('Fijado en Inicio')).toBeVisible();

  // En Ajustes, que la app se abra en Videojuegos
  await page.goto('/settings/appearance');
  const saved = page.waitForResponse((r) => r.url().endsWith('/me/preferences') && r.ok());
  await page.getByRole('combobox', { name: 'Al abrir la app, ir a' }).click();
  await page.getByRole('option', { name: 'Videojuegos' }).click();
  await saved;

  // Volver a abrir la app es otra visita: la marca de «ya abierta» va con la pestaña
  await page.evaluate(() => sessionStorage.removeItem('hc.opened'));
  await page.goto('/');
  await expect(page).toHaveURL(/\/h\/gaming$/);

  // El botón Inicio sigue llevando a Inicio
  await page.locator('.shell__brand').click();
  await expect(page).toHaveURL(/:\d+\/$/);
});

test('los accesos rápidos se eligen, se ordenan y se quitan', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  // Algo suyo: a quien acaba de llegar, Inicio solo le dice por dónde empezar
  await page.goto('/h/gaming');
  const follow = page.getByRole('button', { name: 'Seguir', exact: true });
  const saved = page.waitForResponse((r) => r.request().method() !== 'GET' && r.ok());
  await follow.click();
  await saved;
  // Al seguirlo, el botón se va y dejarlo queda en el menú (ADR-349)
  await expect(follow).toBeHidden();
  await page.getByRole('button', { name: 'Opciones del hobby' }).click();
  await expect(page.getByRole('menuitem', { name: 'Dejar de seguir' })).toBeVisible();
  await page.goto('/');
  await page.getByRole('button', { name: 'Accesos rápidos' }).click();

  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: 'Catálogo' }).click();
  await dialog.getByRole('button', { name: /colección/i }).click();
  await expect(dialog.getByRole('listitem')).toHaveText([/Catálogo/, /colección/i]);
  await dialog.getByRole('button', { name: /Subir «.*colección»/i }).click();
  await expect(dialog.getByRole('listitem')).toHaveText([/colección/i, /Catálogo/]);
  await dialog.getByRole('button', { name: 'Listo' }).click();

  const bar = page.getByRole('navigation', { name: 'Accesos rápidos' });
  await expect(bar.getByRole('link')).toHaveText([/colección/i, /Catálogo/]);
  await page.reload();
  await bar.getByRole('link', { name: /Catálogo/ }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/catalog/);
});
