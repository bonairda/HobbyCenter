package com.hobbycenter.audit.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.json.JsonMapper;

/** Consulta del registro de auditoría desde administración (ADR-072). Solo lectura. */
@RestController
@RequestMapping("/api/v1")
class AuditController {

	private static final int MAX_SIZE = 100;

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final JsonMapper json;

	AuditController(JdbcClient jdbc, UserDirectory users, JsonMapper json) {
		this.jdbc = jdbc;
		this.users = users;
		this.json = json;
	}

	/**
	 * @param actor id o nombre de usuario de quien hizo la acción
	 * @param target id del objeto afectado
	 * @param action acción exacta o prefijo terminado en punto ({@code auth.})
	 */
	@GetMapping("/admin/audit")
	@PreAuthorize("hasAuthority('audit.read')")
	PageResponse<AuditEntryView> listAuditEntries(@RequestParam(required = false) String action,
			@RequestParam(required = false) String actor, @RequestParam(required = false) UUID target,
			@RequestParam(required = false) String ip, @RequestParam(required = false) Instant from,
			@RequestParam(required = false) Instant to, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size) {
		int pageSize = Math.clamp(size, 1, MAX_SIZE);
		int pageNumber = Math.max(page, 0);
		Where w = where(action, actor, target, ip, from, to);
		Map<String, Object> params = new HashMap<>(w.params());
		long total = jdbc.sql("SELECT count(*) FROM audit_logs" + w.sql()).params(params).query(Long.class).single();
		params.put("limit", pageSize);
		params.put("offset", (long) pageNumber * pageSize);
		List<Row> rows = jdbc.sql("""
				SELECT id, occurred_at, actor_id, action, target_type, target_id, host(ip) AS ip, user_agent, details::text AS details
				FROM audit_logs""" + w.sql() + " ORDER BY occurred_at DESC, id DESC LIMIT :limit OFFSET :offset")
			.params(params)
			.query(Row.class)
			.list();
		List<UUID> ids = new ArrayList<>();
		rows.forEach((r) -> {
			ids.add(r.actorId());
			if ("USER".equals(r.targetType())) {
				ids.add(r.targetId());
			}
		});
		Map<UUID, UserDirectory.PublicUser> known = users.byIds(ids.stream().filter(Objects::nonNull).toList());
		List<AuditEntryView> content = rows.stream()
			.map((r) -> new AuditEntryView(r.id(), r.occurredAt(), r.actorId(), username(known, r.actorId()),
					r.action(), r.targetType(), r.targetId(),
					"USER".equals(r.targetType()) ? username(known, r.targetId()) : null, r.ip(), r.userAgent(),
					parse(r.details())))
			.toList();
		int totalPages = (int) ((total + pageSize - 1) / pageSize);
		return new PageResponse<>(content, pageNumber, pageSize, total, totalPages);
	}

	/**
	 * Resumen visual de lo filtrado: entradas por día y familia de acción (sin fechas, los últimos
	 * 30 días) y lo más repetido (acciones, personas e IPs) para filtrar con un clic.
	 */
	@GetMapping("/admin/audit/stats")
	@PreAuthorize("hasAuthority('audit.read')")
	AuditStatsView getAuditStats(@RequestParam(required = false) String action,
			@RequestParam(required = false) String actor, @RequestParam(required = false) UUID target,
			@RequestParam(required = false) String ip, @RequestParam(required = false) Instant from,
			@RequestParam(required = false) Instant to) {
		Instant since = from != null ? from : (to != null ? to : Instant.now()).minus(java.time.Duration.ofDays(30));
		Where w = where(action, actor, target, ip, since, to);
		List<DayCount> days = jdbc.sql("""
				SELECT to_char(date_trunc('day', occurred_at AT TIME ZONE 'UTC'), 'YYYY-MM-DD') AS day,
				       split_part(action, '.', 1) AS family, count(*) AS count
				FROM audit_logs""" + w.sql() + " GROUP BY 1, 2 ORDER BY 1, 2")
			.params(w.params())
			.query(DayCount.class)
			.list();
		List<KeyCount> actions = top("action", w);
		List<KeyCount> ips = top("host(ip)", w);
		List<KeyCount> actorIds = top("actor_id::text", w);
		Map<UUID, UserDirectory.PublicUser> known = users
			.byIds(actorIds.stream().map((k) -> parseUuid(k.key())).filter(Objects::nonNull).toList());
		List<ActorCount> actors = actorIds.stream()
			.map((k) -> new ActorCount(UUID.fromString(k.key()), username(known, parseUuid(k.key())), k.count()))
			.toList();
		return new AuditStatsView(since, days, actions, actors, ips);
	}

