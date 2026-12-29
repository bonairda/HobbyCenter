import { expect, Page, test } from '@playwright/test';
import { login, memberHeaders, registerVerified } from './support';

/** Volver atrás deja cada pantalla como estaba, y guardar está siempre a la vista (ADR-149). */
const ITEM_ID = process.env['E2E_ITEM_ID']!;

// Con el service worker, las respuestas simuladas con page.route no llegarían
test.use({ serviceWorkers: 'block' });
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

/** ADR-154: lo cargado se enseña al momento al volver, aunque la red vaya lenta. */
test('el catálogo conserva lo cargado con «Cargar más» y la posición', async ({ page }) => {
  await login(page, admin);
  let slow = false;
  await page.route(/\/api\/v1\/items\?/, async (route) => {
    const n = Number(new URL(route.request().url()).searchParams.get('page') ?? 0);
    const response = await route.fetch({
      url: route
        .request()
        .url()
        .replace(/page=\d+/, 'page=0'),
    });
    const body = await response.json();
    const one = body.content[0];
    body.content = Array.from({ length: 24 }, (_, i) => ({
      ...one,
      id:
        n === 2 && i === 20
          ? ITEM_ID
          : `00000000-0000-7000-8000-${String(n * 24 + i).padStart(12, '0')}`,
      title: `Carta ${n * 24 + i}`,
    }));
    body.totalElements = 200;
    if (slow) await new Promise((r) => setTimeout(r, 4000));
    await route.fulfill({ response, json: body });
  });
  await page.goto('/h/gaming/catalog/GAME');
  const cards = page.locator('hc-item-card');
  await expect(cards).toHaveCount(24);
  for (const n of [48, 72]) {
    await page.getByRole('button', { name: 'Cargar más' }).click();
    await expect(cards).toHaveCount(n);
  }
  await page.getByText('Carta 68', { exact: true }).click();
  await expect(page).toHaveURL(new RegExp(`/items/${ITEM_ID}`));
  slow = true;
  await page.goBack();
  // Antes de que conteste el servidor: las 72 y la carta en pantalla
  await expect(cards).toHaveCount(72, { timeout: 2500 });
  await expect(page.getByText('Carta 68', { exact: true })).toBeInViewport({ timeout: 2500 });
  await page.waitForTimeout(5000);
  await expect(cards).toHaveCount(72);
  await expect(page.getByText('Carta 68', { exact: true })).toBeInViewport();
});

