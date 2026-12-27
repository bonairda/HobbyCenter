package com.hobbycenter.collection.internal;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import com.hobbycenter.collection.CollectionEvents.ListShared;
import com.hobbycenter.collection.internal.CollectionDtos.ListAddedView;
import com.hobbycenter.collection.internal.CollectionDtos.ListDetailView;
import com.hobbycenter.collection.internal.CollectionDtos.ListEntryView;
import com.hobbycenter.collection.internal.CollectionDtos.ListPersonView;
import com.hobbycenter.collection.internal.CollectionDtos.ListRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListSummaryView;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.files.FileCatalog;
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

	private static final int MAX_SOURCES = 20;

	/** Listas de gente que sigues que se enseñan en Mis listas. */
	static final int FOLLOWING_MAX = 24;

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

	private final ListSharing sharing;

	ListService(UserListRepository lists, ItemRefs refs, HobbyRules rules, EntitlementService entitlements,
			UserDirectory users, ApplicationEventPublisher events, JdbcClient jdbc, Clock clock, ContentGuard guard,
			SetService sets, ListSharing sharing) {
		this.sharing = sharing;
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

	/** Las que otras personas comparten conmigo (ADR-141), con quién es cada una. */
	@Transactional(readOnly = true)
	List<ListSummaryView> sharedLists(UUID userId, UUID containingItem) {
		Map<UUID, ListSharing.Share> shares = sharing.sharedWith(userId);
		if (shares.isEmpty()) {
			return List.of();
		}
		Set<UUID> blocked = sharing.blocked(userId);
		List<UserList> visible = lists.findLiveByIds(shares.keySet())
			.stream()
			.filter(l -> !blocked.contains(l.getUserId()))
			.toList();
		return withOwners(visible, containingItem, id -> shares.get(id).canEdit());
	}

	/**
	 * Las de otras personas que me he guardado desde su enlace o su ficha: siguen saliendo mientras
	 * sean públicas (o me las compartan) y no haya un bloqueo entre las dos personas.
	 */
	@Transactional(readOnly = true)
	List<ListSummaryView> savedLists(UUID userId, UUID containingItem) {
		List<UUID> ids = sharing.saved(userId);
		if (ids.isEmpty()) {
			return List.of();
		}
		Set<UUID> blocked = sharing.blocked(userId);
		Map<UUID, UserList> found = new HashMap<>();
		lists.findLiveByIds(ids).forEach(l -> found.put(l.getId(), l));
		List<UserList> visible = ids.stream()
			.map(found::get)
			.filter(l -> l != null && !l.getUserId().equals(userId) && !blocked.contains(l.getUserId()))
			.filter(l -> l.getVisibility() == UserList.Visibility.PUBLIC
					|| sharing.access(l.getId(), l.getUserId(), userId).isPresent())
			.toList();
		return withOwners(visible, containingItem, id -> false);
	}

	/** Las públicas de la gente que sigo y que enseña sus listas, las últimas cambiadas primero. */
	@Transactional(readOnly = true)
	List<ListSummaryView> followingLists(UUID userId) {
		Set<UUID> people = new HashSet<>(sharing.following(userId));
		people.removeAll(sharing.blocked(userId));
		people.remove(userId);
		if (people.isEmpty()) {
			return List.of();
		}
		List<UserList> found = lists.findByUsersAndVisibility(people, UserList.Visibility.PUBLIC,
				org.springframework.data.domain.PageRequest.of(0, FOLLOWING_MAX));
		Map<UUID, PublicUser> owners = users.byIds(found.stream().map(UserList::getUserId).distinct().toList());
		List<UserList> shown = found.stream().filter(l -> {
			PublicUser owner = owners.get(l.getUserId());
			return owner != null && users.canSee(owner, userId, owner.showLists());
		}).toList();
		return withOwners(shown, null, id -> false).stream().filter(v -> v.itemCount() > 0).toList();
	}

	/** Resúmenes de listas de otras personas, con quién es cada una y si me dejan editarla. */
	private List<ListSummaryView> withOwners(List<UserList> others, UUID containingItem,
			java.util.function.Predicate<UUID> canEdit) {
		Map<UUID, PublicUser> owners = users.byIds(others.stream().map(UserList::getUserId).distinct().toList());
		Map<UUID, UserList> byId = new HashMap<>();
		others.forEach(l -> byId.put(l.getId(), l));
		return summaries(others.stream().filter(l -> owners.containsKey(l.getUserId())).toList(), containingItem)
			.stream()
			.map(v -> {
				PublicUser owner = owners.get(byId.get(v.id()).getUserId());
				return new ListSummaryView(v.id(), v.name(), v.description(), v.visibility(), v.ranked(), v.hobby(),
						v.itemCount(), v.containsItem(), v.updatedAt(), v.set(), canEdit.test(v.id()), 0,
						owner.username(), owner.displayName());
			})
			.toList();
	}

	/** Guardarme en Mis listas la lista de otra persona que puedo ver. */
	void save(UUID userId, UUID listId) {
		ListDetailView list = detail(listId, Optional.of(userId));
		if (list.mine()) {
			throw ApiException.unprocessable("cannot-target-self", "The list is already yours");
		}
		sharing.save(listId, userId);
	}

	void unsave(UUID userId, UUID listId) {
		sharing.unsave(listId, userId);
	}

	// --- Compartir (ADR-141): solo su dueño -----------------------------------------------------

	@Transactional(readOnly = true)
	List<ListPersonView> people(UUID userId, UUID listId) {
		own(userId, listId);
		List<ListSharing.Share> shares = sharing.people(listId);
		Map<UUID, PublicUser> found = users.byIds(shares.stream().map(ListSharing.Share::userId).toList());
		return shares.stream().filter(s -> found.containsKey(s.userId())).map(s -> {
			PublicUser u = found.get(s.userId());
			return new ListPersonView(u.username(), u.displayName(),
					u.avatarFileId() == null ? null : FileCatalog.thumbUrl(u.avatarFileId()), s.canEdit(), s.createdAt());
		}).toList();
	}

	List<ListPersonView> share(UUID userId, UUID listId, String username, boolean canEdit) {
		UserList list = own(userId, listId);
		sharing.share(userId, listId, username, canEdit)
			.ifPresent(to -> events.publishEvent(new ListShared(userId, to, listId, list.getName(), route(list))));
		return people(userId, listId);
	}

	List<ListPersonView> unshare(UUID userId, UUID listId, String username) {
		own(userId, listId);
		users.byUsername(username).ifPresent(u -> sharing.remove(listId, u.id()));
		return people(userId, listId);
	}

	/** Quitarse de una lista que le compartieron. */
	void leave(UUID userId, UUID listId) {
		sharing.remove(listId, userId);
	}

	/** Copia propia, privada y sin nadie más, de una lista que se puede ver. */
	ListSummaryView copy(UUID userId, UUID listId) {
		ListDetailView source = detail(listId, Optional.of(userId));
		UserList original = lists.findLive(listId).orElseThrow(() -> ApiException.notFound("List"));
		entitlements.requireBelowLimit(userId, MAX_LISTS, lists.countByUser(userId));
		if (!source.items().isEmpty()) {
			entitlements.requireBelowLimit(userId, MAX_ITEMS_PER_LIST, source.items().size() - 1L);
		}
		UserList copy = new UserList(userId);
		copy.update(original.getHobbyId(), original.getName(), original.getDescription(), UserList.Visibility.PRIVATE,
				original.isRanked());
		copy.setSet(original.isSet());
		lists.saveAndFlush(copy);
		for (ListEntryView e : source.items()) {
			jdbc.sql("INSERT INTO user_list_items (list_id, item_id, position, note) VALUES (:l, :i, :p, :n)")
				.param("l", copy.getId())
				.param("i", e.item().id())
				.param("p", e.position())
				.param("n", e.note())
				.update();
		}
		sets.ownListBecameSet(userId, copy.getId(), copy.getHobbyId(), copy.isSet());
		events.publishEvent(new ListCreated(userId, copy.getId(), copy.getName(), false));
		return summaries(List.of(copy), null).get(0);
	}

	private String route(UserList list) {
		String hobby = list.isSet() ? hobbySlug(list.getHobbyId()) : null;
		return hobby == null ? "/lists/" + list.getId() : "/h/" + hobby + "/lists/list:" + list.getId();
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

	ListSummaryView create(UUID userId, ListRequest r, List<UUID> from) {
		if (from.size() > MAX_SOURCES) {
			throw ApiException.badRequest("validation", "from: maximum " + MAX_SOURCES + " lists");
		}
		entitlements.requireBelowLimit(userId, MAX_LISTS, lists.countByUser(userId));
		UserList list = new UserList(userId);
		apply(list, r);
		lists.saveAndFlush(list);
		published(list);
		from.stream().distinct().forEach(source -> addAll(userId, list, source));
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
		// Las donaciones pendientes se cancelan: quien las daba dice si aún las tiene (ADR-168)
		record Open(UUID id, UUID donorId, UUID itemId) {
		}
		jdbc.sql("""
				UPDATE list_donations SET status = 'CANCELLED', cancelled_by = :u, resolved_at = now()
				WHERE list_id = :l AND status = 'PENDING' RETURNING id, donor_id, item_id
				""")
			.param("u", userId)
			.param("l", listId)
			.query((rs, n) -> new Open(rs.getObject("id", UUID.class), rs.getObject("donor_id", UUID.class),
					rs.getObject("item_id", UUID.class)))
			.list()
			.forEach(o -> {
				ItemSummary item = refs.summaries(Set.of(o.itemId())).get(o.itemId());
				events.publishEvent(new com.hobbycenter.collection.CollectionEvents.DonationCancelled(o.donorId(), userId,
						o.id(), item == null ? "" : ItemRefs.title(item), "/lists", true));
			});
	}

	/** Vista de una lista: pública, o privada para su dueño y para quien la tenga compartida. */
	@Transactional(readOnly = true)
	ListDetailView detail(UUID listId, Optional<UUID> viewer) {
		UserList list = lists.findLive(listId).orElseThrow(() -> ApiException.notFound("List"));
		PublicUser owner = users.byId(list.getUserId()).orElseThrow(() -> ApiException.notFound("List"));
		boolean mine = viewer.map(owner.id()::equals).orElse(false);
		Optional<ListSharing.Share> share = mine ? Optional.empty()
				: sharing.access(listId, owner.id(), viewer.orElse(null));
		if (!mine && share.isEmpty() && !reachable(list, owner, viewer)) {
			throw ApiException.notFound("List");
		}
		record Row(UUID itemId, int position, String note, UUID addedBy) {
		}
		List<Row> rows = jdbc.sql("SELECT item_id, position, note, added_by FROM user_list_items WHERE list_id = :l ORDER BY position, added_at")
			.param("l", listId)
			.query((rs, n) -> new Row(rs.getObject("item_id", UUID.class), rs.getInt("position"), rs.getString("note"),
					rs.getObject("added_by", UUID.class)))
			.list();
		Map<UUID, ItemSummary> items = refs.summaries(rows.stream().map(Row::itemId).toList());
		// Solo lo ve quien participa en la lista: en una pública no se dice quién más la edita
		Map<UUID, PublicUser> authors = mine || share.isPresent()
				? users.byIds(rows.stream().map(Row::addedBy).filter(java.util.Objects::nonNull).distinct().toList())
				: Map.of();
		List<ListEntryView> entries = new ArrayList<>();
		int position = 1;
		for (Row row : rows) {
			ItemSummary item = items.get(row.itemId());
			if (item != null && (item.published() || mine)) {
				entries.add(new ListEntryView(position++, row.note(), refs.ref(item),
						row.addedBy() == null || !authors.containsKey(row.addedBy()) ? null
								: authors.get(row.addedBy()).username(),
						refs.facts(item)));
			}
		}
		return new ListDetailView(list.getId(), list.getName(), list.getDescription(), list.getVisibility().name(),
				list.isRanked(), hobbySlug(list.getHobbyId()), owner.username(), owner.displayName(), mine, entries,
				mine || share.map(ListSharing.Share::canEdit).orElse(false), share.isPresent(),
				!mine && sharing.isSaved(listId, viewer.orElse(null)));
	}

	/**
	 * Una lista pública se abre con su enlace: quien tiene cuenta la ve aunque el perfil de su dueño
	 * sea privado o solo de amigos, salvo que haya un bloqueo entre los dos. Sin sesión siguen
	 * mandando los ajustes del perfil.
	 */
	private boolean reachable(UserList list, PublicUser owner, Optional<UUID> viewer) {
		if (list.getVisibility() != UserList.Visibility.PUBLIC) {
			return false;
		}
		return viewer.map(v -> !sharing.blocked(v).contains(owner.id()))
			.orElseGet(() -> users.canSee(owner, null, owner.showLists()));
	}

	void addItem(UUID userId, UUID listId, UUID itemId, String note) {
		UserList list = editable(userId, listId);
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
			entitlements.requireBelowLimit(list.getUserId(), MAX_ITEMS_PER_LIST, count(listId));
			jdbc.sql("""
					INSERT INTO user_list_items (list_id, item_id, position, note, added_by)
					VALUES (:l, :i, (SELECT coalesce(max(position), 0) + 1 FROM user_list_items WHERE list_id = :l), :n, :u)
					""").param("l", listId).param("u", userId).param("i", itemId).param("n", cleanNote).update();
		}
		touch(list);
	}

	/** Todo lo de otra lista que puede ver, al final y sin repetir (ADR-146). */
	ListAddedView addFrom(UUID userId, UUID listId, UUID sourceId) {
		UserList list = editable(userId, listId);
		if (listId.equals(sourceId)) {
			throw ApiException.badRequest("validation", "sourceId: must be another list");
		}
		// Dos a la vez no pueden pasarse del límite ni repetir posiciones
		jdbc.sql("SELECT id FROM user_lists WHERE id = :id FOR UPDATE").param("id", listId).query(UUID.class).single();
		return addAll(userId, list, sourceId);
	}

	private ListAddedView addAll(UUID userId, UserList list, UUID sourceId) {
		ListDetailView source = detail(sourceId, Optional.of(userId));
		Map<UUID, ItemSummary> items = refs.summaries(source.items().stream().map(e -> e.item().id()).toList());
		Set<UUID> present = new HashSet<>(
				jdbc.sql("SELECT item_id FROM user_list_items WHERE list_id = :l").param("l", list.getId()).query(UUID.class)
					.list());
		int before = present.size();
		List<ListEntryView> added = source.items().stream().filter(e -> {
			ItemSummary item = items.get(e.item().id());
			return item != null && item.published()
					&& (list.getHobbyId() == null || list.getHobbyId().equals(item.hobbyId())) && present.add(item.id());
		}).toList();
		if (!added.isEmpty()) {
			entitlements.requireBelowLimit(list.getUserId(), MAX_ITEMS_PER_LIST, before + added.size() - 1L);
			// Las notas de una lista privada no acaban en una pública
			boolean notes = list.getVisibility() == UserList.Visibility.PRIVATE
					|| UserList.Visibility.PUBLIC.name().equals(source.visibility());
			int position = jdbc.sql("SELECT coalesce(max(position), 0) FROM user_list_items WHERE list_id = :l")
				.param("l", list.getId())
				.query(Integer.class)
				.single();
			for (ListEntryView e : added) {
				jdbc.sql("INSERT INTO user_list_items (list_id, item_id, position, note, added_by) VALUES (:l, :i, :p, :n, :u)")
					.param("u", userId)
					.param("l", list.getId())
					.param("i", e.item().id())
					.param("p", ++position)
					.param("n", notes ? e.note() : null)
					.update();
			}
			touch(list);
		}
		return new ListAddedView(added.size(), source.items().size() - added.size());
	}

	void removeItem(UUID userId, UUID listId, UUID itemId) {
		UserList list = editable(userId, listId);
		jdbc.sql("DELETE FROM user_list_items WHERE list_id = :l AND item_id = :i")
			.param("l", listId)
			.param("i", itemId)
			.update();
		touch(list);
	}

	/** Nuevo orden: los ids indicados primero, en ese orden; el resto detrás. */
	void reorder(UUID userId, UUID listId, List<UUID> itemIds) {
		UserList list = editable(userId, listId);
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

	/** Suya, o compartida con permiso para editar. */
	private UserList editable(UUID userId, UUID listId) {
		return lists.findLive(listId)
			.filter(l -> l.getUserId().equals(userId)
					|| sharing.access(listId, l.getUserId(), userId).map(ListSharing.Share::canEdit).orElse(false))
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
		Map<UUID, Integer> people = sharing.counts(ids);
		return userLists.stream()
			.map(l -> new ListSummaryView(l.getId(), l.getName(), l.getDescription(), l.getVisibility().name(),
					l.isRanked(), hobbySlug(l.getHobbyId()), counts.getOrDefault(l.getId(), 0),
					containingItem == null ? null : containing.contains(l.getId()), l.getUpdatedAt(), l.isSet(),
					true, people.getOrDefault(l.getId(), 0), null, null))
			.toList();
	}

}
