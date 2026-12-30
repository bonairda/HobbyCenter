import { expect, Locator, Page, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Antes de buscar, de qué hobby (ADR-277): chips o, en el móvil, un botón que abre la lista. */
async function chooseHobby(page: Page, dialog: Locator, name: string) {
  if (test.info().project.name === 'mobile') {
    await dialog.getByRole('button', { name: /^Hobby/ }).click();
    await page.getByRole('menuitemradio', { name }).click();
  } else {
    await dialog.getByRole('option', { name }).click();
  }
}

/** Compras y ventas (ADR-197) y añadir desde el catálogo sin entrar en la ficha (ADR-198). */
test('apuntar una compra, venderla y ver lo ganado', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/ledger');
  await page.getByRole('button', { name: 'Registrar compra' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('heading', { name: 'Registrar compra' })).toBeVisible();
  // La ventana pone el cursor al terminar de abrirse: antes, lo escrito iría a parar a otro campo
  const what = dialog.getByRole('combobox', { name: 'Qué es' });
  await expect(what).toBeFocused();
  await what.fill('Lote de prueba');
  await dialog.getByLabel('Pagado en total').fill('10');
  // Sin tocar el día, la compra es de hoy
  await expect(dialog.getByLabel('Día de la compra')).not.toHaveValue('');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();

  await page.getByRole('button', { name: 'Vender', exact: true }).click();
  const sold = dialog.getByLabel('Cobrado en total');
  await expect(sold).toBeFocused();
  await sold.fill('25.5');
  await dialog.getByText('Más datos').click();
  await dialog.getByLabel('Gastos de la venta').fill('0.5');
  await expect(dialog.getByRole('status')).toContainText('Ganas 15,00');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.locator('.tile.main')).toContainText('+15,00');

  // En gráficas: lo que costó y lo que dejó, y el mes con lo comprado y lo vendido (ADR-380)
  const move = page.locator('hc-ledger-moves li', { hasText: 'Lote de prueba' });
  await expect(move).toContainText('10,00');
  await expect(move).toContainText('25,00');
  await expect(move).toContainText('+15,00');
  const months = page.locator('hc-ledger-months');
  await months.getByText('Ver los números en una tabla').click();
  await expect(months.locator('table')).toContainText('25,00');
  await months.getByRole('option', { name: 'Acumulado' }).click();
  await expect(months.locator('hc-money-chart')).toBeVisible();
  // Sin nada por vender, no hay antes y ahora
  await expect(page.locator('hc-ledger-worth')).toHaveCount(0);
});

/** Lo que se registró sin estar en el catálogo, con su ficha cuando llega (ADR-355). */
test('relacionar con el catálogo una compra y un producto de una tienda', async ({
  page,
  request,
}) => {
  const title = process.env['E2E_ITEM_TITLE']!;
  const me = await registerVerified(request);
  await login(page, me);
  const headers = await memberHeaders(request, me);
  const buy = await request.post('/api/v1/me/ledger/lots', {
    headers,
    data: { title, hobby: 'gaming', quantity: 2, buyCents: 1000 },
  });
  expect(buy.ok()).toBeTruthy();

  await page.goto('/ledger');
  await expect(page.getByRole('option', { name: 'Sin relacionar' })).toBeVisible();
  await page.getByRole('button', { name: 'Ya está en el catálogo' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('radio', { name: title }).first()).toBeChecked();
  await expect(dialog.getByRole('checkbox')).toBeChecked();
  // Sin barras a los lados, tampoco en la pantalla más estrecha
  await page.setViewportSize({ width: 320, height: 640 });
  const over = await dialog
    .locator('mat-dialog-content')
    .evaluate((e) => e.scrollWidth - e.clientWidth);
  expect(over).toBeLessThanOrEqual(0);
  await page.screenshot({ path: 'test-results/link-320.png', animations: 'disabled' });
  await page.setViewportSize({ width: 1280, height: 720 });
  await page.screenshot({ path: 'test-results/link-1280.png', animations: 'disabled' });
  await dialog.getByRole('button', { name: 'Relacionar', exact: true }).click();
  await expect(page.locator('.lots').getByRole('link', { name: title })).toBeVisible();
  await expect(page.getByRole('option', { name: 'Sin relacionar' })).toBeHidden();
  const owned = await request.get(`/api/v1/me/items/${process.env['E2E_ITEM_ID']}`, { headers });
  expect((await owned.json()).quantity).toBe(2);

  // Un producto propio de una tienda, igual
  const shop = await (
    await request.post('/api/v1/shops', { headers, data: { name: 'Enlaces ' + me.username } })
  ).json();
  await request.post(`/api/v1/shops/${shop.id}/products`, {
    headers,
    data: { title, hobby: 'gaming', priceCents: 500, stock: 1 },
  });
  await page.goto(`/shop/${shop.slug}/products`);
  await page.getByRole('button', { name: /^Relacionar con el catálogo/ }).click();
  await dialog.getByRole('radio', { name: title }).first().click();
  await dialog.getByRole('button', { name: 'Relacionar', exact: true }).click();
  await expect(page.locator('.products').getByRole('link', { name: title })).toBeVisible();
});

test('añadir y cambiar el estado desde el catálogo', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/h/gaming/catalog');
  const card = page
    .locator('hc-item-card')
    .filter({ has: page.locator('hc-quick-add') })
    .first();
  await card.getByRole('button', { name: /^Añadir a tu colección/ }).click();
  await expect(card.getByText('En tu colección')).toBeVisible();
  await card.getByRole('button', { name: /^Más opciones/ }).click();
  await page.getByRole('menuitemradio', { name: /Completado/ }).click();
  await page.reload();
  await expect(card.getByText('En tu colección')).toBeVisible();
  await expect(card.getByRole('button', { name: /Completado/ })).toHaveAttribute(
    'aria-pressed',
    'true',
  );
});

