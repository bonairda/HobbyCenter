package com.hobbycenter.engagement.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemRatings;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.engagement.EngagementEvents.ReviewPublished;
import com.hobbycenter.engagement.EngagementEvents.ReviewRemoved;
import com.hobbycenter.engagement.internal.EngagementDtos.ItemReviewsView;
import com.hobbycenter.engagement.internal.EngagementDtos.RatingSummaryView;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewAuthorView;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewItemView;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewRequest;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewView;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Reseñas de items (una por usuario e item, nota 1-10, título y texto opcionales,
 * aviso de spoilers). Solo en items publicados de hobbies con el módulo REVIEWS; las de
 * usuarios bloqueados (en cualquier sentido) no se muestran (ADR-049).
 */
@Service
@Transactional
class ReviewService {

	static final String MODULE = "REVIEWS";

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final ItemRatings ratings;

	private final com.hobbycenter.shared.safety.ContentGuard guard;

	ReviewService(JdbcClient jdbc, ItemCatalog items, HobbyCatalog hobbies, UserDirectory users, SocialGraph graph,
			ApplicationEventPublisher events, Clock clock, ItemRatings ratings, com.hobbycenter.shared.safety.ContentGuard guard) {
		this.guard = guard;
		this.ratings = ratings;
		this.jdbc = jdbc;
		this.items = items;
		this.hobbies = hobbies;
		this.users = users;
		this.graph = graph;
		this.events = events;
		this.clock = clock;
	}

