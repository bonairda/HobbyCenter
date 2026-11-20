package com.hobbycenter.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.identity.events.IdentityEvents.FriendRequestAccepted;
import com.hobbycenter.identity.events.IdentityEvents.FriendRequestSent;
import com.hobbycenter.identity.events.IdentityEvents.UserBlocked;
import com.hobbycenter.identity.events.IdentityEvents.UserFollowed;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Grafo social: seguir, amistades (solicitud, aceptar, rechazar, cancelar, eliminar) y
 * bloqueos (ADR-044). Un bloqueo borra los follows y la amistad entre los dos e impide
 * crear relaciones nuevas en cualquier sentido.
 */
@Service
@Transactional
public class SocialService {

	private final JdbcClient jdbc;

	private final JdbcSocialGraph graph;

	private final UserDirectory users;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	SocialService(JdbcClient jdbc, JdbcSocialGraph graph, UserDirectory users, ApplicationEventPublisher events,
			Clock clock) {
		this.jdbc = jdbc;
		this.graph = graph;
		this.users = users;
		this.events = events;
		this.clock = clock;
	}

	/** Usuario resumido para listas. */
	public record UserSummary(UUID id, String username, String displayName, UUID avatarFileId) {

		static UserSummary of(PublicUser u) {
			return new UserSummary(u.id(), u.username(), u.displayName(), u.avatarFileId());
		}

	}

	/**
	 * Relación del visitante con un perfil.
	 * @param friendship NONE, FRIENDS, OUTGOING (solicitud enviada) o INCOMING (recibida)
	 * @param blocking el visitante ha bloqueado al dueño
	 * @param blockedBy el dueño ha bloqueado al visitante
	 */
	public record Relation(boolean self, boolean following, boolean followedBy, String friendship,
			UUID friendRequestId, boolean blocking, boolean blockedBy) {

		static final Relation ANONYMOUS = new Relation(false, false, false, "NONE", null, false, false);

	}

	public record Counts(long followers, long following, long friends) {
	}

	public record FriendRequest(UUID id, UserSummary user, Instant createdAt) {
	}

	public record FriendRequests(List<FriendRequest> incoming, List<FriendRequest> outgoing) {
	}

	public record Friend(UserSummary user, Instant since) {
	}

