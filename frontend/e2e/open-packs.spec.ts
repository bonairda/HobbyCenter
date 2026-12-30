import { devices, expect, test } from '@playwright/test';
import { fakeCamera, login, memberHeaders, registerVerified } from './support';

/** Abrir sobres leyendo sin parar, su historial (ADR-357) y verlo en otra pantalla a la vez (ADR-358). */
const CARD = ['R 0284', 'EEE • EN   © 2026 Wizards of the Coast'];

test('abrir sobres: lee sola, se ve en la otra pantalla y queda en el historial @mobile', async ({
  page,
  request,
  browser,
}) => {
  const account = await registerVerified(request);
  const other = await browser.newContext({ locale: 'es-ES' });
  const web = await other.newPage();
  await login(web, account);
  await web.goto('/h/tcg/scan/history/live?section=MAGIC');
  await expect(web.getByText('Las cartas saldrán aquí')).toBeVisible();

  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true);
  await login(page, account);
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('button', { name: 'Abrir sobres' }).click();
  // Lo que enfoca se ve en la otra pantalla antes de leer ninguna carta (ADR-359)
  await expect(web.locator('.camera')).toBeVisible({ timeout: 15_000 });
  await expect(page.getByRole('button', { name: /Se ve en otra pantalla/ })).toBeVisible();
  // Y enseguida, en vídeo: los dos dispositivos se conectan directamente (ADR-362)
  const film = web.locator('video.camera');
  await expect(film).toBeVisible({ timeout: 15_000 });
  await expect
    .poll(() => film.evaluate((v: HTMLVideoElement) => v.videoWidth > 0 && v.currentTime > 1), {
      timeout: 15_000,
    })
    .toBe(true);
  // Sin tocar nada más
  await expect(page.locator('.opening')).toContainText('1 carta', { timeout: 45_000 });
  await expect(page.locator('.opening')).toContainText('Sobre 1');
  await page.screenshot({ path: `test-results/packs-${test.info().project.name}.png` });

  await expect(web.locator('.last')).toContainText('Carta MAGIC E2E', { timeout: 10_000 });
  await expect(web.getByText('En directo')).toBeVisible();
  await web.screenshot({ path: `test-results/packs-live-${test.info().project.name}.png` });

  // Se quita desde el móvil, y las cartas siguen llegando
  await page.getByRole('button', { name: /Se ve en otra pantalla/ }).click();
  await expect(web.locator('.camera')).toHaveCount(0, { timeout: 10_000 });
  await expect(web.locator('.last')).toBeVisible();

  await page.getByRole('button', { name: 'Otro sobre' }).click();
  await expect(page.locator('.opening')).toContainText('Sobre 2');
  await expect(page.getByRole('button', { name: 'Otro sobre' })).toBeDisabled();
  await page.getByRole('button', { name: 'Terminar' }).click();
  await expect(page.getByRole('heading', { name: 'Sobres abiertos' })).toBeVisible();

  await page.getByRole('button', { name: 'Lo que costaron' }).click();
  await page.getByRole('dialog').getByRole('spinbutton').fill('4.5');
  await page.getByRole('dialog').getByRole('button').last().click();
  await expect(page.locator('dl')).toContainText('4,50');
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
  ).toBeLessThanOrEqual(0);
  await page.screenshot({ path: `test-results/packs-history-${test.info().project.name}.png` });

  await page.goto('/h/tcg/scan/history?section=MAGIC');
  await expect(page.getByRole('link', { name: /Sobres abiertos/ })).toContainText('1 carta');
  await other.close();
});

test('la misma carta dos veces en un sobre son dos copias (ADR-376)', async ({ page, request }) => {
  await fakeCamera(page, 'Carta MAGIC E2E', CARD, true);
  await login(page, await registerVerified(request));
  await page.goto('/h/tcg/scan?section=MAGIC');
  await page.getByRole('button', { name: 'Abrir sobres' }).click();
  const total = page.locator('.opening');
  await expect(total).toContainText('1 carta', { timeout: 45_000 });
  // Quieta delante, es la misma
  await page.waitForTimeout(2500);
  await expect(total).toContainText('1 carta');
  await page.evaluate(() => Object.assign(window, { noCard: true }));
  await page.waitForTimeout(1500);
  await page.evaluate(() => Object.assign(window, { noCard: false }));
  await expect(total).toContainText('2 cartas', { timeout: 30_000 });
});