	private List<KeyCount> top(String expression, Where w) {
		return jdbc.sql("SELECT " + expression + " AS key, count(*) AS count FROM audit_logs" + w.sql() + " AND "
				+ expression + " IS NOT NULL GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 5")
			.params(w.params())
			.query(KeyCount.class)
			.list();
	}

	private record Where(String sql, Map<String, Object> params) {
	}

	private Where where(String action, String actor, UUID target, String ip, Instant from, Instant to) {
		StringBuilder where = new StringBuilder(" WHERE true");
		Map<String, Object> params = new HashMap<>();
		if (action != null && !action.isBlank()) {
			if (action.endsWith(".")) {
				where.append(" AND action LIKE :action");
				params.put("action", action.replace("%", "").replace("_", "\\_") + "%");
			}
			else {
				where.append(" AND action = :action");
				params.put("action", action);
			}
		}
		if (actor != null && !actor.isBlank()) {
			UUID actorId = parseUuid(actor.strip());
			if (actorId == null) {
				actorId = users.byUsername(actor.strip().replaceFirst("^@", ""))
					.map(UserDirectory.PublicUser::id)
					.orElse(new UUID(0, 0));
			}
			where.append(" AND actor_id = :actor");
			params.put("actor", actorId);
		}
		if (target != null) {
			where.append(" AND target_id = :target");
			params.put("target", target);
		}
		if (ip != null && !ip.isBlank()) {
			where.append(" AND host(ip) = :ip");
			params.put("ip", ip.strip());
		}
		if (from != null) {
			where.append(" AND occurred_at >= :from");
			params.put("from", java.sql.Timestamp.from(from));
		}
		if (to != null) {
			where.append(" AND occurred_at < :to");
			params.put("to", java.sql.Timestamp.from(to));
		}
		return new Where(where.toString(), params);
	}

	/** Acciones registradas (para el filtro). */
	@GetMapping("/admin/audit/actions")
	@PreAuthorize("hasAuthority('audit.read')")
	List<String> listAuditActions() {
		return jdbc.sql("SELECT DISTINCT action FROM audit_logs ORDER BY action").query(String.class).list();
	}

	private static String username(Map<UUID, UserDirectory.PublicUser> known, UUID id) {
		UserDirectory.PublicUser u = id == null ? null : known.get(id);
		return u == null ? null : u.username();
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> parse(String details) {
		try {
			return details == null ? Map.of() : json.readValue(details, Map.class);
		}
		catch (RuntimeException ex) {
			return Map.of();
		}
	}

	private static UUID parseUuid(String value) {
		try {
			return UUID.fromString(value);
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	/** Entradas de un día (UTC, aaaa-mm-dd) de una familia de acciones ({@code auth}, {@code user}…). */
	record DayCount(@Schema(requiredMode = REQUIRED) String day, @Schema(requiredMode = REQUIRED) String family,
			@Schema(requiredMode = REQUIRED) long count) {
	}

	record KeyCount(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) long count) {
	}

	record ActorCount(@Schema(requiredMode = REQUIRED) UUID id, String username,
			@Schema(requiredMode = REQUIRED) long count) {
	}

	/** @param since inicio del periodo de la gráfica */
	record AuditStatsView(@Schema(requiredMode = REQUIRED) Instant since,
			@Schema(requiredMode = REQUIRED) List<DayCount> days, @Schema(requiredMode = REQUIRED) List<KeyCount> actions,
			@Schema(requiredMode = REQUIRED) List<ActorCount> actors, @Schema(requiredMode = REQUIRED) List<KeyCount> ips) {
	}

	record Row(UUID id, Instant occurredAt, UUID actorId, String action, String targetType, UUID targetId, String ip,
			String userAgent, String details) {
	}

	/**
	 * @param actorUsername nombre de quien actuó (null si es anónimo o la cuenta ya no está activa)
	 * @param targetUsername si el objeto es un usuario, su nombre
	 */
	record AuditEntryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) Instant occurredAt,
			UUID actorId, String actorUsername, @Schema(requiredMode = REQUIRED) String action, String targetType,
			UUID targetId, String targetUsername, String ip, String userAgent,
			@Schema(requiredMode = REQUIRED) Map<String, Object> details) {
	}

}
