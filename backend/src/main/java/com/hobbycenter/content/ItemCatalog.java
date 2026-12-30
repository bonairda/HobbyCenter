package com.hobbycenter.content;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Lectura de items del catálogo para otros módulos (p.ej. Collection). */
public interface ItemCatalog {

	/**
	 * Items publicados por código de barras o ISBN (los guardados al escanear o importar); si un
	 * código tiene varios, el primero. Para la importación de inventario de las tiendas.
	 */
	Map<String, UUID> publishedByCodes(Collection<String> codes);

	/** Items no borrados por id (en cualquier estado). */
	Map<UUID, ItemSummary> find(Collection<UUID> ids);

	default Optional<ItemSummary> find(UUID id) {
		return Optional.ofNullable(find(Set.of(id)).get(id));
	}

	/** Subconjunto de {@code ids} cuyo título contiene {@code q} (sin acentos ni mayúsculas). */
	Set<UUID> matchingTitle(Collection<UUID> ids, String q);

	/** Quién propuso el item si lo creó un usuario (origen USER); vacío si es de admin o importado. */
	Optional<UUID> proposer(UUID itemId);

	/**
	 * Moderación (reportes): retira del catálogo un item publicado o pendiente, que pasa a
	 * REJECTED con el motivo (se puede volver a publicar desde la cola de revisión).
	 * @return {@code false} si ya no estaba visible
	 */
	boolean hide(UUID itemId, String reason, UUID moderatorId);

	/**
	 * Items publicados de un hobby cuyo título (de 4 caracteres o más) aparece como palabras
	 * completas en {@code text}, sin acentos ni mayúsculas; los títulos más largos primero.
	 */
	List<UUID> mentionedIn(UUID hobbyId, String text, int limit);

	/**
	 * Para cada ficha buscada, el item publicado del tipo con el título más parecido (similitud de
	 * trigramas ≥ 0,6), si lo hay; mejor uno que no contradiga su año ni, en cartas, su edición y su
	 * número (ADR-148). Avisa de posibles duplicados antes de importar (ADR-082).
	 * @param section solo entre los items de esa sección del hobby (null = todas)
	 */
	Map<Wanted, SimilarItem> similarItems(UUID contentTypeId, String section, Collection<Wanted> wanted);

	/**
	 * Cartas publicadas de una sección con ese número completo («OP01-001»), la de más valor la última: la
	 * normal antes que sus versiones especiales. Vacío si el tipo no es de cartas.
	 */
	List<UUID> byCardNumber(UUID contentTypeId, String section, String number);

	/** Lo que distingue a dos con el mismo título: edición y número de una carta, y el año. Null si no se sabe. */
	String distinction(ItemSummary item);

	/** Precio de mercado y dónde se compra (ADR-187); null si los items de su tipo no tienen. */
	MarketPrice market(ItemSummary item);

	/** Céntimos de mercado, también por debajo de lo que se enseña; vacío si no se saben. */
	Optional<Long> marketCents(ItemSummary item);

	/** De estos, los que valen menos de lo que se enseña: su precio no corre prisa (ADR-187). */
	Set<UUID> cheap(Collection<UUID> itemIds);

	/**
	 * @param amountCents null si no se sabe o vale tan poco que no se enseña
	 * @param url su ficha en Cardmarket (o la búsqueda por su nombre)
	 * @param source de dónde sale el precio: CARDMARKET o TCGPLAYER
	 */
	record MarketPrice(Long amountCents, String currency, String url, String source) {
	}

	/** Lo que se sabe de lo que se busca; lo que sea null no distingue. {@code set}: código o nombre. */
	record Wanted(String title, Integer year, String set, String number) {

		public static Wanted title(String title) {
			return new Wanted(title, null, null, null);
		}

	}

	/**
	 * @param conflict mismo título pero otro año, edición o número: no es el mismo
	 * @param sure false si contradice algo o si es una carta y no se sabe de qué edición se habla
	 */
	record SimilarItem(ItemSummary item, boolean conflict, boolean sure) {
	}

	/**
	 * Series a las que pertenece cada item (ADR-101): el item «forma parte de» o es «expansión de»
	 * otro, o ese otro lo «contiene». Un juego base con expansiones es su propio set (base y
	 * expansiones). Item → ids de sus series.
	 */
	Map<UUID, Set<UUID>> seriesOf(Collection<UUID> itemIds);

	/** Items publicados de cada serie, por orden (el juego base, si lo es, el primero). Serie → ids. */
	Map<UUID, List<UUID>> seriesMembers(Collection<UUID> seriesIds);

	/**
	 * Sets de cartas de un hobby (ADR-116): items de un tipo de contenido con sets que comparten el
	 * valor del atributo de set.
	 */
	List<CatalogSet> catalogSets(UUID hobbyId);

	/** Un set de cartas, si existe y tiene alguna carta publicada. */
	Optional<CatalogSet> catalogSet(UUID contentTypeId, String value);

	/** Cartas publicadas de un set, por número de coleccionista (orden natural). */
	List<SetMember> catalogSetMembers(UUID contentTypeId, String value);

