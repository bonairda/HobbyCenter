import { expect, Page, test } from '@playwright/test';
import { login, registerVerified } from './support';

/**
 * Las esquinas salen de una sola escala (ADR-113): lo que se pulsa con la de los controles y lo
 * que contiene con la de los contenedores, y cambian juntas con la preferencia «Esquinas».
 * Se mira lo que pinta el navegador, así también cuenta lo que pone Material.
 */
const ITEM_ID = process.env['E2E_ITEM_ID']!;

const CONTROLS = [
  '.mdc-button:not(.mat-mdc-icon-button)',
  '.mat-mdc-text-field-wrapper',
  '.mdc-evolution-chip',
  '.mat-button-toggle-group',
];
const CONTAINERS = ['.mat-mdc-card', '.widget', '.notice'];

/** Radios distintos de cada grupo de elementos visibles en la página. */
async function radii(page: Page, selectors: string[]): Promise<string[]> {
  return page.evaluate((sels) => {
    const found = new Set<string>();
    for (const el of document.querySelectorAll<HTMLElement>(sels.join(','))) {
      if (!el.offsetParent) continue;
      found.add(getComputedStyle(el).borderTopLeftRadius);
    }
    return [...found];
  }, selectors);
}

async function expectScale(page: Page, control: string, container: string): Promise<void> {
  for (const r of await radii(page, CONTROLS)) expect(r, page.url()).toBe(control);
  for (const r of await radii(page, CONTAINERS)) expect(r, page.url()).toBe(container);
  // scrollbar-width o scrollbar-color anulan la barra propia y vuelve la del sistema (ADR-259)
  const native = await page.evaluate(() =>
    [...document.querySelectorAll('*')]
      .filter((el) => {
        const s = getComputedStyle(el);
        return s.scrollbarWidth === 'thin' || s.scrollbarColor !== 'auto';
      })
      .map((el) => el.tagName + '.' + el.className),
  );
  expect(native, page.url()).toEqual([]);
}

test('estilo: botones, campos y tarjetas comparten esquinas en cada pantalla', async ({
  page,
  request,
}) => {
  test.setTimeout(90_000);
  await login(page, await registerVerified(request));
  for (const url of ['/', '/h/gaming/catalog', `/h/gaming/items/${ITEM_ID}`, '/marketplace']) {
    await page.goto(url);
    await expect(page.locator('main h1').first()).toBeVisible();
    await page.waitForTimeout(1500); // las tarjetas y los widgets llegan después del título
    await expectScale(page, '10px', '12px');
  }

  // «Esquinas suaves»: todo cambia a la vez
  await page.evaluate(() => {
    document.documentElement.classList.remove('corners-rounded', 'corners-extra');
    document.documentElement.classList.add('corners-soft');
  });
  await expectScale(page, '6px', '8px');
});
