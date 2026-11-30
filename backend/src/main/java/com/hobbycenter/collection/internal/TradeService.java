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
	record Suggestions(int offering, int wishing, List<Match> matches) {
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
		if (wishing.isEmpty() || offering.isEmpty()) {
			return new Suggestions(offering.size(), wishing.size(), List.of());
		}
		// Quién ofrece algo que quiero
		Map<UUID, Set<UUID>> theyHave = pairs("""
				SELECT user_id, item_id FROM user_items
				WHERE for_trade AND in_collection AND deleted_at IS NULL AND (visibility IS NULL OR visibility <> 'PRIVATE')
				  AND item_id IN (:items) AND user_id <> :u
				""", wishing, me, null);
		if (theyHave.isEmpty()) {
			return new Suggestions(offering.size(), wishing.size(), List.of());
		}
		// De esas personas, quién quiere algo que ofrezco
		Map<UUID, Set<UUID>> theyWant = pairs("""
				SELECT user_id, item_id FROM user_items
				WHERE in_wishlist AND deleted_at IS NULL AND (visibility IS NULL OR visibility <> 'PRIVATE')
				  AND item_id IN (:items) AND user_id IN (:people)
				""", offering, me, theyHave.keySet());
		Set<UUID> mutual = new HashSet<>(theyHave.keySet());
		mutual.retainAll(theyWant.keySet());
		Map<UUID, PublicUser> people = users.byIds(mutual);
		Set<UUID> itemIds = new LinkedHashSet<>();
		mutual.forEach(u -> {
			itemIds.addAll(theyHave.get(u));
			itemIds.addAll(theyWant.get(u));
		});
		Map<UUID, ItemSummary> items = refs.summaries(itemIds);
		Map<UUID, CollectionItemRef> refCache = new HashMap<>();
		List<Match> matches = new ArrayList<>();
		for (UUID u : mutual) {
			PublicUser p = people.get(u);
			if (p == null || !p.showCollection() || !p.showWishlist() || !users.canViewProfile(p, me)) {
				continue;
			}
			List<CollectionItemRef> have = refsOf(theyHave.get(u), items, refCache);
			List<CollectionItemRef> want = refsOf(theyWant.get(u), items, refCache);
			if (!have.isEmpty() && !want.isEmpty()) {
				matches.add(new Match(p, have, want));
			}
		}
		matches.sort(Comparator.<Match>comparingInt(m -> -Math.min(m.theyHave().size(), m.theyWant().size()))
			.thenComparingInt(m -> -(m.theyHave().size() + m.theyWant().size()))
			.thenComparing(m -> m.user().username()));
		return new Suggestions(offering.size(), wishing.size(),
				matches.size() > MAX_MATCHES ? matches.subList(0, MAX_MATCHES) : matches);
	}

	private Map<UUID, Set<UUID>> pairs(String sql, List<UUID> items, UUID me, Set<UUID> people) {
		var q = jdbc.sql(sql).param("items", items);
		q = people == null ? q.param("u", me) : q.param("people", people);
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