/** Catálogo filtrado → ficha → catálogo → otra ficha → volver: siempre al catálogo, no a una ficha. */
test('de ficha en ficha, volver lleva al catálogo filtrado', async ({ page }) => {
  await login(page, admin);
  const catalog = /\/h\/gaming\/catalog\?.*sort=/;
  const open = async (n: number) => {
    await page.locator('hc-item-card a').nth(n).click();
    await expect(page).toHaveURL(/\/h\/gaming\/items\//);
    await expect(page.locator('main h1').first()).toBeVisible();
  };
  const link = page.locator('main a.back');
  for (const back of [() => link.click(), () => page.goBack()]) {
    await page.goto('/h/gaming');
    await page.getByRole('tab', { name: 'Catálogo' }).click();
    await page.getByRole('combobox', { name: 'Ordenar' }).click();
    await page.getByRole('option', { name: 'Título' }).click();
    await expect(page).toHaveURL(catalog);
    for (const n of [0, 1, 0]) {
      await open(n);
      await back();
      await expect(page).toHaveURL(catalog);
      await expect(page.locator('hc-item-card').first()).toBeVisible();
    }
  }
  // De una ficha a otra (relacionadas): el enlace de arriba lleva al catálogo, no a la anterior
  await open(0);
  await page.evaluate((id) => {
    const a = document.querySelector<HTMLAnchorElement>('main a.back')!;
    a.dataset['id'] = id;
  }, ITEM_ID);
  await link.click();
  await expect(page).toHaveURL(catalog);
});

/** ADR-156: imágenes arrastradas al formulario y a la ficha. */
test('arrastrar y soltar imágenes en un item', async ({ page }) => {
  await login(page, admin);
  let uploads = 0;
  await page.route(/\/api\/v1\/files/, (route) =>
    route.request().method() === 'POST'
      ? route.fulfill({
          status: 201,
          json: {
            id: `00000000-0000-7000-8000-00000000000${++uploads}`,
            url: '/icons/icon-192x192.png',
          },
        })
      : route.continue(),
  );
  const drop = async (selector: string, types: string[]) => {
    const data = await page.evaluateHandle((list) => {
      const dt = new DataTransfer();
      list.forEach((type, n) => dt.items.add(new File(['x'], `f${n}`, { type })));
      return dt;
    }, types);
    await page.locator(selector).dispatchEvent('dragover', { dataTransfer: data });
    await expect(page.locator(`${selector}.dropping`)).toBeVisible();
    await page.locator(selector).dispatchEvent('drop', { dataTransfer: data });
    await expect(page.locator(`${selector}.dropping`)).toHaveCount(0);
  };

  await page.goto(`/h/gaming/items/${ITEM_ID}/edit`);
  await expect(page.locator('.images')).toBeVisible();
  const before = await page.locator('.images img').count();
  await drop('.images', ['image/png', 'text/plain', 'image/webp']);
  await expect(page.locator('.images img')).toHaveCount(before + 2);
  expect(uploads).toBe(2);
  await drop('.images', ['text/plain']);
  expect(uploads).toBe(2);

  // En la ficha se guardan sin pasar por «Editar» (aquí, sin tocar el item de verdad)
  let saved: { coverFileId?: string; images?: unknown[] } | null = null;
  await page.route(new RegExp(`/api/v1/items/${ITEM_ID}$`), async (route) => {
    if (route.request().method() === 'GET') return route.continue();
    saved = route.request().postDataJSON();
    const item = await route.fetch({ method: 'GET', postData: undefined });
    return route.fulfill({ json: await item.json() });
  });
  await page.goto(`/h/gaming/items/${ITEM_ID}`);
  await expect(page.locator('a[href$="/edit"]').first()).toBeVisible();
  await drop('.top', ['image/png', 'image/jpeg']);
  await expect(page.getByText('Imágenes añadidas')).toBeVisible();
  expect((saved!.images?.length ?? 0) + (saved!.coverFileId ? 1 : 0)).toBeGreaterThanOrEqual(2);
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
  for (const url of [`/h/gaming/items/${ITEM_ID}/edit`, '/settings/profile']) {
    await page.goto(url);
    // En ajustes solo sale al cambiar algo (ADR-306)
    if (url === '/settings/profile') await page.getByLabel('Ubicación').fill('Aquí ' + Date.now());
    await expect(page.locator('.save-bar').first()).toBeVisible();
    await saveInView(page);
  }
});

test('«Sale pronto» no se desplaza de lado y la fecha se ve entera', async ({ page }) => {
  await login(page, admin);
  await page.goto('/h/gaming');
  const rail = page.locator('.rail', { has: page.locator('.dated') });
  // Se pide al bajar (ADR-320)
  await expect(async () => {
    await page.locator('.shell__content').evaluate((e) => (e.scrollTop = e.scrollHeight));
    await expect(rail).toBeVisible({ timeout: 500 });
  }).toPass({ timeout: 15000 });
  // Solo hacia abajo (ADR-241)
  expect(await rail.evaluate((r) => r.scrollWidth - r.clientWidth)).toBeLessThanOrEqual(1);
  const cut = await rail
    .locator('.dated')
    .evaluateAll((all) => all.filter((d) => d.scrollHeight - d.clientHeight > 1).length);
  expect(cut).toBe(0);
});

test.describe('escanear en el móvil (ADR-151)', () => {
  test.use({ isMobile: true, hasTouch: true, viewport: { width: 320, height: 640 } });

  test('móvil: en las cartas, escanear está en el botón grande y abre la cámara', async ({
    page,
  }) => {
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
    await bar.getByRole('button', { name: /^Menú de/ }).click();
    await page.getByRole('menuitem', { name: 'Escanear' }).click();
    await expect(page.locator('.camera.on')).toBeVisible();
    await expect(page.locator('.save-bar button.mat-mdc-unelevated-button')).toBeInViewport({
      ratio: 1,
    });
    await page.screenshot({ path: 'test-results/scan-camera.png' });
    // Con la cámara abierta, solo el escáner (ADR-217)
    await expect(bar).toBeHidden();
    await expect(page.locator('.shell__toolbar')).toBeHidden();
    await page.getByRole('button', { name: 'Detener' }).click();
    await expect(bar).toBeVisible();
    // Donde no se escanea, no sale en lo rápido del hobby (ADR-236)
    await page.goto('/h/gaming');
    await bar.getByRole('button', { name: 'Menú de Videojuegos' }).click();
    await expect(page.getByRole('menuitem', { name: 'Mi colección' })).toBeVisible();
    await expect(page.getByRole('menuitem', { name: 'Escanear' })).toHaveCount(0);
  });

  test('móvil: el menú cabe entero y no se despliega', async ({ page }) => {
    await login(page, admin);
    await page.goto('/explore');
    await page.getByRole('button', { name: 'Abrir menú' }).click();
    const menu = page.locator('mat-sidenav');
    const cards = menu.getByRole('link', { name: 'Juegos de cartas coleccionables' });
    await expect(cards).toBeInViewport({ ratio: 1 });
    await expect(menu.getByRole('link', { name: 'Explorar' })).toHaveAttribute(
      'aria-current',
      'page',
    );
    const inner = menu.locator('.mat-drawer-inner-container');
    expect(await inner.evaluate((e) => e.scrollHeight - e.clientHeight)).toBeLessThanOrEqual(0);
    await cards.click();
    await expect(page).toHaveURL(/\/h\/tcg\/choose/);
    await expect(menu).toBeHidden();
  });

  test('móvil: dentro de un hobby no hay menú arriba: todo está en el botón del centro', async ({
    page,
  }) => {
    await login(page, admin);
    await page.goto('/h/gaming/collection');
    const quick = page.locator('.shell__bottom-nav').getByRole('button', { name: /^Menú de/ });
    await expect(quick).toBeVisible();
    await expect(page.locator('hc-hobby-tabs')).toBeHidden();
    await quick.click();
    await expect(page.getByRole('menuitem', { name: 'Mi colección' })).toHaveAttribute(
      'aria-current',
      'page',
    );
    for (const item of await page.getByRole('menuitem').all()) {
      await expect(item).toBeInViewport({ ratio: 1 });
    }
    await page.getByRole('menuitem', { name: 'Lista de deseos' }).click();
    await expect(page).toHaveURL(/\/h\/gaming\/wishlist/);

    // Buscar, solo en la barra de abajo (ADR-322); en las cartas, el juego, que también se cambia desde el centro
    await page.goto('/h/gaming');
    await expect(page.locator('hc-hobby-tabs')).toBeHidden();
    await page.locator('.shell__bottom-nav').getByRole('link', { name: 'Buscar' }).click();
    await expect(page).toHaveURL(/\/h\/gaming\/catalog/);
    await page.goto('/h/tcg?section=POKEMON');
    await expect(page.locator('hc-section-switch button')).toContainText('Pokémon');
    await quick.click();
    await expect(page.getByRole('menuitem', { name: 'Escanear' })).toBeVisible();
    await page.getByRole('menuitem', { name: 'Cambiar' }).click();
    await expect(page).toHaveURL(/\/h\/tcg\/choose/);
  });

  test('móvil: en la colección y en una lista, lo mío sale antes que los filtros', async ({
    page,
    request,
  }) => {
    // Con algo guardado: vacía no enseña filtros (ADR-306)
    const ana = await registerVerified(request);
    const headers = await memberHeaders(request, ana);
    const saved = await request.put('/api/v1/me/items/' + ITEM_ID, {
      headers,
      data: { inCollection: true },
    });
    expect(saved.ok()).toBeTruthy();
    await login(page, ana);
    await page.goto('/h/gaming/collection');
    const copies = page.getByRole('combobox', { name: 'Copias' });
    const filters = page.getByRole('button', { name: /^Filtros y orden/ });
    await expect(filters).toHaveAttribute('aria-expanded', 'false');
    await expect(copies).toBeHidden();
    await filters.click();
    await copies.click();
    await page.getByRole('option', { name: /^Repetidos/ }).click();
    await expect(page.getByRole('button', { name: 'Filtros y orden: 1 puesto' })).toBeVisible();
    await page.getByRole('button', { name: 'Opciones de la colección' }).click();
    await expect(page.getByRole('menuitem', { name: 'Importar' })).toBeVisible();
    await page.keyboard.press('Escape');

    await page.goto(`/h/gaming/lists/series:${ITEM_ID}`);
    const goal = page.getByRole('button', { name: 'Ponerlo como objetivo' });
    await expect(page.locator('li.tile').first()).toBeVisible();
    await expect(goal).toBeHidden();
    await page.getByRole('button', { name: 'Opciones', exact: true }).click();
    await expect(goal).toBeVisible();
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
    await expect(page.getByRole('button', { name: 'Hacer foto' })).toBeInViewport({ ratio: 1 });
  });
});
