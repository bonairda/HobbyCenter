package com.hobbycenter.collection;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lectura agregada de la colección de un usuario para otros módulos (widgets de
 * Dashboard). Con {@code publicView} se excluyen los items marcados como privados y
 * los importes; quien llama decide antes si la sección es visible (ADR-038).
 */
public interface CollectionInsights {

	/** @param hobbyId null = todos los hobbies */
	default Summary summary(UUID userId, UUID hobbyId, boolean publicView) {
		return summary(userId, hobbyId, null, publicView);
	}

	/** @param part categoría del hobby ({@code ItemCatalog.parts}, ADR-245); null = todo el hobby */
	Summary summary(UUID userId, UUID hobbyId, String part, boolean publicView);

	/**
	 * Items según {@code kind}, como mucho {@code limit}.
	 * @param trackingStatus con {@code TRACKING}, el {@code code} de {@link #trackingStates}: solo lo que
	 *     está en un estado que se llama así (con «Jugando» no sale lo que se está viendo, ADR-172);
	 *     null, todo lo que está en curso, lo llame como lo llame cada hobby (ADR-180)
	 */
	default List<Entry> entries(UUID userId, UUID hobbyId, Kind kind, String trackingStatus, int limit,
			boolean publicView) {
		return entries(userId, hobbyId, null, kind, trackingStatus, limit, publicView);
	}

	List<Entry> entries(UUID userId, UUID hobbyId, String part, Kind kind, String trackingStatus, int limit,
			boolean publicView);

	/** Recuento por estado de seguimiento, en el orden de estados del hobby. */
	List<StatusCount> statusCounts(UUID userId, UUID hobbyId, boolean publicView);

	/**
	 * Estados de seguimiento por su nombre («Jugando», «Viendo», «Leyendo»…, ADR-172), del hobby o, con
	 * {@code hobbyId} null, de todos los activos con seguimiento, sin repetir nombres. {@code code} es
	 * {@code CÓDIGO@hobby:TIPO}; {@code count}, 0.
	 */
	default List<StatusCount> trackingStates(UUID hobbyId) {
		return trackingStates(hobbyId, null);
	}

	List<StatusCount> trackingStates(UUID hobbyId, String part);

	/**
	 * El estado elegido. Un código suelto ({@code PLAYING}, {@code IN_PROGRESS}) es el primero que
	 * significa eso en los hobbies que sigue la persona; vacío si ya no existe.
	 */
	java.util.Optional<StatusCount> trackingState(UUID userId, UUID hobbyId, String part, String chosen);

	/** Cuántos hay en cada estado, por su nombre; sin hobby, solo los que tienen algo. */
	List<StatusCount> namedCounts(UUID userId, UUID hobbyId, String part, boolean publicView);

	/** Hobbies en los que tiene algo en la colección, el que más primero. */
	List<UUID> ownedHobbies(UUID userId);

	/** Hobbies activos que sigue el usuario. */
	List<FollowedHobby> followedHobbies(UUID userId);

	/**
	 * Estadísticas de la colección (Fase 12): por hobby, altas por mes de los últimos 12
	 * meses (hasta {@code today}), terminados por año y reparto de la puntuación personal.
	 * @param hobbyId todo menos la lista de hobbies, solo de ese (ADR-297); null = todos
	 */
	Stats stats(UUID userId, UUID hobbyId, boolean publicView, java.time.LocalDate today);

	/**
	 * Lo hecho en un año (retos anuales, ADR-102): items añadidos a la colección, acabados
	 * ({@link TrackingStates#done}, por fecha de fin o, si no la tiene, de la última modificación),
	 * de ellos los completados del todo, y entradas y minutos del diario.
	 * @param hobbyId null = todos los hobbies
	 * @param contentTypes solo de esos tipos (el diario, siempre entero); vacío = todos
	 */
	YearCounts yearCounts(UUID userId, UUID hobbyId, java.util.Set<UUID> contentTypes, int year);

	default YearCounts yearCounts(UUID userId, UUID hobbyId, int year) {
		return yearCounts(userId, hobbyId, java.util.Set.of(), year);
	}

	record YearCounts(long added, long finished, long completed, long sessions, long minutes) {
	}

	/**
	 * Resumen público de un año («Tu año en HobbyCenter», ADR-103): solo lo que no es privado (items
	 * y entradas del diario), por hobby, con lo terminado ese año (hasta 12) y lo más anotado (hasta 5).
	 * @param hobbyId lo terminado y lo anotado, solo de ese (ADR-297); null = todos
	 */
	YearReview yearReview(UUID userId, UUID hobbyId, int year);

	record YearReview(List<HobbyYear> hobbies, List<Entry> finished, List<TopItem> mostLogged) {
	}

