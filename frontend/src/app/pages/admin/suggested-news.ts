/**
 * Fuentes de noticias comprobadas, para añadirlas con un toque (ADR-260). Solo webs que publican su
 * propio RSS y responden a nuestro lector; antes de sumar una, mira sus condiciones de uso.
 */
export interface SuggestedSource {
  name: string;
  url: string;
  hobby: string;
  /** Sección del hobby, si se divide. */
  section?: string;
  language: 'es' | 'en';
}

export const SUGGESTED_NEWS: SuggestedSource[] = [
  {
    name: 'Crunchyroll Noticias',
    url: 'https://cr-news-api-service.prd.crunchyrollsvc.com/v1/es-ES/rss',
    hobby: 'anime-manga',
    section: 'ANIME',
    language: 'es',
  },
  {
    name: 'Ramen Para Dos',
    url: 'https://ramenparados.com/feed/',
    hobby: 'anime-manga',
    section: 'ANIME',
    language: 'es',
  },
  {
    name: 'MyAnimeList',
    url: 'https://myanimelist.net/rss/news.xml',
    hobby: 'anime-manga',
    section: 'ANIME',
    language: 'en',
  },
  {
    name: 'PlayStation Blog',
    url: 'https://blog.es.playstation.com/feed/',
    hobby: 'gaming',
    language: 'es',
  },
  {
    name: '3DJuegos',
    url: 'https://www.3djuegos.com/feedburner.xml',
    hobby: 'gaming',
    language: 'es',
  },
  {
    name: 'Eurogamer.es',
    url: 'https://www.eurogamer.es/feed',
    hobby: 'gaming',
    language: 'es',
  },
  {
    name: 'Cards Realm · Pokémon',
    url: 'https://pokemon.cardsrealm.com/es-es/es/feed.rss',
    hobby: 'tcg',
    section: 'POKEMON',
    language: 'es',
  },
  {
    name: 'PokéBeach',
    url: 'https://www.pokebeach.com/forums/forum/front-page-news.18/index.rss',
    hobby: 'tcg',
    section: 'POKEMON',
    language: 'en',
  },
];
