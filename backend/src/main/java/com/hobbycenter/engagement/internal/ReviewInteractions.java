package com.hobbycenter.engagement.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.engagement.EngagementEvents.ReviewReplied;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewAuthorView;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewReplyView;
import com.hobbycenter.engagement.internal.EngagementDtos.ReviewView;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Votos «útil» y respuestas en las reseñas. No se vota la propia; quienes se bloquean no
 * interactúan. Una respuesta la borran su autor, el autor de la reseña o moderación.
 */
@Service
@Transactional
class ReviewInteractions {

	private static final String MODERATE = "moderation.report.manage";

	private final JdbcClient jdbc;

	private final ReviewService reviews;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final ItemCatalog items;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final com.hobbycenter.shared.safety.ContentGuard guard;

	ReviewInteractions(JdbcClient jdbc, ReviewService reviews, UserDirectory users, SocialGraph graph, ItemCatalog items,
			ApplicationEventPublisher events, Clock clock, com.hobbycenter.shared.safety.ContentGuard guard) {
		this.guard = guard;
		this.jdbc = jdbc;
		this.reviews = reviews;
		this.users = users;
		this.graph = graph;
		this.items = items;
		this.events = events;
		this.clock = clock;
	}

	ReviewView vote(UUID reviewId, UUID userId) {
		ReviewService.Review r = visible(reviewId, userId);
		if (r.userId().equals(userId)) {
			throw ApiException.unprocessable("own-review", "You cannot vote your own review");
		}
		jdbc.sql("INSERT INTO review_votes (review_id, user_id) VALUES (:r, :u) ON CONFLICT DO NOTHING")
			.param("r", reviewId)
			.param("u", userId)
			.update();
		return reviews.single(reviewId, userId);
	}

	ReviewView unvote(UUID reviewId, UUID userId) {
		visible(reviewId, userId);
		jdbc.sql("DELETE FROM review_votes WHERE review_id = :r AND user_id = :u").param("r", reviewId).param("u", userId).update();
		return reviews.single(reviewId, userId);
	}

	@Transactional(readOnly = true)
	List<ReviewReplyView> replies(UUID reviewId, UUID viewer) {
		ReviewService.Review r = visible(reviewId, viewer);
		Set<UUID> hidden = viewer == null ? Set.of() : graph.blockedEitherWay(viewer);
		record Row(UUID id, UUID userId, String body, Instant createdAt) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT id, user_id, body, created_at FROM review_replies
				WHERE review_id = :r AND deleted_at IS NULL ORDER BY id LIMIT 200
				""")
			.param("r", reviewId)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
					rs.getTimestamp(4).toInstant()))
			.list()
			.stream()
			.filter(x -> !hidden.contains(x.userId()))
			.toList();
		Map<UUID, PublicUser> people = users.byIds(rows.stream().map(Row::userId).collect(Collectors.toSet()));
		boolean moderator = viewer != null && CurrentUser.hasAuthority(MODERATE);
		return rows.stream()
			.filter(x -> people.containsKey(x.userId()))
			.map(x -> {
				PublicUser a = people.get(x.userId());
				boolean canDelete = viewer != null
						&& (viewer.equals(x.userId()) || viewer.equals(r.userId()) || moderator);
				return new ReviewReplyView(x.id(),
						new ReviewAuthorView(a.username(), a.displayName(), FileCatalog.thumbUrl(a.avatarFileId()),
								a.avatarFrame()), x.body(),
						x.createdAt(), canDelete);
			})
			.toList();
	}

	ReviewReplyView reply(UUID reviewId, UUID userId, String body) {
		ReviewService.Review r = visible(reviewId, userId);
		String text = body == null ? "" : body.strip();
		if (text.isEmpty() || text.length() > 2000) {
			throw ApiException.badRequest("validation", "body: 1-2000 characters");
		}
		guard.check(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.REPLY, text);
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO review_replies (id, review_id, user_id, body, created_at) VALUES (:id, :r, :u, :b, :now)
				""")
			.param("id", id)
			.param("r", reviewId)
			.param("u", userId)
			.param("b", text)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		String title = items.find(r.itemId()).map(ReviewService::title).orElse("");
		events.publishEvent(new ReviewReplied(reviewId, id, r.itemId(), r.userId(), userId, title));
		return replies(reviewId, userId).stream()
			.filter(x -> x.id().equals(id))
			.findFirst()
			.orElseThrow();
	}

	void deleteReply(UUID replyId, UUID userId) {
		record Row(UUID reviewId, UUID author) {
		}
		Row row = jdbc.sql("SELECT review_id, user_id FROM review_replies WHERE id = :id AND deleted_at IS NULL")
			.param("id", replyId)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.optional()
			.orElseThrow(() -> ApiException.notFound("Reply"));
		UUID reviewAuthor = reviews.byId(row.reviewId()).map(ReviewService.Review::userId).orElse(null);
		if (!userId.equals(row.author()) && !userId.equals(reviewAuthor) && !CurrentUser.hasAuthority(MODERATE)) {
			throw ApiException.forbidden("forbidden", "Only its author, the review author or moderation can delete it");
		}
		jdbc.sql("UPDATE review_replies SET deleted_at = :now WHERE id = :id")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", replyId)
			.update();
	}

	/** Reseña existente y no oculta por un bloqueo entre su autor y quien la mira. */
	private ReviewService.Review visible(UUID reviewId, UUID viewer) {
		ReviewService.Review r = reviews.byId(reviewId).orElseThrow(() -> ApiException.notFound("Review"));
		if (viewer != null && !viewer.equals(r.userId()) && graph.blocked(r.userId(), viewer)) {
			throw ApiException.notFound("Review");
		}
		return r;
	}

}
