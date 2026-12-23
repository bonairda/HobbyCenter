import { expect, test } from '@playwright/test';
import { login } from './support';

const ADMIN = {
  email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
  username: '',
};

// Con el service worker, las respuestas simuladas no llegan a la página
test.use({ serviceWorkers: 'block' });

/** Contacto (ADR-261): la administración pone el correo y se ve también sin sesión. */
test('contacto: el correo de los ajustes se ve sin cuenta', async ({ page, browser }) => {
  await login(page, ADMIN);
  await page.goto('/admin/settings');
  const email = page.getByRole('textbox', { name: /Correo de contacto/ });
  const save = page.locator('.setting', { has: email }).getByRole('button', { name: 'Guardar' });
  await email.fill('hola@hobbycenter.test');
  await save.click();
  await expect(save).toBeDisabled();

  const visitor = await browser.newContext({ locale: 'es-ES' });
  const anon = await visitor.newPage();
  await anon.goto('/login');
  await anon.getByRole('main').getByRole('link', { name: 'Contacto' }).click();
  await expect(anon.getByText('hola@hobbycenter.test')).toBeVisible();
  await expect(anon.getByRole('link', { name: 'Escribir un correo' })).toHaveAttribute(
    'href',
    'mailto:hola@hobbycenter.test?subject=HobbyCenter',
  );
  await anon.screenshot({ path: 'test-results/contact.png' });
  await visitor.close();

  await email.fill('');
  await save.click();
  await expect(save).toBeDisabled();
  await page.goto('/contact');
  await expect(page.getByText('Todavía no hay un correo de contacto.')).toBeVisible();
});

test('noticias: las fuentes recomendadas se añaden con un toque', async ({ page }) => {
  await login(page, ADMIN);
  let sent: { url?: string; section?: string } = {};
  // Sin salir a internet: solo se mira lo que se pide
  await page.route('**/api/v1/admin/news-sources', async (route) => {
    if (route.request().method() !== 'POST') return route.continue();
    sent = route.request().postDataJSON();
    await route.fulfill({ status: 409, json: { type: 'source-exists', status: 409 } });
  });
  await page.goto('/admin/news-sources?hobby=tcg&section=POKEMON');
  await page.getByRole('button', { name: /Añadir e importar PokéBeach/ }).click();
  await expect.poll(() => sent.section).toBe('POKEMON');
  expect(sent.url).toContain('front-page-news');
  await page.screenshot({ path: 'test-results/news-suggested.png' });
});
