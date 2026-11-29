import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** Fase 24 (ADR-094): escribir a alguien desde su perfil, responder y la bandeja con no leídos. */
test('mensajes: desde el perfil, respuesta y bandeja', async ({ browser, request }) => {
  const ana = await registerVerified(request);
  const bob = await registerVerified(request);

  const anaPage = await browser.newPage();
  await login(anaPage, ana);
  await anaPage.goto(`/u/${bob.username}`);
  await anaPage.getByRole('button', { name: 'Enviar mensaje' }).click();
  const dialog = anaPage.getByRole('dialog');
  await dialog.getByLabel('Escribe un mensaje').fill('Hola Bob, ¿cambiarías tu Catan?');
  await dialog.getByRole('button', { name: 'Enviar' }).click();
  await expect(anaPage).toHaveURL(/\/messages\/[0-9a-f-]+$/);
  await expect(anaPage.getByText('Hola Bob, ¿cambiarías tu Catan?')).toBeVisible();

  const bobPage = await browser.newPage();
  await login(bobPage, bob);
  await bobPage.goto('/messages');
  const thread = bobPage.locator('.threads li.unread');
  await expect(thread).toContainText('Hola Bob, ¿cambiarías tu Catan?');
  await bobPage.screenshot({ path: 'test-results/messages-inbox.png' });
  await thread.locator('a').click();
  await bobPage.getByLabel('Escribe un mensaje').fill('¡Claro! ¿Qué me ofreces?');
  await bobPage.getByLabel('Escribe un mensaje').press('Enter');
  await expect(bobPage.locator('.msg.mine')).toContainText('¡Claro! ¿Qué me ofreces?');

  // A Ana le llega en su conversación abierta (se actualiza sola)
  await expect(anaPage.getByText('¡Claro! ¿Qué me ofreces?')).toBeVisible({ timeout: 15_000 });
  await anaPage.screenshot({ path: 'test-results/messages-conversation.png' });
});
