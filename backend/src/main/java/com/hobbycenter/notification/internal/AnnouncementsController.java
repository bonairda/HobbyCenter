package com.hobbycenter.notification.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.audience.Audience;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.cache.ShortMemory;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Anuncios (ADR-091, ADR-323): principales en la cabecera y secundarios en Inicio: texto en dos idiomas, nivel (información o aviso), público
 * (todas las personas, con sesión, Premium o equipos de tienda) y fechas de inicio y fin.
 */
@RestController
@RequestMapping("/api/v1")
class AnnouncementsController {

	private static final List<String> LEVELS = List.of("INFO", "WARNING");

	private static final List<String> AUDIENCES = List.of("ALL", "AUTHENTICATED", "PREMIUM", "SHOP_TEAM");

	/** MAIN: la barra de arriba, en toda la web; SECONDARY: una tarjeta en Inicio (ADR-323). */
	private static final List<String> PLACEMENTS = List.of("MAIN", "SECONDARY");

	private final JdbcClient jdbc;

	private final Audience audience;

	private final JsonMapper json;

	private final Clock clock;

	private final org.springframework.context.ApplicationEventPublisher events;

	AnnouncementsController(JdbcClient jdbc, Audience audience, JsonMapper json, Clock clock,
			org.springframework.context.ApplicationEventPublisher events) {
		this.events = events;
		this.jdbc = jdbc;
		this.audience = audience;
		this.json = json;
		this.clock = clock;
	}

