import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

// Con el service worker, page.route no ve las peticiones
test.use({ serviceWorkers: 'block' });

/** ADR-135: traer mi lista de AniList con mi nombre de usuario (AniList, simulado). */
test('seguimiento: traer mi lista de otra web', async ({ page, request }) => {
  const account = await registerVerified(request);
  await page.route('**/api/v1/me/items/import/sources**', (route) =>
    route.fulfill({ json: [{ code: 'ANILIST', name: 'AniList' }] }),
  );
  await page.route('**/api/v1/me/items/import/list-preview', (route) =>
    route.request().postDataJSON().username === 'nadie'
      ? route.fulfill({
          status: 404,
          contentType: 'application/problem+json',
          json: { type: 'https://hobbycenter.app/errors/list-user-not-found', status: 404 },
        })
      : route.fulfill({
          json: {
            total: 2,
            matched: 0,
            doubtful: 0,
            notFound: 1,
            invalid: 0,
            toAdd: 1,
            source: 'ANILIST',
            rows: [
              {
                line: 1,
                title: 'Una serie con un título bastante largo para que no quepa en un móvil',
                match: 'NEW',
                externalId: '1',
                data: { trackingStatus: 'IN_PROGRESS', progress: { count: 3 } },
              },
              { line: 2, title: 'Rareza', match: 'NOT_FOUND', data: {} },
            ],
          },
        }),
  );
  let sent: unknown;
  await page.route('**/api/v1/me/items/import', (route) => {
    sent = route.request().postDataJSON();
    return route.fulfill({ json: { saved: 1, errors: [] } });
  });

  await login(page, account);
  await page.goto('/h/anime-manga/tracking?section=ANIME');
  await page.getByRole('link', { name: 'Traer mi lista de otra web' }).click();
  await page.getByLabel('Tu usuario').fill('nadie');
  await page.getByRole('button', { name: 'Leer mi lista' }).click();
  await expect(page.getByRole('alert')).toContainText('su lista es privada');

  await page.getByLabel('Tu usuario').fill('ana');
  await page.getByRole('button', { name: 'Leer mi lista' }).click();
  await expect(page.getByText('AniList: 2 títulos leídos')).toBeVisible();
  await expect(page.getByText('Se añadirá al catálogo con su portada.')).toBeVisible();
  await page.setViewportSize({ width: 320, height: 700 });
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
  ).toBeLessThanOrEqual(0);
  await page.screenshot({ path: 'test-results/list-import-review.png', fullPage: true });

  await page.getByRole('button', { name: 'Importar 1' }).click();
  await expect(page.getByRole('heading', { name: '1 item importado' })).toBeVisible();
  expect(sent).toEqual({
    source: 'ANILIST',
    toCollection: false,
    rows: [{ externalId: '1', data: { trackingStatus: 'IN_PROGRESS', progress: { count: 3 } } }],
  });
  await page.getByRole('link', { name: 'Ver mi seguimiento' }).click();
  await expect(page).toHaveURL(/\/h\/anime-manga\/tracking$/);
});
