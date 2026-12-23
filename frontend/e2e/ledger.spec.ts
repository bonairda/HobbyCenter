import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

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
  await dialog.getByLabel('Gastos de la venta').fill('0.5');
  await expect(dialog.getByRole('status')).toContainText('Ganas 15,00');
  await dialog.getByRole('button', { name: 'Guardar' }).click();
  await expect(page.locator('.tile.main')).toContainText('+15,00');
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
