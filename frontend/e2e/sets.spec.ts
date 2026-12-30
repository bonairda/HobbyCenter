import { expect, test } from '@playwright/test';
import { Account, login, memberHeaders, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;
const EXPANSION_TITLE = process.env['E2E_EXPANSION_TITLE']!;

/**
 * Fase 27 (ADR-116): el juego base y su expansión forman un set; se marca con el botón de debajo (tocar la carta abre su ficha), se completa y
 * lo que falta va a la wishlist. Y un set propio al que se le añade algo.
 */
test('sets: marcar con su botón, abrir la ficha, completar y lo que falta a la wishlist', async ({
  page,
  request,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await page.getByRole('button', { name: /Añadir a mi colección/ }).click();
  await expect(page.getByRole('button', { name: /Detalles de mi ejemplar/ })).toBeVisible();

  // «Mis series» y «Mis sets» llevan ahora a «Listas» (ADR-177)
  await page.goto('/h/gaming/series');
  await expect(page).toHaveURL(/\/h\/gaming\/lists$/);
  const card = page.locator('hc-set-card', { hasText: ITEM_TITLE });
  await expect(card).toContainText('1 de 2');
  await card.click();

  // Tocar la carta abre su ficha, sin añadir nada (ADR-219)
  const tile = page.locator('li.tile', { hasText: EXPANSION_TITLE });
  await tile.getByRole('link').click();
  await expect(page.getByRole('heading', { name: EXPANSION_TITLE }).first()).toBeVisible();
  await page.goBack();
  await expect(page.locator('.progress')).toContainText('1 de 2');

  await tile.getByRole('button', { name: `Añadir ${EXPANSION_TITLE} a mi colección` }).click();
  await expect(page.getByText('¡Completa!').first()).toBeVisible();

  // Una copia más: cuenta como repetida
  await page.getByRole('button', { name: `Una copia más de ${EXPANSION_TITLE}` }).click();
  await expect(page.locator('li.tile', { hasText: EXPANSION_TITLE })).toContainText('2 copias');
  await page.getByRole('radio', { name: 'Repetidas' }).click();
  await expect(page.locator('li.tile')).toHaveCount(1);
  await page.getByRole('radio', { name: 'Todas' }).click();

  // Sin copias sale de la colección; lo que falta, a la wishlist
  await page.getByRole('button', { name: `Una copia menos de ${EXPANSION_TITLE}` }).click();
  await page.getByRole('button', { name: `Quitar ${EXPANSION_TITLE} de mi colección` }).click();
  await expect(page.locator('.progress')).toContainText('1 de 2');
  await page.getByRole('button', { name: 'Lo que falta, a la lista de deseos' }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: /Confirmar|Aceptar|Añadir|Sí/ })
    .click();
  await expect(page.getByText('1 añadido a la lista de deseos')).toBeVisible();
  await expect(
    page.getByRole('button', { name: 'Lo que falta, a la lista de deseos' }),
  ).toBeHidden();

  // Seguirlo como objetivo: sale en «Mis objetivos»
  await page.getByRole('button', { name: 'Ponerlo como objetivo' }).click();
  await expect(page.getByRole('switch', { name: 'Es un objetivo' })).toBeChecked();
  await page.screenshot({ path: 'test-results/set-detail.png', fullPage: true });
  await page.goto('/h/gaming/lists');
  await expect(page.getByRole('heading', { name: 'Mis objetivos' })).toBeVisible();
  await expect(page.locator('hc-set-card', { hasText: ITEM_TITLE })).toContainText('Objetivo');
});

/** ADR-379: el equipo añade a una expansión las promos que la fuente trae aparte, quita una carta y la devuelve. */
test('expansiones: la administración cambia sus cartas', async ({ page, request }) => {
  const admin = {
    email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
    username: '',
  } as Account;
  const headers = await memberHeaders(request, admin);
  const id = Date.now().toString(36);
  const card = async (title: string, set: string, setCode: string, collectorNumber: string) => {
    const res = await request.post('/api/v1/admin/items', {
      headers,
      data: {
        hobby: 'tcg',
        type: 'CARD',
        title: `${title} ${id}`,
        attributes: { game: 'POKEMON', set: `${set} ${id}`, setCode, collectorNumber },
      },
    });
    expect(res.ok()).toBeTruthy();
    return (await res.json()).id as string;
  };
  const first = await card('Primera', 'Base', `B${id}`, '1');
  await card('Segunda', 'Base', `B${id}`, '2');
  const promo = await card('Promo 101', 'Promos', `P${id}`, '101');
  for (const n of ['102', '103']) await card(`Promo ${n}`, 'Promos', `P${id}`, n);
  const sets = await request.get(`/api/v1/items/${first}/sets`, { headers });
  const key = (await sets.json())[0].key as string;
  // La primera, sin pantalla: así la web vuelve a contar las expansiones y ya sabe de estas dos
  const added = await request.put(`/api/v1/admin/sets/${key}/items`, {
    headers,
    data: { itemIds: [promo], included: true },
  });
  expect(added.ok()).toBeTruthy();

  await login(page, admin);
  await page.goto('/h/tcg/catalog');
  await page.locator('hc-section-picker a', { hasText: 'Pokémon' }).click();
  await expect(page).toHaveURL(/\/h\/tcg\/catalog/);
  await page.goto(`/h/tcg/lists/${key}`);
  await page.getByRole('button', { name: 'Editar lista' }).click();
  const editor = page.locator('hc-set-editor');
  await expect(editor).toContainText('3 en la lista');

  // Se abre la expansión de promos y se marcan dos por su número
  await editor.getByRole('button', { name: 'Añadir' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre, número o expansión').fill(`Promos ${id}`);
  await dialog.getByRole('button', { name: new RegExp(`Promos ${id} · 3`) }).click();
  await expect(dialog.locator('.pick')).toHaveCount(3);
  await expect(dialog.locator('.pick', { hasText: 'Ya está' })).toBeDisabled();
  await dialog.getByRole('textbox', { name: 'Marcar por números' }).fill('101-103');
  await dialog.getByRole('button', { name: 'Marcar por números' }).click();
  await page.screenshot({ path: 'test-results/set-add.png' });
  await dialog.getByRole('button', { name: 'Añadir 2' }).click();
  await expect(editor).toContainText('5 en la lista');
  await expect(editor.locator('li', { hasText: `Promo 103 ${id}` })).toContainText('Añadida');

  // Quitar una de las suyas y devolverla
  await editor.getByRole('button', { name: `Quitar Segunda ${id}` }).click();
  await expect(editor).toContainText('4 en la lista');
  await page.screenshot({ path: 'test-results/set-editor.png', fullPage: true });
  await editor.getByRole('button', { name: `Devolver Segunda ${id} a la lista` }).click();
  await expect(editor).toContainText('5 en la lista');
  await editor.getByRole('button', { name: 'Terminar' }).click();
  await expect(page.locator('li.tile')).toHaveCount(5);

  // Quien no es del equipo la ve completa, sin poder cambiarla
  const member = await registerVerified(request);
  const seen = await request.get(`/api/v1/hobbies/tcg/sets/${key}`, {
    headers: await memberHeaders(request, member),
  });
  expect((await seen.json()).members).toHaveLength(5);
  const denied = await request.put(`/api/v1/admin/sets/${key}/items`, {
    headers: await memberHeaders(request, member),
    data: { itemIds: [first], included: false },
  });
  expect(denied.status()).toBe(403);
});

test('listas: crear una para completar y añadirle algo', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/lists');
  await page.getByRole('button', { name: 'Crear lista' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre de la lista').fill('Favoritos E2E');
  await dialog.getByRole('button', { name: 'Crear lista' }).click();
  await expect(page).toHaveURL(/\/h\/gaming\/lists\/list:/);
  await expect(page.getByRole('heading', { name: 'Favoritos E2E' })).toBeVisible();
  await expect(page.getByText('Tu lista aún no tiene nada')).toBeVisible();

  await page.getByLabel('Añadir a la lista').fill(ITEM_TITLE);
  await page.getByRole('option', { name: new RegExp(ITEM_TITLE) }).click();
  const tile = page.locator('li.tile', { hasText: ITEM_TITLE });
  await expect(tile).toBeVisible();
  await tile.getByRole('button', { name: /a mi colección$/ }).click();
  await expect(page.locator('.progress')).toContainText('1 de 1');
  await page.screenshot({ path: 'test-results/own-set.png', fullPage: true });
});