test('con el ordenador delante, la carta se elige en él y no en el móvil (ADR-377)', async ({
  page,
  request,
  browser,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/tcg/scan?section=MAGIC');
  // Sin service worker: se quedaría con la respuesta de verdad
  const other = await browser.newContext({
    ...devices['Pixel 7'],
    locale: 'es-ES',
    serviceWorkers: 'block',
  });
  const phone = await other.newPage();
  // Las que se parecen, sin saber cuál es
  await phone.route('**/items/scan/text', async (route) => {
    const response = await route.fetch();
    const unsure = { exactItemId: null, seen: false, nameFound: false, sameArt: false };
    await route.fulfill({ response, json: { ...(await response.json()), ...unsure } });
  });
  await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
  await login(phone, account);
  await phone.goto('/h/tcg/scan?section=MAGIC');
  await expect(page.locator('video.camera')).toBeVisible({ timeout: 25_000 });
  await phone.getByRole('button', { name: 'Abrir sobres' }).click();
  const choice = page.locator('hc-card-choice');
  await expect(choice.getByRole('heading')).toHaveText('¿Cuál es la tuya?', { timeout: 45_000 });
  await expect(choice.getByRole('heading')).toBeInViewport();
  await expect(phone.getByText('Elígela en el ordenador')).toBeVisible();
  await expect(phone.getByRole('dialog')).toHaveCount(0);

  // También a pantalla completa, con su buscador
  await page.getByRole('button', { name: 'Pantalla completa' }).click();
  const full = page.locator('.full hc-card-choice');
  await expect(full).toBeVisible();
  await expect(page.locator('hc-card-choice section')).toHaveCount(1);
  await full.getByRole('button', { name: 'Buscar' }).click();
  await page.locator('.full').getByRole('button', { name: 'Cerrar', exact: true }).click();
  const reviewed = phone.waitForResponse((r) => r.url().endsWith('/me/scans/reviewed') && r.ok());
  await full.locator('hc-card-options .card').first().click();
  await expect(full.locator('section')).toHaveCount(0);
  await expect(page.locator('.full hc-scan-board')).toContainText('Cartas');
  // El móvil se entera
  await reviewed;
  await expect(phone.getByText('Elígela en el ordenador')).toHaveCount(0);
  await expect(phone.getByRole('dialog')).toHaveCount(0);
  await page.evaluate(() => document.exitFullscreen());
  await page.goto('/h/tcg/scan/review?section=MAGIC');
  await expect(page.getByText('No queda ninguna carta por revisar')).toBeVisible();
  await other.close();
});

test('escaneando con otro dispositivo se ofrece verlo aquí', async ({ page, request, browser }) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/tcg?section=MAGIC');
  const other = await browser.newContext({ locale: 'es-ES' });
  const phone = await other.newPage();
  await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
  await login(phone, account);
  await phone.goto('/h/tcg/scan?section=MAGIC');
  await phone.getByRole('button', { name: 'Abrir sobres' }).click();
  await page.getByRole('button', { name: 'Verlo aquí' }).click({ timeout: 45_000 });
  await expect(page.locator('.last')).toContainText('Carta MAGIC E2E');
  await expect(phone.getByRole('button', { name: 'Verlo aquí' })).toHaveCount(0);
  await other.close();
});

test('el QR ofrece abrir la app en Android y en lo demás sigue en la web (ADR-360)', async ({
  browser,
  page,
}) => {
  const to = '/open?to=' + encodeURIComponent('/h/tcg/scan?section=MAGIC');
  const context = await browser.newContext({
    locale: 'es-ES',
    userAgent: 'Mozilla/5.0 (Linux; Android 16; Pixel 8 Pro) Chrome/140.0 Mobile Safari/537.36',
  });
  const phone = await context.newPage();
  await phone.goto(to);
  await expect(phone.getByRole('link', { name: 'Abrir la app' })).toHaveAttribute(
    'href',
    /^intent:\/\/[^/]+\/h\/tcg\/scan\?section=MAGIC#Intent;scheme=https;package=app\.hobbycenter;S\.browser_fallback_url=/,
  );
  await phone.getByRole('button', { name: 'Seguir en el navegador' }).click();
  await expect(phone).toHaveURL(/\/login/);
  await context.close();
  await page.goto(to);
  await expect(page).toHaveURL(/\/login/);
  // Nunca a otra web
  await page.goto('/open?to=' + encodeURIComponent('//example.com'));
  await expect(page).toHaveURL(/localhost/);
});

