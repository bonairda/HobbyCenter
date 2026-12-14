package com.hobbycenter.collection.internal;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.ListCreated;
import com.hobbycenter.collection.internal.CollectionDtos.ListDetailView;
import com.hobbycenter.collection.internal.CollectionDtos.ListEntryView;
import com.hobbycenter.collection.internal.CollectionDtos.ListRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListSummaryView;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.web.ApiException;

/** Listas personalizadas: alta, edición, items ordenados y vista pública. */
@Service
@Transactional
class ListService {

	static final String MAX_LISTS = "lists.max_lists";

	static final String MAX_ITEMS_PER_LIST = "lists.max_items_per_list";

	private final UserListRepository lists;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final EntitlementService entitlements;

	private final UserDirectory users;

	private final ApplicationEventPublisher events;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final ContentGuard guard;

	private final SetService sets;

	ListService(UserListRepository lists, ItemRefs refs, HobbyRules rules, EntitlementService entitlements,
			UserDirectory users, ApplicationEventPublisher events, JdbcClient jdbc, Clock clock, ContentGuard guard,
			SetService sets) {
		this.guard = guard;
		this.sets = sets;
		this.lists = lists;
		this.refs = refs;
		this.rules = rules;
		this.entitlements = entitlements;
		this.users = users;
		this.events = events;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	List<ListSummaryView> myLists(UUID userId, UUID containingItem) {
		return summaries(lists.findByUser(userId), containingItem);
	}

	/** Listas públicas de otra persona (o todas si es la propia). */
	@Transactional(readOnly = true)
	List<ListSummaryView> userLists(String username, Optional<UUID> viewer) {
		PublicUser user = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		if (!users.canSee(user, viewer.orElse(null), user.showLists())) {
			throw ApiException.forbidden("private-content", "This section is private");
		}
		boolean own = viewer.map(user.id()::equals).orElse(false);
		return summaries(lists.findByUser(user.id())
			.stream()
			.filter(l -> own || l.getVisibility() == UserList.Visibility.PUBLIC)
			.toList(), null);
	}

	ListSummaryView create(UUID userId, ListRequest r) {
		entitlements.requireBelowLimit(userId, MAX_LISTS, lists.countByUser(userId));
		UserList list = new UserList(userId);
		apply(list, r);
		lists.saveAndFlush(list);
		published(list);
		sets.ownListBecameSet(userId, list.getId(), list.getHobbyId(), list.isSet());
		events.publishEvent(new ListCreated(userId, list.getId(), list.getName(),
				list.getVisibility() == UserList.Visibility.PUBLIC));
		return summaries(List.of(list), null).get(0);
	}

	ListSummaryView update(UUID userId, UUID listId, ListRequest r) {
		UserList list = own(userId, listId);
		apply(list, r);
		lists.saveAndFlush(list);
		published(list);
		sets.ownListBecameSet(userId, list.getId(), list.getHobbyId(), list.isSet());
		return summaries(List.of(list), null).get(0);
	}

	void delete(UUID userId, UUID listId) {
		own(userId, listId).markDeleted(clock.instant());
		sets.ownListBecameSet(userId, listId, null, false);
	}

	/** Vista de una lista: pública, o privada solo para su dueño. */
	@Transactional(readOnly = true)
	ListDetailView detail(UUID listId, Optional<UUID> viewer) {
		UserList list = lists.findLive(listId).orElseThrow(() -> ApiException.notFound("List"));
		PublicUser owner = users.byId(list.getUserId()).orElseThrow(() -> ApiException.notFound("List"));
		boolean mine = viewer.map(owner.id()::equals).orElse(false);
		if (!mine && (list.getVisibility() != UserList.Visibility.PUBLIC
				|| !users.canSee(owner, viewer.orElse(null), owner.showLists()))) {
			throw ApiException.notFound("List");
		}
		record Row(UUID itemId, int position, String note) {
		}
		List<Row> rows = jdbc.sql("SELECT item_id, position, note FROM user_list_items WHERE list_id = :l ORDER BY position, added_at")
			.param("l", listId)
			.query((rs, n) -> new Row(rs.getObject("item_id", UUID.class), rs.getInt("position"), rs.getString("note")))
			.list();
		Map<UUID, ItemSummary> items = refs.summaries(rows.stream().map(Row::itemId).toList());
		List<ListEntryView> entries = new ArrayList<>();
		int position = 1;
		for (Row row : rows) {
			ItemSummary item = items.get(row.itemId());
			if (item != null && (item.published() || mine)) {
				entries.add(new ListEntryView(position++, row.note(), refs.ref(item)));
			}
		}
		return new ListDetailView(list.getId(), list.getName(), list.getDescription(), list.getVisibility().name(),
				list.isRanked(), hobbySlug(list.getHobbyId()), owner.username(), owner.displayName(), mine, entries);
	}

	void addItem(UUID userId, UUID listId, UUID itemId, String note) {
		UserList list = own(userId, listId);
		ItemSummary item = refs.summaries(Set.of(itemId)).get(itemId);
		if (item == null || !item.published()) {
			throw ApiException.notFound("Item");
		}
		if (list.getHobbyId() != null && !list.getHobbyId().equals(item.hobbyId())) {
			throw ApiException.unprocessable("wrong-hobby", "The item belongs to another hobby");
		}
		String cleanNote = note == null || note.isBlank() ? null : note.trim();
		if (cleanNote != null && cleanNote.length() > 500) {
			throw ApiException.badRequest("validation", "note: maximum 500 characters");
		}
		boolean exists = jdbc.sql("SELECT count(*) > 0 FROM user_list_items WHERE list_id = :l AND item_id = :i")
			.param("l", listId)
			.param("i", itemId)
			.query(Boolean.class)
			.single();
		if (exists) {
			jdbc.sql("UPDATE user_list_items SET note = :n WHERE list_id = :l AND item_id = :i")
				.param("n", cleanNote)
				.param("l", listId)
				.param("i", itemId)
				.update();
		}
		else {
			entitlements.requireBelowLimit(userId, MAX_ITEMS_PER_LIST, count(listId));
			jdbc.sql("""
					INSERT INTO user_list_items (list_id, item_id, position, note)
					VALUES (:l, :i, (SELECT coalesce(max(position), 0) + 1 FROM user_list_items WHERE list_id = :l), :n)
					""").param("l", listId).param("i", itemId).param("n", cleanNote).update();
		}
		touch(list);
	}

	void removeItem(UUID userId, UUID listId, UUID itemId) {
		UserList list = own(userId, listId);
		jdbc.sql("DELETE FROM user_list_items WHERE list_id = :l AND item_id = :i")
			.param("l", listId)
			.param("i", itemId)
			.update();
		touch(list);
	}

	/** Nuevo orden: los ids indicados primero, en ese orden; el resto detrás. */
	void reorder(UUID userId, UUID listId, List<UUID> itemIds) {
		UserList list = own(userId, listId);
		List<UUID> current = jdbc.sql("SELECT item_id FROM user_list_items WHERE list_id = :l ORDER BY position, added_at")
			.param("l", listId)
			.query(UUID.class)
			.list();
		Set<UUID> order = new LinkedHashSet<>();
		itemIds.stream().filter(current::contains).forEach(order::add);
		order.addAll(current);
		int position = 1;
		for (UUID itemId : order) {
			jdbc.sql("UPDATE user_list_items SET position = :p WHERE list_id = :l AND item_id = :i")
				.param("p", position++)
				.param("l", listId)
				.param("i", itemId)
				.update();
		}
		touch(list);
	}

	private void touch(UserList list) {
		jdbc.sql("UPDATE user_lists SET updated_at = now() WHERE id = :id").param("id", list.getId()).update();
	}

	private long count(UUID listId) {
		return jdbc.sql("SELECT count(*) FROM user_list_items WHERE list_id = :l").param("l", listId).query(Long.class)
			.single();
	}

	private UserList own(UUID userId, UUID listId) {
		return lists.findLive(listId)
			.filter(l -> l.getUserId().equals(userId))
			.orElseThrow(() -> ApiException.notFound("List"));
	}

	private void apply(UserList list, ListRequest r) {
		String name = r.name() == null ? "" : r.name().trim();
		if (name.isEmpty() || name.length() > 100) {
			throw ApiException.badRequest("validation", "name: required, maximum 100 characters");
		}
		String description = r.description() == null || r.description().isBlank() ? null : r.description().trim();
		if (description != null && description.length() > 1000) {
			throw ApiException.badRequest("validation", "description: maximum 1000 characters");
		}
		UUID hobbyId = null;
		if (r.hobby() != null && !r.hobby().isBlank()) {
			hobbyId = rules.activeHobby(r.hobby()).map(HobbySummary::id).orElseThrow(() -> ApiException.notFound("Hobby"));
		}
		boolean set = r.set() == null ? list.isSet() : r.set();
		if (set && hobbyId == null) {
			throw ApiException.badRequest("validation", "hobby: a set needs a hobby");
		}
		UserList.Visibility visibility = r.visibility() == null ? UserList.Visibility.PUBLIC : r.visibility();
		// El nombre y la descripción se ven si es pública (y un set público sale en «Explorar»)
		if (visibility == UserList.Visibility.PUBLIC) {
			guard.check(list.getUserId(), ContentGuard.Kind.LIST, guardText(name, description));
		}
		list.update(hobbyId, name, description, visibility, r.ranked());
		list.setSet(set);
	}

	private static String guardText(String name, String description) {
		return description == null ? name : name + "\n" + description;
	}

	/** Tras guardar una lista pública: la revisión preventiva de moderación si toca. */
	private void published(UserList list) {
		if (list.getVisibility() == UserList.Visibility.PUBLIC) {
			guard.published(list.getUserId(), ContentGuard.Kind.LIST, list.getId(),
					guardText(list.getName(), list.getDescription()));
		}
	}

	private String hobbySlug(UUID hobbyId) {
		return hobbyId == null ? null : rules.activeHobby(hobbyId).map(HobbySummary::slug).orElse(null);
	}

	private List<ListSummaryView> summaries(List<UserList> userLists, UUID containingItem) {
		if (userLists.isEmpty()) {
			return List.of();
		}
		List<UUID> ids = userLists.stream().map(UserList::getId).toList();
		Map<UUID, Integer> counts = new HashMap<>();
		jdbc.sql("SELECT list_id, count(*) AS n FROM user_list_items WHERE list_id IN (:ids) GROUP BY list_id")
			.param("ids", ids)
			.query((rs, n) -> counts.put(rs.getObject("list_id", UUID.class), rs.getInt("n")))
			.list();
		Set<UUID> containing = containingItem == null ? Set.of()
				: Set.copyOf(jdbc.sql("SELECT list_id FROM user_list_items WHERE list_id IN (:ids) AND item_id = :i")
					.param("ids", ids)
					.param("i", containingItem)
					.query(UUID.class)
					.list());
		return userLists.stream()
			.map(l -> new ListSummaryView(l.getId(), l.getName(), l.getDescription(), l.getVisibility().name(),
					l.isRanked(), hobbySlug(l.getHobbyId()), counts.getOrDefault(l.getId(), 0),
					containingItem == null ? null : containing.contains(l.getId()), l.getUpdatedAt(), l.isSet()))
			.toList();
	}

}
