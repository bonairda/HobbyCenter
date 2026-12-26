package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/**
 * Gente con tus gustos (ADR-193): a quién descubrir en un hobby, qué tienes en común con alguien y
 * quién de los tuyos tiene o sigue un item. Solo cuenta lo que cada persona enseña: su colección
 * visible, sin sus items privados, y perfiles que se pueden ver (sin bloqueos).
 */
@Service
@Transactional(readOnly = true)
class PeopleService {

	static final int MAX_PEOPLE = 12;

	/** Portadas de lo que se tiene en común. */
	static final int PREVIEW = 4;

	/** Candidatos que se miran antes de descartar a quien no se puede ver. */
	private static final int CANDIDATES = 60;

	/** Lo que se enseña de una persona: lo que tiene o sigue, sin lo que marcó como privado. */
	private static final String SHOWN = "deleted_at IS NULL AND (in_collection OR tracking_status IS NOT NULL)"
			+ " AND (visibility IS NULL OR visibility <> 'PRIVATE')";

	/** @param shared cuántos items tenemos los dos en ese hobby */
	record Alike(PublicUser user, int shared, List<CollectionItemRef> items) {
	}

	record CommonHobby(String slug, int shared) {
	}

	record Common(int shared, List<CommonHobby> hobbies, List<CollectionItemRef> items) {
	}

	/** @param status nombre del estado de seguimiento, si lo sigue */
	record FriendItem(PublicUser user, boolean owns, boolean wants, String status, Integer rating) {
	}

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final ItemCatalog items;

	PeopleService(JdbcClient jdbc, UserDirectory users, SocialGraph graph, ItemRefs refs, HobbyRules rules,
			ItemCatalog items) {
		this.jdbc = jdbc;
		this.users = users;
		this.graph = graph;
		this.refs = refs;
		this.rules = rules;
		this.items = items;
	}

	/** Personas a las que aún no sigo con más items en común en un hobby (y su sección, si se divide). */
	List<Alike> alike(UUID me, String hobby, String section) {
		UUID hobbyId = rules.activeHobby(hobby).map(HobbySummary::id).orElseThrow(() -> ApiException.notFound("Hobby"));
		Collection<UUID> mine = jdbc
			.sql("SELECT item_id FROM user_items WHERE user_id = :u AND hobby_id = :h AND deleted_at IS NULL"
					+ " AND (in_collection OR tracking_status IS NOT NULL OR in_wishlist) LIMIT 5000")
			.param("u", me)
			.param("h", hobbyId)
			.query(UUID.class)
			.list();
		if (section != null && !section.isBlank() && !mine.isEmpty()) {
			mine = items.inSection(mine, section);
		}
		if (mine.isEmpty()) {
			return List.of();
		}
		Set<UUID> known = new HashSet<>(graph.following(me));
		known.addAll(graph.friends(me));
		known.addAll(graph.blockedEitherWay(me));
		known.add(me);
		Map<UUID, List<UUID>> found = new LinkedHashMap<>();
		Map<UUID, Integer> counts = new HashMap<>();
		jdbc.sql("SELECT user_id, count(*) AS n, (array_agg(item_id ORDER BY item_id))[1\\:" + PREVIEW + "] AS some"
				+ " FROM user_items WHERE item_id IN (:items) AND user_id NOT IN (:known) AND " + SHOWN
				+ " GROUP BY user_id ORDER BY n DESC, user_id LIMIT " + CANDIDATES)
			.param("items", mine)
			.param("known", known)
			.query((rs, n) -> {
				UUID user = rs.getObject("user_id", UUID.class);
				counts.put(user, rs.getInt("n"));
				return found.put(user, List.of((UUID[]) rs.getArray("some").getArray()));
			})
			.list();
		Map<UUID, PublicUser> people = users.byIds(found.keySet());
		Set<UUID> viewable = users.viewable(people.values(), me);
		List<UUID> chosen = found.keySet()
			.stream()
			.filter(u -> viewable.contains(u) && people.get(u).showCollection())
			.limit(MAX_PEOPLE)
			.toList();
		Map<UUID, ItemSummary> covers = refs
			.summaries(chosen.stream().flatMap(u -> found.get(u).stream()).distinct().toList());
		return chosen.stream().map(u -> new Alike(people.get(u), counts.get(u), shown(found.get(u), covers))).toList();
	}

