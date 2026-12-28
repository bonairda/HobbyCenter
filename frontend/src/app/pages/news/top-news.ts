import { NewsView } from '../../api/models/news-view';

/** Con menos noticias que estas, una sola principal. */
const ENOUGH = 8;
/** Llenan dos filas del mosaico. */
const MAIN = 4;

/** Dicen que ha pasado algo: un anuncio, un estreno, un cierre. Sin tildes, en español y en inglés. */
const EVENT =
  /\b(anunci|confirm|revel|estren|retras|cancel|fallec|muere|cierra|desvel|trailer|temporada|fecha de lanzamiento|ya disponible|adaptacion|expansion|announc|releas|launch|delay|season|dies\b|acquir|sequel|adaptation|record\b|mas esperad|mas vendid|prohibi)/;
/** Se leen, pero no son noticia: ofertas, encuestas, guías, opinión y material suelto. */
const FILLER =
  /^(feature|poll|opinion|community|psa|random|review|soapbox|talking point|hoy en)\b|\b(ofertas?|rebaj|descuento|mitad de precio|por menos de|regal|gratis|deals?\b|discount|encuesta|guia\b|guide\b|how to|quiz|wordle|hints\b|mazos?\b|deck\b|sin creditos|video musical|poster\b|ilustracion)/;
/** Salen en cualquier titular: que coincidan no quiere decir que hablen de lo mismo. */
const COMMON = new Set(
  (
    'los las del una unos unas con por para que como mas muy sus este esta estos ese esa son sin sobre entre desde hasta ' +
    'pero todo todos anos ano dia dias primer primera nuevo nueva nuevos nuevas tiene sera han hay gran mejor mejores ' +
    'anuncia confirma revela presenta estrena estreno lanza video trailer temporada final anime manga serie pelicula juego ' +
    'juegos videojuego videojuegos cartas coleccion the and for with from that this its has have new first best your you ' +
    'are gets game games season announced announces reveals trailer promo additional cast movie series light novel out now'
  ).split(' '),
);

const plain = (text: string) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

const words = (title: string) =>
  new Set((plain(title).match(/[\p{L}\d]{3,}/gu) ?? []).filter((w) => !COMMON.has(w)));

/**
 * Las noticias de una página con las principales delante (ADR-351), y cuántas son. Se elige lo que
 * anuncia algo o cuentan varias webs, con foto; sin repetir tema y repartiendo entre fuentes. El
 * resto sigue en su orden.
 */
export function frontPage(news: readonly NewsView[]): { news: NewsView[]; main: number } {
  if (news.length < ENOUGH) return { news: [...news], main: Math.min(1, news.length) };
  const topics = news.map((n) => words(n.title));
  const sameTopic = (a: number, b: number) =>
    [...topics[a]].filter((w) => topics[b].has(w)).length >= 2;
  const points = news.map((n, i) => {
    const title = plain(n.title);
    const told = news.some((o, j) => o.source !== n.source && sameTopic(i, j));
    return (
      (EVENT.test(title) ? 3 : 0) +
      (FILLER.test(title) ? -4 : 0) +
      (told ? 3 : 0) +
      (n.items.length ? 1 : 0) +
      (n.imageUrl ? 0 : -8) -
      // A igualdad, la más reciente
      i / news.length
    );
  });
  const main: number[] = [];
  while (main.length < MAIN) {
    const value = (i: number) =>
      points[i] -
      main.filter((m) => news[m].source === news[i].source).length * 1.5 -
      (main.some((m) => sameTopic(m, i)) ? 20 : 0);
    const left = news.map((_, i) => i).filter((i) => !main.includes(i));
    main.push(left.reduce((best, i) => (value(i) > value(best) ? i : best)));
  }
  return {
    news: [...main.map((i) => news[i]), ...news.filter((_, i) => !main.includes(i))],
    main: MAIN,
  };
}