	record Review(UUID id, UUID itemId, UUID hobbyId, UUID userId, int rating, String title, String body,
			boolean spoilers, Instant createdAt, Instant updatedAt) {

		static Review map(ResultSet rs, int n) throws SQLException {
			return new Review(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
					rs.getObject("hobby_id", UUID.class), rs.getObject("user_id", UUID.class), rs.getInt("rating"),
					rs.getString("title"), rs.getString("body"), rs.getBoolean("contains_spoilers"),
					rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
		}

	}

	private static final String COLUMNS = "id, item_id, hobby_id, user_id, rating, title, body, contains_spoilers, created_at, updated_at";

	// --- Lectura -----------------------------------------------------------------------------

	@Transactional(readOnly = true)
	ItemReviewsView itemReviews(UUID itemId, UUID viewer, int page, int size, String sort, Integer stars) {
		if (stars != null && (stars < 1 || stars > 5)) {
			throw ApiException.badRequest("validation", "stars: 1-5");
		}
		ItemSummary item = reviewable(itemId);
		int p = Math.max(page, 0);
		int s = Math.clamp(size, 1, 50);
		Set<UUID> hidden = viewer == null ? Set.of() : graph.blockedEitherWay(viewer);
		Set<UUID> excluded = new HashSet<>(hidden);
		if (viewer != null) {
			excluded.add(viewer);
		}
		String filter = excluded.isEmpty() ? "" : " AND user_id NOT IN (:excluded)";
		if (stars != null) {
			filter += " AND rating IN (" + (stars * 2 - 1) + ", " + stars * 2 + ")";
		}
		var count = jdbc.sql("SELECT count(*) FROM item_reviews WHERE item_id = :item AND deleted_at IS NULL" + filter)
			.param("item", itemId);
		String order = "helpful".equals(sort)
				? " ORDER BY (SELECT count(*) FROM review_votes v WHERE v.review_id = item_reviews.id) DESC, id DESC"
				: " ORDER BY id DESC";
		var select = jdbc.sql("SELECT " + COLUMNS + " FROM item_reviews WHERE item_id = :item AND deleted_at IS NULL"
				+ filter + order + " LIMIT :limit OFFSET :offset")
			.param("item", itemId)
			.param("limit", s)
			.param("offset", (long) p * s);
		if (!excluded.isEmpty()) {
			count = count.param("excluded", excluded);
			select = select.param("excluded", excluded);
		}
		long total = count.query(Long.class).single();
		List<Review> rows = select.query(Review::map).list();
		Review mine = viewer == null ? null : find(itemId, viewer).orElse(null);
		List<Review> all = new ArrayList<>(rows);
		if (mine != null) {
			all.add(mine);
		}
		Map<UUID, PublicUser> people = users.byIds(all.stream().map(Review::userId).collect(Collectors.toSet()));
		Map<UUID, Counts> counts = counts(all.stream().map(Review::id).toList(), viewer, hidden);
		List<ReviewView> content = rows.stream()
			.filter(r -> people.containsKey(r.userId()))
			.map(r -> view(r, people.get(r.userId()), viewer, null, counts.get(r.id())))
			.toList();
		return new ItemReviewsView(summary("item_id", itemId, hidden), viewer != null && enabled(item) && (mine != null || !item.upcoming(clock)),
				mine == null ? null : view(mine, people.get(viewer), viewer, null, counts.get(mine.id())), content, p, s, total,
				(int) Math.ceil(total / (double) s));
	}

	@Transactional(readOnly = true)
	PageResponse<ReviewView> userReviews(String username, UUID viewer, int page, int size) {
		PublicUser owner = visibleUser(username, viewer);
		int p = Math.max(page, 0);
		int s = Math.clamp(size, 1, 50);
		long total = jdbc.sql("SELECT count(*) FROM item_reviews WHERE user_id = :u AND deleted_at IS NULL")
			.param("u", owner.id())
			.query(Long.class)
			.single();
		List<Review> rows = jdbc.sql("SELECT " + COLUMNS
				+ " FROM item_reviews WHERE user_id = :u AND deleted_at IS NULL ORDER BY id DESC LIMIT :limit OFFSET :offset")
			.param("u", owner.id())
			.param("limit", s)
			.param("offset", (long) p * s)
			.query(Review::map)
			.list();
		Map<UUID, ItemSummary> found = items.find(rows.stream().map(Review::itemId).toList());
		Map<UUID, String> slugs = slugs();
		Map<UUID, Counts> counts = counts(rows.stream().map(Review::id).toList(), viewer,
				viewer == null ? Set.of() : graph.blockedEitherWay(viewer));
		List<ReviewView> content = new ArrayList<>();
		for (Review r : rows) {
			ItemSummary i = found.get(r.itemId());
			if (i != null && i.published() && slugs.containsKey(i.hobbyId())) {
				content.add(view(r, owner, viewer, counts.get(r.id()), new ReviewItemView(i.id(), title(i), slugs.get(i.hobbyId()),
						FileCatalog.thumbUrl(i.coverFileId()))));
			}
		}
		return new PageResponse<>(content, p, s, total, (int) Math.ceil(total / (double) s));
	}

	/** Nota media y reparto de las reseñas por {@code column} (item_id o user_id). */
	/** Las notas que ha puesto una persona en un hobby. */
	RatingSummaryView summary(UUID userId, UUID hobbyId) {
		return summary(jdbc
			.sql("SELECT rating, count(*) FROM item_reviews WHERE user_id = :id AND hobby_id = :hobby AND deleted_at IS NULL GROUP BY rating")
			.param("id", userId)
			.param("hobby", hobbyId));
	}

	RatingSummaryView summary(String column, UUID id, Collection<UUID> hiddenAuthors) {
		String filter = hiddenAuthors.isEmpty() ? "" : " AND user_id NOT IN (:hidden)";
		var spec = jdbc.sql("SELECT rating, count(*) FROM item_reviews WHERE " + column + " = :id AND deleted_at IS NULL"
				+ filter + " GROUP BY rating").param("id", id);
		if (!hiddenAuthors.isEmpty()) {
			spec = spec.param("hidden", hiddenAuthors);
		}
		return summary(spec);
	}

	private static RatingSummaryView summary(org.springframework.jdbc.core.simple.JdbcClient.StatementSpec spec) {
		long[] dist = new long[10];
		spec.query((rs, n) -> {
			dist[rs.getInt(1) - 1] = rs.getLong(2);
			return null;
		}).list();
		long count = 0;
		long sum = 0;
		List<Long> distribution = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			count += dist[i];
			sum += dist[i] * (i + 1);
			distribution.add(dist[i]);
		}
		Double average = count == 0 ? null : Math.round(sum * 10.0 / count) / 10.0;
		return new RatingSummaryView(average, count, distribution);
	}

