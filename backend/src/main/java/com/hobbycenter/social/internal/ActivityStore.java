package com.hobbycenter.social.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.hobbycenter.shared.Ids;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Acceso a activities, activity_comments, activity_reactions y mentions. */
@Repository
class ActivityStore {

	/** Verbos de actividad. */
	enum Verb {

		ADDED_TO_COLLECTION, ADDED_TO_WISHLIST, TRACKING_CHANGED, CREATED_LIST, FOLLOWED, POSTED_TOPIC, REVIEWED,
		/** Entrada pública del diario (ADR-102). */
		LOGGED

	}

	record Activity(UUID id, UUID actorId, Verb verb, String objectType, UUID objectId, UUID hobbyId,
			Map<String, Object> payload, boolean publicActivity, Instant createdAt) {
	}

	record Comment(UUID id, UUID activityId, UUID authorId, String body, UUID parentId, Instant createdAt) {
	}

	private static final String ACTIVITY_COLUMNS = "id, actor_id, verb, object_type, object_id, hobby_id, payload::text AS payload, visibility, created_at";

	private final JdbcClient jdbc;

	private final JsonMapper json;

	ActivityStore(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	// --- Actividades ------------------------------------------------------------------------

	UUID insert(UUID actorId, Verb verb, String objectType, UUID objectId, UUID hobbyId, Map<String, Object> payload,
			boolean publicActivity, Instant now) {
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO activities (id, actor_id, verb, object_type, object_id, hobby_id, payload, visibility, created_at)
				VALUES (:id, :actor, :verb, :type, :object, :hobby, CAST(:payload AS jsonb), :visibility, :now)
				""")
			.param("id", id)
			.param("actor", actorId)
			.param("verb", verb.name())
			.param("type", objectType)
			.param("object", objectId)
			.param("hobby", hobbyId)
			.param("payload", json.writeValueAsString(payload))
			.param("visibility", publicActivity ? "PUBLIC" : "PRIVATE")
			.param("now", Timestamp.from(now))
			.update();
		return id;
	}

	/**
	 * Añade algo a la lista o a la colección: si la misma persona acaba de hacer lo mismo en el mismo
	 * hobby, se suma a aquella actividad («añadió 12 cartas») en vez de llenar el feed (ADR-193).
	 */
	void insertGrouped(UUID actorId, Verb verb, UUID itemId, UUID hobbyId, Map<String, Object> payload, String status,
			boolean publicActivity, Instant now, java.time.Duration window) {
		// Los eventos llegan a la vez: sin este bloqueo, dos se creerían el primero del grupo
		jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
			.param("key", "activity|" + actorId + "|" + verb)
			.query((rs, n) -> 1)
			.list();
		Optional<UUID> head = jdbc.sql("""
				SELECT id FROM activities
				WHERE actor_id = :actor AND verb = :verb AND hobby_id IS NOT DISTINCT FROM CAST(:hobby AS uuid)
				  AND visibility = :visibility AND group_id IS NULL AND deleted_at IS NULL AND created_at > :since
				  AND payload ->> 'status' IS NOT DISTINCT FROM CAST(:status AS text)
				ORDER BY id DESC LIMIT 1
				""")
			.param("actor", actorId)
			.param("verb", verb.name())
			.param("hobby", hobbyId)
			.param("visibility", publicActivity ? "PUBLIC" : "PRIVATE")
			.param("since", Timestamp.from(now.minus(window)))
			.param("status", status)
			.query(UUID.class)
			.optional();
		UUID id = insert(actorId, verb, "ITEM", itemId, hobbyId, payload, publicActivity, now);
		head.ifPresent(h -> jdbc.sql("UPDATE activities SET group_id = :h WHERE id = :id").param("h", h).param("id", id).update());
	}

	/** Items que se sumaron a cada actividad, los primeros antes. */
	Map<UUID, List<UUID>> grouped(Collection<UUID> headIds) {
		Map<UUID, List<UUID>> out = new HashMap<>();
		if (!headIds.isEmpty()) {
			jdbc.sql("SELECT group_id, object_id FROM activities WHERE group_id IN (:ids) AND deleted_at IS NULL ORDER BY id")
				.param("ids", headIds)
				.query((rs, n) -> out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new java.util.ArrayList<>())
					.add(rs.getObject(2, UUID.class)))
				.list();
		}
		return out;
	}

	/** ¿Hay ya una actividad igual reciente? Evita repetir la misma acción en el feed. */
	boolean recentDuplicate(UUID actorId, Verb verb, UUID objectId, String status, Instant since) {
		return jdbc.sql("""
				SELECT count(*) > 0 FROM activities
				WHERE actor_id = :actor AND verb = :verb AND object_id = :object AND deleted_at IS NULL
				  AND created_at > :since AND (CAST(:status AS text) IS NULL OR payload ->> 'status' = CAST(:status AS text))
				""")
			.param("actor", actorId)
			.param("verb", verb.name())
			.param("object", objectId)
			.param("status", status)
			.param("since", Timestamp.from(since))
			.query(Boolean.class)
			.single();
	}

	Optional<Activity> find(UUID id) {
		return jdbc.sql("SELECT " + ACTIVITY_COLUMNS + " FROM activities WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.query(this::activity)
			.optional();
	}

	/**
	 * Actividades de {@code actors} anteriores a {@code before} (por id: UUID v7), las
	 * más recientes primero. Las privadas solo si su actor es {@code viewer}.
	 */
	/** @param hobbyId null, todas; {@link #NONE}, las que no son de ningún hobby */
	List<Activity> page(Collection<UUID> actors, UUID hobbyId, UUID viewer, UUID before, int limit) {
		if (actors.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("SELECT " + ACTIVITY_COLUMNS + """
				 FROM activities
				WHERE actor_id IN (:actors) AND deleted_at IS NULL AND group_id IS NULL
				  AND (visibility = 'PUBLIC' OR actor_id = :viewer)
				  AND (CAST(:hobby AS uuid) IS NULL OR hobby_id IS NOT DISTINCT FROM NULLIF(CAST(:hobby AS uuid), :none))
				  AND (CAST(:before AS uuid) IS NULL OR id < CAST(:before AS uuid))
				ORDER BY id DESC LIMIT :limit
				""")
			.param("actors", actors)
			.param("hobby", hobbyId)
			.param("none", NONE)
			.param("viewer", viewer)
			.param("before", before)
			.param("limit", limit)
			.query(this::activity)
			.list();
	}

	/** Lo que hizo una persona en un hobby entre dos momentos, también lo que se juntó en otra actividad. */
	List<Activity> between(UUID actor, UUID hobbyId, UUID viewer, Instant from, Instant to, int limit) {
		return jdbc.sql("SELECT " + ACTIVITY_COLUMNS + """
				 FROM activities
				WHERE actor_id = :actor AND deleted_at IS NULL AND created_at >= :from AND created_at < :to
				  AND hobby_id IS NOT DISTINCT FROM CAST(:hobby AS uuid)
				  AND (visibility = 'PUBLIC' OR actor_id = :viewer)
				ORDER BY id DESC LIMIT :limit
				""")
			.param("actor", actor)
			.param("hobby", hobbyId)
			.param("viewer", viewer)
			.param("from", Timestamp.from(from))
			.param("to", Timestamp.from(to))
			.param("limit", limit)
			.query(this::activity)
			.list();
	}

	/** Para pedir lo que no es de ningún hobby. */
	static final UUID NONE = new UUID(0, 0);

	/** Actividades visibles de esas personas, por hobby. */
	List<Map.Entry<UUID, Long>> countByHobby(Collection<UUID> actors, UUID viewer) {
		if (actors.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("""
				SELECT hobby_id, count(*) FROM activities
				WHERE actor_id IN (:actors) AND deleted_at IS NULL AND group_id IS NULL AND (visibility = 'PUBLIC' OR actor_id = :viewer)
				GROUP BY hobby_id
				""")
			.param("actors", actors)
			.param("viewer", viewer)
			.query((rs, n) -> (Map.Entry<UUID, Long>) new java.util.AbstractMap.SimpleEntry<>(
					rs.getObject(1, UUID.class), rs.getLong(2)))
			.list();
	}

	/** Hobby de una actividad, si es de uno. */
	java.util.Optional<UUID> hobby(UUID id) {
		return jdbc.sql("SELECT hobby_id FROM activities WHERE id = :id AND hobby_id IS NOT NULL")
			.param("id", id)
			.query(UUID.class)
			.optional();
	}

	void delete(UUID id, Instant now) {
		jdbc.sql("UPDATE activities SET deleted_at = :now WHERE (id = :id OR group_id = :id) AND deleted_at IS NULL")
			.param("id", id)
			.param("now", Timestamp.from(now))
			.update();
	}

	/** Borra la actividad de una reseña (al borrarla su autor o la moderación). */
	void deleteReview(UUID actorId, UUID itemId, Instant now) {
		jdbc.sql("UPDATE activities SET deleted_at = :now WHERE actor_id = :a AND verb = 'REVIEWED' AND object_id = :i AND deleted_at IS NULL")
			.param("a", actorId)
			.param("i", itemId)
			.param("now", Timestamp.from(now))
			.update();
	}

	/** Borra la actividad de seguir a alguien (al dejar de seguirle o bloquearle). */
	void deleteFollow(UUID actorId, UUID followeeId, Instant now) {
		jdbc.sql("UPDATE activities SET deleted_at = :now WHERE actor_id = :a AND verb = 'FOLLOWED' AND object_id = :b AND deleted_at IS NULL")
			.param("a", actorId)
			.param("b", followeeId)
			.param("now", Timestamp.from(now))
			.update();
	}

	// --- Reacciones -----------------------------------------------------------------------

	/** @return true si es una reacción nueva (no un cambio de tipo) */
	boolean react(UUID activityId, UUID userId, String reaction, Instant now) {
		boolean existed = jdbc.sql("SELECT count(*) > 0 FROM activity_reactions WHERE activity_id = :a AND user_id = :u")
			.param("a", activityId)
			.param("u", userId)
			.query(Boolean.class)
			.single();
		jdbc.sql("""
				INSERT INTO activity_reactions (activity_id, user_id, reaction, created_at) VALUES (:a, :u, :r, :now)
				ON CONFLICT (activity_id, user_id) DO UPDATE SET reaction = EXCLUDED.reaction
				""")
			.param("a", activityId)
			.param("u", userId)
			.param("r", reaction)
			.param("now", Timestamp.from(now))
			.update();
		return !existed;
	}

	void unreact(UUID activityId, UUID userId) {
		jdbc.sql("DELETE FROM activity_reactions WHERE activity_id = :a AND user_id = :u")
			.param("a", activityId)
			.param("u", userId)
			.update();
	}

	/** Recuento por tipo de reacción de cada actividad. */
	Map<UUID, Map<String, Integer>> reactionCounts(Collection<UUID> activityIds) {
		Map<UUID, Map<String, Integer>> result = new HashMap<>();
		if (activityIds.isEmpty()) {
			return result;
		}
		jdbc.sql("SELECT activity_id, reaction, count(*) AS n FROM activity_reactions WHERE activity_id IN (:ids) GROUP BY activity_id, reaction")
			.param("ids", activityIds)
			.query((rs, n) -> {
				result.computeIfAbsent(rs.getObject("activity_id", UUID.class), k -> new HashMap<>())
					.put(rs.getString("reaction"), rs.getInt("n"));
				return null;
			})
			.list();
		return result;
	}

	Map<UUID, String> myReactions(Collection<UUID> activityIds, UUID userId) {
		Map<UUID, String> result = new HashMap<>();
		if (activityIds.isEmpty() || userId == null) {
			return result;
		}
		jdbc.sql("SELECT activity_id, reaction FROM activity_reactions WHERE activity_id IN (:ids) AND user_id = :u")
			.param("ids", activityIds)
			.param("u", userId)
			.query((rs, n) -> result.put(rs.getObject("activity_id", UUID.class), rs.getString("reaction")))
			.list();
		return result;
	}

	// --- Comentarios ------------------------------------------------------------------------

	UUID addComment(UUID activityId, UUID authorId, String body, UUID parentId, Instant now) {
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO activity_comments (id, activity_id, author_id, body, parent_id, created_at, updated_at, created_by, updated_by)
				VALUES (:id, :a, :u, :body, :parent, :now, :now, :u, :u)
				""")
			.param("id", id)
			.param("a", activityId)
			.param("u", authorId)
			.param("body", body)
			.param("parent", parentId)
			.param("now", Timestamp.from(now))
			.update();
		return id;
	}

