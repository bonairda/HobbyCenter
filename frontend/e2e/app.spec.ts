import { expect, test } from '@playwright/test';
import { login, mailLink, newAccount, PASSWORD, registerVerified } from './support';

// Item publicado para las pruebas de tiendas (lo crea e2e/global-setup.ts)
const ITEM_ID = process.env['E2E_ITEM_ID']!;
const ITEM_TITLE = process.env['E2E_ITEM_TITLE']!;

test('registro, verificación por email e inicio de sesión @mobile', async ({ page, request }) => {
  const account = newAccount('reg');
  await page.goto('/register');
  await page.locator('input[formcontrolname="email"]').fill(account.email);
  await page.locator('input[formcontrolname="username"]').fill(account.username);
  await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
  // Repetida: si no coincide, no se envía
  const confirm = page.locator('input[formcontrolname="confirm"]');
  await confirm.fill(PASSWORD + 'x');
  await page.locator('mat-checkbox[formcontrolname="acceptTerms"] input').check();
  await page.locator('button[type="submit"]').click();
  await expect(page.getByText('Las contraseñas no coinciden')).toBeVisible();
  await page.screenshot({ path: 'test-results/register.png' });
  await confirm.fill(PASSWORD);
  await page.locator('button[type="submit"]').click();
  await expect(page.getByText('Revisa tu email')).toBeVisible();

  const link = await mailLink(request, account.email, '/verify-email');
  await page.goto(new URL(link).pathname + new URL(link).search);
  await expect(page.getByText('¡Email confirmado!')).toBeVisible();

  await login(page, account);
  // Con sesión iniciada se abre una página que la exige
  await page.goto('/notifications');
  await expect(page.getByRole('heading', { name: 'Notificaciones', exact: true })).toBeVisible();
});

test('listas: crear y borrar con los diálogos de la app', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/lists');
  const name = `Favoritas ${Date.now()}`;
  await page.getByLabel('Nombre de la lista').fill(name);
  await page.getByRole('button', { name: 'Crear lista' }).click();
  // Al crearla se abre la lista
  await expect(page.getByRole('heading', { name: new RegExp(name) })).toBeVisible();

  await page.getByRole('button', { name: 'Editar' }).click();
  await page.getByRole('button', { name: 'Borrar lista' }).click();
  // Diálogo de Material (no el confirm() del navegador)
  const dialog = page.getByRole('dialog');
  await expect(dialog).toBeVisible();
  await dialog.getByRole('button', { name: 'Confirmar' }).click();
  await expect(page).toHaveURL(/\/lists$/);
  await expect(page.getByRole('link', { name: new RegExp(name) })).toHaveCount(0);
});

test('mercado y catálogo con filtros en la URL', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/marketplace');
  await expect(page.getByRole('heading', { name: 'Mercado' })).toBeVisible();
  // El título de la pestaña sigue al de la página
  await expect(page).toHaveTitle('Mercado · HobbyCenter');
  await page.getByRole('button', { name: /Filtros/ }).click();
  await page.getByLabel('Precio máximo').fill('10');
  await page.getByRole('button', { name: 'Aplicar' }).click();
  await expect(page.getByRole('button', { name: /Filtros \(1\)/ })).toBeVisible();

  await page.goto('/h/gaming/catalog?sort=title');
  await expect(page.getByRole('heading', { name: /Catálogo/ })).toBeVisible();
  await expect(page).toHaveURL(/sort=title/);
  await expect(page).toHaveTitle('Catálogo · Videojuegos · HobbyCenter');
});

test('notificaciones y preferencias de un usuario nuevo', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/notifications');
  await expect(page.getByRole('heading', { name: 'Notificaciones', exact: true })).toBeVisible();
  await page.goto('/settings/notifications');
  // Los avisos de moderación no se pueden desactivar: no aparecen en la tabla
  await expect(page.getByText('Avisos de moderación')).toHaveCount(0);
  await expect(page.getByText('Respuestas a mis reseñas')).toBeVisible();
});

