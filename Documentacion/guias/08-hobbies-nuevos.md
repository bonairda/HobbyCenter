# Hobbies nuevos

Un hobby nuevo se crea desde la administración, sin programar: el inicio, el catálogo, la ficha, el seguimiento y las listas salen de su configuración.

## Pasos

1. **Administración → Hobbies:** nombre, icono y color. Actívale los módulos (colección, seguimiento, listas, reseñas…). En seguimiento, usa los estados `IN_PROGRESS`, `PLANNED`, `COMPLETED` y `DROPPED` con el nombre que quieras: con ellos funcionan los botones rápidos.
2. **Tipo de contenido** (disco, planta…) y sus atributos. Uno de opciones **sin opciones** es una lista abierta: sus filtros salen de los datos. Publica el esquema y activa el hobby.
3. **Administración → Integraciones → Nueva fuente:** los datos de la tabla. Prueba la conexión, actívala e importa.

En los atributos, `=VALOR` es un valor fijo. `episodes`, `volumes`, `seasons`, `pages` y `runtime` salen solos en las tarjetas; `genres` (varias opciones) da «Explora por género».

## Fuentes probadas (2026-12-22)

Las cinco importaron 20 fichas con imagen, sin errores y sin clave. **Antes de usarlas en abierto, lee sus condiciones:** varias son solo para uso no comercial.

| Hobby | Dirección base | Búsqueda · resultados | Detalle · resultado | Populares |
|---|---|---|---|---|
| Música y vinilos (Deezer) | `https://api.deezer.com` | `/search/album?q={query}` · `data` | `/album/{id}` | `/chart/0/albums?limit=50` |
| Plantas (iNaturalist) | `https://api.inaturalist.org/v1` | `/taxa?q={query}&rank=species&taxon_id=47126&locale=es` · `results` | `/taxa/{id}?locale=es` · `results` | `/taxa?rank=species&taxon_id=47126&locale=es&per_page=50` |
| Coctelería (TheCocktailDB) | `https://www.thecocktaildb.com/api/json/v1/1` | `/search.php?s={query}` · `drinks` | `/lookup.php?i={id}` · `drinks` | `/filter.php?c=Cocktail` |
| Podcasts (Apple) | `https://itunes.apple.com` | `/search?term={query}&entity=podcast&country=ES` · `results` | `/lookup?id={id}` · `results` | `/search?term=historia&entity=podcast&country=ES&limit=50` |
| One Piece, en Juegos de cartas (OPTCG API) | `https://optcgapi.com/api` | `/sets/filtered/?card_name={query}` | `/sets/card/{id}/` | `/sets/OP-01/` |

Campos de cada una:

- **Deezer:** título `title`, imagen `cover_xl`, fecha `release_date`, enlace `link`; `artist.name`, `genres.data.0.name`, `nb_tracks`, `label`.
- **iNaturalist:** título `preferred_common_name`, descripción `wikipedia_summary`, imagen `default_photo.medium_url`; nombre científico `name`. `taxon_id=47126` son las plantas; `3`, las aves.
- **TheCocktailDB:** identificador `idDrink`, título `strDrink`, descripción `strInstructions`, imagen `strDrinkThumb`; `strCategory`, `strGlass`.
- **Apple:** identificador `collectionId`, título `collectionName`, imagen `artworkUrl600`, enlace `collectionViewUrl`; `artistName`, `primaryGenreName`, `trackCount`.
- **One Piece:** identificador `card_set_id`, título `card_name`, imagen `card_image`; `game` = `=ONE_PIECE`, `set` = `set_name`, `setCode` = `set_id`, `collectorNumber` = `card_set_id`.

## Las que responden pero no se han importado

- **Digimon, Star Wars Unlimited y Riftbound:** devuelven cartas con datos, sin clave. Habría que añadir el juego a las opciones del atributo «Juego».
- **Lorcana (Lorcast):** los datos van, pero sus imágenes son AVIF, un formato que la aplicación no guarda: saldrían sin portada.

## Las que necesitan algo más

- **Juegos de mesa (BoardGameGeek):** pide un permiso propio y contesta en XML. Necesita un conector.
- **Cómics (Comic Vine), monedas (Numista) y vinilos por edición (Discogs):** piden una clave de cada servicio. No se han podido probar sin ella.
- **amiibo:** su servidor no contestó.
