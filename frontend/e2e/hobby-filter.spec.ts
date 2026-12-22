import { expect, test } from '@playwright/test';
import { login } from './support';

const admin = {
  email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
  username: '',
};

/** Todo va por hobbies, también la administración (ADR-192). */
test('administración: el hobby elegido sigue al cambiar de pantalla', async ({ page }) => {
  await login(page, admin);
  await page.goto('/admin/items');
  const hobbies = page.getByRole('listbox', { name: 'Hobby' });
  await hobbies.getByRole('option', { name: /Libros/ }).click();
  await expect(page).toHaveURL(/hobby=books/);
  // Una pantalla sin recuentos: con ellos, si el elegido no tiene nada salta al que sí (ADR-192)
  await page.goto('/admin/import');
  await expect(hobbies.getByRole('option', { name: /Libros/ })).toHaveAttribute(
    'aria-selected',
    'true',
  );
});

test('la flecha de arriba vuelve atrás y, al entrar directo, sube un nivel', async ({ page }) => {
  await login(page, admin);
  const back = page.locator('.shell__toolbar').getByRole('button', { name: 'Atrás' });
  await page.goto('/');
  await expect(page.locator('.shell__toolbar')).toBeVisible();
  await expect(back).toBeHidden();
  await page.goto('/admin/items');
  await back.click();
  await expect(page).toHaveURL(/\/admin$/);
  await page.goto('/explore');
  // Uno con contenido seguro: los vacíos no se ofrecen (ADR-237)
  await page
    .getByRole('main')
    .getByRole('link', { name: /Videojuegos/ })
    .first()
    .click();
  await expect(page).toHaveURL(/\/h\/gaming/);
  await back.click();
  await expect(page).toHaveURL(/\/explore/);
});

test('subir arriba en una lista larga', async ({ page }) => {
  await login(page, admin);
  await page.goto('/admin/items');
  const up = page.getByRole('button', { name: 'Subir arriba' });
  await expect(page.locator('h1')).toBeVisible();
  await expect(up).toBeHidden();
  const content = page.locator('mat-sidenav-content.shell__content');
  await content.evaluate((e) => {
    const filler = document.createElement('div');
    // Sin esto, la columna flex lo encoge a 0 cuando el catálogo es corto
    filler.style.flex = '0 0 5000px';
    e.append(filler);
  });
  // Al terminar de entrar, la página vuelve arriba: se baja hasta que se queda
  await expect(async () => {
    await content.evaluate((e) => (e.scrollTop = 4000));
    await expect(up).toBeVisible({ timeout: 1000 });
  }).toPass();
  await up.click();
  await expect(page.locator('h1')).toBeInViewport();
  await expect(up).toBeHidden();
});
