# 00 · Visión y alcance

## Visión

HobbyCenter es una plataforma extensible para gestionar hobbies, colecciones y comunidades. **El núcleo es el usuario.** Hobbies, módulos, tipos de contenido, atributos, widgets y navegación se configuran desde administración, de modo que añadir un hobby nuevo (Gaming, Anime, Manga, TCG, LEGO, Warhammer, Libros, Series, Películas…) **no requiere cambios estructurales** ni migraciones de esquema: solo configuración.

## Principios

1. **Configurable antes que codificado.** Un hobby nuevo = datos en Configuration (tipos de contenido, atributos, módulos activos, menús).
2. **Capacidades, no planes.** El código nunca pregunta "¿es premium?"; pregunta "¿tiene el entitlement X?".
3. **Dominios aislados.** Cada bounded context es un módulo con API pública propia; la comunicación entre módulos es por API o eventos de dominio.
4. **Móvil primero.** El frontend es una PWA responsive desde el primer día.
5. **Documentación viva.** Toda decisión o cambio se refleja en `Documentacion/` en el mismo commit.

## Usuarios objetivo

| Perfil | Necesidad principal |
|--------|--------------------|
| Coleccionista | Registrar qué tiene, qué quiere y su valor |
| Consumidor (gamer, lector, espectador) | Llevar el seguimiento (jugando, terminado, pendiente…) |
| Miembro de comunidad | Compartir actividad, seguir a otros, participar en foros |
| Comprador / vendedor | Intercambiar o vender items entre usuarios |
| Administrador | Configurar hobbies, catálogo, moderación |

## Alcance del MVP

Ver [ADR-005](08-registro-decisiones.md#adr-005) y [plan por fases](07-plan-por-fases.md).

**Incluido:** registro/login, perfil y ajustes, panel de administración de configuración (hobbies, tipos de contenido, atributos, módulos, menús), catálogo de items, colección / wishlist / tracking / listas, dashboard básico y **Gaming** como hobby piloto con importación desde IGDB.

**Fuera del MVP:** social, comunidades, noticias, marketplace, pagos/premium, app nativa, OCR, IA.

## Glosario

| Término | Significado |
|---------|-------------|
| Hobby | Área de interés configurable (Gaming, TCG…) |
| Module | Funcionalidad activable por hobby (Collection, Tracking, Wishlist, Marketplace…) |
| ContentType | Tipo de contenido de un hobby (Game, Card, Deck, Set, Figure, Book…) |
| ContentSchema | Conjunto versionado de definiciones de atributos de un ContentType |
| AttributeDefinition | Definición de un atributo (clave, tipo, obligatorio, opciones, validación) |
| Item | Entidad universal de catálogo (un juego, una carta, un set de LEGO…) |
| UserItem | Relación de un usuario con un Item (lo tiene, lo quiere, lo está jugando…) |
| Feature | Capacidad de la plataforma que puede restringirse (p.ej. `collection.max_items`) |
| Entitlement | Concesión efectiva de una feature a un usuario, con límite opcional |
| Widget | Componente del dashboard configurable |
