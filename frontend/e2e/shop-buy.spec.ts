import AxeBuilder from '@axe-core/playwright';
import { APIRequestContext, expect, test } from '@playwright/test';
import { Account, login, PASSWORD, registerVerified } from './support';

const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;

async function token(request: APIRequestContext, account: Account): Promise<string> {
  const r = await request.post('/api/v1/auth/login', {
    data: { identifier: account.email, password: PASSWORD },
  });
  return 'Bearer ' + (await r.json()).accessToken;
}

/**
 * Fase 26 (ADR-107): compra directa en una tienda con envío y Bizum. El pedido aparta el producto,
 * el comprador ve cómo pagar, la tienda marca pagado y enviado, y el comprador confirma que llegó.
 */
test('comprar directamente en una tienda', async ({ page, request }) => {
  const owner = await registerVerified(request);
  const buyer = await registerVerified(request);
  const ownerAuth = { Authorization: await token(request, owner) };
  const shop = await (
    await request.post('/api/v1/shops', {
      headers: ownerAuth,
      data: { name: 'Compra E2E ' + owner.username },
    })
  ).json();
  await request.post(`/api/v1/shops/${shop.id}/products`, {
    headers: ownerAuth,
    data: { itemId: ITEM_ID, priceCents: 1500, stock: 2 },
  });
  const sales = await request.put(`/api/v1/shops/${shop.id}/sales`, {
    headers: ownerAuth,
    data: {
      paymentMethods: ['IN_STORE', 'BIZUM'],
      ships: true,
      shippingCents: 400,
      paymentInstructions: 'Bizum al 600 000 000',
    },
  });
  expect(sales.ok()).toBe(true);

  await login(page, buyer);
  await page.goto(`/s/${shop.slug}`);
  await page.getByRole('button', { name: `Comprar ${ITEM_TITLE}` }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('radio', { name: /Envío a casa/ }).click();
  await dialog.getByRole('radio', { name: 'Bizum a la tienda' }).check();
  await dialog.getByLabel('Nombre y apellidos').fill('Bea Prueba');
  await dialog.getByLabel('Dirección completa').fill('Calle Mayor 1, Madrid');
  await expect(dialog).toContainText('19,00');
  const axe = await new AxeBuilder({ page }).include('hc-shop-buy-dialog').analyze();
  expect(axe.violations).toEqual([]);
  await dialog.getByRole('button', { name: 'Confirmar pedido' }).click();

  await expect(page).toHaveURL(/\/reservations\//);
  await expect(page.locator('.status')).toContainText('Pendiente de pago');
  await expect(page.getByText('Bizum al 600 000 000')).toBeVisible();
  await page.screenshot({ path: 'test-results/shop-order.png', fullPage: true });
  const orderId = page.url().split('/reservations/')[1];

  // La tienda cobra y lo envía
  await request.post(`/api/v1/reservations/${orderId}/paid`, { headers: ownerAuth });
  await request.post(`/api/v1/reservations/${orderId}/ship`, {
    headers: ownerAuth,
    data: { tracking: 'ES123' },
  });
  await page.reload();
  await expect(page.locator('.status')).toContainText('Enviado');
  await page.getByRole('button', { name: 'Lo he recibido' }).click();
  await expect(page.locator('.status')).toContainText('Entregado');
});