	record ActiveAnnouncementView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String message,
			@Schema(requiredMode = REQUIRED) String level, @Schema(requiredMode = REQUIRED) String placement,
			@Schema(requiredMode = REQUIRED) boolean dismissible) {
	}

	record AnnouncementView(@Schema(requiredMode = REQUIRED) UUID id,
			@Schema(requiredMode = REQUIRED) Map<String, String> message, @Schema(requiredMode = REQUIRED) String level,
			@Schema(requiredMode = REQUIRED) String audience, @Schema(requiredMode = REQUIRED) Instant startsAt,
			Instant endsAt, @Schema(requiredMode = REQUIRED) boolean active,
			@Schema(requiredMode = REQUIRED) String placement, @Schema(requiredMode = REQUIRED) boolean dismissible) {
	}

	/** @param dismissible si cada persona puede cerrarlo; sin decirlo, sí */
	record AnnouncementRequest(Map<String, String> message, String level, String audience, Instant startsAt,
			Instant endsAt, String placement, Boolean dismissible) {
	}

	private record Row(UUID id, Map<String, String> message, String level, String audience, Instant startsAt,
			Instant endsAt, String placement, boolean dismissible) {
	}

	/**
	 * Los que no han terminado: se piden al abrir la app y casi nunca cambian (ADR-310). Al editarlos se
	 * olvida; en otra instancia, tardan como mucho esto.
	 */
	private final ShortMemory<String, List<Row>> current = new ShortMemory<>(Duration.ofSeconds(30));

	private void forget() {
		current.clear();
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					current.clear();
				}
			});
		}
	}

	private List<Row> rows(String where) {
		return jdbc.sql("SELECT id, message_i18n::text AS m, level, audience, starts_at, ends_at, placement, dismissible"
				+ " FROM announcements " + where + " ORDER BY level = 'WARNING' DESC, starts_at DESC")
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class),
					json.readValue(rs.getString("m"), new TypeReference<Map<String, String>>() {
					}), rs.getString("level"), rs.getString("audience"), rs.getTimestamp("starts_at").toInstant(),
					rs.getTimestamp("ends_at") == null ? null : rs.getTimestamp("ends_at").toInstant(),
					rs.getString("placement"), rs.getBoolean("dismissible")))
			.list();
	}

	/** Los anuncios vigentes para quien mira (también sin sesión). */
	@GetMapping("/announcements/active")
	List<ActiveAnnouncementView> listActiveAnnouncements() {
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		Instant now = clock.instant();
		return current.get("", () -> rows("WHERE ends_at IS NULL OR ends_at > now()")).stream()
			.filter(r -> !r.startsAt().isAfter(now) && (r.endsAt() == null || r.endsAt().isAfter(now)))
			.filter(r -> switch (r.audience()) {
				case "ALL" -> true;
				case "AUTHENTICATED" -> viewer != null;
				default -> viewer != null && audience.contains(new Audience.Segment(r.audience(), null), viewer);
			})
			.map(r -> new ActiveAnnouncementView(r.id(), I18n.resolve(r.message()), r.level(), r.placement(),
					r.dismissible()))
			.toList();
	}

	@GetMapping("/admin/announcements")
	@PreAuthorize("hasAuthority('notification.broadcast')")
	List<AnnouncementView> listAnnouncements() {
		Instant now = clock.instant();
		return rows("").stream()
			.map(r -> new AnnouncementView(r.id(), r.message(), r.level(), r.audience(), r.startsAt(), r.endsAt(),
					!r.startsAt().isAfter(now) && (r.endsAt() == null || r.endsAt().isAfter(now)),
					r.placement(), r.dismissible()))
			.toList();
	}

	@PostMapping("/admin/announcements")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('notification.broadcast')")
	@Transactional
	AnnouncementView createAnnouncement(@RequestBody AnnouncementRequest r) {
		UUID id = Ids.newId();
		save(id, r, true);
		return listAnnouncements().stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
	}

	@PutMapping("/admin/announcements/{id}")
	@PreAuthorize("hasAuthority('notification.broadcast')")
	@Transactional
	AnnouncementView updateAnnouncement(@PathVariable UUID id, @RequestBody AnnouncementRequest r) {
		save(id, r, false);
		return listAnnouncements().stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
	}

	@DeleteMapping("/admin/announcements/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('notification.broadcast')")
	void deleteAnnouncement(@PathVariable UUID id) {
		jdbc.sql("DELETE FROM announcements WHERE id = :id").param("id", id).update();
		forget();
	}

	private void save(UUID id, AnnouncementRequest r, boolean create) {
		Map<String, String> message = r.message() == null ? Map.of() : r.message();
		String es = message.getOrDefault("es", "");
		if (es.isBlank() || message.values().stream().anyMatch(v -> v != null && v.length() > 300)) {
			throw ApiException.badRequest("validation", "message: es is required (max. 300)");
		}
		String level = r.level() == null ? "INFO" : r.level();
		String target = r.audience() == null ? "ALL" : r.audience();
		String placement = r.placement() == null ? "MAIN" : r.placement();
		if (!LEVELS.contains(level) || !AUDIENCES.contains(target) || !PLACEMENTS.contains(placement)) {
			throw ApiException.badRequest("validation",
					"level: " + LEVELS + "; audience: " + AUDIENCES + "; placement: " + PLACEMENTS);
		}
		Instant starts = r.startsAt() == null ? clock.instant() : r.startsAt();
		if (r.endsAt() != null && !r.endsAt().isAfter(starts)) {
			throw ApiException.badRequest("validation", "endsAt must be after startsAt");
		}
		String sql = create ? """
				INSERT INTO announcements (id, message_i18n, level, audience, starts_at, ends_at, created_by,
				  placement, dismissible)
				VALUES (:id, CAST(:m AS jsonb), :level, :audience, :starts, :ends, :by, :placement, :dismissible)
				""" : """
				UPDATE announcements SET message_i18n = CAST(:m AS jsonb), level = :level, audience = :audience,
				  starts_at = :starts, ends_at = :ends, placement = :placement, dismissible = :dismissible, updated_at = now()
				WHERE id = :id
				""";
		int n = jdbc.sql(sql)
			.param("id", id)
			.param("m", json.writeValueAsString(message))
			.param("level", level)
			.param("audience", target)
			.param("starts", Timestamp.from(starts))
			.param("ends", r.endsAt() == null ? null : Timestamp.from(r.endsAt()), java.sql.Types.TIMESTAMP)
			.param("by", CurrentUser.id())
			.param("placement", placement)
			.param("dismissible", !Boolean.FALSE.equals(r.dismissible()))
			.update();
		if (n == 0) {
			throw ApiException.notFound("Announcement");
		}
		forget();
		events.publishEvent(new com.hobbycenter.shared.admin.AdminActionRecorded(CurrentUser.id(),
				create ? "admin.announcement.created" : "admin.announcement.updated", "ANNOUNCEMENT", id,
				Map.of("audience", target, "level", level)));
	}

}
