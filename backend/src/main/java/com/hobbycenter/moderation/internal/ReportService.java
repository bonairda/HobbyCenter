package com.hobbycenter.moderation.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.ListCatalog;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.community.CommunityCatalog;
import com.hobbycenter.social.ActivityCatalog;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.identity.UserModeration;
import com.hobbycenter.moderation.ModerationEvents.UserWarned;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.HobbyCount;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Reportes de usuarios y su resolución por moderación (con registro de acciones). */
@Service
@Transactional
class ReportService {

	enum TargetType {

		ITEM, USER, LIST, ACTIVITY, COMMENT, POST, REVIEW, LISTING, MESSAGE

	}

	enum Reason {

		SPAM, ABUSE, SPOILER, WRONG_DATA, DUPLICATE, ILLEGAL, OTHER

	}

	enum Status {

		OPEN, IN_REVIEW, RESOLVED, DISMISSED

	}

	record ReportRequest(@NotNull TargetType targetType, @NotNull UUID targetId, @NotNull Reason reason,
			String details) {
	}

	/**
	 * @param removeContent al resolver, retirar también el objetivo: borrar actividades,
	 * comentarios, posts y reseñas; retirar anuncios; ocultar items (pasan a rechazados) y
	 * listas (pasan a privadas)
	 * @param warnAuthor al resolver, avisar al autor del contenido (o al usuario reportado)
	 * con la nota de la resolución
	 * @param suspendAuthor al resolver, suspender su cuenta (requiere {@code admin.user.write})
	 */
	record ResolveReportRequest(String resolution, Boolean removeContent, Boolean warnAuthor, Boolean suspendAuthor) {
	}

	/** Tipos cuyo contenido se puede retirar desde el reporte. */
	static final java.util.Set<String> REMOVABLE = java.util.Set.of("ACTIVITY", "COMMENT", "POST", "REVIEW", "LISTING",
			"ITEM", "LIST", "MESSAGE");