	record HobbyYear(UUID hobbyId, String slug, Map<String, String> name, String icon, String color, long added,
			long completed, long sessions, long minutes) {
	}

	record TopItem(Entry item, long sessions) {
	}

	/**
	 * Gasto y valor por periodos, para los widgets (ADR-194). Solo para su dueño.
	 * @param hobbyId null = todos; {@code period}: WEEK, MONTH o YEAR (otro valor, MONTH)
	 */
	MoneyTrend money(UUID userId, UUID hobbyId, String part, String period);

	/** @param previousCents lo gastado en el mismo tramo del anterior; {@code valueChangeCents} null si no se sabe */
	record MoneyTrend(String currency, String period, long spentCents, long previousCents, long valueCents,
			Long valueChangeCents, long paidCents, List<MoneyPoint> points) {
	}

	/** @param valueCents null si esos días no se apuntó */
	record MoneyPoint(java.time.LocalDate start, long spentCents, Long valueCents) {
	}

	/** Sets del catálogo que la persona ha completado (ADR-116), de un hobby o de todos (null). */
	long completedSets(UUID userId, UUID hobbyId);

	/**
	 * Items de {@code itemIds} que el usuario tiene en su colección (Marketplace, Fase 15),
	 * por id de item.
	 */
	Map<UUID, Owned> owned(UUID userId, java.util.Collection<UUID> itemIds);

	/** De {@code itemIds}, el estado de los que esa persona sigue. */
	java.util.Map<UUID, String> trackingStatuses(UUID userId, java.util.Collection<UUID> itemIds);

	/** @param condition estado físico ({@code MINT}, {@code GOOD}…); null si no lo indicó */
	record Owned(UUID userItemId, UUID itemId, UUID hobbyId, int quantity, String condition) {
	}

	/**
	 * Lo que la persona tiene en la colección con su precio de compra (ADR-197).
	 * @param itemId null = todo
	 */
	List<Purchase> purchases(UUID userId, UUID itemId);

	/** @param unitCents por copia; {@code day}, el de compra o, si no lo dijo, el de alta */
	record Purchase(UUID itemId, int quantity, long unitCents, String currency, java.time.LocalDate day) {
	}

	/** Todo lo que tiene en la colección de un hobby (null = todos), con las copias en cada idioma (ADR-323). */
	List<Holding> holdings(UUID userId, UUID hobbyId);

	/** @param unitCents lo que costó cada copia; null si no lo dijo. {@code languages}, idioma → copias */
	record Holding(UUID itemId, int quantity, Map<String, Integer> languages, Long unitCents, String currency,
			java.time.LocalDate day) {
	}

	/** Lo que vale ahora cada item, de los que se sabe (ADR-100). */
	Map<UUID, ItemValue> values(java.util.Collection<UUID> itemIds);

	record ItemValue(long unitCents, String currency) {
	}

	enum Kind {

		/** Con el estado de seguimiento indicado, los cambiados más recientemente primero. */
		TRACKING,
		/** En wishlist por prioridad. */
		WISHLIST,
		/** En colección, los añadidos más recientemente primero. */
		RECENT_COLLECTION

	}

	/** @param values importe en céntimos por moneda (vacío en vista pública) */
	record Summary(long collectionCount, long totalQuantity, long wishlistCount, long trackedCount,
			Map<String, Long> values, long hobbyCount) {
	}

	record Entry(UUID itemId, String title, String hobby, String contentType, String coverUrl, Integer wishlistPriority,
			String trackingStatus, Integer progressPercent, Instant since) {
	}

	record StatusCount(String code, Map<String, String> label, long count) {
	}

	/**
	 * @param addedPerMonth {@code yyyy-MM} → items añadidos a la colección (12 meses, con ceros)
	 * @param completedPerYear año → items con seguimiento {@code COMPLETED} terminados ese año
	 * @param ratings puntuación personal (1-10) → número de items
	 * @param valueByHobby id de hobby → moneda → céntimos pagados por lo que hay en la colección
	 * (precio × cantidad; vacío en vista pública)
	 * @param spentPerMonth {@code yyyy-MM} → moneda → céntimos, por fecha de compra (o de alta si
	 * no la tiene), últimos 12 meses (vacío en vista pública)
	 */
	record Stats(List<HobbyStats> hobbies, Map<String, Long> addedPerMonth, Map<Integer, Long> completedPerYear,
			Map<Integer, Long> ratings, Map<UUID, Map<String, Long>> valueByHobby,
			Map<String, Map<String, Long>> spentPerMonth) {
	}

	record HobbyStats(UUID hobbyId, String slug, Map<String, String> name, String icon, String color,
			long collectionCount, long wishlistCount, long trackedCount, long completedCount) {
	}

	record FollowedHobby(String slug, Map<String, String> name, String icon, String color) {
	}

}
