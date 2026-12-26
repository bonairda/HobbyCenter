// Campo de pruebas (ADR-325): 20 personas usan toda la app a la vez contra el entorno LOCAL y se comprueba
// lo que ve cada una. Con backend, infra y web en marcha:
//
//   npm run campo           las 20 personas, por la API (un minuto)
//   npm run campo -- --web  y después abre sus pantallas en el navegador y las recorre
//
// Deja las cuentas y todo lo que hicieron, para entrar con ellas y mirarlo. Se retira con
// infra/scripts/clean-e2e-data.sh. Nunca contra un servidor con datos reales: solo localhost:8080.
import { mkdirSync, writeFileSync } from 'node:fs';

const API = process.env.CAMPO_API ?? 'http://localhost:8080';
const WEB = process.env.CAMPO_WEB ?? 'http://localhost:4200';
const MAIL = process.env.E2E_MAILPIT_URL ?? 'http://localhost:8025';
const PASSWORD = 'E2e-Password-2026!';
const ADMIN = process.env.E2E_ADMIN_EMAIL ?? 'e2e-admin@hobbycenter.test';
if (!/^http:\/\/(localhost|127\.0\.0\.1):8080$/.test(API)) {
  console.error('El campo de pruebas solo se lanza contra el backend local (localhost:8080).');
  process.exit(2);
}

const TAG = Date.now().toString(36).slice(-5);
const NAMES =
  'marta luis sara diego nora pablo irene hugo vera oscar clara ivan lucia mario elena raul alba bruno julia tomas';
const people = {};
const results = [];
let requests = 0;
const times = [];

// --- Herramientas --------------------------------------------------------------------------------

class HttpError extends Error {
  constructor(status, body, what) {
    super(`${what} → ${status} ${JSON.stringify(body).slice(0, 220)}`);
    this.status = status;
    this.code = String(body?.type ?? '')
      .split('/')
      .pop();
  }
}

