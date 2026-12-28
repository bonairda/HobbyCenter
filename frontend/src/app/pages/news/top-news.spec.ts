import { NewsView } from '../../api/models/news-view';
import { frontPage } from './top-news';

const item = (title: string, source = 'A', extra: Partial<NewsView> = {}): NewsView => ({
  id: title,
  title,
  source,
  url: 'https://example.com',
  hobby: 'gaming',
  language: 'es',
  publishedAt: '2026-12-27T10:00:00Z',
  imageUrl: 'https://example.com/i.jpg',
  items: [],
  ...extra,
});

describe('frontPage', () => {
  const page = [
    item('Un RPG de fantasía está a mitad de precio en Nintendo Switch 2', 'Vandal'),
    item('Poll: Which Box Art Is The Best?', 'NL'),
    item('Black Clover anuncia su temporada final', 'Crunchyroll'),
    item("'Black Clover' Final Season in Production", 'MAL', { imageUrl: undefined }),
    item('Epic Games regala una aventura de puzles', 'Vandal'),
    item('Los creadores de Croc y su juego más raro', 'Vandal'),
    item('Orbitals retrasa su lanzamiento', 'NL'),
    item('Blue Box confirma la temporada 3', 'Crunchyroll'),
    item('Zelda estrena tráiler', 'Vandal'),
    item('Opinión: el año de las secuelas', 'NL'),
  ];

  it('puts four main stories first: what happened, not deals or polls', () => {
    const { news, main } = frontPage(page);
    expect(main).toBe(4);
    const titles = news.slice(0, 4).map((n) => n.title);
    // La cuentan dos fuentes: la primera, y una sola vez
    expect(titles[0]).toBe('Black Clover anuncia su temporada final');
    expect(titles).toContain('Orbitals retrasa su lanzamiento');
    expect(titles).toContain('Zelda estrena tráiler');
    expect(titles).toContain('Blue Box confirma la temporada 3');
  });

  it('keeps every story once and the rest in order', () => {
    const { news, main } = frontPage(page);
    expect(new Set(news)).toEqual(new Set(page));
    const rest = news.slice(main);
    expect(rest).toEqual(page.filter((n) => rest.includes(n)));
  });

  it('has one main story when there are few', () => {
    expect(frontPage(page.slice(0, 5))).toEqual({ news: page.slice(0, 5), main: 1 });
    expect(frontPage([])).toEqual({ news: [], main: 0 });
  });

  it('spreads the main stories between sources', () => {
    const same = Array.from({ length: 9 }, (_, i) =>
      item(`Historia ${'abcdefghi'[i].repeat(4)}`, i < 6 ? 'A' : 'B'),
    );
    const sources = frontPage(same)
      .news.slice(0, 4)
      .map((n) => n.source);
    expect(sources.filter((s) => s === 'B')).toHaveLength(2);
  });
});
