package com.hobbycenter.social.internal;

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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.ListCatalog;
import com.hobbycenter.community.CommunityCatalog;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.social.SocialEvents.ActivityCommented;
import com.hobbycenter.social.SocialEvents.ActivityReacted;
import com.hobbycenter.social.SocialEvents.UserMentioned;
import com.hobbycenter.social.internal.ActivityStore.Activity;
import com.hobbycenter.social.internal.ActivityStore.Comment;
import com.hobbycenter.social.internal.SocialDtos.ActivityItemRef;
import com.hobbycenter.social.internal.SocialDtos.ActivityListRef;
import com.hobbycenter.social.internal.SocialDtos.ActivityPage;
import com.hobbycenter.social.internal.SocialDtos.ActivityTopicRef;
import com.hobbycenter.social.internal.SocialDtos.ActivityView;
import com.hobbycenter.social.internal.SocialDtos.CommentView;
import com.hobbycenter.social.internal.SocialDtos.UserRef;

/**
 * Feed, actividad de un usuario, comentarios y reacciones. La visibilidad se decide
 * al leer (ADR-044): bloqueos en cualquier sentido, privacidad del perfil (PUBLIC /
 * FRIENDS / PRIVATE), la sección correspondiente (colección, wishlist, listas) y si el
 * item estaba marcado como privado; así un cambio de privacidad se aplica también a
 * la actividad pasada.
 */
@Service
@Transactional
class ActivityService {

	static final String MODERATE = "moderation.report.manage";

	static final Set<String> REACTIONS = Set.of("LIKE", "LOVE", "FIRE", "LAUGH", "WOW");

	private static final Pattern MENTION = Pattern.compile("(?<![A-Za-z0-9_.])@([A-Za-z0-9_.]{3,30})");

	private static final int MAX_ROUNDS = 5;

	/** De un día se resumen como mucho las últimas. */
	private static final int MAX_DAY = 300;

	/** Portadas que se enseñan de una actividad que junta varias. */
	private static final int GROUP_PREVIEW = 5;

	private final ActivityStore store;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final ItemCatalog items;

	private final HobbyCatalog catalog;

	private final ListCatalog lists;

	private final CommunityCatalog communities;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final com.hobbycenter.shared.safety.ContentGuard guard;

	ActivityService(ActivityStore store, UserDirectory users, SocialGraph graph, ItemCatalog items,
			HobbyCatalog catalog, ListCatalog lists, CommunityCatalog communities, ApplicationEventPublisher events,
			Clock clock, com.hobbycenter.shared.safety.ContentGuard guard) {
		this.guard = guard;
		this.communities = communities;
		this.store = store;
		this.users = users;
		this.graph = graph;
		this.items = items;
		this.catalog = catalog;
		this.lists = lists;
		this.events = events;
		this.clock = clock;
	}

	// --- Lectura ------------------------------------------------------------------------------

	/** Qué parte del feed: lo de los demás, lo mío o todo junto. */
	enum Scope {

		FRIENDS, MINE, ALL

	}

	/** Feed: actividad propia, de seguidos y de amigos. */
	@Transactional(readOnly = true)
	ActivityPage feed(UUID viewer, Scope scope, String hobby, UUID cursor, int size) {
		UUID hobbyId = hobby == null || hobby.isBlank() ? null
				: com.hobbycenter.shared.web.HobbyCount.GENERAL.equals(hobby) ? ActivityStore.NONE : catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		return page(feedActors(viewer, scope), hobbyId, viewer, cursor, size);
	}

	/** Cuánto hay de cada hobby en el feed (ADR-192). */
	@Transactional(readOnly = true)
	List<com.hobbycenter.shared.web.HobbyCount> feedHobbies(UUID viewer, Scope scope) {
		return com.hobbycenter.shared.web.HobbyCount.of(store.countByHobby(feedActors(viewer, scope), viewer),
				catalog.hobbySlugs());
	}