/** Compra conjunta (ADR-204) e intercambio con su diferencia (ADR-203). */
test('repartir una compra conjunta y apuntar un intercambio', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/ledger');
  const dialog = page.getByRole('dialog');
  const add = async (label: string, name: string) => {
    const box = dialog.getByRole('combobox', { name: label });
    await box.fill(name);
    await page.getByRole('option', { name: `Añadir «${name}» sin enlazar` }).click();
  };

  await page.getByRole('button', { name: 'Compra conjunta' }).click();
  await expect(dialog.locator(':focus')).toBeVisible();
  await dialog.getByRole('spinbutton', { name: 'Pagado en total' }).fill('30');
  await chooseHobby(page, dialog, 'Videojuegos');
  await add('Añadir carta o producto', 'Lote e2e uno');
  await add('Añadir carta o producto', 'Lote e2e dos');
  await dialog.getByRole('spinbutton', { name: 'Precio de Lote e2e uno' }).fill('10');
  // Lo que falta hasta el total va al otro
  await expect(dialog.getByRole('spinbutton', { name: 'Precio de Lote e2e dos' })).toHaveAttribute(
    'placeholder',
    '20.00',
  );
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.locator('.lots')).toContainText('comprado por 20,00');

  await page.getByRole('tab', { name: 'Intercambios' }).click();
  await page.getByRole('button', { name: 'Registrar intercambio' }).click();
  await expect(dialog.locator(':focus')).toBeVisible();
  await add('Añadir lo que doy', 'Lote e2e uno');
  await add('Añadir lo que recibo', 'Lote e2e tres');
  await dialog.getByRole('spinbutton', { name: 'Precio de Lote e2e uno' }).fill('10');
  await dialog.getByRole('spinbutton', { name: 'Precio de Lote e2e tres' }).fill('14.5');
  await expect(dialog.getByRole('status')).toContainText('Sales ganando 4,50');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.locator('.trade')).toContainText('+4,50');
});

/** Varias cosas vendidas de una vez, solo por dinero (ADR-276). */
test('venta conjunta: solo dinero a cambio @mobile', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/ledger');
  const dialog = page.getByRole('dialog');
  const add = async (name: string, price: string) => {
    await dialog.getByRole('combobox', { name: 'Añadir lo que vendo' }).fill(name);
    await page.getByRole('option', { name: `Añadir «${name}» sin enlazar` }).click();
    await dialog.getByRole('spinbutton', { name: `Precio de ${name}` }).fill(price);
  };
  if (test.info().project.name === 'mobile') {
    await page.getByRole('button', { name: 'Más opciones', exact: true }).click();
    await page.getByRole('menuitem', { name: 'Venta conjunta' }).click();
  } else {
    await page.getByRole('button', { name: 'Venta conjunta' }).click();
  }
  await expect(dialog.locator(':focus')).toBeVisible();
  await expect(dialog.getByRole('button', { name: 'Guardar' })).toBeDisabled();
  const box = dialog.getByRole('combobox', { name: 'Añadir lo que vendo' });
  await chooseHobby(page, dialog, 'Juegos de cartas coleccionables');
  // En las cartas, también el juego
  await expect(box).toBeDisabled();
  await expect(
    dialog
      .getByRole('listbox', { name: 'Juego' })
      .or(dialog.getByRole('button', { name: 'Juego: Elegir' })),
  ).toBeVisible();
  await page.screenshot({ path: `test-results/scope-${test.info().project.name}.png` });
  await chooseHobby(page, dialog, 'Videojuegos');
  const asked = page.waitForRequest(/items\/autocomplete\?.*hobby=gaming/);
  await box.fill('Venta');
  await asked;
  await add('Venta e2e uno', '10');
  await add('Venta e2e dos', '20');
  // Sale puesto lo que suman, y a qué porcentaje se vende (ADR-295)
  const total = dialog.getByRole('spinbutton', { name: 'Cobrado en total' });
  await expect(total).toHaveValue('30');
  await dialog.getByRole('button', { name: '80 %' }).click();
  await expect(total).toHaveValue('24');
  await expect(dialog.getByRole('status')).toContainText('80 %');
  await page.screenshot({ path: `test-results/joint-sale-${test.info().project.name}.png` });
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.locator('.lots')).toContainText('16,00');
  await expect(page.locator('.lots')).toContainText('8,00');

  // En los intercambios, comprar: solo dinero en lo que doy
  await page.goto('/ledger/trades');
  await expect(page.locator('.trade')).toContainText('Venta');
  await page.getByRole('button', { name: 'Registrar intercambio' }).click();
  await expect(dialog.locator(':focus')).toBeVisible();
  await dialog.getByRole('combobox', { name: 'Añadir lo que recibo' }).fill('Compra e2e');
  await page.getByRole('option', { name: 'Añadir «Compra e2e» sin enlazar' }).click();
  await expect(dialog.getByRole('button', { name: 'Guardar' })).toBeDisabled();
  await dialog.getByRole('spinbutton', { name: 'Dinero que pongo' }).fill('7');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(dialog).toBeHidden();
  await expect(
    page.locator('.trade').filter({ hasText: 'Compra e2e' }).locator('.kind'),
  ).toHaveText('Compra');
  await page.screenshot({
    path: `test-results/trades-money-${test.info().project.name}.png`,
    fullPage: true,
  });
});