	/** Reseñas del usuario, en un hobby o en todos. */
	long count(UUID userId, UUID hobbyId) {
		return jdbc.sql("SELECT count(*) FROM item_reviews WHERE user_id = :u AND deleted_at IS NULL"
				+ (hobbyId == null ? "" : " AND hobby_id = :h"))
			.param("u", userId)
			.params(hobbyId == null ? Map.of() : Map.of("h", hobbyId))
			.query(Long.class)
			.single();
	}

	/** Reseñas del usuario por hobby. */
	Map<UUID, Long> countsByHobby(UUID userId) {
		return jdbc.sql("SELECT hobby_id, count(*) FROM item_reviews WHERE user_id = :u AND deleted_at IS NULL GROUP BY hobby_id")
			.param("u", userId)
			.query((rs, n) -> Map.entry(rs.getObject(1, UUID.class), rs.getLong(2)))
			.list()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	// --- Escritura ---------------------------------------------------------------------------

	/** Crea o edita la reseña de quien escribe; devuelve la vista y si es nueva. */
	record Saved(ReviewView view, boolean created) {
	}

	Saved save(UUID itemId, UUID userId, ReviewRequest r) {
		ItemSummary item = reviewable(itemId);
		if (!enabled(item)) {
			throw ApiException.unprocessable("module-disabled", "Reviews are not enabled in this hobby");
		}
		// Lo que aún no ha salido no lo ha probado nadie (ADR-180); una reseña de antes se puede editar
		if (item.upcoming(clock) && find(itemId, userId).isEmpty()) {
			throw ApiException.unprocessable("item-not-released-review", "The item is not out yet: it cannot be reviewed");
		}
		if (r.rating() == null || r.rating() < 1 || r.rating() > 10) {
			throw ApiException.badRequest("validation", "rating: 1-10");
		}
		String title = blankToNull(r.title());
		String body = blankToNull(r.body());
		if (title != null && title.length() > 150) {
			throw ApiException.badRequest("validation", "title: maximum 150 characters");
		}
		if (body != null && body.length() > 10000) {
			throw ApiException.badRequest("validation", "body: maximum 10000 characters");
		}
		String guarded = ((title == null ? "" : title) + "\n" + (body == null ? "" : body)).strip();
		if (!guarded.isEmpty()) {
			guard.check(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.REVIEW, guarded);
		}
		boolean spoilers = Boolean.TRUE.equals(r.containsSpoilers()) && body != null;
		Timestamp now = Timestamp.from(clock.instant());
		Optional<Review> existing = find(itemId, userId);
		UUID id;
		if (existing.isPresent()) {
			id = existing.get().id();
			jdbc.sql("""
					UPDATE item_reviews SET rating = :rating, title = :title, body = :body, contains_spoilers = :sp,
					       updated_at = :now, updated_by = :u, version = version + 1
					WHERE id = :id
					""")
				.param("rating", r.rating())
				.param("title", title)
				.param("body", body)
				.param("sp", spoilers)
				.param("now", now)
				.param("u", userId)
				.param("id", id)
				.update();
		}
		else {
			id = Ids.newId();
			jdbc.sql("""
					INSERT INTO item_reviews (id, item_id, hobby_id, user_id, rating, title, body, contains_spoilers,
					                          created_at, updated_at, created_by, updated_by)
					VALUES (:id, :item, :hobby, :u, :rating, :title, :body, :sp, :now, :now, :u, :u)
					""")
				.param("id", id)
				.param("item", itemId)
				.param("hobby", item.hobbyId())
				.param("u", userId)
				.param("rating", r.rating())
				.param("title", title)
				.param("body", body)
				.param("sp", spoilers)
				.param("now", now)
				.update();
		}
		refreshRating(itemId);
		events.publishEvent(new ReviewPublished(id, itemId, item.hobbyId(), userId, r.rating(), existing.isEmpty()));
		Review saved = find(itemId, userId).orElseThrow();
		if (!guarded.isEmpty() && existing.isEmpty()) {
			guard.published(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.REVIEW, saved.id(), guarded);
		}
		return new Saved(view(saved, users.byId(userId).orElseThrow(), userId, null,
				counts(List.of(saved.id()), userId, Set.of()).get(saved.id())), existing.isEmpty());
	}

	void deleteMine(UUID itemId, UUID userId) {
		Review r = find(itemId, userId).orElseThrow(() -> ApiException.notFound("Review"));
		softDelete(r);
	}

	/** Borrado desde un reporte (moderación de la plataforma). */
	boolean remove(UUID reviewId) {
		Optional<Review> r = byId(reviewId);
		r.ifPresent(this::softDelete);
		return r.isPresent();
	}

	private void softDelete(Review r) {
		jdbc.sql("UPDATE item_reviews SET deleted_at = :now WHERE id = :id")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", r.id())
			.update();
		refreshRating(r.itemId());
		events.publishEvent(new ReviewRemoved(r.id(), r.itemId(), r.userId()));
	}

	/** Copia la nota media del item en Content (para ordenar el catálogo por nota). */
	private void refreshRating(UUID itemId) {
		// Por turnos: con dos reseñas a la vez, la segunda tiene que contar la primera (ADR-325)
		jdbc.sql("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended('item-rating:' || :item, 0))) l")
			.param("item", itemId.toString())
			.query(Integer.class)
			.single();
		record Stats(java.math.BigDecimal avg, int count) {
		}
		Stats st = jdbc.sql("""
				SELECT round(avg(rating)::numeric, 2), count(*) FROM item_reviews WHERE item_id = :item AND deleted_at IS NULL
				""").param("item", itemId).query((rs, n) -> new Stats(rs.getBigDecimal(1), rs.getInt(2))).single();
		ratings.update(itemId, st.avg(), st.count());
	}

	/** Al anonimizar una cuenta, sus reseñas desaparecen. */
	void deleteAllOf(UUID userId) {
		jdbc.sql("DELETE FROM review_votes WHERE user_id = :u").param("u", userId).update();
		jdbc.sql("DELETE FROM review_replies WHERE user_id = :u").param("u", userId).update();
		List<UUID> itemIds = jdbc.sql("SELECT DISTINCT item_id FROM item_reviews WHERE user_id = :u")
			.param("u", userId)
			.query(UUID.class)
			.list();
		jdbc.sql("DELETE FROM item_reviews WHERE user_id = :u").param("u", userId).update();
		itemIds.forEach(this::refreshRating);
	}

	/** Exportación RGPD: respuestas escritas por el usuario. */
	@Transactional(readOnly = true)
	List<Map<String, Object>> repliesOf(UUID userId) {
		return jdbc.sql("SELECT review_id, body, created_at FROM review_replies WHERE user_id = :u AND deleted_at IS NULL ORDER BY id")
			.param("u", userId)
			.query()
			.listOfRows();
	}

	/** Exportación RGPD: reseñas que el usuario marcó como útiles. */
	@Transactional(readOnly = true)
	List<Map<String, Object>> votesOf(UUID userId) {
		return jdbc.sql("SELECT review_id, created_at FROM review_votes WHERE user_id = :u ORDER BY created_at")
			.param("u", userId)
			.query()
			.listOfRows();
	}

	/** Vista de una reseña para quien la mira (tras votar o responder). */
	@Transactional(readOnly = true)
	ReviewView single(UUID reviewId, UUID viewer) {
		Review r = byId(reviewId).orElseThrow(() -> ApiException.notFound("Review"));
		PublicUser author = users.byId(r.userId()).orElseThrow(() -> ApiException.notFound("Review"));
		return view(r, author, viewer, null, counts(List.of(r.id()), viewer, Set.of()).get(r.id()));
	}

	@Transactional(readOnly = true)
	Optional<Review> byId(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM item_reviews WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.query(Review::map)
			.optional();
	}

	@Transactional(readOnly = true)
	List<Review> allOf(UUID userId) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM item_reviews WHERE user_id = :u AND deleted_at IS NULL ORDER BY id")
			.param("u", userId)
			.query(Review::map)
			.list();
	}