	// --- Lectura -------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public Relation relation(UUID ownerId, UUID viewer) {
		if (viewer == null) {
			return Relation.ANONYMOUS;
		}
		if (ownerId.equals(viewer)) {
			return new Relation(true, false, false, "NONE", null, false, false);
		}
		var row = jdbc.sql("""
				SELECT id, requester_id, status FROM friendships
				WHERE status IN ('PENDING', 'ACCEPTED')
				  AND ((requester_id = :a AND addressee_id = :b) OR (requester_id = :b AND addressee_id = :a))
				""")
			.param("a", viewer)
			.param("b", ownerId)
			.query((rs, n) -> new Object[] { rs.getObject("id", UUID.class), rs.getObject("requester_id", UUID.class),
					rs.getString("status") })
			.optional();
		String friendship = "NONE";
		UUID requestId = null;
		if (row.isPresent()) {
			Object[] r = row.get();
			if ("ACCEPTED".equals(r[2])) {
				friendship = "FRIENDS";
			}
			else {
				friendship = viewer.equals(r[1]) ? "OUTGOING" : "INCOMING";
				requestId = (UUID) r[0];
			}
		}
		return new Relation(false, graph.follows(viewer, ownerId), graph.follows(ownerId, viewer), friendship,
				requestId, graph.blocks(viewer, ownerId), graph.blocks(ownerId, viewer));
	}

	@Transactional(readOnly = true)
	public Counts counts(UUID userId) {
		long followers = jdbc.sql("SELECT count(*) FROM follows f JOIN users u ON u.id = f.follower_id "
				+ "WHERE f.followee_id = :u AND u.deleted_at IS NULL AND u.status = 'ACTIVE'")
			.param("u", userId)
			.query(Long.class)
			.single();
		long following = jdbc.sql("SELECT count(*) FROM follows f JOIN users u ON u.id = f.followee_id "
				+ "WHERE f.follower_id = :u AND u.deleted_at IS NULL AND u.status = 'ACTIVE'")
			.param("u", userId)
			.query(Long.class)
			.single();
		return new Counts(followers, following, graph.friends(userId).size());
	}

	/** Seguidores o seguidos de un perfil visible para el visitante, más recientes primero. */
	@Transactional(readOnly = true)
	public PageResponse<UserSummary> followList(String username, UUID viewer, boolean followers, int page, int size) {
		PublicUser owner = visibleProfile(username, viewer);
		int p = Math.max(0, page);
		int s = Math.clamp(size, 1, 100);
		String column = followers ? "follower_id" : "followee_id";
		String key = followers ? "followee_id" : "follower_id";
		List<UUID> ids = jdbc.sql("SELECT f." + column + " FROM follows f JOIN users u ON u.id = f." + column
				+ " WHERE f." + key + " = :u AND u.deleted_at IS NULL AND u.status = 'ACTIVE'"
				+ " ORDER BY f.created_at DESC LIMIT :limit OFFSET :offset")
			.param("u", owner.id())
			.param("limit", s)
			.param("offset", p * s)
			.query(UUID.class)
			.list();
		Counts counts = counts(owner.id());
		long total = followers ? counts.followers() : counts.following();
		return new PageResponse<>(summaries(ids), p, s, total, (int) Math.ceil((double) total / s));
	}

	@Transactional(readOnly = true)
	public List<Friend> friends(UUID userId) {
		List<Object[]> rows = jdbc.sql("""
				SELECT CASE WHEN requester_id = :u THEN addressee_id ELSE requester_id END AS friend, responded_at
				FROM friendships WHERE status = 'ACCEPTED' AND (requester_id = :u OR addressee_id = :u)
				ORDER BY responded_at DESC
				""")
			.param("u", userId)
			.query((rs, n) -> new Object[] { rs.getObject("friend", UUID.class),
					rs.getTimestamp("responded_at").toInstant() })
			.list();
		Map<UUID, PublicUser> found = users.byIds(rows.stream().map(r -> (UUID) r[0]).toList());
		List<Friend> result = new ArrayList<>();
		for (Object[] r : rows) {
			PublicUser u = found.get((UUID) r[0]);
			if (u != null) {
				result.add(new Friend(UserSummary.of(u), (Instant) r[1]));
			}
		}
		return result;
	}

	@Transactional(readOnly = true)
	public FriendRequests requests(UUID userId) {
		return new FriendRequests(requestList(userId, true), requestList(userId, false));
	}

	private List<FriendRequest> requestList(UUID userId, boolean incoming) {
		String mine = incoming ? "addressee_id" : "requester_id";
		String other = incoming ? "requester_id" : "addressee_id";
		List<Object[]> rows = jdbc.sql("SELECT id, " + other + " AS other, created_at FROM friendships "
				+ "WHERE status = 'PENDING' AND " + mine + " = :u ORDER BY created_at DESC")
			.param("u", userId)
			.query((rs, n) -> new Object[] { rs.getObject("id", UUID.class), rs.getObject("other", UUID.class),
					rs.getTimestamp("created_at").toInstant() })
			.list();
		Map<UUID, PublicUser> found = users.byIds(rows.stream().map(r -> (UUID) r[1]).toList());
		List<FriendRequest> result = new ArrayList<>();
		for (Object[] r : rows) {
			PublicUser u = found.get((UUID) r[1]);
			if (u != null) {
				result.add(new FriendRequest((UUID) r[0], UserSummary.of(u), (Instant) r[2]));
			}
		}
		return result;
	}

	@Transactional(readOnly = true)
	public List<UserSummary> blocks(UUID userId) {
		return summaries(jdbc.sql("SELECT blocked_id FROM user_blocks WHERE blocker_id = :u ORDER BY created_at DESC")
			.param("u", userId)
			.query(UUID.class)
			.list());
	}

	// --- Seguir ------------------------------------------------------------------------------

	public void follow(UUID viewer, String username) {
		PublicUser target = other(viewer, username);
		requireNotBlocked(viewer, target.id());
		int inserted = jdbc.sql("INSERT INTO follows (follower_id, followee_id, created_at) VALUES (:a, :b, :now) "
				+ "ON CONFLICT DO NOTHING")
			.param("a", viewer)
			.param("b", target.id())
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.update();
		if (inserted > 0) {
			events.publishEvent(new UserFollowed(viewer, target.id()));
		}
	}

	public void unfollow(UUID viewer, String username) {
		PublicUser target = other(viewer, username);
		jdbc.sql("DELETE FROM follows WHERE follower_id = :a AND followee_id = :b")
			.param("a", viewer)
			.param("b", target.id())
			.update();
	}

	// --- Amistad --------------------------------------------------------------------------

	/**
	 * Envía una solicitud. Si el otro ya había enviado una, se acepta; una solicitud
	 * rechazada se puede volver a enviar.
	 */
	public FriendRequest sendRequest(UUID viewer, String username) {
		PublicUser target = other(viewer, username);
		requireNotBlocked(viewer, target.id());
		Relation relation = relation(target.id(), viewer);
		switch (relation.friendship()) {
			case "FRIENDS" -> throw ApiException.conflict("already-friends", "You are already friends");
			case "OUTGOING" -> throw ApiException.conflict("friend-request-exists", "The request was already sent");
			case "INCOMING" -> {
				accept(viewer, relation.friendRequestId());
				return new FriendRequest(relation.friendRequestId(), UserSummary.of(target), clock.instant());
			}
			default -> {
			}
		}
		jdbc.sql("""
				DELETE FROM friendships WHERE status = 'DECLINED'
				  AND ((requester_id = :a AND addressee_id = :b) OR (requester_id = :b AND addressee_id = :a))
				""").param("a", viewer).param("b", target.id()).update();
		UUID id = Ids.newId();
		Instant now = clock.instant();
		jdbc.sql("INSERT INTO friendships (id, requester_id, addressee_id, status, created_at) "
				+ "VALUES (:id, :a, :b, 'PENDING', :now)")
			.param("id", id)
			.param("a", viewer)
			.param("b", target.id())
			.param("now", java.sql.Timestamp.from(now))
			.update();
		events.publishEvent(new FriendRequestSent(id, viewer, target.id()));
		return new FriendRequest(id, UserSummary.of(target), now);
	}

	public void accept(UUID viewer, UUID requestId) {
		UUID requester = pendingFor(requestId, viewer, true);
		jdbc.sql("UPDATE friendships SET status = 'ACCEPTED', responded_at = :now WHERE id = :id")
			.param("id", requestId)
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.update();
		events.publishEvent(new FriendRequestAccepted(requestId, requester, viewer));
	}

	public void decline(UUID viewer, UUID requestId) {
		pendingFor(requestId, viewer, true);
		jdbc.sql("UPDATE friendships SET status = 'DECLINED', responded_at = :now WHERE id = :id")
			.param("id", requestId)
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.update();
	}

	/** El solicitante retira su solicitud pendiente. */
	public void cancel(UUID viewer, UUID requestId) {
		pendingFor(requestId, viewer, false);
		jdbc.sql("DELETE FROM friendships WHERE id = :id").param("id", requestId).update();
	}

	public void unfriend(UUID viewer, String username) {
		PublicUser target = other(viewer, username);
		jdbc.sql("""
				DELETE FROM friendships WHERE status = 'ACCEPTED'
				  AND ((requester_id = :a AND addressee_id = :b) OR (requester_id = :b AND addressee_id = :a))
				""").param("a", viewer).param("b", target.id()).update();
	}

	/** Devuelve el otro usuario de una solicitud pendiente en la que el visitante es destinatario o solicitante. */
	private UUID pendingFor(UUID requestId, UUID viewer, boolean asAddressee) {
		String column = asAddressee ? "addressee_id" : "requester_id";
		String other = asAddressee ? "requester_id" : "addressee_id";
		return jdbc.sql("SELECT " + other + " FROM friendships WHERE id = :id AND status = 'PENDING' AND " + column
				+ " = :u")
			.param("id", requestId)
			.param("u", viewer)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Friend request"));
	}

	// --- Bloqueos ----------------------------------------------------------------------------

	public void block(UUID viewer, String username) {
		PublicUser target = other(viewer, username);
		int inserted = jdbc.sql("INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (:a, :b, :now) "
				+ "ON CONFLICT DO NOTHING")
			.param("a", viewer)
			.param("b", target.id())
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.update();
		jdbc.sql("DELETE FROM follows WHERE (follower_id = :a AND followee_id = :b) OR (follower_id = :b AND followee_id = :a)")
			.param("a", viewer)
			.param("b", target.id())
			.update();
		jdbc.sql("DELETE FROM friendships WHERE (requester_id = :a AND addressee_id = :b) OR (requester_id = :b AND addressee_id = :a)")
			.param("a", viewer)
			.param("b", target.id())
			.update();
		if (inserted > 0) {
			events.publishEvent(new UserBlocked(viewer, target.id()));
		}
	}

	public void unblock(UUID viewer, String username) {
		PublicUser target = other(viewer, username);
		jdbc.sql("DELETE FROM user_blocks WHERE blocker_id = :a AND blocked_id = :b")
			.param("a", viewer)
			.param("b", target.id())
			.update();
	}

	// --- Datos personales (RGPD) ---------------------------------------------------------------

	/** Seguidos, seguidores, amistades, solicitudes y bloqueos del usuario, por username. */
	@Transactional(readOnly = true)
	public Map<String, Object> export(UUID userId) {
		Map<String, Object> data = new java.util.LinkedHashMap<>();
		data.put("following", usernames(jdbc.sql("SELECT followee_id FROM follows WHERE follower_id = :u")
			.param("u", userId).query(UUID.class).list()));
		data.put("followers", usernames(jdbc.sql("SELECT follower_id FROM follows WHERE followee_id = :u")
			.param("u", userId).query(UUID.class).list()));
		data.put("friends", friends(userId).stream().map(f -> f.user().username()).toList());
		FriendRequests r = requests(userId);
		data.put("friendRequestsReceived", r.incoming().stream().map(f -> f.user().username()).toList());
		data.put("friendRequestsSent", r.outgoing().stream().map(f -> f.user().username()).toList());
		data.put("blocked", blocks(userId).stream().map(UserSummary::username).toList());
		return data;
	}

	/** Borra el grafo social de una cuenta anonimizada. */
	public void forget(UUID userId) {
		jdbc.sql("DELETE FROM follows WHERE follower_id = :u OR followee_id = :u").param("u", userId).update();
		jdbc.sql("DELETE FROM friendships WHERE requester_id = :u OR addressee_id = :u").param("u", userId).update();
		jdbc.sql("DELETE FROM user_blocks WHERE blocker_id = :u OR blocked_id = :u").param("u", userId).update();
	}

	private List<String> usernames(List<UUID> ids) {
		Map<UUID, PublicUser> found = users.byIds(ids);
		return ids.stream().map(found::get).filter(java.util.Objects::nonNull).map(PublicUser::username).toList();
	}

	// --- Internos -----------------------------------------------------------------------------

	private PublicUser visibleProfile(String username, UUID viewer) {
		PublicUser owner = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		if (!users.canViewProfile(owner, viewer)) {
			throw ApiException.forbidden("private-content", "This profile is private");
		}
		return owner;
	}

	private PublicUser other(UUID viewer, String username) {
		PublicUser target = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		if (target.id().equals(viewer)) {
			throw ApiException.unprocessable("cannot-target-self", "You cannot do this with your own account");
		}
		return target;
	}

	private void requireNotBlocked(UUID viewer, UUID target) {
		if (graph.blocked(viewer, target)) {
			throw ApiException.forbidden("user-blocked", "There is a block between you and this user");
		}
	}

	private List<UserSummary> summaries(List<UUID> ids) {
		Map<UUID, PublicUser> found = users.byIds(ids);
		return ids.stream().map(found::get).filter(java.util.Objects::nonNull).map(UserSummary::of).toList();
	}

}