test('con dudas, las posibles salen con sus datos, y al lado la cámara del móvil @mobile', async ({
  page,
  request,
  browser,
}) => {
  const account = await registerVerified(request);
  const headers = await memberHeaders(request, account);
  const found = await (
    await request.get('/api/v1/items?hobby=tcg&q=Carta%20MAGIC%20E2E&size=6', { headers })
  ).json();
  const ids = found.content.map((i: { id: string }) => i.id);
  expect(ids.length).toBeGreaterThan(0);
  const saved = await request.post('/api/v1/me/scans', {
    headers,
    data: { id: crypto.randomUUID(), alternatives: ids, sure: false, read: 'Carta MAGIC · 284' },
  });
  expect(saved.ok()).toBeTruthy();

  await login(page, account);
  await page.goto('/h/tcg/scan/review?section=MAGIC');
  const options = page.locator('hc-card-options li');
  await expect(options).toHaveCount(ids.length);
  await expect(options.first()).toContainText(found.content[0].title);
  await expect(page.getByText('Leído en la tuya: Carta MAGIC · 284')).toBeVisible();
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
  ).toBeLessThanOrEqual(0);

  if (test.info().project.name === 'desktop') {
    const other = await browser.newContext({ locale: 'es-ES' });
    const phone = await other.newPage();
    await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
    await login(phone, account);
    await phone.goto('/h/tcg/scan?section=MAGIC');
    await phone.getByRole('button', { name: 'Abrir sobres' }).click();
    await expect(page.locator('hc-phone-camera .camera')).toBeVisible({ timeout: 15_000 });
    // La que lee el móvil sale sin recargar
    await expect(
      page.locator('main li:not(.choosing) > .info > a', { hasText: 'Carta MAGIC E2E' }),
    ).toBeVisible({ timeout: 45_000 });
    await page.waitForTimeout(1500);
    await page.screenshot({ path: 'test-results/review-desktop.png' });
    await page.goto('/h/tcg/scan?section=MAGIC');
    await expect(page.locator('hc-phone-camera .camera')).toBeVisible({ timeout: 15_000 });
    await page.waitForTimeout(1500);
    await page.screenshot({ path: 'test-results/scan-desktop.png' });
    await other.close();
    await page.goto('/h/tcg/scan/review?section=MAGIC');
  } else {
    await page.waitForTimeout(1500);
    await page.screenshot({ path: 'test-results/review-mobile.png' });
  }
  await options.first().locator('.card').click();
  await expect(options).toHaveCount(0);
});

