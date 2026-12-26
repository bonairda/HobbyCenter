package com.hobbycenter.collection.internal;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.cache.ShortMemory;
import com.hobbycenter.shared.web.ApiException;

/**
 * «Te puede interesar» (Fase 18, ADR-064): sin modelos de lenguaje. Se buscan los usuarios cuyas
 * colecciones del hobby más coinciden con la tuya y se proponen los items que ellos tienen y tú
 * no; un item solo se propone si lo tienen al menos dos de esos usuarios (así no se deduce la
 * colección de nadie). Sin coincidencias, los más coleccionados del hobby.
 */
@Service
@Transactional(readOnly = true)
class RecommendationService {

	private static final int PEERS = 200;

	private static final int SECTION_CANDIDATES = 500;

	private final JdbcClient jdbc;

	private final HobbyCatalog catalog;

	private final ItemRefs refs;

	private final ItemCatalog items;

	/** Lo más coleccionado es igual para todos: contarlo recorre las colecciones enteras (ADR-305). */
	private final ShortMemory<UUID, List<UUID>> mostCollected;

	private final ShortMemory<UUID, List<UUID>> mostWanted;

	RecommendationService(JdbcClient jdbc, HobbyCatalog catalog, ItemRefs refs, ItemCatalog items,
			@Value("${hobbycenter.catalog.search-memory:10m}") Duration memory) {
		this.mostCollected = new ShortMemory<>(memory);
		this.mostWanted = new ShortMemory<>(memory);
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.refs = refs;
		this.items = items;
	}

	/**
	 * Los items más coleccionados de un hobby (onboarding, ADR-081). Sin datos de uso todavía,
	 * lista vacía (la pantalla recurre al catálogo). Con sesión, sin los que ya tiene.
	 */
	@Transactional(readOnly = true)
	List<CollectionItemRef> popular(String hobby, UUID viewer, int limit) {
		UUID hobbyId = catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		int size = Math.clamp(limit, 1, 24);
		List<UUID> ids = notMine(mostWanted.get(hobbyId, () -> top(hobbyId, true)), viewer, size * 2);
		Map<UUID, ItemSummary> summaries = refs.summaries(ids);
		return ids.stream().map(summaries::get).filter(s -> s != null && s.published()).limit(size).map(refs::ref).toList();
	}

	/** @param section sección del hobby (p. ej. un juego de cartas, ADR-124); null = todas */
	List<CollectionItemRef> forUser(UUID userId, String hobby, String section, int limit) {
		UUID hobbyId = catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		int size = Math.clamp(limit, 1, 24);
		boolean bySection = section != null && !section.isBlank();
		// Se piden de más: algunos pueden no estar publicados o ser de otra sección
		int candidates = bySection ? SECTION_CANDIDATES : size * 2;
		List<UUID> ids = jdbc.sql("""
				WITH mine AS (
				  SELECT item_id FROM user_items
				  WHERE user_id = :user AND hobby_id = :hobby AND deleted_at IS NULL AND (in_collection OR in_wishlist)
				), peers AS (
				  SELECT ui.user_id, count(*) AS shared FROM user_items ui JOIN mine m ON m.item_id = ui.item_id
				  WHERE ui.user_id <> :user AND ui.in_collection AND ui.deleted_at IS NULL
				  GROUP BY ui.user_id ORDER BY shared DESC LIMIT :peers
				)
				SELECT ui.item_id FROM user_items ui JOIN peers p ON p.user_id = ui.user_id
				WHERE ui.hobby_id = :hobby AND ui.in_collection AND ui.deleted_at IS NULL
				  AND NOT EXISTS (SELECT 1 FROM user_items o WHERE o.user_id = :user AND o.item_id = ui.item_id AND o.deleted_at IS NULL)
				  AND NOT EXISTS (SELECT 1 FROM recommendation_dismissals d WHERE d.user_id = :user AND d.item_id = ui.item_id)
				GROUP BY ui.item_id
				HAVING count(DISTINCT ui.user_id) >= 2
				ORDER BY sum(p.shared) DESC, count(DISTINCT ui.user_id) DESC, ui.item_id
				LIMIT :limit
				""")
			.param("user", userId)
			.param("hobby", hobbyId)
			.param("peers", PEERS)
			.param("limit", candidates)
			.query(UUID.class)
			.list();
		if (ids.size() < size) {
			List<UUID> popular = notMine(mostCollected.get(hobbyId, () -> top(hobbyId, false)), userId, candidates);
			ids = java.util.stream.Stream.concat(ids.stream(), popular.stream()).distinct().toList();
		}
		if (bySection) {
			java.util.Set<UUID> in = items.inSection(ids, section);
			ids = ids.stream().filter(in::contains).limit(size * 2L).toList();
		}
		Map<UUID, ItemSummary> summaries = refs.summaries(ids);
		return ids.stream()
			.map(summaries::get)
			.filter(s -> s != null && s.published())
			.limit(size)
			.map(refs::ref)
			.toList();
	}

	/** «No me interesa»: ese item no se le vuelve a proponer (ADR-328). */
	@Transactional
	void dismiss(UUID userId, UUID itemId) {
		if (refs.summaries(Set.of(itemId)).isEmpty()) {
			throw ApiException.notFound("Item");
		}
		jdbc.sql("INSERT INTO recommendation_dismissals (user_id, item_id) VALUES (:u, :i) ON CONFLICT DO NOTHING")
			.param("u", userId)
			.param("i", itemId)
			.update();
	}

	@Transactional
	void restore(UUID userId, UUID itemId) {
		jdbc.sql("DELETE FROM recommendation_dismissals WHERE user_id = :u AND item_id = :i")
			.param("u", userId)
			.param("i", itemId)
			.update();
	}

	/** Los {@value #SECTION_CANDIDATES} que tiene más gente. Sin contar deseos, los que tienen al menos dos personas. */
	private List<UUID> top(UUID hobbyId, boolean wishlistToo) {
		return jdbc.sql("SELECT item_id FROM user_items WHERE hobby_id = :hobby AND deleted_at IS NULL AND "
				+ (wishlistToo ? "(in_collection OR in_wishlist) GROUP BY item_id"
						: "in_collection GROUP BY item_id HAVING count(*) >= 2")
				+ " ORDER BY count(*) DESC, item_id LIMIT " + SECTION_CANDIDATES)
			.param("hobby", hobbyId)
			.query(UUID.class)
			.list();
	}

	private List<UUID> notMine(List<UUID> ids, UUID user, int limit) {
		if (ids.isEmpty()) {
			return ids;
		}
		Set<UUID> mine = user == null ? Set.of()
				: new HashSet<>(jdbc
					.sql("""
							SELECT item_id FROM user_items WHERE user_id = :user AND item_id IN (:ids) AND deleted_at IS NULL
							UNION SELECT item_id FROM recommendation_dismissals WHERE user_id = :user AND item_id IN (:ids)
							""")
					.param("user", user)
					.param("ids", ids)
					.query(UUID.class)
					.list());
		return ids.stream().filter(id -> !mine.contains(id)).limit(limit).toList();
	}

}