	/**
	 * Secciones de un hobby (ADR-124): los valores del atributo de grupo de sus sets (p. ej. el juego
	 * en las cartas) que tiene algún item publicado, en el orden del schema.
	 */
	List<HobbySection> sections(UUID hobbyId);

	/**
	 * Las categorías en las que se reparte un hobby (ADR-245): sus secciones (un juego de cartas) o, si
	 * no va por secciones, sus tipos de contenido (anime y manga). Vacío si solo hay una.
	 */
	List<HobbyPart> parts(UUID hobbyId);

	/** De esos items, los de una categoría de {@link #parts}. */
	java.util.Set<UUID> inPart(Collection<UUID> itemIds, UUID hobbyId, String part);

	/** @param section es una sección (ADR-124); si no, un tipo de contenido. {@code type}: el suyo */
	record HobbyPart(String code, Map<String, String> label, boolean section, String type) {
	}

	/**
	 * Comprueba la sección de algo que se crea en un hobby (una comunidad, una fuente de noticias): si
	 * el hobby se divide hace falta una de las suyas; con una sola es esa, y sin ninguna, null.
	 */
	default String requireSection(UUID hobbyId, String section) {
		List<HobbySection> sections = sections(hobbyId);
		if (sections.size() < 2) {
			return sections.isEmpty() ? null : sections.getFirst().code();
		}
		return sections.stream()
			.map(HobbySection::code)
			.filter(c -> c.equals(section))
			.findFirst()
			.orElseThrow(() -> com.hobbycenter.shared.web.ApiException.badRequest("validation",
					"section: required, one of the sections of the hobby"));
	}

	/** La sección de cada uno de esos items; los que no tienen, no salen. */
	Map<UUID, String> sectionOf(Collection<UUID> itemIds);

	/** De esos items, los que son de una sección. */
	java.util.Set<UUID> inSection(Collection<UUID> itemIds, String section);

	/**
	 * @param contentTypeId su tipo principal (en un juego, las cartas); {@code others}, los demás tipos con algo
	 * de esa sección (los precintados, ADR-332)
	 * @param attribute atributo que separa las secciones; @param label nombre por idioma
	 */
	record HobbySection(UUID contentTypeId, String attribute, String code, Map<String, String> label, List<UUID> others) {
	}

	/** El set del que salió cada carta (las que no estén en ninguno no aparecen), sin lo que cambie el equipo. */
	Map<UUID, CatalogSetRef> catalogSetOf(Collection<UUID> itemIds);

	/** Todos los sets en los que está cada carta, con lo que añade o quita el equipo ({@link SetEdits}). */
	Map<UUID, List<CatalogSetRef>> catalogSetsOf(Collection<UUID> itemIds);

	/** Si esa portada de un set de cartas la eligió la administración en vez de salir por precio (ADR-173). */
	boolean catalogSetCoverChosen(UUID contentTypeId, String value, UUID coverItemId);

	/** Items publicados de un hobby que son una serie (ADR-101): algo forma parte de ellos. */
	List<UUID> seriesIn(UUID hobbyId);

	/**
	 * @param value valor del atributo de set (la clave del set dentro del tipo)
	 * @param group código del grupo (p. ej. el juego) o null
	 * @param coverItemId una carta con imagen para enseñar el set
	 */
	record CatalogSet(UUID contentTypeId, UUID hobbyId, String value, String name, String group, int size,
			LocalDate releasedOn, UUID coverItemId) {
	}

	record CatalogSetRef(UUID contentTypeId, String value) {
	}

	/** @param number número de coleccionista o null; @param rarity código de rareza o null */
	record SetMember(UUID itemId, String number, String rarity) {
	}

	/** Items publicados que salen ese día (avisos del calendario de lanzamientos, ADR-103). */
	List<UUID> releasedOn(java.time.LocalDate day);

	/** Ediciones de un item (ADR-099), de la más antigua a la más nueva. */
	List<EditionSummary> editions(UUID itemId);

	/** Ediciones no borradas por id (las que no existan no aparecen). */
	Map<UUID, EditionSummary> editionsById(Collection<UUID> ids);

	/**
	 * Una edición de un item (año, idioma, formato, acabado como «foil», código de barras o ISBN).
	 * @param label nombre corto con el que se elige («1.ª edición, tapa dura»)
	 */
	record EditionSummary(UUID id, UUID itemId, String label, Integer year, String language, String format,
			String finish, String code) {
	}

	/**
	 * @param titleI18n títulos localizados (resolver con I18n; si no, {@code title})
	 */
	record ItemSummary(UUID id, UUID hobbyId, UUID contentTypeId, String title, Map<String, String> titleI18n,
			String slug, UUID coverFileId, LocalDate releaseDate, Map<String, Object> attributes, String status,
			UUID mergedIntoId) {

		public boolean published() {
			return "PUBLISHED".equals(status);
		}

		/** Todavía no ha salido en ningún sitio del mundo (ADR-178); sin fecha, cuenta como salido. */
		public boolean upcoming(java.time.Clock clock) {
			return releaseDate != null
					&& releaseDate.isAfter(LocalDate.now(clock.withZone(java.time.ZoneOffset.ofHours(14))));
		}

	}

}