test('novedades: la última versión por defecto y cualquier otra con el selector @mobile', async ({
  page,
  request,
}) => {
  await login(page, await registerVerified(request));
  await page.goto('/changelog');
  await expect(page.getByText('Última versión').first()).toBeVisible();
  // La última versión publicada (cambia en cada fase)
  const latest =
    (await page.getByRole('heading', { level: 2 }).locator('.version').textContent())?.trim() ?? '';
  expect(latest).toMatch(/^v\d+\.\d+\.\d+$/);

  await page.getByRole('combobox', { name: 'Versión' }).click();
  await page.getByRole('option', { name: /0\.15\.1/ }).click();
  await expect(page).toHaveURL(/v=0\.15\.1/);
  await expect(page.getByRole('heading', { level: 2 })).toContainText('Correcciones y mejoras');
  await expect(page.getByText('El tablero de seguimiento solo mostraba 100 items.')).toBeVisible();

  await page.getByRole('button', { name: /Ver la última versión/ }).click();
  await expect(page.getByRole('heading', { level: 2 })).toContainText(latest);
});

test('escanear: un código que no está en el catálogo', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/h/gaming/scan');
  await expect(page.getByRole('heading', { name: /Escanear/ })).toBeVisible();
  await page.getByLabel('O escribe el código').fill('5012345678900');
  await page.getByRole('button', { name: 'Buscar', exact: true }).click();
  await expect(page.getByText('Resultados para 5012345678900')).toBeVisible();
  await expect(page.getByText('No hay ningún item con ese código')).toBeVisible();
});

test('tienda: crearla, cambiar a ella desde el menú y volver a mi cuenta', async ({
  page,
  request,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/shop/new');
  await page.getByLabel('Nombre').fill('Tienda E2E ' + account.username);
  await page.getByLabel('Ciudad').fill('Málaga');
  await page.getByRole('button', { name: 'Crear tienda' }).click();
  // Al crearla se pasa a la tienda: su panel y su menú lateral
  await expect(page).toHaveURL(/\/shop\/tienda-e2e-/);
  await expect(page.getByText('Tu papel: Titular')).toBeVisible();
  await expect(page.locator('.shell__shop').getByRole('link', { name: 'Equipo' })).toBeVisible();

  await page.getByRole('button', { name: 'Menú de usuario' }).click();
  await page.getByRole('menuitem', { name: 'Mi cuenta' }).click();
  await expect(page).toHaveURL(/\/$/);
  await expect(page.locator('.shell__shop')).toHaveCount(0);

  await page.getByRole('button', { name: 'Menú de usuario' }).click();
  await page.getByRole('menuitem', { name: /Tienda E2E/ }).click();
  await expect(page).toHaveURL(/\/shop\/tienda-e2e-/);
});

test('tienda: un producto aparece en la ficha del item', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/shop/new');
  const name = 'Productos E2E ' + account.username;
  await page.getByLabel('Nombre').fill(name);
  await page.getByRole('button', { name: 'Crear tienda' }).click();
  await expect(page).toHaveURL(/\/shop\/productos-e2e-/);
  await expect(page.getByText('0 de 20 productos')).toBeVisible();

  await page.locator('.shell__shop').getByRole('link', { name: 'Productos' }).click();
  await page.getByLabel('Buscar en el catálogo').fill(ITEM_TITLE);
  await page.getByRole('option', { name: new RegExp(ITEM_TITLE) }).click();
  await page.getByLabel('Precio').fill('19.99');
  await page.getByRole('button', { name: 'Añadir' }).click();
  await expect(page.getByText('1 de 20 productos')).toBeVisible();

  await page.getByRole('link', { name: ITEM_TITLE }).click();
  const offers = page.locator('hc-shop-offers');
  await expect(offers.getByRole('heading', { name: 'En tiendas' })).toBeVisible();
  // Su fila (otras ejecuciones pueden haber dejado más tiendas vendiendo el mismo item)
  const row = offers.locator('li', { hasText: name });
  await expect(row).toBeVisible();
  await expect(row).toContainText('19,99');
});

