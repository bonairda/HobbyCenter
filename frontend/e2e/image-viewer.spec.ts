import AxeBuilder from '@axe-core/playwright';
import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

// Con el service worker, page.route no ve las peticiones
test.use({ serviceWorkers: 'block' });

/** Un SVG de la proporción pedida, con borde: si se recorta, el borde desaparece. */
const image = (w: number, h: number, color: string) =>
  'data:image/svg+xml;base64,' +
  Buffer.from(
    `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}"><rect width="100%" height="100%" fill="${color}" stroke="black" stroke-width="20"/></svg>`,
  ).toString('base64');

/** ADR-137: la portada se ve entera y se abre a pantalla completa. */
test('imágenes: portada entera y visor', async ({ page, request }) => {
  const account = await registerVerified(request);
  await page.route('**/api/v1/items/*', async (route) => {
    const response = await route.fetch();
    const item = await response.json();
    if (!item.title) return route.fulfill({ response });
    return route.fulfill({
      json: {
        ...item,
        coverUrl: image(600, 300, 'teal'),
        images: [{ fileId: 'b', url: image(300, 600, 'orange') }],
      },
    });
  });
  await login(page, account);
  await page.goto('/h/gaming/catalog?q=' + encodeURIComponent(process.env['E2E_ITEM_TITLE']!));
  await page.locator('hc-item-card a').first().click();

  const open = page.getByRole('button', { name: /^Ampliar la imagen de/ });
  await expect(open.locator('img')).toHaveCSS('object-fit', 'contain');
  await open.click();
  const viewer = page.getByRole('dialog');
  await expect(viewer.getByText('1 / 2')).toBeVisible();
  const size = page.viewportSize()!;
  await expect
    .poll(async () => (await viewer.boundingBox())?.width ?? 0)
    .toBeGreaterThanOrEqual(size.width - 1);
  await page.screenshot({ path: 'test-results/viewer.png' });
  const axe = await new AxeBuilder({ page }).include('hc-image-viewer').analyze();
  expect(axe.violations).toEqual([]);

  await page.keyboard.press('ArrowRight');
  await expect(viewer.getByText('2 / 2')).toBeVisible();
  await viewer.getByRole('button', { name: 'Ampliar' }).click();
  const frame = viewer.locator('.frame');
  await expect
    .poll(() => frame.evaluate((f) => f.scrollWidth > f.clientWidth && f.scrollLeft > 0))
    .toBe(true);
  await viewer.getByRole('button', { name: 'Ver entera' }).click();
  await expect.poll(() => frame.evaluate((f) => f.scrollWidth === f.clientWidth)).toBe(true);
  await page.keyboard.press('Escape');
  await expect(viewer).toBeHidden();
});
