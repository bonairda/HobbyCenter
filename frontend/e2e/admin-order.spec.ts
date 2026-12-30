import { expect, Locator, Page, test } from '@playwright/test';
import { Account, login } from './support';

const ADMIN = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

/** Arrastra una fila por su asa hasta el sitio de otra. */
async function drag(page: Page, from: Locator, to: Locator): Promise<void> {
  await from.scrollIntoViewIfNeeded();
  const a = (await from.boundingBox())!;
  const b = (await to.boundingBox())!;
  const up = b.y < a.y;
  await page.mouse.move(a.x + a.width / 2, a.y + a.height / 2);
  await page.mouse.down();
  await page.mouse.move(a.x + a.width / 2, a.y + a.height / 2 + (up ? -12 : 12), { steps: 3 });
  await page.mouse.move(b.x + b.width / 2, b.y + (up ? 4 : b.height - 4), { steps: 12 });
  await page.waitForTimeout(100);
  await page.mouse.up();
}

/** Los módulos, el menú y los hobbies se colocan arrastrando o con las flechas del teclado (ADR-381). */
test('administración: módulos, menú y hobbies se colocan arrastrando', async ({ page }) => {
  await login(page, { email: ADMIN, username: '' } as Account);
  await page.goto('/admin/hobbies');
  await page.getByRole('button', { name: 'Nuevo hobby' }).click();
  const name = 'Orden ' + Date.now().toString(36);
  await page.getByLabel('Identificador (slug)').fill(name.toLowerCase().replace(' ', '-'));
  await page.getByLabel('Nombre (es)').fill(name);
  await page.getByRole('button', { name: 'Crear' }).click();
  await expect(page).toHaveURL(/\/admin\/hobbies\/[0-9a-f-]+/);

  const saved = () =>
    page.waitForResponse((r) => r.url().endsWith('/order') && r.request().method() === 'PUT');
  const grip = (what: string) => page.getByRole('button', { name: `Mover «${what}»`, exact: true });
  const menu = page.locator('hc-hobby-menu-editor li strong');

  // Una entrada del menú, con el ratón y con el teclado
  await page.getByRole('tab', { name: 'Menú' }).click();
  await expect(menu.first()).toHaveText('Inicio del hobby');
  let done = saved();
  await drag(page, grip('Catálogo'), grip('Inicio del hobby'));
  expect((await done).ok()).toBe(true);
  await expect(menu.first()).toHaveText('Catálogo');
  done = saved();
  await grip('Catálogo').press('ArrowDown');
  expect((await done).ok()).toBe(true);
  await expect(menu.nth(1)).toHaveText('Catálogo');
  await expect(grip('Catálogo')).toBeFocused();

  // Un módulo se lleva sus secciones
  await page.getByRole('tab', { name: 'Módulos' }).click();
  const modules = page.locator('.row:has([hcGrip]) strong');
  await expect(modules.first()).toHaveText('Colección');
  done = saved();
  await drag(page, grip('Noticias'), grip('Colección'));
  expect((await done).ok()).toBe(true);
  await expect(modules.first()).toHaveText('Noticias');
  await page.reload();
  await page.getByRole('tab', { name: 'Menú' }).click();
  await expect(menu.nth(1)).toHaveText('Catálogo');
  const order = await menu.allTextContents();
  expect(order.indexOf('Noticias')).toBe(order.indexOf('Mi colección') - 1);

  // Los hobbies, en su lista
  await page.goto('/admin/hobbies');
  const hobbies = page.locator('.row.link a');
  const at = async () => (await hobbies.allTextContents()).findIndex((n) => n.trim() === name);
  await expect(grip(name)).toBeVisible();
  const before = await at();
  done = saved();
  await grip(name).press('ArrowUp');
  expect((await done).ok()).toBe(true);
  await page.reload();
  await expect(grip(name)).toBeVisible();
  expect(await at()).toBeLessThan(before);

  await page.getByRole('link', { name }).click();
  await page.getByRole('button', { name: 'Borrar' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Confirmar' }).click();
  await expect(page).toHaveURL(/\/admin\/hobbies$/);
});

test('administración: el menú general se coloca entre las de su nivel', async ({ page }) => {
  await login(page, { email: ADMIN, username: '' } as Account);
  await page.goto('/admin/navigation');
  // Las de la cuenta: en grupos con entradas dentro
  const inner = page.locator('.group:has(.child)').first().locator('.child');
  await expect(inner.nth(1)).toBeVisible();
  const names = () => inner.locator('strong').allTextContents();
  const before = await names();
  const saved = () => page.waitForResponse((r) => r.request().method() === 'PUT');
  let done = saved();
  await inner.first().locator('[hcGrip]').press('ArrowDown');
  expect((await done).ok()).toBe(true);
  expect(await names()).toEqual([before[1], before[0], ...before.slice(2)]);
  done = saved();
  await page.keyboard.press('ArrowUp');
  expect((await done).ok()).toBe(true);
  expect(await names()).toEqual(before);
});