	private Set<UUID> feedActors(UUID viewer, Scope scope) {
		if (scope == Scope.MINE) {
			return Set.of(viewer);
		}
		Set<UUID> actors = new HashSet<>(graph.following(viewer));
		actors.addAll(graph.friends(viewer));
		actors.removeAll(graph.blockedEitherWay(viewer));
		if (scope == Scope.ALL) {
			actors.add(viewer);
		}
		return actors;
	}

	@Transactional(readOnly = true)
	ActivityPage userActivity(String username, UUID viewer, UUID cursor, int size) {
		PublicUser owner = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		if (!users.canSee(owner, viewer, owner.showActivity())) {
			throw ApiException.forbidden("private-content", "This section is private");
		}
		return page(Set.of(owner.id()), null, viewer, cursor, size);
	}

	@Transactional(readOnly = true)
	ActivityView activity(UUID id, UUID viewer) {
		Activity a = visibleActivity(id, viewer);
		return new Context(viewer, true).views(List.of(a)).getFirst();
	}

	/**
	 * Todo lo que hizo esa persona ese día en el mismo hobby, para resumirlo al abrir una actividad
	 * (ADR-321). Lo que juntaba una sola («añadió 12 cartas») va suelto.
	 */
	@Transactional(readOnly = true)
	List<ActivityView> day(UUID id, UUID viewer, java.time.ZoneId zone) {
		Activity a = visibleActivity(id, viewer);
		java.time.LocalDate day = a.createdAt().atZone(zone).toLocalDate();
		return new Context(viewer).views(store.between(a.actorId(), a.hobbyId(), viewer,
				day.atStartOfDay(zone).toInstant(), day.plusDays(1).atStartOfDay(zone).toInstant(), MAX_DAY));
	}

	/** Actividad reciente de un usuario vista por {@code viewer} (widget del dashboard). */
	@Transactional(readOnly = true)
	List<ActivityView> recent(UUID actorId, UUID viewer, int limit) {
		return page(Set.of(actorId), null, viewer, null, limit).content();
	}

	private ActivityPage page(Set<UUID> actors, UUID hobbyId, UUID viewer, UUID cursor, int size) {
		int limit = Math.clamp(size, 1, 50);
		Context ctx = new Context(viewer);
		List<ActivityView> result = new ArrayList<>();
		UUID before = cursor;
		boolean more = true;
		for (int round = 0; round < MAX_ROUNDS && result.size() < limit && more; round++) {
			List<Activity> batch = store.page(actors, hobbyId, viewer, before, limit * 2);
			more = batch.size() == limit * 2;
			if (batch.isEmpty()) {
				break;
			}
			before = batch.getLast().id();
			for (ActivityView view : ctx.views(batch)) {
				if (result.size() < limit) {
					result.add(view);
				}
				else {
					more = true;
					break;
				}
			}
		}
		String next = more && !result.isEmpty() ? result.getLast().id().toString() : null;
		return new ActivityPage(result, next);
	}

	/** Actividad visible para el visitante; moderación ve cualquiera (para revisar reportes). */
	private Activity visibleActivity(UUID id, UUID viewer) {
		Activity a = store.find(id).orElseThrow(() -> ApiException.notFound("Activity"));
		if (new Context(viewer, true).views(List.of(a)).isEmpty()) {
			throw ApiException.notFound("Activity");
		}
		return a;
	}

	/**
	 * Como {@link #activity} pero sin excepciones (la usan otros módulos dentro de sus
	 * transacciones): vacío si no existe o no es visible.
	 */
	@Transactional(readOnly = true)
	Optional<VisibleActivity> find(UUID id, UUID viewer) {
		return store.find(id).flatMap(a -> new Context(viewer, true).views(List.of(a))
			.stream()
			.findFirst()
			.map(view -> new VisibleActivity(a.actorId(), view)));
	}

	record VisibleActivity(UUID actorId, ActivityView view) {
	}

