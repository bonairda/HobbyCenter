package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Intercambios sugeridos (ADR-104): se cruzan las copias que cada persona ofrece para intercambiar
 * con las listas de deseos. Una sugerencia es mutua: la otra persona tiene algo que yo quiero y quiere
 * algo que yo ofrezco. Solo cuentan los items no privados de quien muestra su colección y su lista
 * de deseos y cuyo perfil puedo ver (sin bloqueos).
 */
@Service
@Transactional(readOnly = true)
public class TradeService {

	static final int MAX_MATCHES = 50;

	record Match(PublicUser user, List<CollectionItemRef> theyHave, List<CollectionItemRef> theyWant) {
	}

	/** @param offering cuántas copias ofrezco; {@code wishing}: cuántos items quiero */
	/** @param oneWay personas con algo que quiero (o que quieren algo mío) sin que sea en los dos sentidos */
	record Suggestions(int offering, int wishing, List<Match> matches, List<Match> oneWay) {
	}

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final ItemRefs refs;

	private final HobbyRules rules;

	TradeService(JdbcClient jdbc, UserDirectory users, ItemRefs refs, HobbyRules rules) {
		this.jdbc = jdbc;
		this.users = users;
		this.refs = refs;
		this.rules = rules;
	}

	Suggestions suggestions(UUID me, String hobby) {
		UUID hobbyId = hobby == null || hobby.isBlank() ? null
				: rules.activeHobby(hobby).map(HobbySummary::id).orElseThrow(() -> ApiException.notFound("Hobby"));
		String hobbyFilter = hobbyId == null ? "" : " AND hobby_id = :h";
		Map<String, Object> mine = new HashMap<>();
		mine.put("u", me);
		if (hobbyId != null) {
			mine.put("h", hobbyId);
		}
		List<UUID> wishing = jdbc.sql("SELECT item_id FROM user_items WHERE user_id = :u AND in_wishlist AND deleted_at IS NULL"
				+ hobbyFilter).params(mine).query(UUID.class).list();
		List<UUID> offering = jdbc.sql("SELECT item_id FROM user_items WHERE user_id = :u AND for_trade AND in_collection AND deleted_at IS NULL"
				+ hobbyFilter).params(mine).query(UUID.class).list();
		if (wishing.isEmpty() && offering.isEmpty()) {
			return new Suggestions(0, 0, List.of(), List.of());
		}
		// Quién ofrece algo que quiero
		Map<UUID, Set<UUID>> theyHave = wishing.isEmpty() ? Map.of() : pairs("""
				SELECT user_id, item_id FROM user_items
				WHERE for_trade AND in_collection AND deleted_at IS NULL AND (visibility IS NULL OR visibility <> 'PRIVATE')
				  AND item_id IN (:items) AND user_id <> :u
				""", wishing, me);
		// Quién quiere algo que ofrezco
		Map<UUID, Set<UUID>> theyWant = offering.isEmpty() ? Map.of() : pairs("""
				SELECT user_id, item_id FROM user_items
				WHERE in_wishlist AND deleted_at IS NULL AND (visibility IS NULL OR visibility <> 'PRIVATE')
				  AND item_id IN (:items) AND user_id <> :u
				""", offering, me);
		Set<UUID> all = new HashSet<>(theyHave.keySet());
		all.addAll(theyWant.keySet());
		Map<UUID, PublicUser> people = users.byIds(all);
		Set<UUID> itemIds = new LinkedHashSet<>();
		all.forEach(u -> {
			itemIds.addAll(theyHave.getOrDefault(u, Set.of()));
			itemIds.addAll(theyWant.getOrDefault(u, Set.of()));
		});
		Map<UUID, ItemSummary> items = refs.summaries(itemIds);
		Map<UUID, CollectionItemRef> refCache = new HashMap<>();
		List<Match> matches = new ArrayList<>();
		List<Match> oneWay = new ArrayList<>();
		for (UUID u : all) {
			PublicUser p = people.get(u);
			if (p == null || !users.canViewProfile(p, me)) {
				continue;
			}
			// Cada lado solo si la persona lo enseña
			List<CollectionItemRef> have = p.showCollection()
					? refsOf(theyHave.getOrDefault(u, Set.of()), items, refCache) : List.of();
			List<CollectionItemRef> want = p.showWishlist()
					? refsOf(theyWant.getOrDefault(u, Set.of()), items, refCache) : List.of();
			if (!have.isEmpty() && !want.isEmpty()) {
				matches.add(new Match(p, have, want));
			}
			else if (!have.isEmpty() || !want.isEmpty()) {
				oneWay.add(new Match(p, have, want));
			}
		}
		Comparator<Match> best = Comparator.<Match>comparingInt(m -> -Math.min(m.theyHave().size(), m.theyWant().size()))
			.thenComparingInt(m -> -(m.theyHave().size() + m.theyWant().size()))
			.thenComparing(m -> m.user().username());
		matches.sort(best);
		// Primero quien tiene algo que quiero
		oneWay.sort(Comparator.<Match>comparingInt(m -> m.theyHave().isEmpty() ? 1 : 0).thenComparing(best));
		return new Suggestions(offering.size(), wishing.size(), first(matches), first(oneWay));
	}

	private static List<Match> first(List<Match> list) {
		return list.size() > MAX_MATCHES ? list.subList(0, MAX_MATCHES) : list;
	}

	private Map<UUID, Set<UUID>> pairs(String sql, List<UUID> items, UUID me) {
		var q = jdbc.sql(sql).param("items", items).param("u", me);
		Map<UUID, Set<UUID>> out = new HashMap<>();
		q.query((rs, n) -> out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new LinkedHashSet<>())
			.add(rs.getObject(2, UUID.class))).list();
		return out;
	}

	private List<CollectionItemRef> refsOf(Set<UUID> ids, Map<UUID, ItemSummary> items,
			Map<UUID, CollectionItemRef> cache) {
		return ids.stream()
			.map(items::get)
			.filter(i -> i != null && i.published() && rules.activeHobby(i.hobbyId()).isPresent())
			.map(i -> cache.computeIfAbsent(i.id(), k -> refs.ref(i)))
			.collect(Collectors.toList());
	}

}
