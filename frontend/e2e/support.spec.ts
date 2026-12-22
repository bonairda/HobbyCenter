import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const ADMIN = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
const PIXEL = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==',
  'base64',
);

/** Avisar de un error con una captura, hablar con el equipo y darlo por solucionado (ADR-122). */
test('ayuda: un error se cuenta, se atiende y se soluciona', async ({ browser, request }) => {
  test.setTimeout(90_000);
  const me = await registerVerified(request);
  const title = `Error de ${me.username}`;
  const user = await (await browser.newContext()).newPage();
  await login(user, me);
  await user.goto('/support');
  await user.getByRole('link', { name: 'Avisar de un error' }).click();
  await user.getByRole('textbox', { name: 'Título' }).fill(title);
  await user.getByRole('textbox', { name: 'Cuéntanoslo' }).fill('Al abrir la ficha no pasa nada.');
  await user
    .locator('input[type=file]')
    .setInputFiles({ name: 'captura.png', mimeType: 'image/png', buffer: PIXEL });
  await expect(user.getByRole('img', { name: 'Captura 1' })).toBeVisible();
  await user.screenshot({ path: 'test-results/support-new.png', fullPage: true });
  await user.getByRole('button', { name: 'Enviar' }).click();
  await expect(user.getByRole('heading', { name: title })).toBeVisible();
  await expect(user.getByRole('img', { name: 'Captura 1' })).toBeVisible();

  const admin = await (await browser.newContext()).newPage();
  await login(admin, { email: ADMIN, username: '' });
  await admin.goto('/admin/support');
  await admin.getByRole('searchbox').fill(title);
  await admin.getByRole('searchbox').press('Enter');
  await admin.getByRole('link', { name: title }).click();
  await expect(admin.getByRole('heading', { name: title })).toBeVisible();
  // Dos mensajes seguidos: un solo bloque, con la hora una vez y sin «Tú»; la burbuja le llega al momento
  await user.goto('/');
  for (const text of ['Hola', '¿En qué ficha?']) {
    await admin.getByRole('textbox', { name: 'Escribe un mensaje' }).fill(text);
    await admin.getByRole('button', { name: 'Enviar' }).click();
    await expect(admin.getByText(text, { exact: true })).toBeVisible();
  }
  await expect(admin.locator('hc-support-thread li')).toHaveCount(2);
  await expect(admin.locator('hc-support-thread time')).toHaveCount(1);
  await expect(user.getByRole('link', { name: 'Mensajes: 1 sin leer' })).toBeVisible();
  await expect(admin.getByText('En revisión').first()).toBeVisible();
  await admin.screenshot({ path: 'test-results/support-admin.png', fullPage: true });
  const adminAxe = await new AxeBuilder({ page: admin }).include('main').analyze();
  expect(adminAxe.violations.map((v) => v.id)).toEqual([]);

  // La respuesta sale en Mensajes y lleva a la solicitud
  await user.goto('/messages');
  await user.getByRole('link', { name: new RegExp(title) }).click();
  await expect(user.getByText('¿En qué ficha?')).toBeVisible();
  await expect(user.getByText('Equipo de HobbyCenter')).toBeVisible();
  const userAxe = await new AxeBuilder({ page: user }).include('main').analyze();
  expect(userAxe.violations.map((v) => v.id)).toEqual([]);
  await user.getByRole('button', { name: 'Ya está solucionado' }).click();
  await expect(user.getByText('Resuelta')).toBeVisible();
  // Cerrada: ya no se escribe, ni aquí ni en el panel, que se entera solo
  await expect(user.getByRole('textbox', { name: 'Escribe un mensaje' })).toBeHidden();
  await expect(user.getByRole('link', { name: 'Abrir otra' })).toBeVisible();
  await expect(admin.getByText('Está cerrada')).toBeVisible();
  await user.screenshot({ path: 'test-results/support-closed.png', fullPage: true });
});

test('ideas: se publican al revisarlas y se votan', async ({ browser, request }) => {
  test.setTimeout(90_000);
  const author = await registerVerified(request);
  const voter = await registerVerified(request);
  const title = `Idea de ${author.username}`;
  const a = await (await browser.newContext()).newPage();
  await login(a, author);
  await a.goto('/support/new?kind=FEATURE');
  await a.getByRole('textbox', { name: 'Título' }).fill(title);
  await a.getByRole('textbox', { name: 'Cuéntanoslo' }).fill('Para organizarme mejor.');
  await a.getByRole('button', { name: 'Enviar' }).click();
  await expect(a.getByText('La estamos revisando')).toBeVisible();
  const id = a.url().split('/').pop();

  const admin = await (await browser.newContext()).newPage();
  await login(admin, { email: ADMIN, username: '' });
  await admin.goto(`/admin/support/${id}`);
  await admin.getByRole('combobox', { name: 'Estado' }).click();
  await admin.getByRole('option', { name: 'Planificada' }).click();
  await admin.getByRole('button', { name: 'Guardar' }).click();
  await expect(admin.getByText('Es nueva y solo la ve')).toBeHidden();

  const v = await (await browser.newContext()).newPage();
  await v.setViewportSize({ width: 448, height: 998 });
  await login(v, voter);
  await v.goto('/support');
  await v.getByRole('searchbox').fill(title);
  await v.getByRole('searchbox').press('Enter');
  await v.getByRole('button', { name: `0 votos: ${title}` }).click();
  await expect(v.getByRole('button', { name: `1 voto: ${title}` })).toHaveAttribute(
    'aria-pressed',
    'true',
  );
  await v.screenshot({ path: 'test-results/support-ideas.png', fullPage: true });
  const axe = await new AxeBuilder({ page: v }).include('main').analyze();
  expect(axe.violations.map((x) => x.id)).toEqual([]);
});

test('tiendas cerca de mí: el navegador puede pedir la ubicación', async ({ browser, request }) => {
  const context = await browser.newContext({
    permissions: ['geolocation'],
    geolocation: { latitude: 40.42, longitude: -3.7 },
  });
  const page = await context.newPage();
  await login(page, await registerVerified(request));
  await page.goto('/shops');
  const search = page.waitForRequest((r) => r.url().includes('lat=40.42'));
  await page.getByRole('button', { name: 'Cerca de mí' }).click();
  await search;
  await context.close();
});
