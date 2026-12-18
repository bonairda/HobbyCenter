package com.hobbycenter.collection.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.web.ApiException;

/**
 * Con quién se comparte cada lista (ADR-141). Quien tiene acceso la ve aunque sea privada; con
 * {@code canEdit} también añade, quita y ordena. Un bloqueo entre los dos lo corta sin borrarlo.
 */
@Component
class ListSharing {

	static final int MAX_PEOPLE = 50;

	private static final int SHARES_PER_HOUR = 60;

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final RateLimiter limiter;

	ListSharing(JdbcClient jdbc, UserDirectory users, SocialGraph graph, RateLimiter limiter) {
		this.jdbc = jdbc;
		this.users = users;
		this.graph = graph;
		this.limiter = limiter;
	}

	record Share(UUID listId, UUID userId, boolean canEdit, Instant createdAt) {
	}

	/** Acceso de alguien a una lista de otra persona: vacío si no se la han compartido. */
	Optional<Share> access(UUID listId, UUID ownerId, UUID userId) {
		if (userId == null || graph.blocked(ownerId, userId)) {
			return Optional.empty();
		}
		return jdbc.sql("SELECT * FROM user_list_shares WHERE list_id = :l AND user_id = :u")
			.param("l", listId)
			.param("u", userId)
			.query(ListSharing::share)
			.optional();
	}

	List<Share> people(UUID listId) {
		return jdbc.sql("SELECT * FROM user_list_shares WHERE list_id = :l ORDER BY created_at")
			.param("l", listId)
			.query(ListSharing::share)
			.list();
	}

	/** Lo que han compartido con {@code userId}, por lista. */
	Map<UUID, Share> sharedWith(UUID userId) {
		Map<UUID, Share> out = new HashMap<>();
		jdbc.sql("SELECT * FROM user_list_shares WHERE user_id = :u")
			.param("u", userId)
			.query(ListSharing::share)
			.list()
			.forEach(s -> out.put(s.listId(), s));
		return out;
	}

	Map<UUID, Integer> counts(Collection<UUID> listIds) {
		Map<UUID, Integer> out = new HashMap<>();
		if (!listIds.isEmpty()) {
			jdbc.sql("SELECT list_id, count(*) AS n FROM user_list_shares WHERE list_id IN (:ids) GROUP BY list_id")
				.param("ids", listIds)
				.query((rs, n) -> out.put(rs.getObject("list_id", UUID.class), rs.getInt("n")))
				.list();
		}
		return out;
	}

	Set<UUID> blocked(UUID userId) {
		return graph.blockedEitherWay(userId);
	}

	/** A quién sigue {@code userId}: sus listas públicas salen en «De gente que sigues». */
	Set<UUID> following(UUID userId) {
		return graph.following(userId);
	}

	// --- Guardadas: listas de otras personas que alguien se queda en Mis listas -----------------

	/** Las que tiene guardadas {@code userId}, la última guardada primero. */
	List<UUID> saved(UUID userId) {
		return jdbc.sql("SELECT list_id FROM user_list_saves WHERE user_id = :u ORDER BY created_at DESC")
			.param("u", userId)
			.query(UUID.class)
			.list();
	}

	boolean isSaved(UUID listId, UUID userId) {
		return userId != null && jdbc.sql("SELECT count(*) > 0 FROM user_list_saves WHERE list_id = :l AND user_id = :u")
			.param("l", listId)
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

	void save(UUID listId, UUID userId) {
		jdbc.sql("""
				INSERT INTO user_list_saves (list_id, user_id) VALUES (:l, :u)
				ON CONFLICT (list_id, user_id) DO NOTHING
				""").param("l", listId).param("u", userId).update();
	}

	void unsave(UUID listId, UUID userId) {
		jdbc.sql("DELETE FROM user_list_saves WHERE list_id = :l AND user_id = :u")
			.param("l", listId)
			.param("u", userId)
			.update();
	}

	/**
	 * Comparte o cambia el permiso.
	 * @return la persona, si es nueva en la lista (hay que avisarla)
	 */
	Optional<UUID> share(UUID ownerId, UUID listId, String username, boolean canEdit) {
		PublicUser to = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		if (to.id().equals(ownerId)) {
			throw ApiException.unprocessable("cannot-target-self", "The list is already yours");
		}
		int changed = jdbc.sql("UPDATE user_list_shares SET can_edit = :e WHERE list_id = :l AND user_id = :u")
			.param("e", canEdit)
			.param("l", listId)
			.param("u", to.id())
			.update();
		if (changed > 0) {
			return Optional.empty();
		}
		if (!accepts(ownerId, to)) {
			throw ApiException.forbidden("share-not-allowed", "This person does not accept lists from you");
		}
		if (people(listId).size() >= MAX_PEOPLE) {
			throw ApiException.unprocessable("share-limit", "Maximum " + MAX_PEOPLE + " people per list");
		}
		if (!limiter.tryAcquire("list-share|" + ownerId, SHARES_PER_HOUR, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many requests, try again later");
		}
		int added = jdbc.sql("""
				INSERT INTO user_list_shares (list_id, user_id, can_edit) VALUES (:l, :u, :e)
				ON CONFLICT (list_id, user_id) DO NOTHING
				""").param("l", listId).param("u", to.id()).param("e", canEdit).update();
		return added > 0 ? Optional.of(to.id()) : Optional.empty();
	}

	void remove(UUID listId, UUID userId) {
		jdbc.sql("DELETE FROM user_list_shares WHERE list_id = :l AND user_id = :u")
			.param("l", listId)
			.param("u", userId)
			.update();
	}

	/** Las mismas puertas que los mensajes (ADR-094): quien no quiere mensajes tampoco recibe listas. */
	private boolean accepts(UUID from, PublicUser to) {
		if (graph.blocked(from, to.id())) {
			return false;
		}
		return switch (to.messages()) {
			case "NOBODY", "FRIENDS" -> graph.areFriends(from, to.id());
			case "FOLLOWING" -> graph.following(to.id()).contains(from) || graph.areFriends(from, to.id());
			default -> true;
		};
	}

	private static Share share(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Share(rs.getObject("list_id", UUID.class), rs.getObject("user_id", UUID.class),
				rs.getBoolean("can_edit"), rs.getTimestamp("created_at").toInstant());
	}

}