	/** Lo que tengo en común con alguien, por hobby. Vacío si no enseña su colección. */
	Common common(UUID me, String username) {
		PublicUser other = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		if (other.id().equals(me) || !users.canSee(other, me, other.showCollection())) {
			return new Common(0, List.of(), List.of());
		}
		record Row(UUID item, UUID hobby) {
		}
		List<Row> rows = jdbc.sql("SELECT item_id, hobby_id FROM user_items WHERE user_id = :o AND " + SHOWN + """
				 AND item_id IN (SELECT item_id FROM user_items WHERE user_id = :me AND deleted_at IS NULL
				                  AND (in_collection OR tracking_status IS NOT NULL))
				ORDER BY updated_at DESC LIMIT 2000
				""")
			.param("o", other.id())
			.param("me", me)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list();
		Map<String, Integer> byHobby = new LinkedHashMap<>();
		List<UUID> ids = new ArrayList<>();
		for (Row r : rows) {
			rules.activeHobby(r.hobby()).ifPresent(h -> {
				byHobby.merge(h.slug(), 1, Integer::sum);
				ids.add(r.item());
			});
		}
		List<UUID> some = ids.subList(0, Math.min(ids.size(), PREVIEW * 2));
		return new Common(ids.size(),
				byHobby.entrySet()
					.stream()
					.sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
					.map(e -> new CommonHobby(e.getKey(), e.getValue()))
					.toList(),
				shown(some, refs.summaries(some)));
	}

	/** Amigos y personas que sigo que tienen, quieren o siguen un item. */
	List<FriendItem> friendsWith(UUID me, UUID itemId) {
		Set<UUID> mine = new HashSet<>(graph.friends(me));
		mine.addAll(graph.following(me));
		mine.removeAll(graph.blockedEitherWay(me));
		ItemSummary item = items.find(List.of(itemId)).get(itemId);
		if (mine.isEmpty() || item == null) {
			return List.of();
		}
		record Row(UUID user, boolean owns, boolean wants, String status, Integer rating) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT user_id, in_collection, in_wishlist, tracking_status, personal_rating FROM user_items
				WHERE item_id = :i AND user_id IN (:people) AND deleted_at IS NULL
				  AND (visibility IS NULL OR visibility <> 'PRIVATE')
				ORDER BY updated_at DESC LIMIT 50
				""")
			.param("i", itemId)
			.param("people", mine)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getBoolean(3), rs.getString(4),
					rs.getObject(5, Integer.class)))
			.list();
		Map<UUID, PublicUser> people = users.byIds(rows.stream().map(Row::user).toList());
		Map<String, String> states = states(item);
		List<FriendItem> out = new ArrayList<>();
		for (Row r : rows) {
			PublicUser u = people.get(r.user());
			if (u == null || !users.canViewProfile(u, me)) {
				continue;
			}
			boolean owns = r.owns() && u.showCollection();
			boolean wants = r.wants() && u.showWishlist();
			String status = r.status() == null || !u.showCollection() ? null : states.getOrDefault(r.status(), r.status());
			if (owns || wants || status != null) {
				out.add(new FriendItem(u, owns, wants, status, u.showCollection() ? r.rating() : null));
			}
		}
		return out;
	}

	private Map<String, String> states(ItemSummary item) {
		Map<String, String> out = new HashMap<>();
		rules.activeHobby(item.hobbyId())
			.ifPresent(h -> rules
				.trackingStates(h, rules.contentType(item.contentTypeId()).map(t -> t.code()).orElse(null))
				.forEach(s -> out.put(s.code(), I18n.resolve(s.label()))));
		return out;
	}

	private List<CollectionItemRef> shown(List<UUID> ids, Map<UUID, ItemSummary> found) {
		return ids.stream().map(found::get).filter(i -> i != null && i.published()).map(refs::ref).toList();
	}

}
