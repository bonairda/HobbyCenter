import { request as apiRequest } from '@playwright/test';
import { mailLink, PASSWORD } from './support';

/**
 * Preparación común de los E2E: un item publicado propio para las pruebas de tiendas, en vez de
 * depender de lo que haya en el catálogo (en el CI la base de datos está vacía).
 *
 * Lo crea una cuenta de administración de pruebas (E2E_ADMIN_EMAIL, por defecto
 * e2e-admin@hobbycenter.test), que el backend tiene que promover: arrancarlo con ese email en
 * BOOTSTRAP_ADMIN_EMAILS. Deja el item en E2E_ITEM_ID y E2E_ITEM_TITLE para las pruebas, y una
 * expansión suya (E2E_EXPANSION_TITLE) para las series, y un anime (E2E_ANIME_ID) para los episodios.
 */
export default async function globalSetup(): Promise<void> {
  // Si las pruebas pasan de medianoche, «hoy» sigue siendo este día (releases-year.spec.ts)
  const releasedAt = new Date(process.env['E2E_RELEASED_AT'] ?? Date.now());
  process.env['E2E_RELEASED_AT'] = releasedAt.toISOString();
  const baseURL = process.env['E2E_BASE_URL'] ?? 'http://localhost:4200';
  const email = process.env['E2E_ADMIN_EMAIL'] ?? 'e2e-admin@hobbycenter.test';
  const api = await apiRequest.newContext({ baseURL });
  try {
    let login = await api.post('/api/v1/auth/login', {
      data: { identifier: email, password: PASSWORD },
    });
    if (!login.ok()) {
      const registered = await api.post('/api/v1/auth/register', {
        data: {
          email,
          username: 'e2eadmin' + Date.now().toString(36),
          password: PASSWORD,
          acceptTerms: true,
          language: 'es',
        },
      });
      if (!registered.ok())
        throw new Error(
          `No se pudo crear ${email}: ${registered.status()} ${await registered.text()}`,
        );
      const token = new URL(await mailLink(api, email, '/verify-email')).searchParams.get('token');
      await api.post('/api/v1/auth/verify-email', { data: { token } });
      login = await api.post('/api/v1/auth/login', {
        data: { identifier: email, password: PASSWORD },
      });
    }
    const accessToken = (await login.json()).accessToken as string;
    const title = 'Juego E2E ' + Date.now().toString(36);
    const created = await api.post('/api/v1/admin/items', {
      headers: { Authorization: 'Bearer ' + accessToken },
      data: { hobby: 'gaming', type: 'GAME', title },
    });
    if (!created.ok()) {
      throw new Error(
        `No se pudo publicar el item de pruebas (${created.status()}). ¿Arrancó el backend con ` +
          `BOOTSTRAP_ADMIN_EMAILS=${email}? ${await created.text()}`,
      );
    }
    const itemId = (await created.json()).id as string;
    process.env['E2E_ITEM_ID'] = itemId;
    process.env['E2E_ITEM_TITLE'] = title;

    // Una expansión del item: el juego base y ella forman un set (series, ADR-101)
    const auth = { Authorization: 'Bearer ' + accessToken };
    const expansionTitle = 'Expansión E2E ' + Date.now().toString(36);
    const expansion = await api.post('/api/v1/admin/items', {
      headers: auth,
      // Sale hoy: aparece en el calendario de lanzamientos (ADR-103)
      data: {
        hobby: 'gaming',
        type: 'GAME',
        title: expansionTitle,
        // Fecha local, como la del calendario (con toISOString, de 0 a 1-2 h era aún «ayer» en UTC)
        releaseDate: releasedAt.toLocaleDateString('sv-SE'),
      },
    });
    const expansionId = (await expansion.json()).id as string;
    const related = await api.post(`/api/v1/admin/items/${expansionId}/relations`, {
      headers: auth,
      data: { targetId: itemId, type: 'EXPANSION_OF' },
    });
    if (!related.ok()) throw new Error(`No se pudo crear la expansión: ${await related.text()}`);
    process.env['E2E_EXPANSION_TITLE'] = expansionTitle;

    // Un juego que sale en dos meses, para la campanita (ADR-301)
    const soon = new Date(releasedAt);
    soon.setDate(soon.getDate() + 60);
    const upcoming = await api.post('/api/v1/admin/items', {
      headers: auth,
      data: {
        hobby: 'gaming',
        type: 'GAME',
        title: 'Próximo E2E ' + Date.now().toString(36),
        releaseDate: soon.toLocaleDateString('sv-SE'),
      },
    });
    if (!upcoming.ok()) throw new Error(`No se pudo crear el próximo: ${await upcoming.text()}`);
    process.env['E2E_UPCOMING_ID'] = (await upcoming.json()).id as string;

    // Un anime de tres episodios, para apuntar por dónde se va y votarlos (ADR-121)
    const anime = await api.post('/api/v1/admin/items', {
      headers: auth,
      data: {
        hobby: 'anime-manga',
        type: 'ANIME',
        title: 'Anime E2E ' + Date.now().toString(36),
        attributes: { episodes: 3 },
      },
    });
    if (!anime.ok()) throw new Error(`No se pudo crear el anime: ${await anime.text()}`);
    process.env['E2E_ANIME_ID'] = (await anime.json()).id as string;

    // Una carta de dos juegos: las cartas se dividen por juego (ADR-124)
    for (const game of ['MAGIC', 'POKEMON']) {
      const card = await api.post('/api/v1/admin/items', {
        headers: auth,
        data: {
          hobby: 'tcg',
          type: 'CARD',
          title: `Carta ${game} E2E`,
          // Con su colección y número: se reconoce al escanearla (ADR-127)
          attributes: { game, set: 'Edición E2E', setCode: 'EEE', collectorNumber: '284' },
        },
      });
      if (!card.ok()) throw new Error(`No se pudo crear la carta: ${await card.text()}`);
    }

    // Y una caja sin abrir de uno de ellos (ADR-332)
    const box = await api.post('/api/v1/admin/items', {
      headers: auth,
      data: {
        hobby: 'tcg',
        type: 'SEALED',
        title: 'E2E Booster Box',
        attributes: {
          game: 'POKEMON',
          kind: 'BOOSTER_BOX',
          set: 'Edición E2E',
          marketPrice: { amount: 14990, currency: 'EUR' },
        },
      },
    });
    if (!box.ok()) throw new Error(`No se pudo crear la caja: ${await box.text()}`);
  } finally {
    await api.dispose();
  }
}
