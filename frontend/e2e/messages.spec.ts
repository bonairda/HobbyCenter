import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * Mensajes (ADR-094 y ADR-313): escribir a alguien desde Mensajes, sin pasar por su perfil, que llegue
 * al momento, responder a uno concreto y ver la bandeja con lo no leído.
 */
test('mensajes: elegir a alguien, escribirle y responder citando @mobile', async ({
  browser,
  request,
}) => {
  const ana = await registerVerified(request);
  const bob = await registerVerified(request);

  const anaPage = await browser.newPage();
  await login(anaPage, ana);
  await anaPage.goto('/messages');
  await anaPage.getByRole('button', { name: 'Nuevo mensaje' }).click();
  await anaPage.getByLabel('Buscar a alguien').fill(bob.username);
  await anaPage
    .getByRole('dialog')
    .getByRole('button', { name: `@${bob.username}` })
    .click();
  await expect(anaPage).toHaveURL(new RegExp(`/messages/to/${bob.username}$`));
  await anaPage.getByLabel('Escribe un mensaje').fill('Hola Bob, ¿cambiarías tu Catan?');
  await anaPage.getByRole('button', { name: 'Enviar', exact: true }).click();
  await expect(anaPage).toHaveURL(/\/messages\/[0-9a-f-]+$/);
  await expect(anaPage.locator('.msg.mine')).toContainText('Hola Bob, ¿cambiarías tu Catan?');

  const bobPage = await browser.newPage();
  await login(bobPage, bob);
  await bobPage.goto('/messages');
  const thread = bobPage.locator('.threads li.unread');
  await expect(thread).toContainText('Hola Bob, ¿cambiarías tu Catan?');
  await thread.locator('a').click();
  await bobPage.getByRole('button', { name: 'Opciones del mensaje' }).click();
  await bobPage.getByRole('menuitem', { name: 'Responder' }).click();
  await bobPage.getByLabel('Escribe un mensaje').fill('¡Claro! ¿Qué me ofreces?');
  await bobPage.getByLabel('Escribe un mensaje').press('Enter');
  await expect(bobPage.locator('.msg.mine .quote')).toContainText('¿cambiarías tu Catan?');

  // A Ana le llega al momento en su chat abierto, sin esperar a la consulta de cada minuto
  await expect(anaPage.locator('.log').getByText('¡Claro! ¿Qué me ofreces?')).toBeVisible({
    timeout: 10_000,
  });

  // Desde el perfil se abre el mismo chat
  await anaPage.goto(`/u/${bob.username}`);
  await anaPage.getByRole('button', { name: 'Enviar mensaje' }).click();
  await expect(anaPage.locator('.msg')).toHaveCount(2);
});
