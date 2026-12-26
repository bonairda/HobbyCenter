package com.hobbycenter.identity.application;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@link UserDirectory} con una consulta sobre users + profiles + user_settings. */
@Component
class JdbcUserDirectory implements UserDirectory {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String SELECT = """
			SELECT u.id, u.username, p.display_name, p.avatar_file_id, p.avatar_frame, p.visibility, s.privacy::text AS privacy
			FROM users u
			JOIN profiles p ON p.user_id = u.id
			LEFT JOIN user_settings s ON s.user_id = u.id
			WHERE u.deleted_at IS NULL AND u.status = 'ACTIVE'
			""";

	private final JdbcClient jdbc;

	private final SocialGraph graph;

	JdbcUserDirectory(JdbcClient jdbc, SocialGraph graph) {
		this.jdbc = jdbc;
		this.graph = graph;
	}

	@Override
	public boolean canViewProfile(PublicUser owner, UUID viewer) {
		if (owner.id().equals(viewer)) {
			return true;
		}
		if (viewer != null && graph.blocked(owner.id(), viewer)) {
			return false;
		}
		if (owner.profilePublic()) {
			return true;
		}
		return owner.friendsOnly() && viewer != null && graph.areFriends(owner.id(), viewer);
	}

	@Override
	public java.util.Set<UUID> viewable(java.util.Collection<PublicUser> owners, UUID viewer) {
		java.util.Set<UUID> blocked = viewer == null || owners.isEmpty() ? java.util.Set.of()
				: graph.blockedEitherWay(viewer);
		return owners.stream()
			.filter(o -> o.id().equals(viewer) || !blocked.contains(o.id()) && (o.profilePublic()
					|| o.friendsOnly() && viewer != null && graph.areFriends(o.id(), viewer)))
			.map(PublicUser::id)
			.collect(java.util.stream.Collectors.toSet());
	}

	@Override
	public Optional<PublicUser> byUsername(String username) {
		if (username == null) {
			return Optional.empty();
		}
		return jdbc.sql(SELECT + " AND u.username = :u")
			.param("u", username.trim().toLowerCase(java.util.Locale.ROOT))
			.query(JdbcUserDirectory::map)
			.optional();
	}

	@Override
	public Optional<PublicUser> byId(UUID id) {
		return jdbc.sql(SELECT + " AND u.id = :id").param("id", id).query(JdbcUserDirectory::map).optional();
	}

	@Override
	public Optional<java.time.Instant> memberSince(UUID id) {
		return jdbc.sql("SELECT created_at FROM users WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.query((rs, n) -> rs.getTimestamp(1).toInstant())
			.optional();
	}

	@Override
	public Map<UUID, PublicUser> byIds(Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		return jdbc.sql(SELECT + " AND u.id IN (:ids)")
			.param("ids", ids)
			.query(JdbcUserDirectory::map)
			.list()
			.stream()
			.collect(Collectors.toMap(PublicUser::id, Function.identity()));
	}

	private static PublicUser map(ResultSet rs, int n) throws SQLException {
		String privacy = rs.getString("privacy");
		JsonNode p = privacy == null ? JSON.createObjectNode() : JSON.readTree(privacy);
		return new PublicUser(rs.getObject("id", UUID.class), rs.getString("username"), rs.getString("display_name"),
				rs.getObject("avatar_file_id", UUID.class), "PUBLIC".equals(rs.getString("visibility")),
				"FRIENDS".equals(rs.getString("visibility")), flag(p, "showCollection"), flag(p, "showWishlist"),
				flag(p, "showLists"), flag(p, "showActivity"),
				p.hasNonNull("messages") ? p.get("messages").asString() : "EVERYONE",
				rs.getString("avatar_frame"));
	}

	private static boolean flag(JsonNode node, String name) {
		JsonNode value = node.get(name);
		return value == null || value.asBoolean(true);
	}

}
