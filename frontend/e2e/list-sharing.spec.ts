import { expect, test } from '@playwright/test';
import { login, newAccount, PASSWORD, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;

/** ADR-141: comparto una lista privada, la otra persona la ve, la edita cuando puede y la copia. */
test('listas: compartir con otra persona', async ({ page, browser, request }) => {
  test.setTimeout(90_000);
  const ana = await registerVerified(request, newAccount('ana'));
  const bob = await registerVerified(request, newAccount('bob'));
  const session = await request.post('/api/v1/auth/login', {
    data: { identifier: ana.email, password: PASSWORD },
  });
  const headers = { Authorization: 'Bearer ' + (await session.json()).accessToken };
  const created = await request.post('/api/v1/me/lists', {
    headers,
    data: { name: 'Para jugar juntos', visibility: 'PRIVATE' },
  });
  const { id } = await created.json();
  await request.put(`/api/v1/me/lists/${id}/items/${ITEM_ID}`, { headers, data: {} });

  await login(page, ana);
  await page.goto('/lists/' + id);
  await page.getByRole('button', { name: 'Compartir' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByText('Todavía nadie.')).toBeVisible();
  await dialog.getByLabel('Buscar a alguien').fill(bob.username);
  await dialog.getByRole('button', { name: 'Añadir a ' + bob.username }).click();
  await expect(
    dialog.getByRole('combobox', { name: 'Qué puede hacer ' + bob.username }),
  ).toBeVisible();

  const other = await browser.newPage();
  await login(other, bob);
  await other.goto('/notifications');
  await other.getByText('ha compartido contigo la lista «Para jugar juntos»').click();
  await expect(other).toHaveURL(new RegExp('/lists/' + id));
  await expect(other.getByText('La han compartido contigo.')).toBeVisible();
  await expect(other.getByRole('button', { name: 'Editar' })).toHaveCount(0);

  // Con permiso para editar, la lista sale en «Listas» de la ficha de un item
  await dialog.getByRole('combobox', { name: 'Qué puede hacer ' + bob.username }).click();
  // El desplegable cambia antes de que conteste el servidor
  const granted = page.waitForResponse(
    (r) => r.request().method() === 'PUT' && r.url().includes(bob.username),
  );
  await page.getByRole('option', { name: 'Puede editarla' }).click();
  await granted;
  await expect(
    dialog.getByRole('combobox', { name: 'Qué puede hacer ' + bob.username }),
  ).toContainText('editarla');
  await other.reload();
  await expect(other.getByText('Puedes editarla')).toBeVisible();
  await other.goto('/lists');
  await expect(other.getByRole('heading', { name: 'Compartidas conmigo' })).toBeVisible();
  await other.getByRole('link', { name: /Para jugar juntos/ }).click();

  await other.getByRole('button', { name: 'Guardar una copia' }).click();
  await expect(other.getByText('Copia guardada en Mis listas')).toBeVisible();
  await expect(other.getByRole('button', { name: 'Compartir' })).toBeVisible();
  await other.close();
});

/** ADR-142: todas las webs juntas, y cada una lleva a su importación con todo elegido. */
test('importar: las webs disponibles están juntas', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/import');
  await page.locator('label.pick', { hasText: 'Videojuegos' }).click();
  await page.locator('label.pick', { hasText: 'Steam' }).click();
  await expect(page.getByRole('radio', { name: 'Steam' })).toBeChecked();
  await expect(page.getByText('Tus juegos, las horas que llevas y tus logros.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Continuar' })).toHaveAttribute(
    'href',
    '/h/gaming/steam',
  );
  await page.locator('label.pick', { hasText: 'Libros' }).click();
  await page.locator('label.pick', { hasText: 'Goodreads' }).click();
  await page.getByRole('link', { name: 'Continuar' }).click();
  await expect(page).toHaveURL(/\/h\/books\/collection\/import\?format=GOODREADS/);
  await expect(page.locator('mat-select').filter({ hasText: 'Goodreads' })).toBeVisible();
});

