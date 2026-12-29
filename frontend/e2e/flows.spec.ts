import { APIRequestContext, expect, Page, test } from '@playwright/test';
import { login, PASSWORD, registerVerified } from './support';

/** Flujos completos de la Fase 22: compra en el mercado, Premium dado a mano y moderación. */
const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ADMIN_EMAIL = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

async function bearer(request: APIRequestContext, email: string): Promise<Record<string, string>> {
  const res = await request.post('/api/v1/auth/login', {
    data: { identifier: email, password: PASSWORD },
  });
  return { Authorization: 'Bearer ' + (await res.json()).accessToken };
}

/** Acepta el diálogo de confirmación de la app (shared/dialogs). */
async function confirmDialog(page: Page): Promise<void> {
  await page
    .getByRole('dialog')
    .getByRole('button', { name: /Confirmar|Aceptar|Borrar|Sí/ })
    .click();
}

test('mercado: oferta, acuerdo, envío y recepción', async ({ browser, request }) => {
  test.setTimeout(120_000);
  const seller = await registerVerified(request);
  const buyer = await registerVerified(request);
  const sellerAuth = await bearer(request, seller.email);
  await request.put(`/api/v1/me/items/${ITEM_ID}`, {
    headers: sellerAuth,
    data: { inCollection: true },
  });
  const listing = await (
    await request.post('/api/v1/marketplace/listings', {
      headers: sellerAuth,
      data: { itemId: ITEM_ID, type: 'SALE', priceCents: 1000 },
    })
  ).json();

  // El comprador hace una oferta desde el anuncio
  const buyerPage = await browser.newPage();
  await login(buyerPage, buyer);
  await buyerPage.goto(`/marketplace/${listing.id}`);
  await buyerPage.getByLabel(/Tu oferta/).fill('10');
  await buyerPage.getByRole('button', { name: 'Enviar oferta' }).click();
  await expect(buyerPage.getByText(/Pendiente/).first()).toBeVisible();

  // El vendedor la acepta y marca el envío
  const sellerPage = await browser.newPage();
  await login(sellerPage, seller);
  await sellerPage.goto(`/marketplace/${listing.id}`);
  // Aceptar lleva directamente a la transacción
  await sellerPage.getByRole('button', { name: 'Aceptar' }).click();
  await confirmDialog(sellerPage);
  await expect(sellerPage).toHaveURL(/\/marketplace\/transactions\//);
  const txUrl = new URL(sellerPage.url()).pathname;
  await sellerPage.getByRole('button', { name: 'Marcar como enviado' }).click();
  if (await sellerPage.getByRole('dialog').isVisible()) await confirmDialog(sellerPage);
  await expect(sellerPage.getByText('Enviada').first()).toBeVisible();

  // El comprador confirma la recepción
  await buyerPage.goto(txUrl);
  await buyerPage.getByRole('button', { name: 'Confirmar recepción' }).click();
  if (await buyerPage.getByRole('dialog').isVisible()) await confirmDialog(buyerPage);
  await expect(buyerPage.getByText('Recibida').first()).toBeVisible();
  await buyerPage.screenshot({ path: 'test-results/market-completed.png' });
});

test('premium: administración lo da a mano y la persona lo ve en su suscripción', async ({
  browser,
  request,
}) => {
  const member = await registerVerified(request);
  const admin = await browser.newPage();
  await login(admin, { email: ADMIN_EMAIL, username: '' });
  await admin.goto('/admin/users');
  await admin.getByLabel('Buscar por email o usuario').fill(member.email);
  await admin.getByLabel('Buscar por email o usuario').press('Enter');
  await admin.getByRole('row', { name: new RegExp(member.username) }).click();
  // Ficha de la persona → Cuenta y funciones
  await admin.getByRole('button', { name: 'Cuenta y funciones' }).click();
  const dialog = admin.getByRole('dialog');
  await dialog.getByRole('tab', { name: 'Funciones' }).click();
  await dialog.getByRole('button', { name: '+30 días' }).click();
  await expect(dialog.getByText(/Plan actual: PREMIUM/)).toBeVisible();

  const page = await browser.newPage();
  await login(page, member);
  await page.goto('/settings/subscription');
  await expect(page.getByRole('heading', { name: 'Premium', exact: true })).toBeVisible();
  await expect(page.getByText(/Te lo ha dado el equipo de HobbyCenter hasta el/)).toBeVisible();
  await page.screenshot({ path: 'test-results/premium-manual.png' });
});

test('moderación: un enlace sospechoso de una cuenta nueva va a revisión y se retira', async ({
  browser,
  request,
}) => {
  const owner = await registerVerified(request);
  const newbie = await registerVerified(request);
  const ownerAuth = await bearer(request, owner.email);
  const newbieAuth = await bearer(request, newbie.email);
  const community = await (
    await request.post('/api/v1/communities', {
      headers: ownerAuth,
      data: { name: 'Moderación ' + owner.username, visibility: 'PUBLIC' },
    })
  ).json();
  await request.post(`/api/v1/communities/${community.slug}/membership`, {
    headers: newbieAuth,
  });
  const title = 'Oferta increíble ' + newbie.username;
  const topic = await (
    await request.post(`/api/v1/forums/${community.forums[0].id}/topics`, {
      headers: newbieAuth,
      data: { title, body: 'Entra ya en https://bit.ly/oferta-falsa' },
    })
  ).json();
  expect(topic.id).toBeTruthy();

  // Moderación lo ve en la revisión preventiva y lo retira
  const admin = await browser.newPage();
  await login(admin, { email: ADMIN_EMAIL, username: '' });
  // La comunidad no es de ningún hobby: sus reportes salen en «General» (ADR-192)
  await admin.goto('/admin/reports?hobby=general');
  await admin.getByRole('radio', { name: 'Revisión preventiva' }).click();
  const card = admin.locator('mat-card', { hasText: '@' + newbie.username });
  // Lo que dejan otras pruebas puede pasarlo a la página siguiente
  await expect(async () => {
    if (await card.isVisible()) return;
    await admin.getByRole('button', { name: /^Cargar más/ }).click({ timeout: 1_000 });
    await expect(card).toBeVisible({ timeout: 600 });
  }).toPass({ timeout: 30_000, intervals: [100] });
  await expect(card).toBeVisible();
  await expect(card).toContainText('bit.ly');
  await admin.screenshot({ path: 'test-results/moderation-preventive.png' });
  await card.getByRole('button', { name: 'Borrar' }).click();
  await confirmDialog(admin);
  await expect(card).toBeHidden();

  // El mensaje ya no se ve en el foro
  const page = await browser.newPage();
  await login(page, owner);
  await page.goto(`/c/${community.slug}/t/${topic.id}`);
  await expect(page.getByText('https://bit.ly/oferta-falsa')).toBeHidden();
});
