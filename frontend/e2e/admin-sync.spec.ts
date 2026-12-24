import { expect, test } from '@playwright/test';
import { login } from './support';

// Con el service worker de por medio, page.route no ve las llamadas
test.use({ serviceWorkers: 'block' });

const ADMIN = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';

/** Una fuente con items importados, sin tocar las de verdad. */
const source = (code: string, name: string, active: boolean) => ({
  code,
  name,
  hobby: 'gaming',
  targetType: 'GAME',
  active,
  hasCredentials: true,
  credentialKeys: [],
  mapping: {},
  references: 1200,
  version: 1,
  custom: false,
});

test('integraciones: sincronizar los items de todas las fuentes, o traerlo todo otra vez', async ({
  page,
}) => {
  const asked: { url: string; body: unknown }[] = [];
  await page.route('**/api/v1/admin/integrations', (r) =>
    r.fulfill({ json: [source('UNO', 'Fuente uno', true), source('DOS', 'Fuente dos', false)] }),
  );
  await page.route('**/api/v1/admin/integrations/*/jobs**', (r) => {
    if (r.request().method() === 'GET') return r.fulfill({ json: [] });
    asked.push({ url: r.request().url(), body: r.request().postDataJSON() });
    return r.fulfill({ status: 202, json: {} });
  });
  await login(page, { email: ADMIN } as Parameters<typeof login>[1]);
  await page.goto('/admin/integrations');
  await page.getByRole('option', { name: /Videojuegos/ }).click();

  const sync = page.getByRole('button', { name: 'Sincronizar items' });
  await sync.click();
  await page.screenshot({ path: 'test-results/admin-sync.png' });
  await page.getByRole('menuitem', { name: 'Traer lo que ha cambiado' }).click();
  // Solo la activa
  await expect(page.getByText('1 fuente sincronizándose en segundo plano')).toBeVisible();
  expect(asked).toHaveLength(1);
  expect(asked[0].url).toContain('/UNO/jobs');
  expect(asked[0].body).toEqual({ type: 'INCREMENTAL', all: false });

  // Volver a traerlo todo avisa antes de cuánto es
  await sync.click();
  await page.getByRole('menuitem', { name: 'Volver a traer todo' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toContainText(/1\.?200 items/);
  await dialog.getByRole('button').last().click();
  await expect.poll(() => asked.length).toBe(2);
  expect(asked[1].body).toEqual({ type: 'INCREMENTAL', all: true });
});
