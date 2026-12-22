# Fuentes de datos: qué revisar antes de abrir al público

> **Pendiente.** Mientras la web la usen el propietario y sus conocidos no corre prisa. Antes de abrirla (y sobre todo antes de cobrar: Premium, tiendas), alguien tiene que leer las condiciones de cada fuente **en su web**. Esta tabla dice dónde mirar y qué se espera encontrar; no es asesoría legal y las condiciones cambian.

Al terminar, activa «Fuentes de datos revisadas» en Administración → Ajustes. Hasta entonces la puesta en marcha lo enseña como imprescindible ([ADR-238](../08-registro-decisiones.md#adr-238)).

## Lo primero que hay que mirar

| Fuente | Se usa en | Qué comprobar |
|---|---|---|
| IGDB | Videojuegos | Uso comercial: pide un acuerdo con ellos. Citar la fuente |
| TMDB | Cine y series | Uso comercial: pide licencia. Su logo y su frase de atribución son obligatorios |
| AniList | Anime y manga | Uso comercial y límite de peticiones; no permiten copiar su base de datos entera |
| Rebrickable | LEGO | Condiciones de la API y las de LEGO sobre sus imágenes y su marca |
| YGOPRODeck | Yu-Gi-Oh! | Imágenes copiadas a nuestro servidor, nunca enlazadas (ya se hace) |
| Scryfall | Magic | No se puede cobrar por ver sus datos ni tapar el copyright de las imágenes |
| BoardGameGeek | Juegos de mesa | Registrar la aplicación, uso comercial con permiso y su logo «Powered by BGG» a la vista |
| TCGCSV (TCGplayer) | Ocho juegos de cartas | Condiciones de TCGplayer sobre sus datos y precios; las imágenes son de cada editorial |

## También

| Fuente | Se usa en | Qué comprobar |
|---|---|---|
| TCGdex · OPTCG API | Pokémon · One Piece | Los datos son abiertos o de aficionados; las imágenes son de Pokémon y de Bandai |
| Cardmarket | Precios de cartas | Uso de la guía de precios descargable |
| Open Library | Libros y cómics | Datos abiertos; identificarse y no abusar. Las portadas son de las editoriales |
| MusicBrainz · ListenBrainz | Música | Datos básicos libres; piden una aportación a quien los usa comercialmente |
| Wikidata | Orden de los juegos de mesa | Datos libres (CC0) |
| Cover Art Archive | Portadas de discos | Las portadas son de los sellos |
| Steam | Traer tus juegos | Condiciones de la clave de la API |
| Noticias (RSS) | Noticias | Solo titular, resumen corto y enlace (ya se hace) |
| Fuentes creadas en Integraciones | Hobbies propios | Las de cada una ([guía 08](08-hobbies-nuevos.md)) |

## Para todas

- Una página de «Créditos» con el nombre y el enlace de cada fuente.
- Un correo para que el dueño de una imagen pida retirarla, y quién lo atiende.
- Qué pasa si una fuente dice que no: se desactiva en Integraciones y se decide qué hacer con lo ya importado.