test('tienda: un pack propio, fuera del catálogo, con su ficha', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/shop/new');
  const name = 'Packs E2E ' + account.username;
  await page.getByLabel('Nombre').fill(name);
  await page.getByRole('button', { name: 'Crear tienda' }).click();
  await expect(page).toHaveURL(/\/shop\/packs-e2e-/);

  await page.locator('.shell__shop').getByRole('link', { name: 'Productos' }).click();
  await page.getByRole('radio', { name: 'Producto propio' }).click();
  const form = page.locator('form.custom');
  await form.getByLabel('Nombre').fill('Lote de bienvenida');
  // El primer hobby que haya (y su juego, si se divide)
  await form.getByLabel('Hobby').click();
  await page.getByRole('option').first().click();
  const game = form.getByLabel('Juego');
  if (await game.isVisible()) {
    await game.click();
    await page.getByRole('option').first().click();
  }
  await form.getByLabel('Descripción (qué incluye)').fill('Tres juegos pequeños y fundas.');
  await form.getByLabel('Precio').fill('25');
  await form.locator('button[type="submit"]').click();
  await expect(page.getByText('1 de 20 productos')).toBeVisible();
  await expect(page.locator('.products')).toContainText('Producto propio');
  await expect(
    page.getByRole('button', { name: 'Relacionar con el catálogo: Lote de bienvenida' }),
  ).toBeVisible();

  // En la página pública se abre su ficha con la descripción
  const slug = new URL(page.url()).pathname.split('/')[2];
  await page.goto('/s/' + slug);
  await page
    .getByRole('button', { name: /Lote de bienvenida/ })
    .first()
    .click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('heading', { name: 'Lote de bienvenida' })).toBeVisible();
  await expect(dialog).toContainText('Tres juegos pequeños y fundas.');
  // Quien lleva la tienda no se compra a sí mismo
  await expect(dialog.getByRole('button', { name: 'Comprar' })).toBeHidden();
});

