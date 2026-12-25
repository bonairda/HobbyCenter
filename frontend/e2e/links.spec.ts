import { APIRequestContext, expect, test } from '@playwright/test';
import { login, mailLink, memberHeaders, newAccount, PASSWORD, registerVerified } from './support';

/** Una comunidad pública recién hecha por alguien. */
async function community(request: APIRequestContext): Promise<{ name: string; path: string }> {
  const name = `Enlaces ${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`;
  const res = await request.post('/api/v1/communities', {
    headers: await memberHeaders(request),
    data: { name, visibility: 'PUBLIC' },
  });
  expect(res.ok()).toBeTruthy();
  return { name, path: '/c/' + (await res.json()).slug };
}

/** Un enlace que te pasan lleva a su página también si antes hay que registrarse (ADR-315). */
test('enlace sin cuenta: registrarse, confirmar, entrar y llegar a él @mobile', async ({
  page,
  request,
}) => {
  const { name, path } = await community(request);
  await page.goto(path);
  await expect(page).toHaveURL(/\/login\?returnUrl=/);
  await page.getByRole('link', { name: 'Crear una cuenta' }).click();
  await expect(page).toHaveURL(/\/register\?returnUrl=/);

  const account = newAccount('lnk');
  await page.locator('input[formcontrolname="email"]').fill(account.email);
  await page.locator('input[formcontrolname="username"]').fill(account.username);
  await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
  await page.locator('input[formcontrolname="confirm"]').fill(PASSWORD);
  await page.locator('mat-checkbox[formcontrolname="acceptTerms"] input').check();
  await page.locator('button[type="submit"]').click();
  await expect(page.getByText('Revisa tu email')).toBeVisible();

  // El correo se puede abrir en otra pestaña o en otro dispositivo: el destino va en su enlace
  const link = new URL(await mailLink(request, account.email, '/verify-email'));
  await page.goto(link.pathname + link.search);
  await expect(page.getByText('¡Email confirmado!')).toBeVisible();
  await page.locator('.auth-card a[href*="/login"]').click();
  await page.locator('input[formcontrolname="identifier"]').fill(account.email);
  await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
  await page.locator('button[type="submit"]').click();
  await expect(page).toHaveURL(new RegExp(path + '$'));
  await expect(page.getByRole('heading', { name })).toBeVisible();

  // Ya con sesión, la pantalla de entrar no estorba
  await page.goto('/login?returnUrl=' + encodeURIComponent(path));
  await expect(page).toHaveURL(new RegExp(path + '$'));
});

test('enlaces en el chat: compartir, elegir qué enviar y verlo con su título @mobile', async ({
  browser,
  request,
}) => {
  const { name, path } = await community(request);
  const ana = await registerVerified(request);
  const bob = await registerVerified(request);
  const page = await browser.newPage();
  await login(page, ana);

  // Desde la propia página
  await page.goto(path);
  await page.getByRole('button', { name: 'Compartir' }).click();
  await page.getByRole('menuitem', { name: 'Enviar por mensaje' }).click();
  await page.getByLabel('Buscar a alguien').fill(bob.username);
  await page
    .getByRole('dialog')
    .getByRole('button', { name: `@${bob.username}` })
    .click();
  await expect(page.locator('.attached')).toContainText(name);
  await page.getByRole('button', { name: 'Enviar', exact: true }).click();
  await expect(page.locator('.msg.mine hc-link-card')).toContainText(name);
  await expect(page.locator('.attached')).toHaveCount(0);
  await expect(page.locator('.msg.mine')).not.toContainText('http');

  // Y desde el chat, eligiendo qué se envía
  await page.getByRole('button', { name: 'Enviar algo de la app' }).click();
  const dialog = page.getByRole('dialog');
  const kinds = dialog.locator('hc-pick-one').first();
  const chip = kinds.getByRole('option', { name: 'Perfil' });
  if (await chip.isVisible()) await chip.click();
  else {
    await kinds.getByRole('button').click();
    await page.getByRole('menuitemradio', { name: 'Perfil' }).click();
  }
  await dialog.getByLabel('Buscar por nombre').fill(bob.username);
  await dialog.getByRole('button', { name: `@${bob.username}` }).click();
  await page.getByLabel('Escribe un mensaje').fill('Mira https://example.com/algo');
  await page.getByRole('button', { name: 'Enviar', exact: true }).click();
  const second = page.locator('.msg.mine').nth(1);
  await expect(second.locator('hc-link-card')).toContainText(bob.username);
  // Lo de fuera, en su propia pestaña
  await expect(second.locator('a[href="https://example.com/algo"]')).toHaveAttribute(
    'target',
    '_blank',
  );

  const other = await browser.newPage();
  await login(other, bob);
  await other.goto('/messages');
  await expect(other.locator('.threads li.unread')).toContainText('Perfil');
  await other.locator('.threads li.unread a').click();
  await other.locator('.msg hc-link-card').first().getByRole('link').click();
  await expect(other).toHaveURL(new RegExp(path + '$'));
});
