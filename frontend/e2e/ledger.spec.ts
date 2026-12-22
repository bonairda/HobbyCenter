import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Compras y ventas (ADR-197) y añadir desde el catálogo sin entrar en la ficha (ADR-198). */
test('apuntar una compra, venderla y ver lo ganado', async ({ page, request }) => {
  const me = await registerVerified(request);
  await login(page, me);
  await page.goto('/ledger');
  await page.getByRole('button', { name: 'Apuntar compra' }).click();
  const dialog = page.getByRole('dialog');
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
