package com.hobbycenter.identity.application;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.events.IdentityEvents.RoleChanged;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Roles personalizados (ADR-089): conjuntos de permisos con nombre. Los del sistema no se editan
 * ni se borran. Los cambios llegan a cada persona en su siguiente refresh (≤ 15 min).
 */
@Service
public class RoleAdminService {

	public record RoleInfo(String code, Map<String, String> name, boolean system, Set<String> permissions,
			long members) {
	}

	public record PermissionInfo(String code, String description) {
	}

	private final JdbcClient jdbc;

	private final ApplicationEventPublisher events;

	private final tools.jackson.databind.json.JsonMapper json;

	RoleAdminService(JdbcClient jdbc, ApplicationEventPublisher events, tools.jackson.databind.json.JsonMapper json) {
		this.jdbc = jdbc;
		this.events = events;
		this.json = json;
	}

	private Map<String, String> names(String text) {
		return json.readValue(text, new tools.jackson.core.type.TypeReference<Map<String, String>>() {
		});
	}

	@Transactional(readOnly = true)
	public List<RoleInfo> roles() {
		Map<String, RoleInfo> out = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT r.code, r.name_i18n::text AS name, r.system,
				       (SELECT count(*) FROM user_roles ur WHERE ur.role_id = r.id) AS members,
				       coalesce(array_agg(p.code ORDER BY p.code) FILTER (WHERE p.code IS NOT NULL), '{}') AS perms
				FROM roles r
				LEFT JOIN role_permissions rp ON rp.role_id = r.id
				LEFT JOIN permissions p ON p.id = rp.permission_id
				GROUP BY r.id, r.code, r.name_i18n, r.system
				ORDER BY r.system DESC, r.code
				""").query((rs, n) -> {
			String[] perms = (String[]) rs.getArray("perms").getArray();
			out.put(rs.getString("code"), new RoleInfo(rs.getString("code"), names(rs.getString("name")),
					rs.getBoolean("system"), new TreeSet<>(Arrays.asList(perms)), rs.getLong("members")));
			return null;
		}).list();
		return new ArrayList<>(out.values());
	}

	@Transactional(readOnly = true)
	public List<PermissionInfo> permissions() {
		return jdbc.sql("SELECT code, description FROM permissions ORDER BY code")
			.query((rs, n) -> new PermissionInfo(rs.getString("code"), rs.getString("description")))
			.list();
	}

	@Transactional
	public RoleInfo create(String code, Map<String, String> name, Set<String> permissions) {
		String c = code == null ? "" : code.strip().toUpperCase(java.util.Locale.ROOT);
		if (!c.matches("^[A-Z][A-Z0-9_]{2,29}$")) {
			throw ApiException.badRequest("validation", "code: 3-30 letters, digits or _ starting with a letter");
		}
		if (jdbc.sql("SELECT count(*) > 0 FROM roles WHERE code = :c").param("c", c).query(Boolean.class).single()) {
			throw ApiException.conflict("role-exists", "The role already exists");
		}
		requireName(name);
		UUID id = Ids.newId();
		jdbc.sql("INSERT INTO roles (id, code, name_i18n, system) VALUES (:id, :c, CAST(:n AS jsonb), false)")
			.param("id", id)
			.param("c", c)
			.param("n", json.writeValueAsString(name))
			.update();
		setPermissions(id, permissions);
		events.publishEvent(new RoleChanged(c, "created", CurrentUser.id()));
		return find(c);
	}

	@Transactional
	public RoleInfo update(String code, Map<String, String> name, Set<String> permissions) {
		UUID id = customRole(code);
		requireName(name);
		jdbc.sql("UPDATE roles SET name_i18n = CAST(:n AS jsonb) WHERE id = :id")
			.param("n", json.writeValueAsString(name))
			.param("id", id)
			.update();
		jdbc.sql("DELETE FROM role_permissions WHERE role_id = :id").param("id", id).update();
		setPermissions(id, permissions);
		events.publishEvent(new RoleChanged(code, "updated", CurrentUser.id()));
		return find(code);
	}

	/** Borra un rol personalizado; quien lo tuviera lo pierde. */
	@Transactional
	public void delete(String code) {
		UUID id = customRole(code);
		jdbc.sql("DELETE FROM user_roles WHERE role_id = :id").param("id", id).update();
		jdbc.sql("DELETE FROM role_permissions WHERE role_id = :id").param("id", id).update();
		jdbc.sql("DELETE FROM roles WHERE id = :id").param("id", id).update();
		events.publishEvent(new RoleChanged(code, "deleted", CurrentUser.id()));
	}

	private RoleInfo find(String code) {
		return roles().stream().filter(r -> r.code().equals(code)).findFirst().orElseThrow();
	}

	private UUID customRole(String code) {
		record Row(UUID id, boolean system) {
		}
		Row row = jdbc.sql("SELECT id, system FROM roles WHERE code = :c")
			.param("c", code)
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getBoolean("system")))
			.optional()
			.orElseThrow(() -> ApiException.notFound("Role"));
		if (row.system()) {
			throw ApiException.unprocessable("system-role", "System roles cannot be changed");
		}
		return row.id();
	}

	private void requireName(Map<String, String> name) {
		if (name == null || name.getOrDefault("es", "").isBlank() || name.values().stream().anyMatch(v -> v != null && v.length() > 80)) {
			throw ApiException.badRequest("validation", "name: es is required (max. 80)");
		}
	}

	private void setPermissions(UUID roleId, Set<String> permissions) {
		Set<String> wanted = permissions == null ? Set.of() : permissions;
		if (wanted.isEmpty()) {
			throw ApiException.badRequest("validation", "permissions: at least one");
		}
		int inserted = jdbc.sql("""
				INSERT INTO role_permissions (role_id, permission_id)
				SELECT :r, p.id FROM permissions p WHERE p.code IN (:codes)
				""").param("r", roleId).param("codes", wanted).update();
		if (inserted != wanted.size()) {
			throw ApiException.badRequest("unknown-permission", "Unknown permission in " + wanted);
		}
	}

}
