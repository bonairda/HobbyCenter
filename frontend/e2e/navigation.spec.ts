import { expect, Page, test } from '@playwright/test';
import { login } from './support';

/** Volver atrás deja cada pantalla como estaba, y guardar está siempre a la vista (ADR-149). */
const ITEM_ID = process.env['E2E_ITEM_ID']!;
const admin = {
  email: process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test',
  username: '',
};

/** El botón de guardar se ve entero sin desplazarse y nada lo tapa. */
async function saveInView(page: Page): Promise<void> {
  const save = page.locator('.save-bar button.mat-mdc-unelevated-button').first();
  await expect(save).toBeInViewport({ ratio: 1 });
  // Desactivado no recibe el puntero: cuenta la barra en la que está. Con margen para la transición
  await expect
    .poll(() =>
      save.evaluate((b) => {
        const r = b.getBoundingClientRect();
        const top = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2);
        return b.closest('.save-bar')!.contains(top);
      }),
    )
    .toBe(true);
}

test('el catálogo conserva búsqueda y orden tras editar un item', async ({ page }) => {
  const title = process.env['E2E_ITEM_TITLE']!;
  await login(page, admin);
  await page.goto('/h/gaming/catalog/GAME?sort=title&q=' + encodeURIComponent(title));
  await page.locator('hc-item-card').first().click();
  await expect(page).toHaveURL(new RegExp(`/items/${ITEM_ID}`));
  await page.locator(`a[href$="/items/${ITEM_ID}/edit"]`).first().click();
  await expect(page.locator('.save-bar')).toBeVisible();
  await saveInView(page);
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page).toHaveURL(new RegExp(`/items/${ITEM_ID}$`));

  // Con el enlace de la ficha…
  await page.locator('main a.back').click();
  await expect(page).toHaveURL(/\/h\/gaming\/catalog\/GAME\?.*sort=title/);
  await expect(page.locator('hc-item-card')).toHaveCount(1);
  // …y con el botón de atrás
  await page.locator('hc-item-card').first().click();
  await expect(page).toHaveURL(new RegExp(`/items/${ITEM_ID}`));
  await page.goBack();
  await expect(page).toHaveURL(/q=Juego/);
  await expect(page.locator('hc-item-card')).toHaveCount(1);
});

test('completar items: al guardar se vuelve a la lista filtrada', async ({ page }) => {
  await login(page, admin);
  await page.goto('/admin/catalog-quality?hobby=gaming');
  // Por defecto, lo pendiente de verdad: sin la descripción, que es prioridad baja (ADR-150)
  await expect(page.getByRole('option', { name: /^Alta/ })).toBeVisible();
  await page.getByRole('option', { name: /^Sin portada/ }).click();
  const edit = page.locator('a[href$="/edit"]').first();
  await expect(edit).toBeVisible();
  await edit.click();
  await page.getByRole('button', { name: 'Guardar' }).click();
  await expect(page).toHaveURL(/catalog-quality\?hobby=gaming/);
  await expect(page.getByRole('option', { name: /^Sin portada/ })).toHaveAttribute(
    'aria-selected',
    'true',
  );
});

test('móvil: guardar flota encima de la barra inferior', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 });
  await login(page, admin);
  for (const url of [
    `/h/gaming/items/${ITEM_ID}/edit`,
    '/settings/profile',
    '/settings/notifications',
  ]) {
    await page.goto(url);
    await expect(page.locator('.save-bar').first()).toBeVisible();
    await saveInView(page);
  }
});

test('«Sale pronto» no enseña barra vertical ni corta la fecha', async ({ page }) => {
  await login(page, admin);
  await page.goto('/h/gaming');
  const rail = page.locator('.rail', { has: page.locator('.dated') });
  await expect(rail).toBeVisible();
  expect(await rail.evaluate((r) => r.scrollHeight - r.clientHeight)).toBeLessThanOrEqual(1);
});

test.describe('escanear en el móvil (ADR-151)', () => {
  test.use({ isMobile: true, hasTouch: true, viewport: { width: 320, height: 640 } });

  test('móvil: en las cartas, escanear es el botón grande y abre la cámara', async ({ page }) => {
    await page.addInitScript(() => {
      navigator.mediaDevices.getUserMedia = async () => {
        const canvas = document.createElement('canvas');
        canvas.getContext('2d')!.fillRect(0, 0, 10, 10);
        return canvas.captureStream(5);
      };
    });
    await login(page, admin);
    await page.goto('/h/tcg/choose');
    await page.getByRole('link', { name: /Magic/ }).first().click();
    await expect(page).toHaveURL(/\/h\/tcg(\?|$)/);
    const bar = page.locator('.shell__bottom-nav');
    await expect(bar.locator('> *')).toHaveCount(5);
    await page.screenshot({ path: 'test-results/scan-button.png' });
    await bar.getByRole('link', { name: 'Escanear' }).click();
    await expect(page.locator('.camera.on')).toBeVisible();
    await expect(page.locator('.save-bar button.mat-mdc-unelevated-button')).toBeInViewport({
      ratio: 1,
    });
    await page.screenshot({ path: 'test-results/scan-camera.png' });
    // Donde no se escanea, no sale
    await page.goto('/h/gaming');
    await expect(bar.getByRole('link', { name: 'Explorar' })).toBeVisible();
    await expect(bar.getByRole('link', { name: 'Escanear' })).toHaveCount(0);
  });

  test('sin permiso de cámara avisa y lo vuelve a pedir', async ({ page }) => {
    // Denegada la primera vez y permitida la segunda
    await page.addInitScript(() => {
      let calls = 0;
      navigator.permissions.query = async () => ({ state: 'prompt' }) as PermissionStatus;
      navigator.mediaDevices.getUserMedia = async () => {
        if (calls++ === 0) throw new DOMException('denied', 'NotAllowedError');
        const canvas = document.createElement('canvas');
        canvas.getContext('2d')!.fillRect(0, 0, 10, 10);
        return canvas.captureStream(5);
      };
    });
    await login(page, admin);
    await page.goto('/h/tcg/scan?section=MAGIC');
    const dialog = page.getByRole('dialog');
    await expect(dialog).toContainText('hace falta la cámara');
    await page.screenshot({ path: 'test-results/scan-denied.png' });
    await dialog.getByRole('button', { name: 'Dar permiso' }).click();
    await expect(page.locator('.camera.on')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Leer la carta' })).toBeInViewport({ ratio: 1 });
  });
});