/** ADR-142: el inicio de un hobby cuenta lo mío y lo que hay. */
test('hobby: el inicio enseña lo que hay y lo mío', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/gaming');
  await expect(page.getByRole('heading', { name: 'Empieza por aquí' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Lo más popular' })).toBeVisible();

  const session = await request.post('/api/v1/auth/login', {
    data: { identifier: account.email, password: PASSWORD },
  });
  const headers = { Authorization: 'Bearer ' + (await session.json()).accessToken };
  const saved = await request.put('/api/v1/me/items/' + ITEM_ID, {
    headers,
    data: { trackingStatus: 'BACKLOG' },
  });
  expect(saved.ok()).toBeTruthy();
  await page.reload();
  await page.getByRole('button', { name: '¿Qué toca ahora?' }).click();
  await expect(page.getByText('Te toca')).toBeVisible();
});

/** ADR-146 y ADR-147: «Añadir» lleva a algo; una lista sale de otra. La barra, siempre igual (ADR-217). */
test('móvil: «Añadir» abre su menú y una lista se hace a partir de otra', async ({
  page,
  request,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  const account = await registerVerified(request);
  const session = await request.post('/api/v1/auth/login', {
    data: { identifier: account.email, password: PASSWORD },
  });
  const headers = { Authorization: 'Bearer ' + (await session.json()).accessToken };
  const created = await request.post('/api/v1/me/lists', { headers, data: { name: 'Clásicos' } });
  const { id } = await created.json();
  await request.put(`/api/v1/me/lists/${id}/items/${ITEM_ID}`, { headers, data: {} });

  await login(page, account);
  const bar = page.locator('.shell__bottom-nav');
  const add = bar.getByRole('button', { name: 'Añadir' });
  // El del centro no lleva nombre a la vista, pero sí para quien no lo ve (ADR-278)
  for (const [url, center] of [
    ['/settings', 'Menú rápido'],
    ['/messages', 'Menú rápido'],
    [`/h/gaming/items/${ITEM_ID}`, 'Menú de Videojuegos'],
  ] as const) {
    await page.goto(url);
    await expect(bar.locator('> *')).toHaveText([/Inicio/, /Buscar/, /^/, /Añadir/, /Perfil/]);
    await expect(bar.locator('> :nth-child(3)')).toHaveAccessibleName(center);
  }
  await page.goto('/h/gaming');
  await add.click();
  await expect(page.getByRole('menuitem', { name: 'Crear una lista' })).toBeVisible();
  // Está al lado, en la barra (ADR-322)
  await expect(page.getByRole('menuitem', { name: /Buscar/ })).toHaveCount(0);
  await page.screenshot({ path: 'test-results/add-menu.png' });
  await page.getByRole('menuitem', { name: 'Crear una lista' }).click();

  // Nueva, partiendo de otra
  await page.getByLabel('Nombre de la lista').fill('Mis favoritos');
  await page.getByRole('combobox', { name: 'Partir de otras listas (opcional)' }).click();
  await page.getByRole('option', { name: /Clásicos/ }).click();
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: 'Crear lista' }).click();
  await expect(page.getByRole('heading', { name: 'Mis favoritos' })).toBeVisible();
  await expect(page.locator('.entry')).toHaveCount(1);

  // Desde la propia lista: a otra nueva, y volcar lo que ya está no repite
  await page.getByRole('button', { name: 'Usar en otra lista' }).click();
  const dialog = page.getByRole('dialog');
  await page.screenshot({ path: 'test-results/list-fill.png' });
  await dialog.getByLabel('Nombre de la lista').fill('Tercera');
  await dialog.getByRole('button', { name: 'Crear lista' }).click();
  await expect(page.getByRole('heading', { name: 'Tercera' })).toBeVisible();
  await page.getByRole('button', { name: 'Añadir desde otra lista' }).click();
  await dialog.getByRole('combobox', { name: '¿De qué lista?' }).click();
  await page.getByRole('option', { name: /Clásicos/ }).click();
  await dialog.getByRole('button', { name: 'Añadir todo' }).click();
  await expect(page.getByText('No había nada nuevo que añadir.')).toBeVisible();
  await expect(page.locator('.entry')).toHaveCount(1);
});
