import { APIRequestContext, expect, test } from '@playwright/test';
import { login, PASSWORD, registerVerified } from './support';

async function bearer(request: APIRequestContext, email: string): Promise<Record<string, string>> {
  const res = await request.post('/api/v1/auth/login', {
    data: { identifier: email, password: PASSWORD },
  });
  return { Authorization: 'Bearer ' + (await res.json()).accessToken };
}

/** Fase 25: en un tema, cada respuesta cae en cascada bajo el mensaje al que contesta. */
test('foro: respuestas en cascada', async ({ page, request }) => {
  const owner = await registerVerified(request);
  const other = await registerVerified(request);
  const ownerAuth = await bearer(request, owner.email);
  const otherAuth = await bearer(request, other.email);
  const community = await (
    await request.post('/api/v1/communities', {
      headers: ownerAuth,
      data: { name: 'Cascada ' + owner.username, visibility: 'PUBLIC' },
    })
  ).json();
  await request.post(`/api/v1/communities/${community.slug}/membership`, { headers: otherAuth });
  const topic = await (
    await request.post(`/api/v1/forums/${community.forums[0].id}/topics`, {
      headers: ownerAuth,
      data: { title: '¿Qué juego de mesa recomendáis?', body: 'Para jugar en familia.' },
    })
  ).json();
  const reply = async (auth: Record<string, string>, body: string, replyToId?: string) =>
    (
      await (
        await request.post(`/api/v1/topics/${topic.id}/posts`, {
          headers: auth,
          data: { body, replyToId },
        })
      ).json()
    ).id as string;
  const first = await reply(otherAuth, 'El Carcassonne es perfecto.');
  const second = await reply(ownerAuth, '¿Para cuántas personas?', first);
  await reply(otherAuth, 'De 2 a 5, y hay expansión para 6.', second);
  await reply(ownerAuth, 'También el Dixit.');

  await login(page, owner);
  await page.goto(`/c/${community.slug}/t/${topic.id}`);
  const posts = page.locator('.posts > li');
  await expect(posts).toHaveCount(5);
  // Orden en cascada: la respuesta a la respuesta va justo debajo, y lo suelto después
  await expect(posts.nth(1)).toContainText('Carcassonne');
  await expect(posts.nth(2)).toContainText('¿Para cuántas personas?');
  await expect(posts.nth(2)).toHaveClass(/reply/);
  await expect(posts.nth(3)).toContainText('De 2 a 5');
  await expect(posts.nth(4)).toContainText('Dixit');
  await expect(posts.nth(4)).not.toHaveClass(/reply/);
  const indent = async (i: number) =>
    posts.nth(i).evaluate((el) => el.getBoundingClientRect().left);
  expect(await indent(3)).toBeGreaterThan(await indent(2));
  expect(await indent(2)).toBeGreaterThan(await indent(1));
  await page.screenshot({ path: 'test-results/forum-thread.png', fullPage: true });
});
