import { expect, test } from '@playwright/test';
import { login, registerVerified } from './support';

const PAGES = ['/', '/explore', '/messages', '/notifications', '/h/gaming/catalog', '/settings'];

/** La barra de arriba mide lo mismo en todas las pantallas, tengan mucho o poco contenido. */
for (const [name, size, height] of [
  ['móvil', { width: 390, height: 844 }, 56],
  ['móvil tumbado', { width: 844, height: 390 }, 64],
  ['escritorio', { width: 1280, height: 720 }, 64],
] as const) {
  test(`cabecera: no cambia de alto entre pantallas (${name})`, async ({ page, request }) => {
    await page.setViewportSize(size);
    await login(page, await registerVerified(request));
    const bar = page.locator('.shell__toolbar');
    const seen: Record<string, number> = {};
    for (const path of PAGES) {
      await page.goto(path);
      await expect(page.locator('main h1').first()).toBeVisible();
      seen[path] = (await bar.boundingBox())!.height;
      // Con mucho contenido (y bajando hasta el final) tampoco encoge
      await page.evaluate(() => {
        const tall = document.createElement('div');
        tall.style.height = '3000px';
        document.querySelector('main')!.append(tall);
        tall.scrollIntoView({ block: 'end' });
      });
      seen[path + ' larga'] = (await bar.boundingBox())!.height;
    }
    expect(seen).toEqual(Object.fromEntries(Object.keys(seen).map((k) => [k, height])));
  });
}