	// --- Utilidades --------------------------------------------------------------------------

	private Optional<Review> find(UUID itemId, UUID userId) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM item_reviews WHERE item_id = :i AND user_id = :u AND deleted_at IS NULL")
			.param("i", itemId)
			.param("u", userId)
			.query(Review::map)
			.optional();
	}

	/** Item publicado de un hobby activo. */
	private ItemSummary reviewable(UUID itemId) {
		return items.find(itemId)
			.filter(ItemSummary::published)
			.filter(i -> hobby(i.hobbyId()).isPresent())
			.orElseThrow(() -> ApiException.notFound("Item"));
	}

	private boolean enabled(ItemSummary item) {
		return hobby(item.hobbyId()).map(h -> h.moduleEnabled(MODULE)).orElse(false);
	}

	private Optional<HobbySummary> hobby(UUID id) {
		return hobbies.activeHobbies().stream().filter(h -> h.id().equals(id)).findFirst();
	}

	Map<UUID, String> slugs() {
		return hobbies.activeHobbies().stream().collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
	}

	/** Usuario cuyo perfil puede ver {@code viewer} (si no, 404). */
	PublicUser visibleUser(String username, UUID viewer) {
		return users.byUsername(username)
			.filter(u -> u.id().equals(viewer) || users.canViewProfile(u, viewer))
			.filter(u -> viewer == null || u.id().equals(viewer) || !graph.blocked(u.id(), viewer))
			.orElseThrow(() -> ApiException.notFound("User"));
	}

	static String title(ItemSummary i) {
		String t = i.titleI18n() == null || i.titleI18n().isEmpty() ? null : I18n.resolve(i.titleI18n());
		return t == null || t.isBlank() ? i.title() : t;
	}

	private static ReviewView view(Review r, PublicUser author, UUID viewer, Counts counts, ReviewItemView item) {
		return view(r, author, viewer, item, counts);
	}

	private static ReviewView view(Review r, PublicUser author, UUID viewer, ReviewItemView item, Counts counts) {
		Counts c = counts == null ? new Counts(0, false, 0) : counts;
		return new ReviewView(r.id(),
				new ReviewAuthorView(author.username(), author.displayName(), FileCatalog.thumbUrl(author.avatarFileId()),
						author.avatarFrame()),
				r.rating(), r.title(), r.body(), r.spoilers(), r.createdAt(),
				r.updatedAt().isAfter(r.createdAt().plusSeconds(60)), r.userId().equals(viewer), item, c.helpful(),
				c.voted(), c.replies());
	}

	/** Votos «útil», si el lector votó y respuestas visibles (sin las de usuarios bloqueados). */
	record Counts(int helpful, boolean voted, int replies) {
	}

	private Map<UUID, Counts> counts(List<UUID> reviewIds, UUID viewer, Set<UUID> hidden) {
		Map<UUID, Counts> out = new java.util.HashMap<>();
		if (reviewIds.isEmpty()) {
			return out;
		}
		// Sin bloqueos se pasa un id imposible para no cambiar la consulta
		Set<UUID> excluded = hidden.isEmpty() ? Set.of(new UUID(0, 0)) : hidden;
		jdbc.sql("""
				SELECT id,
				       (SELECT count(*) FROM review_votes v WHERE v.review_id = i.id),
				       (SELECT count(*) > 0 FROM review_votes v WHERE v.review_id = i.id AND v.user_id = :viewer),
				       (SELECT count(*) FROM review_replies r WHERE r.review_id = i.id AND r.deleted_at IS NULL
				          AND r.user_id NOT IN (:hidden))
				FROM item_reviews i WHERE i.id IN (:ids)
				""")
			.param("ids", reviewIds)
			.param("viewer", viewer == null ? new UUID(0, 0) : viewer)
			.param("hidden", excluded)
			.query((rs, n) -> out.put(rs.getObject(1, UUID.class), new Counts(rs.getInt(2), rs.getBoolean(3), rs.getInt(4))))
			.list();
		return out;
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

}