test('tienda: reservar desde la ficha y la tienda confirma', async ({ browser, request }) => {
  // Dos personas y dos navegadores: más largo que el resto
  test.setTimeout(90_000);
  const owner = await registerVerified(request);
  const buyer = await registerVerified(request);

  // La tienda publica el item de pruebas
  const shopPage = await browser.newPage();
  await login(shopPage, owner);
  await shopPage.goto('/shop/new');
  const name = 'Reservas E2E ' + owner.username;
  await shopPage.getByLabel('Nombre').fill(name);
  await shopPage.getByRole('button', { name: 'Crear tienda' }).click();
  await expect(shopPage).toHaveURL(/\/shop\/reservas-e2e-/);
  const slug = new URL(shopPage.url()).pathname.split('/')[2];
  await shopPage.goto(`/shop/${slug}/products`);
  await shopPage.getByLabel('Buscar en el catálogo').fill(ITEM_TITLE);
  await shopPage.getByRole('option', { name: new RegExp(ITEM_TITLE) }).click();
  // Precio mínimo: sale la primera aunque otras ejecuciones dejaran más tiendas con este item
  await shopPage.getByLabel('Precio').fill('0.01');
  await shopPage.getByRole('button', { name: 'Añadir' }).click();
  await expect(shopPage.getByText('1 de 20 productos')).toBeVisible();
  await shopPage.getByRole('link', { name: ITEM_TITLE }).click();
  await expect(shopPage).toHaveURL(/\/items\//);
  const itemUrl = shopPage.url();

  // Otra persona lo reserva desde la ficha
  const buyerPage = await browser.newPage();
  await login(buyerPage, buyer);
  await buyerPage.goto(itemUrl);
  const row = buyerPage.locator('hc-shop-offers li', { hasText: name });
  await row.getByRole('button', { name: 'Reservar' }).click();
  await row.getByRole('button', { name: 'Enviar' }).click();
  await buyerPage.getByRole('button', { name: 'Ver' }).click();
  // En la reserva, no en la ficha: allí «Pendiente» es también un estado de seguimiento
  await expect(buyerPage).toHaveURL(/\/reservations\//);
  await expect(buyerPage.getByText('Pendiente')).toBeVisible();

  // Dos mensajes seguidos: un solo pie con quién y la hora
  for (const text of ['¿Lo tenéis en caja?', 'Paso el sábado']) {
    await buyerPage.getByLabel('Escribe un mensaje').fill(text);
    await buyerPage.getByRole('button', { name: 'Enviar' }).click();
    await expect(buyerPage.locator('.msg', { hasText: text })).toBeVisible();
  }
  await expect(buyerPage.locator('.msg')).toHaveCount(2);
  await expect(buyerPage.locator('.msg small')).toHaveCount(1);
  await buyerPage.locator('.chat').screenshot({ path: 'test-results/chat-grouped.png' });

  // La tienda la confirma y el comprador la ve apartada
  await shopPage.goto(`/shop/${slug}/reservations`);
  await shopPage
    .getByRole('link', { name: new RegExp(ITEM_TITLE) })
    .first()
    .click();
  await shopPage.getByRole('button', { name: 'Confirmar y apartar' }).click();
  await expect(shopPage.getByText('Apartada')).toBeVisible();
  await buyerPage.reload();
  await expect(buyerPage.getByText('Apartada')).toBeVisible();
});

test('foro: votar un mensaje y marcar la solución', async ({ browser, request }) => {
  test.setTimeout(90_000);
  const ana = await registerVerified(request);
  const bob = await registerVerified(request);
  const token = async (email: string) =>
    (
      await (
        await request.post('/api/v1/auth/login', {
          data: { identifier: email, password: PASSWORD },
        })
      ).json()
    ).accessToken as string;
  const anaAuth = { Authorization: 'Bearer ' + (await token(ana.email)) };
  const bobAuth = { Authorization: 'Bearer ' + (await token(bob.email)) };

  // Ana abre una comunidad con una pregunta; Bob se une y responde
  const community = await (
    await request.post('/api/v1/communities', {
      headers: anaAuth,
      data: { name: 'Pintura ' + ana.username, visibility: 'PUBLIC' },
    })
  ).json();
  const topic = await (
    await request.post(`/api/v1/forums/${community.forums[0].id}/topics`, {
      headers: anaAuth,
      data: { title: '¿Qué barniz mate usáis?', body: 'Busco uno que no amarillee con los años.' },
    })
  ).json();
  await request.post(`/api/v1/communities/${community.slug}/membership`, { headers: bobAuth });
  await request.post(`/api/v1/topics/${topic.id}/posts`, {
    headers: bobAuth,
    data: { body: 'El de Vallejo en spray, sin duda.' },
  });

  // Bob vota la pregunta de Ana
  const bobPage = await browser.newPage();
  await login(bobPage, bob);
  await bobPage.goto(`/c/${community.slug}/t/${topic.id}`);
  const question = bobPage.locator('li.post').first();
  await question.getByRole('button', { name: 'Votar a favor' }).click();
  await expect(question.locator('.score')).toHaveText('1');
  await bobPage.screenshot({ path: 'test-results/forum-topic.png', fullPage: true });

  // Ana marca la respuesta de Bob como solución
  const anaPage = await browser.newPage();
  await login(anaPage, ana);
  await anaPage.goto(`/c/${community.slug}/t/${topic.id}`);
  await anaPage
    .locator('li.post')
    .nth(1)
    .getByRole('button', { name: 'Marcar como solución' })
    .click();
  await expect(anaPage.getByText('Solución de @' + bob.username)).toBeVisible();
  await anaPage.screenshot({ path: 'test-results/forum-solution.png', fullPage: true });

  // En la lista del foro: puntuación y «Resuelto»
  await anaPage.goto(`/c/${community.slug}/f/${community.forums[0].id}`);
  await expect(anaPage.getByText('Resuelto')).toBeVisible();
  await anaPage.screenshot({ path: 'test-results/forum-list.png', fullPage: true });
});

test('tienda: valorar tras comprar y encontrarla en el directorio', async ({
  browser,
  request,
}) => {
  test.setTimeout(90_000);
  const owner = await registerVerified(request);
  const buyer = await registerVerified(request);
  const token = async (email: string) =>
    (
      await (
        await request.post('/api/v1/auth/login', {
          data: { identifier: email, password: PASSWORD },
        })
      ).json()
    ).accessToken as string;
  const ownerAuth = { Authorization: 'Bearer ' + (await token(owner.email)) };
  const buyerAuth = { Authorization: 'Bearer ' + (await token(buyer.email)) };

  // Tienda con ubicación y un producto (el item de pruebas) vendido al comprador
  const name = 'Directorio ' + owner.username;
  const shop = await (
    await request.post('/api/v1/shops', {
      headers: ownerAuth,
      data: { name, city: 'Málaga', latitude: 36.721, longitude: -4.421 },
    })
  ).json();
  const product = await (
    await request.post(`/api/v1/shops/${shop.id}/products`, {
      headers: ownerAuth,
      data: { itemId: ITEM_ID, priceCents: 1500, stock: 1 },
    })
  ).json();
  const reservation = await (
    await request.post(`/api/v1/shops/${shop.id}/products/${product.id}/reservations`, {
      headers: buyerAuth,
      data: { quantity: 1 },
    })
  ).json();
  await request.post(`/api/v1/reservations/${reservation.id}/confirm`, { headers: ownerAuth });
  await request.post(`/api/v1/reservations/${reservation.id}/complete`, { headers: ownerAuth });

  // El comprador valora la tienda desde la reserva
  const page = await browser.newPage();
  await login(page, buyer);
  await page.goto(`/reservations/${reservation.id}`);
  await page.getByRole('button', { name: '5 / 5' }).click();
  await page.getByPlaceholder('Cuéntalo en pocas palabras (opcional)').fill('Trato estupendo');
  await page.getByRole('button', { name: 'Enviar valoración' }).click();
  await expect(page.getByText('Gracias por tu valoración')).toBeVisible();

  // En el directorio, buscándola por nombre, sale con su valoración
  await page.goto('/shops');
  await page.getByLabel('Buscar por nombre o ciudad').fill(name);
  await page.getByLabel('Buscar por nombre o ciudad').press('Enter');
  const card = page.locator('a.card', { hasText: name });
  await expect(card).toBeVisible();
  await expect(card).toContainText('(1)');
  await page.screenshot({ path: 'test-results/shops-directory.png', fullPage: true });

  // Y la página pública muestra la opinión
  await card.click();
  await expect(page.getByText('Trato estupendo')).toBeVisible();
  await page.waitForTimeout(400); // fin de la transición entre páginas, para la captura
  await page.screenshot({ path: 'test-results/shop-public.png', fullPage: true });
});

test('búsqueda global: sugerencias agrupadas y resultados por tipo', async ({ page, request }) => {
  await login(page, await registerVerified(request));
  await page.goto('/');
  const box = page.getByRole('search').getByRole('combobox');
  await box.fill(ITEM_TITLE);
  // Sugerencias agrupadas: el item de pruebas aparece en «Items»
  await expect(
    page
      .getByRole('group', { name: 'Items' })
      .getByRole('option', { name: new RegExp(ITEM_TITLE) }),
  ).toBeVisible();
  await page.screenshot({ path: 'test-results/search-suggestions.png' });
  await box.press('Enter');
  await expect(page).toHaveURL(/\/search\?q=/);
  await expect(page.getByRole('heading', { name: 'Items' })).toBeVisible();
  // Pestaña de items: tarjetas
  await page.getByRole('option', { name: 'Items' }).click();
  await expect(page).toHaveURL(/type=ITEM/);
  await expect(page.locator('hc-item-card', { hasText: ITEM_TITLE })).toBeVisible();
  await page.screenshot({ path: 'test-results/search-results.png' });
});

test('onboarding: marcar items populares de un hobby', async ({ page, request }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/onboarding');
  await page.locator('mat-stepper button.hobby', { hasText: 'Videojuegos' }).click();
  // El paso de la colección (el stepper deja saltar a él)
  await page.getByRole('button', { name: 'Tu colección', exact: true }).click();
  // Último paso: los populares (o mejor valorados) de Videojuegos
  const first = page.locator('hc-onboarding-picks .pick').first();
  await first.getByRole('button', { name: 'Lo tengo' }).click();
  await expect(page.getByRole('button', { name: /Terminar \(1 añadido\)/ })).toBeVisible();
  await page.screenshot({ path: 'test-results/onboarding-picks.png', fullPage: true });
});

test('auditoría: la gráfica por día filtra al pulsar una barra', async ({ page }) => {
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  await login(page, { email, username: '' });
  await page.goto('/admin/audit');
  const chart = page.locator('hc-audit-chart');
  await expect(chart.getByRole('heading', { name: 'Por día' })).toBeVisible();
  // El inicio de sesión de esta prueba ya deja una entrada hoy: la última barra
  const bars = chart.getByRole('listitem').filter({ has: page.locator('.stack') });
  await expect(bars.last()).toBeVisible();
  await page.screenshot({ path: 'test-results/admin-audit-chart.png' });
  await bars.last().click();
  await expect(page).toHaveURL(/from=\d{4}-\d{2}-\d{2}&to=\d{4}-\d{2}-\d{2}/);
  await expect(chart.locator('.bar.on')).toHaveCount(1);
});

test('calidad del catálogo: el item de pruebas sale como incompleto', async ({ page }) => {
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  await login(page, { email, username: '' });
  await page.goto('/admin/catalog-quality?hobby=gaming');
  const row = page.locator('.rows li', { hasText: ITEM_TITLE });
  await expect(row).toBeVisible();
  await expect(row.getByText('Sin portada')).toBeVisible();
  await expect(row.getByRole('link', { name: 'Completar' })).toHaveAttribute(
    'href',
    `/h/gaming/items/${ITEM_ID}/edit`,
  );
  await page.screenshot({ path: 'test-results/catalog-quality.png' });
  // Pestaña de duplicados: carga (lista, estado vacío o aún comparando)
  await page.getByRole('tab', { name: 'Posibles duplicados' }).click();
  await expect(page).toHaveURL(/tab=duplicates/);
  await expect(
    page
      .locator('.pair')
      .or(page.getByText('No hay posibles duplicados'))
      // Recién importados, primero se comparan en segundo plano
      .or(page.getByText(/por comparar/))
      .first(),
  ).toBeVisible();
  // Fin de la animación de las pestañas antes de la captura
  await page.waitForTimeout(600);
  await page.screenshot({ path: 'test-results/catalog-duplicates.png' });
});

test('importación guiada: elegir hobby y ver sus fuentes', async ({ page }) => {
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  await login(page, { email, username: '' });
  await page.goto('/admin/import');
  const hobbies = page.getByRole('listbox', { name: 'Hobby' });
  // Siempre hay uno elegido (ADR-192)
  await expect(hobbies.getByRole('option', { selected: true })).toHaveCount(1);
  await hobbies.getByRole('option', { name: 'Libros' }).click();
  await expect(page).toHaveURL(/hobby=books/);
  await hobbies.getByRole('option', { name: 'Videojuegos' }).click();
  await expect(page).toHaveURL(/hobby=gaming/);
  // Con fuentes activas, se eligen; sin ninguna, se enlaza a configurarlas
  await expect(
    page
      .getByRole('listbox', { name: 'Fuente' })
      .or(page.getByRole('link', { name: 'Configurar integraciones' })),
  ).toBeVisible();
  await page.waitForTimeout(600);
  await page.screenshot({ path: 'test-results/admin-import.png' });
});

test('resumen: seguir una tienda y ver sus novedades en la vista previa', async ({
  page,
  request,
}) => {
  const owner = await registerVerified(request);
  const fan = await registerVerified(request);
  const ownerAuth = {
    Authorization:
      'Bearer ' +
      (
        await (
          await request.post('/api/v1/auth/login', {
            data: { identifier: owner.email, password: PASSWORD },
          })
        ).json()
      ).accessToken,
  };
  const name = 'Resumen ' + owner.username;
  const shop = await (
    await request.post('/api/v1/shops', { headers: ownerAuth, data: { name } })
  ).json();

  // Seguir la tienda desde su página
  await login(page, fan);
  await page.goto(`/s/${shop.slug}`);
  await page.getByRole('button', { name: 'Seguir' }).click();
  await expect(page.getByRole('button', { name: 'Siguiendo' })).toBeVisible();
  await expect(page.getByText('1 seguidor')).toBeVisible();

  // La tienda publica un producto: sale en la vista previa del resumen
  await request.post(`/api/v1/shops/${shop.id}/products`, {
    headers: ownerAuth,
    data: { itemId: ITEM_ID, priceCents: 1200, stock: 1 },
  });
  await page.goto('/settings/notifications');
  await page.getByRole('combobox', { name: 'Frecuencia' }).click();
  await page.getByRole('option', { name: /semanal/i }).click();
  const group = page.getByRole('switch', { name: 'Recibir los avisos solo en el resumen' });
  await expect(group).toBeEnabled();
  await group.click();
  await expect(group).toBeChecked();
  const preview = page.getByRole('region', { name: 'Así sería tu próximo resumen' });
  await expect(preview.getByRole('heading', { name: 'Tiendas que sigues' })).toBeVisible();
  await expect(preview.getByRole('link', { name: '1 producto nuevo' })).toBeVisible();
  await page.screenshot({ path: 'test-results/digest-preview.png', fullPage: true });
});