test('si no se pueden conectar directamente, el vídeo pasa por el servidor (ADR-366)', async ({
  page,
  request,
  browser,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/tcg/scan?section=MAGIC');
  const other = await browser.newContext({ locale: 'es-ES' });
  const phone = await other.newPage();
  await phone.addInitScript(() => Reflect.deleteProperty(window, 'RTCPeerConnection'));
  await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
  await login(phone, account);
  await phone.goto('/h/tcg/scan?section=MAGIC');
  await phone.getByRole('button', { name: 'Abrir sobres' }).click();
  const film = page.locator('video.camera');
  await expect
    .poll(() => film.evaluate((v: HTMLVideoElement) => v.videoWidth && v.currentTime > 3), {
      timeout: 30_000,
    })
    .toBeTruthy();
  await expect(page.locator('.film')).toHaveAttribute('title', /fps · \S+ · \d+ kb\/s · server/);
  await page.screenshot({ path: 'test-results/phone-film.png' });
  // Al cerrar la cámara se dice, y al volver a abrirla sigue
  await phone.getByRole('button', { name: 'Terminar' }).click();
  await phone.goto('/h/tcg?section=MAGIC');
  await expect(page.getByText('Cámara no conectada')).toBeVisible({ timeout: 8_000 });
  await phone.goto('/h/tcg/scan?section=MAGIC');
  await phone.getByRole('button', { name: 'Abrir sobres' }).click();
  await expect(film).toBeVisible({ timeout: 15_000 });
  await other.close();
});

for (const way of ['directa', 'por el servidor'])
  test(
    'la cámara se ve en el ordenador como uno quiera, ' + way + ' (ADR-371)',
    async ({ page, request, browser }) => {
      const account = await registerVerified(request);
      await page.setViewportSize({ width: 1280, height: 1000 });
      await login(page, account);
      await page.goto('/h/tcg/scan?section=MAGIC');
      const other = await browser.newContext({ locale: 'es-ES' });
      const phone = await other.newPage();
      if (way !== 'directa')
        await phone.addInitScript(() => Reflect.deleteProperty(window, 'RTCPeerConnection'));
      await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
      await login(phone, account);
      await phone.goto('/h/tcg/scan?section=MAGIC');
      await phone.getByRole('button', { name: 'Abrir sobres' }).click();
      const film = page.locator('.film');
      const video = page.locator('video.camera');
      await expect(video).toBeVisible({ timeout: 20_000 });
      const tools = page.getByRole('toolbar', { name: 'Cómo se ve la cámara' });
      // Se comprime fuera de la página: buscar la carta no lo frena (ADR-372)
      if (way !== 'directa')
        await expect
          .poll(() => phone.workers().some((w) => /\/worker-\w+\.js/.test(w.url())))
          .toBe(true);
      // Esta cámara da 10 imágenes por segundo, como una de verdad casi a oscuras
      await expect(page.getByText('Poca luz.')).toBeVisible({ timeout: 15_000 });
      await expect(film).toHaveAttribute('title', /camera \d+ fps/);
      const press = (name: string) => tools.getByRole('button', { name, exact: true }).click();
      const size = async () => (await film.boundingBox())!;
      const before = await size();
      expect(before.height).toBeGreaterThan(before.width);

      // Llena su sitio, y se puede dejar más pequeña (ADR-383)
      await expect(tools.getByRole('button', { name: 'Más grande' })).toBeDisabled();
      await press('Más pequeña');
      await expect.poll(async () => (await size()).width).toBeLessThan(before.width * 0.9);
      const smaller = await size();
      // De lado, y con el contorno dentro
      await press('Girar');
      await expect.poll(async () => (await size()).width > (await size()).height).toBe(true);
      await press('Invertir');
      await expect(tools.getByRole('button', { name: 'Invertir' })).toHaveAttribute(
        'aria-pressed',
        'true',
      );
      await page.screenshot({ path: `test-results/look-cam-turned-${way.length}.png` });

      // La resolución la pone el móvil que emite
      const short = () =>
        video.evaluate((v: HTMLVideoElement) => Math.min(v.videoWidth, v.videoHeight));
      for (const [name, lines] of [
        ['Ahorro (360p)', 360],
        ['Alta (720p)', 720],
      ] as const) {
        await press('Resolución');
        await page.getByRole('menuitemradio', { name }).click();
        await expect
          .poll(async () => Math.abs((await short()) - lines), { timeout: 20_000 })
          .toBeLessThanOrEqual(16);
      }

      // A pantalla completa, los menús siguen a mano
      await press('Pantalla completa');
      await expect.poll(() => page.evaluate(() => !!document.fullscreenElement)).toBe(true);
      // Debajo salen las cartas (ADR-374)
      const strip = page.locator('.full hc-live-cards');
      await expect(strip.getByRole('listitem')).toContainText('Carta MAGIC E2E', {
        timeout: 45_000,
      });
      await expect(page.locator('.full .last')).toContainText('Carta MAGIC E2E');
      const [wide, whole] = await page.evaluate(() => [innerWidth, innerHeight]);
      // A lo ancho llega de borde a borde, y lo demás va encima (ADR-383)
      await expect
        .poll(async () => {
          const { width, height } = await size();
          return width >= wide - 1 || height >= whole - 1;
        })
        .toBe(true);
      const below = (await strip.boundingBox())!;
      expect(below.y + below.height).toBeLessThanOrEqual(whole + 1);
      await page.screenshot({ path: `test-results/look-cam-wide-${way.length}.png` });
      // De pie, encima de las cartas. Los controles, en el centro y sin moverse
      const place = (await tools.boundingBox())!;
      expect(Math.abs(place.x + place.width / 2 - wide / 2)).toBeLessThan(1);
      for (let i = 0; i < 3; i++) await press('Girar');
      await expect.poll(async () => (await size()).height).toBeGreaterThan(whole * 0.6);
      const seen = await size();
      expect(seen.height).toBeGreaterThan(seen.width);
      expect(seen.y + seen.height).toBeLessThanOrEqual(place.y);
      expect(await tools.boundingBox()).toEqual(place);
      await press('Acercar');
      const option = page.getByRole('menuitemradio', { name: '2×' });
      await option.click();
      await expect(option).toBeHidden();
      await press('Acercar');
      await expect(option).toHaveAttribute('aria-checked', 'true');
      await page.waitForTimeout(300);
      await page.screenshot({ path: `test-results/look-cam-full-${way.length}.png` });
      await page.keyboard.press('Escape');
      await page.evaluate(() => document.exitFullscreen().catch(() => undefined));
      await expect.poll(() => page.evaluate(() => !!document.fullscreenElement)).toBe(false);

      // En una ventana baja cabe entera, con sus controles
      await expect.poll(async () => (await size()).height).toBeCloseTo(smaller.height, 0);
      await page.setViewportSize({ width: 1280, height: 720 });
      await page.evaluate(() => scrollTo(0, 0));
      await expect(film).toBeInViewport({ ratio: 1 });
      await expect(tools).toBeInViewport({ ratio: 1 });
      await page.screenshot({ path: `test-results/look-cam-big-${way.length}.png` });

      // Se acuerda para la próxima vez
      const now = await size();
      await page.reload();
      await expect(video).toBeVisible({ timeout: 20_000 });
      await expect.poll(async () => Math.abs((await size()).width - now.width)).toBeLessThan(3);
      await other.close();
    },
  );

test('con una app antigua que Android no deja conectar, se ve igual y se dice cómo arreglarlo (ADR-368)', async ({
  page,
  request,
  browser,
}) => {
  test.setTimeout(120_000);
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/tcg/scan?section=MAGIC');
  const other = await browser.newContext({ locale: 'es-ES' });
  const phone = await other.newPage();
  await phone.addInitScript(() => {
    // Como en Android 17 sin el permiso: ninguno de los dos llega al otro
    const strip = (sdp = '') =>
      (window as { open17?: boolean }).open17 ? sdp : sdp.replace(/^a=candidate.*\r?\n/gm, '');
    const Real = RTCPeerConnection;
    window.RTCPeerConnection = class extends Real {
      override setRemoteDescription(d: RTCSessionDescriptionInit) {
        return super.setRemoteDescription({ type: d.type, sdp: strip(d.sdp) });
      }
      override get localDescription() {
        const d = super.localDescription;
        return d && ({ type: d.type, sdp: strip(d.sdp) } as RTCSessionDescription);
      }
    };
    const states = { camera: 'granted', location: 'granted', notifications: 'granted' };
    Object.assign(window, {
      androidBridge: {},
      Capacitor: {
        isNativePlatform: () => location.pathname.endsWith('/scan'),
        PluginHeaders: [{ name: 'AppTools', methods: [{ name: 'permissions', rtype: 'promise' }] }],
        nativePromise: async () => states,
      },
    });
  });
  const reports: string[] = [];
  phone.on('request', (r) => {
    if (r.url().includes('/scan-camera/report')) reports.push(r.postDataJSON().text);
  });
  await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
  await login(phone, account);
  await phone.goto('/h/tcg/scan?section=MAGIC');
  await phone.getByRole('button', { name: 'Abrir sobres' }).click();
  await expect(page.locator('video.camera')).toBeVisible({ timeout: 20_000 });
  await expect(page.getByText('instala la última versión de la app')).toBeVisible({
    timeout: 10_000,
  });
  await expect
    .poll(() => reports.join('\n'), { timeout: 25_000 })
    .toMatch(/not direct.*network old/);
  await page.screenshot({ path: 'test-results/phone-old-app.png' });
  // Ya lo deja: se pasa a la directa sin recargar nada
  await phone.evaluate(() => Object.assign(window, { open17: true }));
  await expect(page.locator('.film')).toHaveAttribute('title', /^\d+ fps · (?!.*server)/, {
    timeout: 40_000,
  });
  await expect(page.getByText('instala la última versión de la app')).toHaveCount(0);
  await other.close();
});

test('sin conexión directa ni manera de comprimir vídeo, se ve imagen a imagen (ADR-359)', async ({
  page,
  request,
  browser,
}) => {
  const account = await registerVerified(request);
  await login(page, account);
  await page.goto('/h/tcg/scan?section=MAGIC');
  const other = await browser.newContext({ locale: 'es-ES' });
  const phone = await other.newPage();
  await phone.addInitScript(() => {
    Reflect.deleteProperty(window, 'RTCPeerConnection');
    Reflect.deleteProperty(window, 'VideoEncoder');
    Reflect.deleteProperty(window, 'MediaStreamTrackProcessor');
  });
  await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
  await login(phone, account);
  await phone.goto('/h/tcg/scan?section=MAGIC');
  await phone.getByRole('button', { name: 'Abrir sobres' }).click();
  const image = page.locator('img.camera');
  await expect(image).toBeVisible({ timeout: 15_000 });
  const first = await image.getAttribute('src');
  await expect(image).not.toHaveAttribute('src', first!);
  // Al cerrar la cámara desaparece
  await phone.getByRole('button', { name: 'Terminar' }).click();
  await phone.goto('/h/tcg?section=MAGIC');
  await expect(image).toHaveCount(0, { timeout: 10_000 });
  await other.close();
});

test('con el ordenador en Escanear, la cámara del móvil se abre sola y sin QR (ADR-364)', async ({
  page,
  request,
  browser,
}) => {
  const account = await registerVerified(request);
  const other = await browser.newContext({ ...devices['Pixel 7'], locale: 'es-ES' });
  const phone = await other.newPage();
  await fakeCamera(phone, 'Carta MAGIC E2E', CARD, true);
  await login(phone, account);
  await login(page, account);
  await page.goto('/h/tcg/scan?section=MAGIC');
  // La primera vez se pregunta
  await phone.getByRole('button', { name: 'Usar este móvil' }).click({ timeout: 15_000 });
  await expect(phone).toHaveURL(/\/h\/tcg\/scan\?section=MAGIC/);
  const film = page.locator('video.camera');
  await expect
    .poll(() => film.evaluate((v: HTMLVideoElement) => v.currentTime > 1), { timeout: 25_000 })
    .toBe(true);
  // Con la misma forma que en el móvil, y el contorno encima
  await expect(page.locator('hc-camera-view polygon')).toBeAttached({ timeout: 15_000 });
  await expect(page.getByText('Las cartas saldrán aquí')).toBeVisible();
  await page.screenshot({ path: 'test-results/phone-linked.png' });
  // Al salir en el móvil no vuelve a abrirse sola…
  await phone.goto('/');
  await expect(film).toHaveCount(0, { timeout: 15_000 });
  await expect(page.getByText('Cámara no conectada')).toBeVisible();
  await page.screenshot({ path: 'test-results/phone-lost.png' });
  await phone.waitForTimeout(3000);
  expect(new URL(phone.url()).pathname).toBe('/');
  // …hasta volver a entrar en el ordenador, ya sin preguntar
  await page.reload();
  await expect(phone).toHaveURL(/\/h\/tcg\/scan/, { timeout: 15_000 });
  await expect(film).toBeVisible({ timeout: 20_000 });
  // Sin despedirse (se cierra la app, se va la red), también se nota
  await other.close();
  await expect(page.getByText('Cámara no conectada')).toBeVisible({ timeout: 12_000 });
});
