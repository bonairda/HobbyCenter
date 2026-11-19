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

import com.hobbycenter.identity.UserDirectory;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@link UserDirectory} con una consulta sobre users + profiles + user_settings. */
@Component
class JdbcUserDirectory implements UserDirectory {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final String SELECT = """
			SELECT u.id, u.username, p.display_name, p.visibility, s.privacy::text AS privacy
			FROM users u
			JOIN profiles p ON p.user_id = u.id
			LEFT JOIN user_settings s ON s.user_id = u.id
			WHERE u.deleted_at IS NULL AND u.status = 'ACTIVE'
			""";

	private final JdbcClient jdbc;

	JdbcUserDirectory(JdbcClient jdbc) {
		this.jdbc = jdbc;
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
				"PUBLIC".equals(rs.getString("visibility")), flag(p, "showCollection"), flag(p, "showWishlist"),
				flag(p, "showLists"));
	}

	private static boolean flag(JsonNode node, String name) {
		JsonNode value = node.get(name);
		return value == null || value.asBoolean(true);
	}

}