	/**
	 * @param targetLabel título del item, nombre de usuario… (null si ya no existe)
	 * @param targetHobby slug del hobby (items), para enlazar a su ficha
	 * @param targetParentId actividad del comentario reportado, para enlazar a ella
	 * @param targetAuthor usuario autor del contenido (o el reportado), si se conoce
	 */
	record ReportView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String targetType,
			@Schema(requiredMode = REQUIRED) UUID targetId, String targetLabel, String targetHobby, UUID targetParentId,
			String targetPath, String targetAuthor,
			@Schema(requiredMode = REQUIRED) String reason, String details,
			@Schema(requiredMode = REQUIRED) String status, String resolution, String reporter,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) boolean automatic,
			@Schema(requiredMode = REQUIRED, description = "Ya no está: la etiqueta es la que tenía") boolean targetGone) {
	}

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final UserDirectory users;

	private final HobbyCatalog catalog;

	private final ListCatalog lists;

	private final ActivityCatalog activities;

	private final CommunityCatalog communities;

	private final com.hobbycenter.engagement.EngagementCatalog engagement;

	private final com.hobbycenter.marketplace.MarketplaceCatalog marketplace;

	private final UserModeration userModeration;

	private final ApplicationEventPublisher events;

	private final com.hobbycenter.messaging.MessagingCatalog messaging;

	ReportService(JdbcClient jdbc, ItemCatalog items, UserDirectory users, HobbyCatalog catalog, ListCatalog lists,
			ActivityCatalog activities, CommunityCatalog communities,
			com.hobbycenter.engagement.EngagementCatalog engagement,
			com.hobbycenter.marketplace.MarketplaceCatalog marketplace, UserModeration userModeration,
			ApplicationEventPublisher events, com.hobbycenter.messaging.MessagingCatalog messaging) {
		this.messaging = messaging;
		this.userModeration = userModeration;
		this.events = events;
		this.engagement = engagement;
		this.marketplace = marketplace;
		this.communities = communities;
		this.lists = lists;
		this.activities = activities;
		this.jdbc = jdbc;
		this.items = items;
		this.users = users;
		this.catalog = catalog;
	}

	UUID report(UUID reporterId, ReportRequest r) {
		String details = r.details() == null || r.details().isBlank() ? null : r.details().trim();
		if (details != null && details.length() > 1000) {
			throw ApiException.badRequest("validation", "details: maximum 1000 characters");
		}
		boolean exists = switch (r.targetType()) {
			case ITEM -> items.find(r.targetId()).isPresent();
			case USER -> users.byId(r.targetId()).isPresent();
			case LIST -> lists.names(Set.of(r.targetId())).containsKey(r.targetId());
			case ACTIVITY -> activities.activity(r.targetId(), reporterId).isPresent();
			case COMMENT -> activities.comment(r.targetId(), reporterId).isPresent();
			case POST -> communities.post(r.targetId(), reporterId).isPresent();
			case REVIEW -> engagement.review(r.targetId()).isPresent();
			case LISTING -> marketplace.listing(r.targetId()).isPresent();
			// Un mensaje directo solo lo reporta quien está en la conversación (ADR-094)
			case MESSAGE -> messaging.participant(r.targetId(), reporterId);
		};
		if (!exists) {
			throw ApiException.notFound("Target");
		}
		boolean own = switch (r.targetType()) {
			case USER -> r.targetId().equals(reporterId);
			case ACTIVITY -> activities.activity(r.targetId(), reporterId)
				.map(a -> a.actorId().equals(reporterId))
				.orElse(false);
			case COMMENT -> activities.comment(r.targetId(), reporterId)
				.map(c -> c.authorId().equals(reporterId))
				.orElse(false);
			case POST -> communities.post(r.targetId(), reporterId)
				.map(p -> p.authorId().equals(reporterId))
				.orElse(false);
			case REVIEW -> engagement.review(r.targetId()).map(v -> v.authorId().equals(reporterId)).orElse(false);
			case LISTING -> marketplace.listing(r.targetId()).map(v -> v.sellerId().equals(reporterId)).orElse(false);
			case MESSAGE -> messaging.message(r.targetId()).map(v -> v.authorId().equals(reporterId)).orElse(false);
			default -> false;
		};
		if (own) {
			throw ApiException.unprocessable("cannot-report-self", "You cannot report yourself");
		}
		UUID id = Ids.newId();
		try {
			jdbc.sql("""
					INSERT INTO reports (id, reporter_id, target_type, target_id, reason, details, created_by, updated_by)
					VALUES (:id, :reporter, :type, :target, :reason, :details, :reporter, :reporter)
					""")
				.param("id", id)
				.param("reporter", reporterId)
				.param("type", r.targetType().name())
				.param("target", r.targetId())
				.param("reason", r.reason().name())
				.param("details", details)
				.update();
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("already-reported", "You already reported this");
		}
		remember(id, r.targetType().name(), r.targetId(), reporterId);
		events.publishEvent(new com.hobbycenter.moderation.ModerationEvents.ReportCreated(id, reporterId,
				r.targetType().name()));
		return id;
	}

	/** Guarda cómo era lo reportado y de quién: si luego se borra, el reporte sigue diciendo de qué iba. */
	private void remember(UUID reportId, String type, UUID target, UUID viewer) {
		String label = label(type, target, viewer).orElse(null);
		UUID author = author(type, target, viewer).orElse(null);
		jdbc.sql("""
				UPDATE reports SET target_label = coalesce(:label, target_label), target_author_id = coalesce(CAST(:author AS uuid), target_author_id)
				WHERE id = :id
				""")
			.param("label", label == null || label.length() <= 300 ? label : label.substring(0, 300))
			.param("author", author)
			.param("id", reportId)
			.update();
	}

	private java.util.Optional<String> label(String type, UUID id, UUID viewer) {
		return switch (type) {
			case "ITEM" -> items.find(id).map(ItemSummary::title);
			case "USER" -> users.byId(id).map(PublicUser::username);
			case "LIST" -> java.util.Optional.ofNullable(lists.names(Set.of(id)).get(id));
			case "ACTIVITY" -> activities.activity(id, viewer).map(ActivityCatalog.ActivityRef::label);
			case "COMMENT" -> activities.comment(id, viewer).map(ActivityCatalog.CommentRef::excerpt);
			case "POST" -> communities.post(id, viewer).map(CommunityCatalog.PostRef::excerpt);
			case "LISTING" -> marketplace.listing(id).map(com.hobbycenter.marketplace.MarketplaceCatalog.ListingRef::title);
			case "MESSAGE" -> messaging.message(id).map(com.hobbycenter.messaging.MessagingCatalog.MessageRef::excerpt);
			case "REVIEW" -> engagement.review(id).map(com.hobbycenter.engagement.EngagementCatalog.ReviewRef::excerpt);
			default -> java.util.Optional.empty();
		};
	}

	private static String only(Boolean automatic) {
		return automatic == null ? "" : automatic ? " AND automatic" : " AND NOT automatic";
	}

	private static List<String> codes(Set<Status> statuses) {
		return (statuses.isEmpty() ? Set.of(Status.OPEN, Status.IN_REVIEW) : statuses).stream().map(Enum::name).toList();
	}

	/** Cuántos hay en cada hobby (ADR-192); sin hobby, los de perfiles, mensajes o listas de varios. */
	List<HobbyCount> counts(Set<Status> statuses, Boolean automatic) {
		findHobbies();
		return HobbyCount.of(jdbc.sql("SELECT hobby_id, count(*) FROM reports WHERE status IN (:st)" + only(automatic) + " GROUP BY hobby_id")
			.param("st", codes(statuses))
			.query((rs, n) -> (Map.Entry<UUID, Long>) new java.util.AbstractMap.SimpleEntry<>(
					rs.getObject(1, UUID.class), rs.getLong(2)))
			.list(), catalog.hobbySlugs());
	}

	/**
	 * Apunta de qué hobby es lo reportado. Se mira al leer la cola y no al reportar: la revisión
	 * preventiva reporta contenido que aún se está guardando.
	 */
	private void findHobbies() {
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		record Unknown(UUID id, String type, UUID target) {
		}
		jdbc.sql("SELECT id, target_type, target_id FROM reports WHERE NOT hobby_known ORDER BY created_at DESC LIMIT 500")
			.query((rs, n) -> new Unknown(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class)))
			.list()
			.forEach(r -> jdbc.sql("UPDATE reports SET hobby_id = :h, hobby_known = true WHERE id = :id")
				.param("h", hobby(r.type(), r.target(), viewer).orElse(null))
				.param("id", r.id())
				.update());
	}

	private java.util.Optional<UUID> hobby(String type, UUID id, UUID viewer) {
		return switch (type) {
			case "ITEM" -> items.find(id).map(ItemSummary::hobbyId);
			case "LIST" -> lists.hobby(id);
			case "ACTIVITY" -> activities.activity(id, viewer).map(ActivityCatalog.ActivityRef::hobbyId);
			case "COMMENT" -> activities.comment(id, viewer)
				.flatMap(c -> activities.activity(c.activityId(), viewer))
				.map(ActivityCatalog.ActivityRef::hobbyId);
			case "POST" -> communities.post(id, viewer).map(CommunityCatalog.PostRef::hobbyId);
			case "REVIEW" -> engagement.review(id)
				.flatMap(v -> items.find(v.itemId()))
				.map(ItemSummary::hobbyId);
			case "LISTING" -> marketplace.listing(id)
				.map(com.hobbycenter.marketplace.MarketplaceCatalog.ListingRef::hobbyId);
			default -> java.util.Optional.empty();
		};
	}

	/**
	 * Los abiertos, del más antiguo al más nuevo; los cerrados, al revés.
	 * @param of slug; {@link HobbyCount#GENERAL}, lo que no es de ninguno; null, todos
	 * @param automatic solo los de la revisión preventiva (true), solo los de personas (false) o todos
	 */
	PageResponse<ReportView> list(Set<Status> statuses, String of, Boolean automatic, int page, int size) {
		findHobbies();
		UUID hobbyId = null;
		String only = only(automatic);
		if (HobbyCount.GENERAL.equals(of)) {
			only += " AND hobby_id IS NULL";
		}
		else if (of != null && !of.isBlank()) {
			hobbyId = catalog.hobbySlugs().entrySet()
				.stream()
				.filter(e -> e.getValue().equals(of))
				.findFirst()
				.map(Map.Entry::getKey)
				.orElseThrow(() -> ApiException.notFound("Hobby"));
			only += " AND hobby_id = :hobby";
		}
		boolean closed = !statuses.isEmpty() && !statuses.contains(Status.OPEN) && !statuses.contains(Status.IN_REVIEW);
		Map<String, UUID> byHobby = hobbyId == null ? Map.of() : Map.of("hobby", hobbyId);
		int s = size <= 0 ? 24 : Math.min(size, 100);
		int p = Math.max(0, page);
		List<String> codes = codes(statuses);
		long total = jdbc.sql("SELECT count(*) FROM reports WHERE status IN (:st)" + only)
			.param("st", codes)
			.params(byHobby)
			.query(Long.class)
			.single();
		record Row(UUID id, String type, UUID target, String reason, String details, String status, String resolution,
				UUID reporter, Instant createdAt, boolean automatic, String savedLabel, UUID savedAuthor) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT id, target_type, target_id, reason, details, status, resolution, reporter_id, created_at, automatic,
				       target_label, target_author_id
				FROM reports WHERE status IN (:st)""" + only
					+ " ORDER BY " + (closed ? "updated_at DESC" : "created_at") + ", id LIMIT :limit OFFSET :offset")
			.param("st", codes)
			.params(byHobby)
			.param("limit", s)
			.param("offset", (long) p * s)
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("target_type"),
					rs.getObject("target_id", UUID.class), rs.getString("reason"), rs.getString("details"),
					rs.getString("status"), rs.getString("resolution"), rs.getObject("reporter_id", UUID.class),
					rs.getTimestamp("created_at").toInstant(), rs.getBoolean("automatic"), rs.getString("target_label"),
					rs.getObject("target_author_id", UUID.class)))
			.list();

		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		Map<UUID, UUID> authors = new java.util.HashMap<>();
		rows.forEach(r -> author(r.type(), r.target(), viewer).or(() -> java.util.Optional.ofNullable(r.savedAuthor()))
			.ifPresent(a -> authors.put(r.id(), a)));
		Set<UUID> userIds = rows.stream().map(Row::reporter).collect(Collectors.toSet());
		userIds.addAll(authors.values());
		rows.stream().filter(r -> r.type().equals("USER")).forEach(r -> userIds.add(r.target()));
		Map<UUID, PublicUser> people = users.byIds(userIds);
		Map<UUID, ItemSummary> reportedItems = items
			.find(rows.stream().filter(r -> r.type().equals("ITEM")).map(Row::target).toList());
		Map<UUID, String> listNames = lists
			.names(rows.stream().filter(r -> r.type().equals("LIST")).map(Row::target).toList());

		List<ReportView> content = new ArrayList<>();
		UUID moderator = CurrentUser.idIfPresent().orElse(null);
		for (Row r : rows) {
			String label = null;
			String hobby = null;
			UUID parent = null;
			String path = null;
			switch (r.type()) {
				case "ITEM" -> {
					ItemSummary item = reportedItems.get(r.target());
					if (item != null) {
						label = item.title();
						hobby = catalog.contentType(item.contentTypeId())
							.map(HobbyCatalog.ContentTypeSummary::hobbySlug)
							.orElse(null);
					}
				}
				case "USER" -> label = people.containsKey(r.target()) ? people.get(r.target()).username() : null;
				case "LIST" -> label = listNames.get(r.target());
				case "ACTIVITY" -> label = activities.activity(r.target(), moderator)
					.map(ActivityCatalog.ActivityRef::label)
					.orElse(null);
				case "COMMENT" -> {
					var comment = activities.comment(r.target(), moderator);
					label = comment.map(ActivityCatalog.CommentRef::excerpt).orElse(null);
					parent = comment.map(ActivityCatalog.CommentRef::activityId).orElse(null);
				}
				case "POST" -> {
					var post = communities.post(r.target(), moderator);
					label = post.map(CommunityCatalog.PostRef::excerpt).orElse(null);
					path = post.map(CommunityCatalog.PostRef::path).orElse(null);
				}
				case "LISTING" -> {
					var listing = marketplace.listing(r.target());
					label = listing.map(com.hobbycenter.marketplace.MarketplaceCatalog.ListingRef::title).orElse(null);
					path = listing.map(com.hobbycenter.marketplace.MarketplaceCatalog.ListingRef::path).orElse(null);
				}
				case "MESSAGE" -> {
					var message = messaging.message(r.target());
					label = message.map(com.hobbycenter.messaging.MessagingCatalog.MessageRef::excerpt).orElse(null);
				}
				case "REVIEW" -> {
					var review = engagement.review(r.target());
					label = review.map(com.hobbycenter.engagement.EngagementCatalog.ReviewRef::excerpt).orElse(null);
					path = review.map(com.hobbycenter.engagement.EngagementCatalog.ReviewRef::path).orElse(null);
				}
				default -> {
				}
			}
			// Ya no está: lo que se guardó al reportarlo
			boolean gone = label == null;
			if (gone) {
				label = r.savedLabel();
			}
			PublicUser reporter = people.get(r.reporter());
			PublicUser author = authors.containsKey(r.id()) ? people.get(authors.get(r.id())) : null;
			content.add(new ReportView(r.id(), r.type(), r.target(), label, hobby, parent, path,
					author == null ? null : author.username(), r.reason(), r.details(), r.status(),
					r.resolution(), reporter == null ? null : reporter.username(), r.createdAt(), r.automatic(), gone));
		}
		return new PageResponse<>(content, p, s, total, (int) ((total + s - 1) / s));
	}

	/** Cierra un reporte abierto como resuelto o descartado y registra la acción. */
	void close(UUID reportId, UUID moderatorId, boolean resolved, ResolveReportRequest request) {
		String resolution = request == null ? null : request.resolution();
		boolean removeContent = request != null && Boolean.TRUE.equals(request.removeContent());
		boolean warn = request != null && Boolean.TRUE.equals(request.warnAuthor());
		boolean suspend = request != null && Boolean.TRUE.equals(request.suspendAuthor());
		if (!resolved && (warn || suspend)) {
			throw ApiException.badRequest("validation", "warnAuthor and suspendAuthor: only when resolving");
		}
		if (suspend && !CurrentUser.hasAuthority("admin.user.write")) {
			throw ApiException.forbidden("forbidden", "Suspending accounts requires admin.user.write");
		}
		String note = resolution == null || resolution.isBlank() ? null : resolution.trim();
		if (note != null && note.length() > 1000) {
			throw ApiException.badRequest("validation", "resolution: maximum 1000 characters");
		}
		record Target(String type, UUID id, String status, UUID reporter) {
		}
		Target target = jdbc.sql("SELECT target_type, target_id, status, reporter_id FROM reports WHERE id = :id FOR UPDATE")
			.param("id", reportId)
			.query((rs, n) -> new Target(rs.getString("target_type"), rs.getObject("target_id", UUID.class),
					rs.getString("status"), rs.getObject("reporter_id", UUID.class)))
			.optional()
			.orElseThrow(() -> ApiException.notFound("Report"));
		if (!target.status().equals("OPEN") && !target.status().equals("IN_REVIEW")) {
			throw ApiException.unprocessable("report-closed", "The report is already closed");
		}
		remember(reportId, target.type(), target.id(), moderatorId);
		// El autor se busca antes de retirar el contenido (después puede que ya no se encuentre)
		UUID author = warn || suspend ? author(target.type(), target.id(), moderatorId)
			.orElseThrow(() -> ApiException.unprocessable("author-unknown", "The author of this content is unknown")) : null;
		jdbc.sql("UPDATE reports SET status = :s, resolution = :r, updated_at = now(), updated_by = :m WHERE id = :id")
			.param("s", resolved ? Status.RESOLVED.name() : Status.DISMISSED.name())
			.param("r", note)
			.param("m", moderatorId)
			.param("id", reportId)
			.update();
		if (removeContent) {
			if (!resolved || !REMOVABLE.contains(target.type())) {
				throw ApiException.badRequest("validation",
						"removeContent: only when resolving activities, comments, posts, reviews, listings, items, lists or messages");
			}
			switch (target.type()) {
				case "ACTIVITY" -> activities.removeActivity(target.id());
				case "COMMENT" -> activities.removeComment(target.id());
				case "POST" -> communities.removePost(target.id());
				case "REVIEW" -> engagement.removeReview(target.id());
				case "LISTING" -> marketplace.removeListing(target.id());
				case "ITEM" -> items.hide(target.id(), note, moderatorId);
				case "LIST" -> lists.hide(target.id());
				case "MESSAGE" -> messaging.remove(target.id());
				default -> {
				}
			}
			action(reportId, moderatorId, "HIDE", target.type(), target.id(), note);
			closeSiblings(target.type(), target.id(), reportId, moderatorId, note);
		}
		boolean suspended = suspend && userModeration.suspend(author, moderatorId);
		if (suspended) {
			action(reportId, moderatorId, "SUSPEND", "USER", author, note);
		}
		if (warn || suspended) {
			action(reportId, moderatorId, "WARN", "USER", author, note);
			events.publishEvent(new UserWarned(author, moderatorId, target.type(), note, suspended));
		}
		action(reportId, moderatorId, resolved ? "RESOLVE" : "DISMISS", target.type(), target.id(), note);
		events.publishEvent(new com.hobbycenter.shared.admin.AdminActionRecorded(moderatorId,
				resolved ? "admin.report.resolved" : "admin.report.dismissed", target.type(), target.id(),
				java.util.Map.of("removed", removeContent, "warned", warn, "suspended", suspended)));
		if (target.reporter() != null) {
			events.publishEvent(new com.hobbycenter.moderation.ModerationEvents.ReportClosed(reportId, target.reporter(),
					target.type(), resolved));
		}
	}

	/**
	 * Retirado el contenido, los demás reportes de lo mismo se cierran con él: si no, siguen en la cola
	 * apuntando a algo que ya no está y quien los puso no se entera (ADR-325).
	 */
	private void closeSiblings(String type, UUID target, UUID reportId, UUID moderatorId, String note) {
		record Sibling(UUID id, UUID reporter) {
		}
		// Antes de cerrarlos, que guarden qué era y de quién: el primero ya lo sabe
		List<Sibling> others = jdbc.sql("""
				UPDATE reports r SET status = 'RESOLVED', resolution = :note, updated_at = now(), updated_by = :m,
				  target_label = coalesce(r.target_label, f.target_label),
				  target_author_id = coalesce(r.target_author_id, f.target_author_id)
				FROM reports f
				WHERE f.id = :id AND r.id <> f.id AND r.target_type = :type AND r.target_id = :target
				  AND r.status IN ('OPEN', 'IN_REVIEW')
				RETURNING r.id, r.reporter_id
				""")
			.param("note", note, java.sql.Types.VARCHAR)
			.param("m", moderatorId)
			.param("id", reportId)
			.param("type", type)
			.param("target", target)
			.query((rs, n) -> new Sibling(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list();
		for (Sibling s : others) {
			action(s.id(), moderatorId, "RESOLVE", type, target, note);
			if (s.reporter() != null) {
				events.publishEvent(new com.hobbycenter.moderation.ModerationEvents.ReportClosed(s.id(), s.reporter(), type, true));
			}
		}
	}

	/** Quién propuso cada item (cola de propuestas); Content no conoce a las personas. */
	java.util.Map<UUID, String> proposers(java.util.Collection<UUID> itemIds) {
		java.util.Map<UUID, UUID> by = new java.util.HashMap<>();
		itemIds.forEach(id -> items.proposer(id).ifPresent(u -> by.put(id, u)));
		Map<UUID, PublicUser> people = users.byIds(Set.copyOf(by.values()));
		java.util.Map<UUID, String> out = new java.util.HashMap<>();
		by.forEach((item, user) -> {
			if (people.containsKey(user)) {
				out.put(item, people.get(user).username());
			}
		});
		return out;
	}

	/** Autor del contenido reportado (el propio usuario si se reporta un perfil). */
	private java.util.Optional<UUID> author(String type, UUID id, UUID viewer) {
		return switch (type) {
			case "USER" -> users.byId(id).map(PublicUser::id);
			case "ITEM" -> items.proposer(id);
			case "LIST" -> lists.owner(id);
			case "ACTIVITY" -> activities.activity(id, viewer).map(ActivityCatalog.ActivityRef::actorId);
			case "COMMENT" -> activities.comment(id, viewer).map(ActivityCatalog.CommentRef::authorId);
			case "POST" -> communities.post(id, viewer).map(CommunityCatalog.PostRef::authorId);
			case "REVIEW" -> engagement.review(id).map(com.hobbycenter.engagement.EngagementCatalog.ReviewRef::authorId);
			case "LISTING" -> marketplace.listing(id).map(com.hobbycenter.marketplace.MarketplaceCatalog.ListingRef::sellerId);
			case "MESSAGE" -> messaging.message(id).map(com.hobbycenter.messaging.MessagingCatalog.MessageRef::authorId);
			default -> java.util.Optional.empty();
		};
	}

	private void action(UUID reportId, UUID moderatorId, String action, String type, UUID targetId, String note) {
		jdbc.sql("""
				INSERT INTO moderation_actions (id, report_id, moderator_id, action, target_type, target_id, reason)
				VALUES (:id, :report, :moderator, :action, :type, :target, :reason)
				""")
			.param("id", Ids.newId())
			.param("report", reportId)
			.param("moderator", moderatorId)
			.param("action", action)
			.param("type", type)
			.param("target", targetId)
			.param("reason", note)
			.update();
	}

}