async function call(who, method, path, body) {
  requests++;
  const start = performance.now();
  const res = await fetch(API + '/api/v1' + path, {
    method,
    headers: {
      ...(who?.token ? { Authorization: 'Bearer ' + who.token } : {}),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      'Accept-Language': 'es',
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  times.push({
    ms: performance.now() - start,
    what: method + ' ' + path.replace(/[0-9a-f-]{36}/g, ':id'),
  });
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  if (!res.ok) throw new HttpError(res.status, data, `${who?.name ?? 'nadie'}: ${method} ${path}`);
  return data;
}
const get = (who, path) => call(who, 'GET', path);
const post = (who, path, body) => call(who, 'POST', path, body);
const put = (who, path, body) => call(who, 'PUT', path, body);
const patch = (who, path, body) => call(who, 'PATCH', path, body);
const del = (who, path) => call(who, 'DELETE', path);

function ok(condition, message) {
  if (!condition) throw new Error(message);
}
function same(actual, expected, what) {
  ok(actual === expected, `${what}: se esperaba ${expected} y es ${actual}`);
}
/** Tiene que rechazarse, y con un error de quien pide (4xx), nunca con un fallo del servidor. */
async function refused(promise, what, statuses = [400, 403, 404, 409, 422]) {
  try {
    await promise;
  } catch (e) {
    ok(statuses.includes(e.status), `${what}: se esperaba un rechazo y ha dado ${e.message}`);
    return e;
  }
  throw new Error(`${what}: se ha permitido`);
}
/** Lo que llega por eventos tarda un poco. */
async function until(read, check, what, ms = 15000) {
  const end = Date.now() + ms;
  let last;
  do {
    last = await read();
    if (check(last)) return last;
    await new Promise((r) => setTimeout(r, 250));
  } while (Date.now() < end);
  throw new Error(`${what}: no ha llegado`);
}
const noticeOf = (who, type) =>
  until(
    () => get(who, '/me/notifications?size=50'),
    (p) => p.content.some((n) => n.type === type),
    `aviso ${type} a ${who.name}`,
  );

async function step(area, name, run) {
  const start = performance.now();
  try {
    const value = await run();
    results.push({ area, name, ok: true, ms: performance.now() - start });
    return value;
  } catch (e) {
    results.push({ area, name, ok: false, error: e.message });
    return undefined;
  }
}
const all = (list, run) => Promise.all(list.map(run));
const day = (offset) => new Date(Date.now() + offset * 86400_000).toISOString();
const date = (offset) => day(offset).slice(0, 10);

// --- Cuentas --------------------------------------------------------------------------------------

async function signIn(who) {
  const session = await call(null, 'POST', '/auth/login', {
    identifier: who.email,
    password: PASSWORD,
  });
  who.token = session.accessToken;
}

async function register(name) {
  const who = {
    name,
    username: `${name}_${TAG}`,
    email: `${name}.${TAG}@example.com`,
  };
  await call(null, 'POST', '/auth/register', {
    email: who.email,
    username: who.username,
    password: PASSWORD,
    language: 'es',
    acceptTerms: true,
  });
  let token;
  for (let n = 0; n < 60 && !token; n++) {
    const found = await (await fetch(`${MAIL}/api/v1/search?query=to:${who.email}`)).json();
    if (found.messages?.length) {
      const mail = await (await fetch(`${MAIL}/api/v1/message/${found.messages[0].ID}`)).json();
      token = /verify-email\?token=([^\s&]+)/.exec(mail.Text)?.[1];
    }
    if (!token) await new Promise((r) => setTimeout(r, 300));
  }
  ok(token, `${name} no ha recibido el correo de verificación`);
  await call(null, 'POST', '/auth/verify-email', { token });
  await signIn(who);
  who.id = (await get(who, '/me')).id;
  people[name] = who;
}

const admin = { name: 'administración', email: ADMIN };
await signIn(admin).catch(() => {
  console.error('Sin cuenta de administración de pruebas: arranca el backend como dice CLAUDE.md.');
  process.exit(2);
});
await step('Cuentas', 'se registran y verifican 20 personas a la vez', () =>
  all(NAMES.split(' '), register),
);
if (Object.keys(people).length < 20) {
  console.error(results);
  process.exit(1);
}
const { marta, luis, sara, diego, nora, pablo, irene, hugo, vera, oscar } = people;
const { clara, ivan, lucia, mario, elena, raul, alba, bruno, julia, tomas } = people;
const everyone = NAMES.split(' ').map((n) => people[n]);

await step('Cuentas', 'Marta pasa a ser moderadora', async () => {
  await patch(admin, '/admin/users/' + marta.id, { roles: ['USER', 'MODERATOR'] });
  await signIn(marta);
  await get(marta, '/admin/reports');
  await refused(
    get(marta, '/admin/system-settings'),
    'una moderadora en los ajustes del sistema',
    [403],
  );
  await refused(get(diego, '/admin/reports'), 'una persona normal en los reportes', [403]);
});
await step('Cuentas', 'cada persona completa su perfil y sigue sus hobbies', () =>
  all(everyone, async (p, i) => {
    await patch(p, '/me/profile', {
      displayName: p.name[0].toUpperCase() + p.name.slice(1),
      bio: 'Del campo de pruebas',
      location: ['Madrid', 'Sevilla', 'Bilbao', 'Valencia'][i % 4],
      visibility: 'PUBLIC',
    });
    for (const hobby of ['tcg', ['gaming', 'books', 'anime-manga'][i % 3]]) {
      await put(p, '/me/hobbies/' + hobby);
    }
  }),
);

// Cosas del catálogo que ya han salido
const catalog = {};
for (const hobby of ['tcg', 'gaming', 'books', 'anime-manga']) {
  const page = await get(admin, `/items?hobby=${hobby}&releasedTo=${date(-30)}&size=40`);
  catalog[hobby] = page.content;
}
while (catalog.tcg.length < 24 || catalog.gaming.length < 24) {
  for (const [hobby, type] of [
    ['tcg', 'CARD'],
    ['gaming', 'GAME'],
  ]) {
    const title = `Pieza ${catalog[hobby].length} ${TAG}`;
    catalog[hobby].push(await post(admin, '/admin/items', { hobby, type, title }));
  }
}
const card = (n) => catalog.tcg[n % catalog.tcg.length];
const game = (n) => catalog.gaming[n % catalog.gaming.length];

// --- Colecciones, listas y vida diaria -------------------------------------------------------------

await step('Colección', 'todas las personas llenan su colección a la vez', () =>
  all(everyone, async (p, i) => {
    for (let n = 0; n < 6; n++) {
      await patch(p, '/me/items/' + card(i + n).id, {
        inCollection: true,
        quantity: 2,
        ...(n < 2 ? { purchasePriceCents: 500 + n * 100, currency: 'EUR' } : {}),
      });
    }
    await patch(p, '/me/items/' + card(i + 10).id, { inWishlist: true });
    const mine = await get(p, '/me/items?inCollection=true&hobby=tcg&size=50');
    same(mine.totalElements, 6, `colección de ${p.name}`);
  }),
);
await step(
  'Colección',
  'dos cambios a la vez de lo mismo no se pierden ni se duplican',
  async () => {
    const id = card(3).id;
    const tries = await Promise.allSettled(
      [1, 2, 3, 4, 5].map((n) =>
        patch(alba, '/me/items/' + id, { inCollection: true, quantity: n }),
      ),
    );
    // La que llega tarde se rechaza (409) en vez de pisar a la otra
    for (const t of tries)
      ok(t.status === 'fulfilled' || t.reason.status === 409, t.reason?.message);
    const mine = await get(alba, '/me/items?inCollection=true&hobby=tcg&size=50');
    same(mine.content.filter((x) => x.item.id === id).length, 1, 'veces que sale el item');
  },
);
await step('Colección', 'una lista compartida la editan dos y una ajena no', async () => {
  const list = await post(irene, '/me/lists', {
    name: 'Cambios ' + TAG,
    visibility: 'PRIVATE',
    hobby: 'tcg',
  });
  await put(irene, `/me/lists/${list.id}/items/${card(1).id}`, {});
  await put(irene, `/me/lists/${list.id}/people/${hugo.username}`, { canEdit: true });
  await put(hugo, `/me/lists/${list.id}/items/${card(2).id}`, {});
  await refused(
    put(vera, `/me/lists/${list.id}/items/${card(3).id}`, {}),
    'editar una lista ajena',
  );
  await refused(get(vera, '/lists/' + list.id), 'ver una lista privada');
  const read = (await get(irene, '/me/lists')).find((l) => l.id === list.id);
  same(read.itemCount, 2, 'items de la lista');
  await noticeOf(hugo, 'LIST_SHARED');
});
await step('Colección', 'reseñas: una por persona, votos y media', async () => {
  const id = game(0).id;
  await all([diego, nora, pablo, irene], (p, i) =>
    put(p, `/items/${id}/reviews/me`, {
      rating: 6 + i,
      title: 'Mi opinión',
      body: 'Muy entretenido, lo recomiendo.',
    }),
  );
  await put(diego, `/items/${id}/reviews/me`, {
    rating: 8,
    title: 'Cambio la nota',
    body: 'Mejora con las horas.',
  });
  const page = await get(vera, `/items/${id}/reviews`);
  const list = page.content ?? page.reviews?.content ?? page.reviews;
  const mine = list.filter((r) => r.author.username.endsWith('_' + TAG));
  same(mine.length, 4, 'reseñas');
  await put(vera, `/reviews/${mine[0].id}/vote`);
  await refused(
    put(people[mine[0].author.username.split('_')[0]], `/reviews/${mine[0].id}/vote`),
    'votarse',
  );
  await post(oscar, `/reviews/${mine[0].id}/replies`, { body: 'Totalmente de acuerdo.' });
});
await step('Colección', 'préstamo, reto, diario y nota de calendario', async () => {
  const loan = await post(clara, '/me/loans', {
    itemId: card(10).id,
    borrowerUsername: ivan.username,
    dueOn: date(7),
    remind: true,
  });
  ok(
    (await get(ivan, '/me/loans')).borrowed.some((l) => l.id === loan.id),
    'Iván no ve lo prestado',
  );
  await noticeOf(ivan, 'LOAN_RECEIVED');
  await post(clara, `/me/loans/${loan.id}/return`);
  await post(clara, '/me/goals', { hobby: 'gaming', metric: 'FINISHED', target: 3 });
  await patch(clara, '/me/items/' + game(1).id, { inCollection: true, trackingStatus: 'PLAYING' });
  await post(clara, '/me/journal', {
    itemId: game(1).id,
    kind: 'PLAY',
    day: date(0),
    durationMinutes: 60,
  });
  await post(clara, '/me/hobbies/gaming/calendar', {
    day: date(3),
    title: 'Partida con Iván',
    remindBefore: 1,
  });
});

// --- Relaciones y mensajes -------------------------------------------------------------------------

await step('Social', 'se siguen, se hacen amistades y se bloquea a alguien', async () => {
  await all(everyone, (p, i) => put(p, '/me/following/' + everyone[(i + 1) % 20].username));
  await post(diego, '/me/friends/requests', { username: nora.username });
  const request = (await get(nora, '/me/friends/requests')).incoming[0];
  await post(nora, `/me/friends/requests/${request.id}/accept`);
  ok((await get(diego, '/me/friends')).length === 1, 'Diego no tiene la amistad');
  await noticeOf(diego, 'FRIEND_ACCEPTED');
  await put(vera, '/me/blocks/' + raul.username);
  await refused(
    post(raul, '/conversations', { username: vera.username, body: 'Hola' }),
    'escribir a quien te bloquea',
  );
  await refused(put(raul, '/me/following/' + vera.username), 'seguir a quien te bloquea');
});
await step('Mensajes', 'diez parejas hablan a la vez y nadie lee lo de otra', async () => {
  const pairs = everyone.slice(0, 10).map((p, i) => [p, everyone[i + 10]]);
  const ids = await all(pairs, async ([a, b]) => {
    if (a === vera) await put(a, '/me/following/' + b.username);
    const { conversationId } = await post(a, '/conversations', {
      username: b.username,
      body: `Hola, soy ${a.name}`,
    });
    for (let n = 0; n < 4; n++) {
      await post(n % 2 ? a : b, `/conversations/${conversationId}/messages`, {
        body: n === 2 ? 'Mira esta' : 'Mensaje ' + n,
        ...(n === 2 ? { itemId: card(n).id } : {}),
      });
    }
    return conversationId;
  });
  await all(pairs, async ([, b], i) => {
    const talk = await get(b, '/conversations/' + ids[i]);
    const messages = talk.messages?.content ?? talk.messages;
    same(messages.length, 5, `mensajes de ${b.name}`);
    await refused(
      get(everyone[(i + 5) % 10], '/conversations/' + ids[i]),
      'leer una conversación ajena',
    );
  });
});
await step('Social', 'actividad: comentar, responder, reaccionar y ver el día', async () => {
  const page = await until(
    () => get(diego, `/users/${nora.username}/activity`),
    (x) => x.content.length > 0,
    'la actividad de Nora',
  );
  const activity = page.content[0];
  const comment = await post(diego, `/activities/${activity.id}/comments`, { body: '¡Qué buena!' });
  await post(nora, `/activities/${activity.id}/comments`, {
    body: 'Gracias',
    parentId: comment.id,
  });
  await put(pablo, `/activities/${activity.id}/reactions`, { reaction: 'LIKE' });
  await refused(del(oscar, '/activity-comments/' + comment.id), 'borrar un comentario ajeno');
  same((await get(oscar, '/activities/' + activity.id)).commentCount, 2, 'comentarios');
  await get(oscar, `/activities/${activity.id}/day`);
  await noticeOf(nora, 'ACTIVITY_COMMENT');
});

// --- Comunidades -------------------------------------------------------------------------------------

const club = await step('Comunidades', 'una pública y otra privada, con sus miembros', async () => {
  const open = await post(diego, '/communities', {
    name: 'Cartas de barrio ' + TAG,
    slug: 'cartas-' + TAG,
    description: 'Para quedar y cambiar cartas',
    hobby: 'gaming',
    visibility: 'PUBLIC',
  });
  const closed = await post(sara, '/communities', {
    name: 'Club de lectura ' + TAG,
    slug: 'lectura-' + TAG,
    hobby: 'books',
    visibility: 'PRIVATE',
  });
  await all(everyone.slice(4, 16), (p) => post(p, `/communities/${open.slug}/membership`));
  await all([lucia, mario, elena], (p) => post(p, `/communities/${closed.slug}/membership`));
  await noticeOf(sara, 'COMMUNITY_JOIN_REQUEST');
  await refused(
    post(lucia, `/forums/${closed.forums[0]?.id ?? open.id}/topics`, { title: 'x', body: 'y' }),
    'escribir sin estar aprobada',
  );
  await put(sara, `/communities/${closed.slug}/members/${lucia.username}`, { status: 'ACTIVE' });
  await noticeOf(lucia, 'COMMUNITY_JOIN_APPROVED');
  same((await get(diego, '/communities/' + open.slug)).memberCount, 13, 'miembros de la pública');
  return { open: await get(diego, '/communities/' + open.slug), closed };
});
if (club) {
  await step('Comunidades', 'foro con hilos, respuestas a la vez, votos y solución', async () => {
    const forum =
      club.open.forums[0] ??
      (await post(diego, `/communities/${club.open.slug}/forums`, { name: 'General' }));
    const topic = await post(nora, `/forums/${forum.id}/topics`, {
      title: '¿Quedamos el sábado?',
      body: '¿Quién se apunta?',
    });
    const writers = everyone.slice(4, 14);
    await all(writers, (p) =>
      post(p, `/topics/${topic.id}/posts`, { body: `Yo voy, @${nora.username}` }),
    );
    const page = await get(diego, '/topics/' + topic.id);
    const posts = page.posts.content ?? page.posts;
    ok(posts.length >= 10, `solo hay ${posts.length} mensajes`);
    const answer = posts.find((x) => x.author.username === pablo.username);
    await all([irene, hugo, oscar], (p) => put(p, `/posts/${answer.id}/vote`, { value: 1 }));
    await put(nora, `/topics/${topic.id}/solution`, { postId: answer.id });
    await refused(
      put(ivan, `/topics/${topic.id}/solution`, { postId: answer.id }),
      'marcar la solución de otra persona',
    );
    await noticeOf(nora, 'COMMUNITY_MENTION');
    club.topic = topic;
    club.posts = posts;
  });
  await step('Comunidades', 'moderar: cerrar un hilo y expulsar', async () => {
    const forum = (await get(diego, '/communities/' + club.open.slug)).forums[0];
    const topic = await post(tomas, `/forums/${forum.id}/topics`, { title: 'x', body: 'y' }).catch(
      () => null,
    );
    ok(!topic, 'Tomás ha escrito sin ser miembro');
    await patch(diego, '/topics/' + club.topic.id, { locked: true });
    await refused(
      post(hugo, `/topics/${club.topic.id}/posts`, { body: 'Tarde' }),
      'escribir en un hilo cerrado',
    );
    await put(diego, `/communities/${club.open.slug}/members/${raul.username}`, {
      status: 'BANNED',
    });
    await refused(
      post(raul, `/communities/${club.open.slug}/membership`),
      'volver a entrar tras la expulsión',
    );
    await refused(
      put(hugo, `/communities/${club.open.slug}/members/${ivan.username}`, { status: 'BANNED' }),
      'expulsar sin ser moderador',
    );
  });
}

// --- Mercado y disputas ------------------------------------------------------------------------------

const sell = (who, item, priceCents, more = {}) =>
  post(who, '/marketplace/listings', {
    itemId: item.id,
    type: 'SALE',
    priceCents,
    currency: 'EUR',
    condition: 'NEAR_MINT',
    ...more,
  });

await step(
  'Mercado',
  'venta completa: oferta, contraoferta, envío, recibido y valoraciones',
  async () => {
    const listing = await sell(diego, card(3), 1500);
    const offer = await post(pablo, `/marketplace/listings/${listing.id}/offers`, {
      amountCents: 1000,
      message: '¿Te vale?',
    });
    await noticeOf(diego, 'MARKETPLACE_OFFER');
    const counter = await post(diego, `/marketplace/offers/${offer.id}/counter`, {
      amountCents: 1300,
    });
    await refused(
      post(vera, `/marketplace/offers/${counter.id}/accept`),
      'aceptar una oferta ajena',
    );
    await post(pablo, `/marketplace/offers/${counter.id}/accept`);
    const deal = (await get(pablo, '/me/marketplace/transactions')).find(
      (x) => x.listingId === listing.id,
    );
    same(deal.amountCents, 1300, 'precio acordado');
    await refused(
      post(pablo, `/marketplace/transactions/${deal.id}/ship`),
      'enviar siendo quien compra',
    );
    await post(diego, `/marketplace/transactions/${deal.id}/messages`, { body: 'Sale mañana' });
    await refused(
      get(vera, `/marketplace/transactions/${deal.id}/messages`),
      'leer el chat de una venta ajena',
    );
    await post(diego, `/marketplace/transactions/${deal.id}/ship`);
    await post(pablo, `/marketplace/transactions/${deal.id}/complete`);
    await post(pablo, `/marketplace/transactions/${deal.id}/feedback`, {
      rating: 5,
      comment: 'Perfecto',
    });
    await post(diego, `/marketplace/transactions/${deal.id}/feedback`, { rating: 5 });
    await refused(
      post(pablo, `/marketplace/transactions/${deal.id}/feedback`, { rating: 1 }),
      'valorar dos veces',
    );
    await refused(
      post(pablo, `/marketplace/transactions/${deal.id}/dispute`),
      'disputar algo terminado',
    );
  },
);
await step('Mercado', 'dos personas aceptan y ofrecen a la vez: solo una compra', async () => {
  const listing = await sell(nora, card(4), 2000, { quantity: 1 });
  const buyers = [irene, hugo, oscar, clara];
  const offers = await all(buyers, (p) =>
    post(p, `/marketplace/listings/${listing.id}/offers`, { amountCents: 2000 }),
  );
  const done = await Promise.allSettled(
    offers.map((o) => post(nora, `/marketplace/offers/${o.id}/accept`)),
  );
  for (const d of done) ok(d.status === 'fulfilled' || d.reason.status < 500, d.reason?.message);
  same(done.filter((d) => d.status === 'fulfilled').length, 1, 'ofertas aceptadas');
});
const dispute = async (seller, buyer, n, reason) => {
  const listing = await sell(seller, card(n), 3000);
  const offer = await post(buyer, `/marketplace/listings/${listing.id}/offers`, {
    amountCents: 3000,
  });
  await post(seller, `/marketplace/offers/${offer.id}/accept`);
  const deal = (await get(buyer, '/me/marketplace/transactions')).find(
    (x) => x.listingId === listing.id,
  );
  await post(seller, `/marketplace/transactions/${deal.id}/ship`);
  await post(buyer, `/marketplace/transactions/${deal.id}/dispute`);
  await post(buyer, `/marketplace/transactions/${deal.id}/messages`, { body: reason });
  return deal;
};
await step(
  'Disputas',
  'Marta resuelve tres: a favor de quien compra, de quien vende y sin ella',
  async () => {
    const [a, b, c] = await Promise.all([
      dispute(irene, lucia, 6, 'No es la carta del anuncio'),
      dispute(hugo, mario, 7, 'Dice que no le ha llegado'),
      dispute(oscar, elena, 10, 'Venía doblada'),
    ]);
    const queue = await get(marta, '/admin/marketplace/disputes');
    for (const d of [a, b, c])
      ok(
        queue.some((x) => x.id === d.id),
        'falta una disputa en la cola',
      );
    await get(marta, `/admin/marketplace/disputes/${a.id}/messages`);
    await refused(
      post(lucia, `/admin/marketplace/disputes/${a.id}/resolve`, { outcome: 'CANCELLED' }),
      'resolver su propia disputa',
      [403],
    );
    await post(marta, `/admin/marketplace/disputes/${a.id}/resolve`, {
      outcome: 'CANCELLED',
      note: 'Hay fotos: no era esa',
    });
    await post(marta, `/admin/marketplace/disputes/${b.id}/resolve`, {
      outcome: 'COMPLETED',
      note: 'El seguimiento dice entregado',
    });
    await post(oscar, `/marketplace/transactions/${c.id}/cancel`);
    await refused(
      post(marta, `/admin/marketplace/disputes/${a.id}/resolve`, { outcome: 'COMPLETED' }),
      'resolver dos veces',
    );
    same(
      (await get(lucia, '/marketplace/transactions/' + a.id)).status,
      'CANCELLED',
      'la de Lucía',
    );
    same(
      (await get(mario, '/marketplace/transactions/' + b.id)).status,
      'COMPLETED',
      'la de Mario',
    );
    same(
      (await get(elena, '/marketplace/transactions/' + c.id)).status,
      'CANCELLED',
      'la de Elena',
    );
    await noticeOf(lucia, 'MARKETPLACE_TRANSACTION');
  },
);

// --- Tiendas -------------------------------------------------------------------------------------------

const shop = await step(
  'Tiendas',
  'Luis abre tienda, la verifican y suma a Julia al equipo',
  async () => {
    const s = await post(luis, '/shops', {
      name: 'Tienda de Luis ' + TAG,
      city: 'Madrid',
      description: 'Cartas y sobres',
    });
    await put(admin, `/admin/users/${luis.id}/entitlements/all`);
    await put(marta, `/admin/shops/${s.id}/verification`, { verified: true });
    await put(luis, `/shops/${s.id}/members`, { username: julia.username, role: 'MANAGER' });
    await noticeOf(julia, 'SHOP_INVITATION');
    await post(julia, `/me/shop-invitations/${s.id}/accept`);
    await put(luis, `/shops/${s.id}/sales`, {
      paymentMethods: ['IN_STORE', 'BIZUM'],
      ships: true,
      shippingCents: 400,
      paymentInstructions: 'Bizum al recogerlo',
    });
    await refused(
      put(julia, `/shops/${s.id}/members`, { username: bruno.username, role: 'OWNER' }),
      'dar permisos sin ser responsable',
    );
    same((await get(julia, '/me/shops')).length, 1, 'tiendas de Julia');
    return s;
  },
);
if (shop) {
  await step('Tiendas', '15 personas compran a la vez algo con 3 existencias', async () => {
    const p = await post(julia, `/shops/${shop.id}/products`, {
      itemId: card(12).id,
      priceCents: 900,
      currency: 'EUR',
      stock: 3,
      visible: true,
    });
    const tries = await Promise.allSettled(
      everyone
        .filter((x) => ![luis, julia, marta, sara, vera].includes(x))
        .map((x) =>
          post(x, `/shops/${shop.id}/products/${p.id}/orders`, {
            quantity: 1,
            fulfilment: 'PICKUP',
            paymentMethod: 'IN_STORE',
          }),
        ),
    );
    for (const t of tries) ok(t.status === 'fulfilled' || t.reason.status < 500, t.reason?.message);
    same(tries.filter((t) => t.status === 'fulfilled').length, 3, 'pedidos aceptados');
  });
  await step('Tiendas', 'pedido con envío de principio a fin y su reseña', async () => {
    const pack = await post(luis, `/shops/${shop.id}/products`, {
      title: 'Lote sorpresa ' + TAG,
      hobby: 'gaming',
      priceCents: 2500,
      currency: 'EUR',
      stock: 5,
      visible: true,
    });
    const order = await post(alba, `/shops/${shop.id}/products/${pack.id}/orders`, {
      quantity: 1,
      fulfilment: 'SHIPPING',
      paymentMethod: 'BIZUM',
      shipName: 'Alba',
      shipAddress: 'Calle de Prueba 1, Madrid',
      shipPhone: '600000000',
    });
    same(order.totalCents, 2900, 'total con envío');
    await refused(get(bruno, '/reservations/' + order.id), 'ver el pedido de otra persona');
    await post(alba, `/reservations/${order.id}/messages`, { body: '¿Cuándo sale?' });
    await post(luis, `/reservations/${order.id}/paid`);
    await post(luis, `/reservations/${order.id}/ship`, { tracking: 'ES123' });
    await post(alba, `/reservations/${order.id}/received`);
    await post(alba, `/reservations/${order.id}/review`, {
      rating: 5,
      body: 'Rápido y bien embalado',
    });
    same((await get(vera, '/shops/' + shop.slug)).ratingCount, 1, 'reseñas de la tienda');
    await noticeOf(alba, 'SHOP_RESERVATION');
  });
  await step(
    'Tiendas',
    'evento con 4 plazas y 10 personas a la vez; luego se cancela',
    async () => {
      const event = await post(luis, `/shops/${shop.id}/events`, {
        title: 'Torneo del viernes',
        startsAt: day(5),
        capacity: 4,
      });
      const tries = await Promise.allSettled(
        everyone.slice(4, 14).map((p) => put(p, `/shop-events/${event.id}/signup`)),
      );
      for (const t of tries)
        ok(t.status === 'fulfilled' || t.reason.status < 500, t.reason?.message);
      same(tries.filter((t) => t.status === 'fulfilled').length, 4, 'inscripciones');
      const inside = everyone.slice(4, 14)[tries.findIndex((t) => t.status === 'fulfilled')];
      await post(luis, `/shop-events/${event.id}/cancel`);
      await noticeOf(inside, 'SHOP_EVENT_CANCELLED');
    },
  );
}

// --- Cuentas de compras y ventas ---------------------------------------------------------------------

await step(
  'Compras y ventas',
  'traer de la colección, vender e intercambiar con dinero',
  async () => {
    const found = await get(bruno, '/me/ledger/from-collection?hobby=tcg');
    same(found.paid, 2, 'con precio de compra');
    same((await post(bruno, '/me/ledger/from-collection?hobby=tcg')).added, 2, 'traídas');
    same((await post(bruno, '/me/ledger/from-collection?hobby=tcg')).added, 0, 'traídas otra vez');
    const lots = (await get(bruno, '/me/ledger/lots?hobby=tcg')).content;
    await post(bruno, `/me/ledger/lots/${lots[0].id}/sell`, { quantity: 1, sellCents: 900 });
    await refused(
      post(bruno, `/me/ledger/lots/${lots[0].id}/sell`, { quantity: 50, sellCents: 1 }),
      'vender más de lo que hay',
    );
    await refused(
      put(alba, '/me/ledger/lots/' + lots[1].id, { title: 'mío', quantity: 1, buyCents: 1 }),
      'tocar la compra de otra persona',
    );
    await post(bruno, '/me/ledger/trades', {
      receivedCashCents: 18500,
      currency: 'EUR',
      lines: [
        { side: 'GIVEN', title: 'Carta cara', hobby: 'tcg', unitCents: 24425 },
        { side: 'RECEIVED', title: 'Carta suelta', hobby: 'tcg', unitCents: 10 },
      ],
    });
    await get(bruno, '/me/ledger/trades/stats?hobby=tcg');
  },
);

// --- Reportes y moderación -----------------------------------------------------------------------------

await step(
  'Moderación',
  'varias personas reportan y Marta retira, avisa y descarta; suspender, solo administración',
  async () => {
    const forum = (await get(diego, '/communities/' + club.open.slug)).forums[0];
    const bad = await post(ivan, `/forums/${forum.id}/topics`, {
      title: 'Oferta rara',
      body: 'Contenido fuera de lugar ' + TAG,
    });
    const page = await get(irene, '/topics/' + bad.id);
    const target = (page.posts.content ?? page.posts)[0];
    await all([irene, hugo, oscar], (p) =>
      post(p, '/reports', {
        targetType: 'POST',
        targetId: target.id,
        reason: 'SPAM',
        details: 'Es publicidad',
      }),
    );
    await post(vera, '/reports', {
      targetType: 'USER',
      targetId: raul.id,
      reason: 'ABUSE',
      details: 'Insiste tras bloquearlo',
    });
    await post(tomas, '/reports', {
      targetType: 'USER',
      targetId: elena.id,
      reason: 'OTHER',
      details: 'No me cae bien',
    });
    // Lo más antiguo sale primero: lo de hoy está en la última página
    const { totalPages } = await get(marta, '/admin/reports?status=OPEN&size=50');
    const last = [totalPages - 2, totalPages - 1].filter((n) => n >= 0);
    const open = (
      await all(last, (n) => get(marta, `/admin/reports?status=OPEN&size=50&page=${n}`))
    ).flatMap((p) => p.content);
    const of = (id) => open.filter((r) => r.targetId === id);
    ok(of(target.id).length, 'el reporte del mensaje no está en la cola');
    await post(marta, `/admin/reports/${of(target.id)[0].id}/resolve`, {
      resolution: 'Publicidad',
      removeContent: true,
      warnAuthor: true,
    });
    await post(marta, `/admin/reports/${of(elena.id)[0].id}/dismiss`, { resolution: 'Sin motivo' });
    await refused(
      post(marta, `/admin/reports/${of(raul.id)[0].id}/resolve`, { suspendAuthor: true }),
      'suspender una cuenta sin ser de administración',
      [403],
    );
    await post(admin, `/admin/reports/${of(raul.id)[0].id}/resolve`, {
      resolution: 'Acoso',
      suspendAuthor: true,
    });
    await noticeOf(ivan, 'MODERATION_WARNING');
    await noticeOf(irene, 'REPORT_CLOSED');
    const after = await get(irene, '/topics/' + bad.id).catch((e) => e);
    const body = JSON.stringify(after.posts ?? '');
    ok(!body.includes('fuera de lugar'), 'lo retirado se sigue leyendo');
    await refused(signIn({ ...raul }), 'entrar con la cuenta suspendida', [401, 403]);
    same((await get(elena, '/me')).username, elena.username, 'Elena sigue entrando');
  },
);
await step('Moderación', 'ayuda: Pablo pregunta, el equipo contesta y lo cierra', async () => {
  const ticket = await post(pablo, '/support/tickets', {
    kind: 'HELP',
    title: 'No veo mi pedido',
    body: 'Lo hice ayer',
  });
  await post(admin, `/admin/support/tickets/${ticket.id}/messages`, { body: 'Ya lo hemos mirado' });
  await noticeOf(pablo, 'SUPPORT_REPLY');
  await refused(get(nora, '/support/tickets/' + ticket.id), 'leer la ayuda de otra persona');
  await patch(admin, '/admin/support/tickets/' + ticket.id, { status: 'DONE' });
});

// --- Anuncios y sorteos ----------------------------------------------------------------------------------

await step(
  'Sorteos',
  '18 personas se apuntan a la vez, uno se borra y salen 2 ganadores',
  async () => {
    // Solo para inglés: no le sale a nadie más que use este entorno
    await all(
      everyone.filter((p) => p !== raul),
      async (p) => {
        const { settings } = await get(p, '/me');
        await patch(p, '/me/settings', { ...settings, language: 'en' });
      },
    );
    const body = {
      title: { es: 'Sorteo del campo ' + TAG },
      text: { es: 'Dos sobres' },
      endsAt: day(1),
      prizes: 2,
      published: true,
      segments: [
        { key: 'LANGUAGE', param: 'en' },
        { key: 'ACTIVE', param: '7' },
      ],
    };
    const raffle = await post(admin, '/admin/raffles', body);
    const players = everyone.filter((p) => p !== raul);
    ok((await get(diego, '/raffles/popup'))[0]?.id === raffle.id, 'a Diego no le sale la ventana');
    await all(players, (p) => put(p, `/raffles/${raffle.id}/entry`));
    await del(tomas, `/raffles/${raffle.id}/entry`);
    await refused(post(admin, `/admin/raffles/${raffle.id}/draw`), 'sortear antes de tiempo');
    const now = new Date(Date.now() + 1500).toISOString();
    await put(admin, '/admin/raffles/' + raffle.id, { ...body, startsAt: day(-1), endsAt: now });
    await new Promise((r) => setTimeout(r, 2000));
    const draws = await Promise.allSettled(
      [1, 2, 3].map(() => post(admin, `/admin/raffles/${raffle.id}/draw`)),
    );
    const good = draws.filter((d) => d.status === 'fulfilled');
    same(good.length, 1, 'sorteos hechos pidiéndolo tres veces a la vez');
    const winners = good[0].value.winners.map((w) => w.username);
    same(winners.length, 2, 'ganadores');
    ok(!winners.includes(tomas.username), 'ha ganado quien se borró');
    await noticeOf(people[winners[0].split('_')[0]], 'RAFFLE_WON');
    await all(players, async (p) => {
      const { settings } = await get(p, '/me');
      await patch(p, '/me/settings', { ...settings, language: 'es' });
    });
  },
);

if (shop) {
  await step(
    'Sorteos',
    'la tienda sortea lo suyo: su equipo no participa y no puede empeorarlo',
    async () => {
      const mine = `/raffles/hosted?shop=${shop.slug}`;
      const body = {
        title: { es: 'Sorteo de la tienda ' + TAG },
        terms: { es: 'Una participación por persona' },
        endsAt: day(1),
        prizes: 2,
        published: true,
      };
      await refused(post(bruno, mine, body), 'sortear en nombre de una tienda ajena');
      await refused(post(bruno, '/raffles/hosted', body), 'sortear sin permiso');
      const raffle = await post(julia, mine, body);
      const team = [luis, julia];
      const players = everyone.filter((p) => p !== raul && !team.includes(p));
      await all(players, (p) => put(p, `/raffles/${raffle.id}/entry`));
      await all(team, (p) =>
        refused(put(p, `/raffles/${raffle.id}/entry`), 'participar en el sorteo propio'),
      );
      const edit = '/raffles/hosted/' + raffle.id;
      await refused(put(julia, edit, { ...body, prizes: 1 }), 'quitar premios con gente apuntada');
      const seen = (await get(bruno, '/raffles')).find((r) => r.id === raffle.id);
      same(seen.entries, players.length, 'participantes');
      same(seen.host.name, shop.name, 'quién lo organiza');
      const now = new Date(Date.now() + 1500).toISOString();
      await put(admin, '/admin/raffles/' + raffle.id, {
        ...body,
        popup: false,
        startsAt: day(-1),
        endsAt: now,
      });
      await new Promise((r) => setTimeout(r, 2000));
      const drawn = await post(admin, `/admin/raffles/${raffle.id}/draw`);
      same(drawn.winners.length, 2, 'ganadores');
      await refused(del(julia, edit), 'borrar un sorteo ya hecho');
    },
  );
}

// --- Todas las pantallas de datos, a la vez -----------------------------------------------------------------

await step('General', 'cada persona abre lo suyo a la vez y nada falla', () =>
  all(
    everyone.filter((p) => p !== raul),
    (p) =>
      all(
        [
          '/me',
          '/me/navigation',
          '/me/inbox',
          '/me/notifications',
          '/me/feed?scope=ALL',
          '/me/reservations',
          '/me/marketplace/offers',
          '/me/lists',
          '/raffles',
          '/announcements/active',
          '/search?q=' + TAG,
        ],
        (path) => get(p, path),
      ),
  ),
);
await step('General', 'Tomás se descarga todo lo suyo', async () => {
  const data = await post(tomas, '/me/export');
  ok(JSON.stringify(data).includes(tomas.username), 'la descarga no es suya');
});

// --- Navegador ----------------------------------------------------------------------------------------------

if (process.argv.includes('--web')) {
  const { chromium, devices } = await import('@playwright/test');
  const channel = process.env.CAMPO_BROWSER;
  const browser = await chromium.launch(channel ? { channel } : {});
  mkdirSync('test-results/campo', { recursive: true });
  const own = '/h/gaming';
  const tours = [
    [diego, ['/', '/c/' + club?.open.slug, '/marketplace', '/feed', '/u/' + nora.username]],
    [nora, ['/notifications', '/messages', '/c/' + club?.open.slug + '/t/' + club?.topic?.id, own]],
    [luis, ['/shops', '/shop/' + shop?.slug, '/shop/' + shop?.slug + '/ledger', '/reservations']],
    [alba, ['/reservations', '/s/' + shop?.slug, '/lists', '/h/tcg']],
    [marta, ['/admin/reports', '/admin/disputes', '/admin/shops', '/admin']],
    [bruno, ['/ledger?hobby=tcg', '/ledger?tab=trades&hobby=tcg', '/money?hobby=tcg', '/raffles']],
    [clara, ['/loans', '/goals', '/h/gaming/releases', '/settings']],
    [lucia, ['/marketplace?tab=mine', '/c/' + club?.closed.slug, '/communities', '/explore']],
  ];
  const tour = async ([who, routes], phone) => {
    const context = await browser.newContext({
      ...(phone ? devices['Pixel 7'] : { viewport: { width: 1366, height: 850 } }),
      baseURL: WEB,
      locale: 'es-ES',
      serviceWorkers: 'block',
    });
    const page = await context.newPage();
    let bad = [];
    page.on('pageerror', (e) => bad.push('error de la página: ' + e.message.slice(0, 160)));
    page.on('response', (r) => {
      if (r.status() >= 400 && r.url().includes('/api/'))
        bad.push(`${r.status()} ${new URL(r.url()).pathname}`);
    });
    // El canal de avisos no se cierra nunca: se espera a que acaben las demás peticiones de datos
    const pending = new Set();
    const data = (q) => q.url().includes('/api/') && !q.url().includes('/stream');
    page.on('request', (q) => data(q) && pending.add(q));
    for (const end of ['requestfinished', 'requestfailed']) page.on(end, (q) => pending.delete(q));
    const settled = async () => {
      await page
        .locator('main h1, main h2')
        .first()
        .waitFor({ timeout: 8000 })
        .catch(() => undefined);
      for (let quiet = 0, n = 0; quiet < 4 && n < 60; n++) {
        quiet = pending.size ? 0 : quiet + 1;
        await page.waitForTimeout(100);
      }
    };
    await page.goto('/login');
    await page.locator('input[formcontrolname="identifier"]').fill(who.email);
    await page.locator('input[formcontrolname="password"]').fill(PASSWORD);
    await page.locator('button[type="submit"]').click();
    await page.waitForURL((u) => !u.pathname.includes('login'), { timeout: 15000 });
    for (const route of routes) {
      await step(phone ? 'Móvil' : 'Ordenador', `${who.name} en ${route}`, async () => {
        bad = [];
        await page.goto(route);
        await settled();
        const seen = await page.evaluate(() => ({
          over: document.documentElement.scrollWidth - innerWidth,
          title: document.querySelector('main h1, main h2')?.textContent?.trim() ?? '',
          lost: /no encontrada|not found/i.test(document.querySelector('main')?.textContent ?? ''),
          // Un texto sin traducir se ve como su clave: «raffles.title»
          keys: (
            document.querySelector('main')?.innerText.match(/\b[a-z]+(\.[a-zA-Z]+){2,}\b/g) ?? []
          ).slice(0, 3),
        }));
        const file = `${who.name}${route.split('?')[0].replaceAll('/', '-')}-${phone ? 'movil' : 'pc'}`;
        await page.screenshot({ path: `test-results/campo/${file.replaceAll('_', '')}.png` });
        ok(!bad.length, [...new Set(bad)].join(' · '));
        ok(!seen.lost, 'no existe la página');
        ok(seen.over <= 0, `sobran ${seen.over} px de ancho`);
        ok(!seen.keys.length, 'textos sin traducir: ' + seen.keys.join(', '));
        ok(seen.title, 'sin título');
      });
    }
    await context.close();
  };
  const queue = [false, true].flatMap((phone) => tours.map((t) => [t, phone]));
  await all([0, 1, 2, 3], async () => {
    while (queue.length) {
      const [t, phone] = queue.shift();
      await step(phone ? 'Móvil' : 'Ordenador', `${t[0].name} entra y navega`, () =>
        tour(t, phone),
      );
    }
  });
  await browser.close();
}

// --- Resultado -----------------------------------------------------------------------------------------------

let area = '';
for (const r of [...results].sort((a, b) => a.area.localeCompare(b.area))) {
  if (r.area !== area) console.log('\n' + (area = r.area));
  console.log(`  ${r.ok ? '✓' : '✗'} ${r.name}${r.ok ? '' : '\n      ' + r.error}`);
}
const failed = results.filter((r) => !r.ok).length;
times.sort((a, b) => a.ms - b.ms);
const at = (q) => Math.round(times[Math.floor((times.length - 1) * q)].ms);
console.log(
  `\n${results.length - failed} de ${results.length} bien · ${requests} peticiones · mitad en ${at(0.5)} ms, 95 % en ${at(0.95)} ms`,
);
console.log(
  'Lo más lento: ' +
    times
      .slice(-3)
      .reverse()
      .map((t) => `${t.what} ${Math.round(t.ms)} ms`)
      .join(' · '),
);
console.log(
  `Cuentas: nombre_${TAG} (p. ej. ${marta.username}, moderadora; ${luis.username}, tienda), con la contraseña de e2e/support.ts`,
);
mkdirSync('test-results', { recursive: true });
writeFileSync('test-results/campo.json', JSON.stringify({ tag: TAG, results }, null, 2));
process.exit(failed ? 1 : 0);
