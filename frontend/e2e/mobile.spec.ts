import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * En un móvil (320 px, el más estrecho habitual) nada se sale por los lados (ADR-115): si una pantalla se desplaza en horizontal es que
 * algo no cabe. Se mira la página y la zona de contenido, que es la que se desplaza.
 */
const ITEM_ID = process.env['E2E_ITEM_ID']!;

async function overflow(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const out: string[] = [];
    const doc = document.documentElement;
    if (doc.scrollWidth > window.innerWidth + 1) out.push(`página ${doc.scrollWidth}px`);
    const content = document.querySelector<HTMLElement>('.mat-sidenav-content');
    if (content && content.scrollWidth > content.clientWidth + 1) {
      out.push(`contenido ${content.scrollWidth}px de ${content.clientWidth}px`);
    }
    return out;
  });
}

test('móvil: las pantallas principales caben a lo ancho', async ({ page, request }) => {
  test.setTimeout(120_000);
  await page.setViewportSize({ width: 320, height: 780 });
  await login(page, await registerVerified(request));
  for (const url of [
    '/',
    '/explore',
    '/h/gaming',
    '/h/gaming/catalog',
    `/h/gaming/items/${ITEM_ID}`,
    '/h/gaming/collection',
    '/h/gaming/sets?tab=explore',
    `/h/gaming/sets/series:${ITEM_ID}`,
    '/marketplace',
    '/settings/profile',
    '/settings/security',
    '/settings/appearance',
    '/notifications',
  ]) {
    await page.goto(url);
    await expect(page.locator('main h1').first()).toBeVisible();
    await page.waitForTimeout(1000);
    expect(await overflow(page), url).toEqual([]);
  }
});