	Optional<Comment> comment(UUID id) {
		return jdbc.sql("SELECT id, activity_id, author_id, body, parent_id, created_at FROM activity_comments WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.query(ActivityStore::comment)
			.optional();
	}

	List<Comment> comments(UUID activityId) {
		return jdbc.sql("SELECT id, activity_id, author_id, body, parent_id, created_at FROM activity_comments WHERE activity_id = :a AND deleted_at IS NULL ORDER BY created_at, id")
			.param("a", activityId)
			.query(ActivityStore::comment)
			.list();
	}

	void deleteComment(UUID id, Instant now) {
		jdbc.sql("UPDATE activity_comments SET deleted_at = :now WHERE id = :id")
			.param("id", id)
			.param("now", Timestamp.from(now))
			.update();
	}

	Map<UUID, Integer> commentCounts(Collection<UUID> activityIds) {
		Map<UUID, Integer> result = new HashMap<>();
		if (activityIds.isEmpty()) {
			return result;
		}
		jdbc.sql("SELECT activity_id, count(*) AS n FROM activity_comments WHERE activity_id IN (:ids) AND deleted_at IS NULL GROUP BY activity_id")
			.param("ids", activityIds)
			.query((rs, n) -> result.put(rs.getObject("activity_id", UUID.class), rs.getInt("n")))
			.list();
		return result;
	}

	void mention(UUID mentionedUserId, UUID authorId, UUID commentId, Instant now) {
		jdbc.sql("""
				INSERT INTO mentions (id, mentioned_user_id, author_id, source_type, source_id, created_at)
				VALUES (:id, :m, :a, 'ACTIVITY_COMMENT', :s, :now) ON CONFLICT DO NOTHING
				""")
			.param("id", Ids.newId())
			.param("m", mentionedUserId)
			.param("a", authorId)
			.param("s", commentId)
			.param("now", Timestamp.from(now))
			.update();
	}

	// --- Mapeo ------------------------------------------------------------------------------

	private Activity activity(ResultSet rs, int n) throws SQLException {
		Map<String, Object> payload = json.readValue(rs.getString("payload"), new TypeReference<Map<String, Object>>() {
		});
		return new Activity(rs.getObject("id", UUID.class), rs.getObject("actor_id", UUID.class),
				Verb.valueOf(rs.getString("verb")), rs.getString("object_type"), rs.getObject("object_id", UUID.class),
				rs.getObject("hobby_id", UUID.class), payload, "PUBLIC".equals(rs.getString("visibility")),
				rs.getTimestamp("created_at").toInstant());
	}

	private static Comment comment(ResultSet rs, int n) throws SQLException {
		return new Comment(rs.getObject("id", UUID.class), rs.getObject("activity_id", UUID.class),
				rs.getObject("author_id", UUID.class), rs.getString("body"), rs.getObject("parent_id", UUID.class),
				rs.getTimestamp("created_at").toInstant());
	}

}
