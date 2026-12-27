import { expect, test } from '@playwright/test';
import { login, memberHeaders, PASSWORD, registerVerified } from './support';

/** Los filtros del catálogo, también dentro de una lista (ADR-348): normal o para completar. */
test('una lista se filtra y se ordena como el catálogo', async ({ page, request }) => {
  const admin = await memberHeaders(request, {
    email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
    password: PASSWORD,
  } as never);
  const tag = Date.now().toString(36);
  const game = async (name: string, genres: string[], rating: number) => {
    const res = await request.post('/api/v1/admin/items', {
      headers: admin,
      data: {
        hobby: 'gaming',
        type: 'GAME',
        title: `Juego E2E ${name} ${tag}`,
        attributes: { genres, rating, year: '2020' },
      },
    });
    expect(res.ok(), await res.text()).toBeTruthy();
    return (await res.json()).id as string;
  };
  const ids = [
    await game('Zeta', ['RPG', 'ADVENTURE'], 90),
    await game('Alfa', ['RPG'], 60),
    await game('Beta', ['PUZZLE'], 75),
  ];
  const account = await registerVerified(request);
  const headers = await memberHeaders(request, account);
  const lists: string[] = [];
  for (const set of [false, true]) {
    const list = await request.post('/api/v1/me/lists', {
      headers,
      data: { name: 'Lista ' + tag + set, hobby: 'gaming', set },
    });
    const id = (await list.json()).id as string;
    for (const item of ids) {
      await request.put(`/api/v1/me/lists/${id}/items/${item}`, { headers, data: {} });
    }
    lists.push(id);
  }

  await login(page, account);
  for (const [url, row] of [
    [`/lists/${lists[0]}`, 'li.entry'],
    [`/h/gaming/lists/list:${lists[1]}`, 'li.tile'],
  ]) {
    await page.goto(url);
    const rows = page.locator(row);
    await expect(rows).toHaveCount(3);
    const filters = page.locator('hc-list-filters aside');
    const genres = filters.getByRole('listbox', { name: /Género/ });
    await genres.getByRole('option').first().waitFor();
    // El año es el mismo en todos: no hay nada que elegir
    await expect(filters).not.toContainText('2020');
    await genres.getByRole('option', { name: /^RPG|^Rol/ }).click();
    await expect(rows).toHaveCount(2);
    await filters.getByLabel('Desde').fill('80');
    await filters.getByLabel('Desde').press('Tab');
    await expect(rows).toHaveCount(1);
    await expect(rows).toContainText('Zeta');
    await filters.getByRole('button', { name: 'Quitar filtros' }).click();
    await expect(rows).toHaveCount(3);
    await page.getByRole('combobox', { name: 'Ordenar' }).click();
    await page.getByRole('option', { name: 'Título' }).click();
    await expect(rows.first()).toContainText('Alfa');
    await page.getByLabel('Buscar en la lista').fill('beta');
    await expect(rows).toHaveCount(1);
    // Al volver de una ficha sigue filtrada
    await rows.getByRole('link').first().click();
    await expect(page).toHaveURL(/\/items\//);
    await page.goBack();
    await expect(rows).toHaveCount(1);
    await expect(page.getByLabel('Buscar en la lista')).toHaveValue('beta');
  }
});