	/**
	 * Resuelve actores, objetos y permisos de un lote de actividades con caché por
	 * petición; devuelve solo las visibles para el visitante.
	 */
	private final class Context {

		private final UUID viewer;

		private final Set<UUID> blocked;

		/** Amigos de quien mira; se piden una vez y solo si hace falta (ADR-208). */
		private Set<UUID> friends;

		/** Moderación revisando una actividad concreta: la ve aunque no sea visible. */
		private final boolean moderator;

		Context(UUID viewer) {
			this(viewer, false);
		}

		Context(UUID viewer, boolean single) {
			this.viewer = viewer;
			this.blocked = viewer == null ? Set.of() : graph.blockedEitherWay(viewer);
			this.moderator = single && viewer != null && CurrentUser.hasAuthority(MODERATE);
		}

		List<ActivityView> views(List<Activity> batch) {
			Set<UUID> userIds = new HashSet<>();
			Set<UUID> itemIds = new HashSet<>();
			Set<UUID> listIds = new HashSet<>();
			Set<UUID> topicIds = new HashSet<>();
			for (Activity a : batch) {
				userIds.add(a.actorId());
				switch (a.objectType() == null ? "" : a.objectType()) {
					case "ITEM" -> itemIds.add(a.objectId());
					case "USER" -> userIds.add(a.objectId());
					case "LIST" -> listIds.add(a.objectId());
					case "TOPIC" -> topicIds.add(a.objectId());
					default -> {
					}
				}
			}
			Map<UUID, List<UUID>> grouped = store.grouped(batch.stream().map(Activity::id).toList());
			grouped.values().forEach(list -> itemIds.addAll(list.subList(0, Math.min(list.size(), GROUP_PREVIEW))));
			Map<UUID, CommunityCatalog.TopicRef> topics = topicIds.isEmpty() ? Map.of() : communities.publicTopics(topicIds);
			Map<UUID, PublicUser> people = users.byIds(userIds);
			Map<UUID, ItemSummary> found = itemIds.isEmpty() ? Map.of() : items.find(itemIds);
			Map<UUID, String> listNames = listIds.isEmpty() ? Map.of() : lists.names(listIds);
			Map<UUID, String> publicLists = listIds.isEmpty() ? Map.of() : lists.publicNames(listIds);
			List<Activity> visible = new ArrayList<>();
			for (Activity a : batch) {
				PublicUser actor = people.get(a.actorId());
				if (actor == null || !canSee(a, actor)) {
					continue;
				}
				boolean objectOk = switch (a.objectType() == null ? "" : a.objectType()) {
					case "ITEM" -> found.containsKey(a.objectId()) && found.get(a.objectId()).published();
					case "USER" -> people.containsKey(a.objectId()) && !blocked.contains(a.objectId());
					// Una lista que pasó a privada solo la ve su dueño
					case "LIST" -> a.actorId().equals(viewer) || moderator ? listNames.containsKey(a.objectId())
							: publicLists.containsKey(a.objectId());
					// Topic de una comunidad que sigue siendo pública
					case "TOPIC" -> topics.containsKey(a.objectId());
					default -> true;
				};
				if (objectOk) {
					visible.add(a);
				}
			}
			List<UUID> ids = visible.stream().map(Activity::id).toList();
			Map<UUID, Map<String, Integer>> reactions = store.reactionCounts(ids);
			Map<UUID, String> mine = store.myReactions(ids, viewer);
			Map<UUID, Integer> comments = store.commentCounts(ids);
			List<ActivityView> views = new ArrayList<>();
			for (Activity a : visible) {
				ActivityItemRef item = "ITEM".equals(a.objectType()) ? itemRef(found.get(a.objectId())) : null;
				UserRef user = "USER".equals(a.objectType()) ? UserRef.of(people.get(a.objectId())) : null;
				ActivityListRef list = "LIST".equals(a.objectType())
						? new ActivityListRef(a.objectId(), listNames.get(a.objectId())) : null;
				CommunityCatalog.TopicRef t = "TOPIC".equals(a.objectType()) ? topics.get(a.objectId()) : null;
				ActivityTopicRef topic = t == null ? null
						: new ActivityTopicRef(t.id(), t.title(), t.communitySlug(), t.communityName());
				String statusLabel = a.payload().get("statusLabel") instanceof Map<?, ?> label
						? I18n.resolve(toStrings(label)) : null;
				views.add(new ActivityView(a.id(), UserRef.of(people.get(a.actorId())), a.verb().name(), a.createdAt(),
						item, user, list, topic, statusLabel, reactions.getOrDefault(a.id(), Map.of()), mine.get(a.id()),
						comments.getOrDefault(a.id(), 0), a.actorId().equals(viewer) || moderator,
						1 + grouped.getOrDefault(a.id(), List.of()).size(),
						grouped.getOrDefault(a.id(), List.of())
							.stream()
							.limit(GROUP_PREVIEW)
							.map(found::get)
							.filter(i -> i != null && i.published())
							.map(ActivityService.this::itemRef)
							.toList()));
			}
			return views;
		}

