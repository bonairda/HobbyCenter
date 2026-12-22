import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

/** ADR-240: el tema claro se pone al tocarlo, aunque el sistema sea oscuro y el estilo también. */
test('tema claro: al momento, también con «Oscuro intenso», y se queda', async ({
  page,
  request,
}) => {
  await page.emulateMedia({ colorScheme: 'dark' });
  await login(page, await registerVerified(request));
  await page.goto('/settings/appearance');
  const light = () =>
    page.evaluate(() => {
      const [r, g, b] = getComputedStyle(document.body)
        .backgroundColor.match(/[\d.]+/g)!
        .map(Number);
      return r + g + b > 600 || (r <= 1 && r + g + b > 2.4);
    });
  expect(await light()).toBe(false);
  const mode = page.getByRole('radiogroup', { name: 'Tema', exact: true });
  await mode.getByRole('radio', { name: 'Claro' }).click();
  await expect.poll(light).toBe(true);

  // Elegir el estilo oscuro pasa a oscuro; volver a claro gana
  await page.getByRole('radio', { name: /^Oscuro intenso/ }).click();
  await expect.poll(light).toBe(false);
  await mode.getByRole('radio', { name: 'Claro' }).click();
  await expect.poll(light).toBe(true);
  await page.reload();
  await expect.poll(light).toBe(true);
});
