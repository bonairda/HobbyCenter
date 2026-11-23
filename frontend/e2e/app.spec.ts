import { expect, test } from '@playwright/test';
import { login, mailLink, newAccount, PASSWORD, registerVerified } from './support';

test('registro, verificación por email e inicio de sesión @mobile', async ({ page, request }) => {
  const account = newAccount('reg');
  await page.goto('/register');
  await page.locator('input[formcontrolname="email"]').fill(account.email);
  await page.locator('input[formcontrolname="username"]').fill(account.username);
  await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
  await page.locator('mat-checkbox[formcontrolname="acceptTerms"] input').check();
  await page.locator('button[type="submit"]').click();
  await expect(page.getByText('Revisa tu email')).toBeVisible();

  const link = await mailLink(request, account.email, '/verify-email');
  await page.goto(new URL(link).pathname + new URL(link).search);
  await expect(page.getByText('¡Email confirmado!')).toBeVisible();

  await login(page, account);
  // Con sesión iniciada se abre una página que la exige
  await page.goto('/notifications');
  await expect(page.getByRole('heading', { name: 'Notificaciones' })).toBeVisible();
});

test('listas: crear y borrar con los diálogos de la app', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/lists');
  const name = `Favoritas ${Date.now()}`;
  await page.getByLabel('Nombre de la lista').fill(name);
  await page.getByRole('button', { name: 'Crear lista' }).click();
  // Al crearla se abre la lista
  await expect(page.getByRole('heading', { name: new RegExp(name) })).toBeVisible();

  await page.getByRole('button', { name: 'Editar' }).click();
  await page.getByRole('button', { name: 'Borrar lista' }).click();
  // Diálogo de Material (no el confirm() del navegador)
  const dialog = page.getByRole('dialog');
  await expect(dialog).toBeVisible();
  await dialog.getByRole('button', { name: 'Confirmar' }).click();
  await expect(page).toHaveURL(/\/lists$/);
  await expect(page.getByRole('link', { name: new RegExp(name) })).toHaveCount(0);
});

test('mercado y catálogo públicos con filtros en la URL', async ({ page }) => {
  await page.goto('/marketplace');
  await expect(page.getByRole('heading', { name: 'Mercado' })).toBeVisible();
  await page.getByRole('button', { name: /Filtros/ }).click();
  await page.getByLabel('Precio máximo').fill('10');
  await page.getByRole('button', { name: 'Aplicar' }).click();
  await expect(page.getByRole('button', { name: /Filtros \(1\)/ })).toBeVisible();

  await page.goto('/h/gaming/catalog?sort=title');
  await expect(page.getByRole('heading', { name: /Catálogo/ })).toBeVisible();
  await expect(page).toHaveURL(/sort=title/);
});

test('notificaciones y preferencias de un usuario nuevo', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/notifications');
  await expect(page.getByRole('heading', { name: 'Notificaciones' })).toBeVisible();
  await page.goto('/settings/notifications');
  // Los avisos de moderación no se pueden desactivar: no aparecen en la tabla
  await expect(page.getByText('Avisos de moderación')).toHaveCount(0);
  await expect(page.getByText('Respuestas a mis reseñas')).toBeVisible();
});