		/** Como {@link UserDirectory#canViewProfile}, con lo que ya se sabe del lote: los bloqueos se miraron antes. */
		private boolean canViewProfile(PublicUser actor) {
			if (actor.profilePublic() || !actor.friendsOnly() || viewer == null) {
				return actor.profilePublic();
			}
			if (friends == null) {
				friends = Set.copyOf(graph.friends(viewer));
			}
			return friends.contains(actor.id());
		}

		boolean canSee(Activity a, PublicUser actor) {
			if (actor.id().equals(viewer) || moderator) {
				return true;
			}
			if (blocked.contains(actor.id()) || !a.publicActivity()) {
				return false;
			}
			boolean shown = switch (a.verb()) {
				case ADDED_TO_COLLECTION, TRACKING_CHANGED, LOGGED -> actor.showCollection();
				case ADDED_TO_WISHLIST -> actor.showWishlist();
				case CREATED_LIST -> actor.showLists();
				case FOLLOWED, POSTED_TOPIC, REVIEWED -> true;
			};
			return shown && actor.showActivity() && canViewProfile(actor);
		}

	}

	private ActivityItemRef itemRef(ItemSummary item) {
		Optional<ContentTypeSummary> type = catalog.contentType(item.contentTypeId());
		String localized = I18n.resolve(item.titleI18n());
		return new ActivityItemRef(item.id(), localized != null ? localized : item.title(),
				type.map(ContentTypeSummary::hobbySlug).orElse(""), type.map(ContentTypeSummary::code).orElse(""),
				item.coverFileId() == null ? null : com.hobbycenter.files.FileCatalog.thumbUrl(item.coverFileId()));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, String> toStrings(Map<?, ?> map) {
		return (Map<String, String>) map;
	}

	// --- Escritura ---------------------------------------------------------------------------

	/** El autor o moderación borran la actividad (se oculta del feed). */
	void deleteActivity(UUID id, UUID viewer) {
		Activity a = store.find(id).orElseThrow(() -> ApiException.notFound("Activity"));
		if (!a.actorId().equals(viewer) && !CurrentUser.hasAuthority(MODERATE)) {
			throw ApiException.forbidden("forbidden", "Only the author can delete this activity");
		}
		store.delete(id, clock.instant());
	}

	void react(UUID activityId, UUID viewer, String reaction) {
		if (reaction == null || !REACTIONS.contains(reaction)) {
			throw ApiException.badRequest("validation", "reaction: one of " + REACTIONS);
		}
		Activity a = visibleActivity(activityId, viewer);
		if (store.react(activityId, viewer, reaction, clock.instant()) && !a.actorId().equals(viewer)) {
			events.publishEvent(new ActivityReacted(activityId, a.actorId(), viewer, reaction));
		}
	}

	void unreact(UUID activityId, UUID viewer) {
		visibleActivity(activityId, viewer);
		store.unreact(activityId, viewer);
	}

	@Transactional(readOnly = true)
	List<CommentView> comments(UUID activityId, UUID viewer) {
		Activity a = visibleActivity(activityId, viewer);
		List<Comment> rows = store.comments(activityId);
		Set<UUID> blocked = viewer == null ? Set.of() : graph.blockedEitherWay(viewer);
		Map<UUID, PublicUser> authors = users.byIds(rows.stream().map(Comment::authorId).toList());
		boolean moderator = CurrentUser.hasAuthority(MODERATE);
		return rows.stream()
			.filter(c -> authors.containsKey(c.authorId()) && !blocked.contains(c.authorId()))
			.map(c -> new CommentView(c.id(), UserRef.of(authors.get(c.authorId())), c.body(), c.parentId(),
					c.createdAt(), c.authorId().equals(viewer) || a.actorId().equals(viewer) || moderator))
			.toList();
	}

	/** Comentar exige ver la actividad y no tener bloqueo con su autor; las menciones notifican. */
	CommentView comment(UUID activityId, UUID viewer, String body, UUID parentId) {
		Activity a = visibleActivity(activityId, viewer);
		String text = body == null ? "" : body.strip();
		if (text.isEmpty() || text.length() > 2000) {
			throw ApiException.badRequest("validation", "body: 1-2000 characters");
		}
		if (parentId != null && store.comment(parentId).filter(c -> c.activityId().equals(activityId)).isEmpty()) {
			throw ApiException.badRequest("validation", "parentId: unknown comment");
		}
		guard.check(viewer, com.hobbycenter.shared.safety.ContentGuard.Kind.COMMENT, text);
		UUID id = store.addComment(activityId, viewer, text, parentId, clock.instant());
		guard.published(viewer, com.hobbycenter.shared.safety.ContentGuard.Kind.COMMENT, id, text);
		if (!a.actorId().equals(viewer)) {
			events.publishEvent(new ActivityCommented(activityId, a.actorId(), id, viewer));
		}
		for (PublicUser mentioned : mentions(text, viewer)) {
			// Avisar a quien no puede ver la actividad lo llevaría a «Página no encontrada»
			if (new Context(mentioned.id()).views(List.of(a)).isEmpty()) {
				continue;
			}
			store.mention(mentioned.id(), viewer, id, clock.instant());
			events.publishEvent(new UserMentioned(mentioned.id(), viewer, activityId, id));
		}
		PublicUser author = users.byId(viewer).orElseThrow();
		return new CommentView(id, UserRef.of(author), text, parentId, clock.instant(), true);
	}

	void deleteComment(UUID commentId, UUID viewer) {
		Comment c = store.comment(commentId).orElseThrow(() -> ApiException.notFound("Comment"));
		Activity a = store.find(c.activityId()).orElseThrow(() -> ApiException.notFound("Comment"));
		if (!c.authorId().equals(viewer) && !a.actorId().equals(viewer) && !CurrentUser.hasAuthority(MODERATE)) {
			throw ApiException.forbidden("forbidden", "You cannot delete this comment");
		}
		store.deleteComment(commentId, clock.instant());
	}

	/** Usuarios mencionados con @username (sin el autor ni usuarios con bloqueo, máx. 10). */
	private List<PublicUser> mentions(String text, UUID author) {
		Set<String> names = new LinkedHashSet<>();
		Matcher m = MENTION.matcher(text);
		while (m.find() && names.size() < 10) {
			names.add(m.group(1).replaceAll("\\.+$", "").toLowerCase(java.util.Locale.ROOT));
		}
		Set<UUID> blocked = graph.blockedEitherWay(author);
		List<PublicUser> result = new ArrayList<>();
		for (String name : names) {
			users.byUsername(name)
				.filter(u -> !u.id().equals(author) && !blocked.contains(u.id()))
				.ifPresent(result::add);
		}
		return result;
	}

}
