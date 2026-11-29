package com.hobbycenter.notification.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Comunicaciones a grupos de personas (ADR-091): borrador, recuento de destinatarios, prueba a una
 * misma, programación y envío por lotes con la cola de entregas (reintentos y límites del
 * proveedor de email incluidos). La bandeja siempre; push y email según lo elegido y lo que cada
 * persona acepta (el email de «Novedades y anuncios» está desactivado por defecto).
 */
@Service
class BroadcastService {

	private static final Logger log = LoggerFactory.getLogger(BroadcastService.class);

	static final Set<String> CHANNELS = Set.of("IN_APP", "PUSH", "EMAIL");

	/** Personas por lote al enviar. */
	private static final int BATCH = 500;

	record Broadcast(UUID id, Map<String, String> title, Map<String, String> body, String link, Set<String> channels,
			List<Audience.Segment> segments, String status, Instant scheduledAt, Instant sentAt, Integer recipients,
			Instant createdAt) {
	}

	record Stats(long delivered, long failed, long pending) {
	}

	private final JdbcClient jdbc;

	private final Audience audience;

	private final NotificationStore store;

	private final DeliveryStore deliveries;

	private final WebPushSender push;

	private final FcmSender fcm;

	private final NotificationStream stream;

	private final JsonMapper json;

	private final Clock clock;

	private final TransactionTemplate tx;

	private final org.springframework.context.ApplicationEventPublisher events;

	BroadcastService(JdbcClient jdbc, Audience audience, NotificationStore store, DeliveryStore deliveries,
			WebPushSender push, FcmSender fcm, NotificationStream stream, JsonMapper json, Clock clock,
			TransactionTemplate tx, org.springframework.context.ApplicationEventPublisher events) {
		this.events = events;
		this.jdbc = jdbc;
		this.audience = audience;
		this.store = store;
		this.deliveries = deliveries;
		this.push = push;
		this.fcm = fcm;
		this.stream = stream;
		this.json = json;
		this.clock = clock;
		this.tx = tx;
	}

	// --- Lectura ---------------------------------------------------------------------------

	@Transactional(readOnly = true)
	List<Broadcast> list() {
		return jdbc.sql("""
				SELECT id, title_i18n::text AS t, body_i18n::text AS b, link, channels, segments::text AS s, status,
				       scheduled_at, sent_at, recipients, created_at
				FROM broadcasts ORDER BY created_at DESC LIMIT 100
				""").query((rs, n) -> map(rs)).list();
	}

	Broadcast get(UUID id) {
		return jdbc.sql("""
				SELECT id, title_i18n::text AS t, body_i18n::text AS b, link, channels, segments::text AS s, status,
				       scheduled_at, sent_at, recipients, created_at
				FROM broadcasts WHERE id = :id
				""").param("id", id).query((rs, n) -> map(rs)).optional().orElseThrow(() -> ApiException.notFound("Broadcast"));
	}

	private Broadcast map(java.sql.ResultSet rs) throws java.sql.SQLException {
		return new Broadcast(rs.getObject("id", UUID.class), texts(rs.getString("t")), texts(rs.getString("b")),
				rs.getString("link"), Set.of(rs.getString("channels").split(",")),
				json.readValue(rs.getString("s"), new TypeReference<List<Audience.Segment>>() {
				}), rs.getString("status"), instant(rs.getTimestamp("scheduled_at")), instant(rs.getTimestamp("sent_at")),
				rs.getObject("recipients", Integer.class), rs.getTimestamp("created_at").toInstant());
	}

	private Map<String, String> texts(String s) {
		return json.readValue(s, new TypeReference<Map<String, String>>() {
		});
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}

	/** Entregas de un envío por estado (todas las personas y canales externos). */
	@Transactional(readOnly = true)
	Stats stats(UUID id) {
		return jdbc.sql("""
				SELECT count(*) FILTER (WHERE d.status = 'SENT') AS delivered,
				       count(*) FILTER (WHERE d.status = 'FAILED') AS failed,
				       count(*) FILTER (WHERE d.status = 'PENDING') AS pending
				FROM notification_deliveries d JOIN notifications n ON n.id = d.notification_id
				WHERE n.type = 'ANNOUNCEMENT' AND n.payload ->> 'broadcastId' = :id
				""").param("id", id.toString())
			.query((rs, n) -> new Stats(rs.getLong("delivered"), rs.getLong("failed"), rs.getLong("pending")))
			.single();
	}

	/** Cuántas personas lo recibirían y cuántas por email (con el email aceptado). */
	@Transactional(readOnly = true)
	Map<String, Long> audienceOf(List<Audience.Segment> segments) {
		Set<UUID> people = audience.resolve(segments);
		long email = people.isEmpty() ? 0 : people.stream().filter(u -> store.enabled(u, NotificationType.ANNOUNCEMENT, NotificationStore.EMAIL)).count();
		long inbox = people.isEmpty() ? 0 : people.stream().filter(u -> store.enabled(u, NotificationType.ANNOUNCEMENT, NotificationStore.IN_APP)).count();
		Map<String, Long> out = new LinkedHashMap<>();
		out.put("recipients", inbox);
		out.put("email", email);
		return out;
	}

	// --- Escritura -------------------------------------------------------------------------

	@Transactional
	UUID save(UUID id, Map<String, String> title, Map<String, String> body, String link, Set<String> channels,
			List<Audience.Segment> segments) {
		validate(title, 120, "title");
		validate(body, 1000, "body");
		if (link != null && !link.isBlank() && (!link.startsWith("/") || link.length() > 300)) {
			throw ApiException.badRequest("validation", "link: an app path starting with /");
		}
		Set<String> ch = new java.util.TreeSet<>(channels == null ? Set.of() : channels);
		ch.add("IN_APP");
		if (!CHANNELS.containsAll(ch)) {
			throw ApiException.badRequest("validation", "channels: " + CHANNELS);
		}
		List<Audience.Segment> segs = segments == null ? List.of() : segments;
		audience.resolve(segs); // valida los segmentos
		String jsonSegments = json.writeValueAsString(segs);
		if (id == null) {
			UUID created = Ids.newId();
			jdbc.sql("""
					INSERT INTO broadcasts (id, title_i18n, body_i18n, link, channels, segments, created_by)
					VALUES (:id, CAST(:t AS jsonb), CAST(:b AS jsonb), :link, :ch, CAST(:s AS jsonb), :by)
					""")
				.param("id", created)
				.param("t", json.writeValueAsString(title))
				.param("b", json.writeValueAsString(body))
				.param("link", link == null || link.isBlank() ? null : link)
				.param("ch", String.join(",", ch))
				.param("s", jsonSegments)
				.param("by", CurrentUser.id())
				.update();
			return created;
		}
		requireStatus(id, "DRAFT");
		jdbc.sql("""
				UPDATE broadcasts SET title_i18n = CAST(:t AS jsonb), body_i18n = CAST(:b AS jsonb), link = :link,
				  channels = :ch, segments = CAST(:s AS jsonb), updated_at = now()
				WHERE id = :id
				""")
			.param("id", id)
			.param("t", json.writeValueAsString(title))
			.param("b", json.writeValueAsString(body))
			.param("link", link == null || link.isBlank() ? null : link)
			.param("ch", String.join(",", ch))
			.param("s", jsonSegments)
			.update();
		return id;
	}

	@Transactional
	void delete(UUID id) {
		requireStatus(id, "DRAFT");
		jdbc.sql("DELETE FROM broadcasts WHERE id = :id").param("id", id).update();
	}

	/** Programa el envío ({@code at} null = ahora mismo, en el siguiente minuto). */
	@Transactional
	void schedule(UUID id, Instant at) {
		requireStatus(id, "DRAFT");
		Instant when = at == null ? clock.instant() : at;
		if (when.isBefore(clock.instant().minusSeconds(60))) {
			throw ApiException.badRequest("validation", "scheduledAt: in the future");
		}
		jdbc.sql("UPDATE broadcasts SET status = 'SCHEDULED', scheduled_at = :at, updated_at = now() WHERE id = :id")
			.param("id", id)
			.param("at", Timestamp.from(when))
			.update();
		events.publishEvent(new com.hobbycenter.shared.admin.AdminActionRecorded(CurrentUser.id(),
				"admin.broadcast.scheduled", "BROADCAST", id, Map.of("scheduledAt", when.toString(),
						"recipients", audienceOf(get(id).segments()).get("recipients"))));
	}

	/** Cancela un envío programado (vuelve a borrador). */
	@Transactional
	void cancel(UUID id) {
		requireStatus(id, "SCHEDULED");
		jdbc.sql("UPDATE broadcasts SET status = 'DRAFT', scheduled_at = NULL, updated_at = now() WHERE id = :id")
			.param("id", id)
			.update();
	}

	/** Prueba: solo a quien lo prepara, por todos los canales elegidos (aunque no los tenga activados). */
	@Transactional
	void test(UUID id) {
		Broadcast b = get(id);
		UUID me = CurrentUser.id();
		deliver(b, me, true);
	}

	private void requireStatus(UUID id, String status) {
		String current = jdbc.sql("SELECT status FROM broadcasts WHERE id = :id")
			.param("id", id)
			.query(String.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Broadcast"));
		if (!status.equals(current)) {
			throw ApiException.unprocessable("broadcast-status", "The broadcast is " + current);
		}
	}

	private void validate(Map<String, String> texts, int max, String field) {
		if (texts == null || texts.getOrDefault("es", "").isBlank()
				|| texts.values().stream().anyMatch(v -> v != null && v.length() > max)) {
			throw ApiException.badRequest("validation", field + ": es is required (max. " + max + ")");
		}
	}

	// --- Envío -------------------------------------------------------------------------------

	/** Cada minuto: los envíos programados que tocan, de uno en uno en todo el clúster. */
	@Scheduled(fixedDelayString = "${hobbycenter.notification.broadcast-delay:PT1M}")
	public void sendDue() {
		ClusterLock.exclusively("notification.broadcasts", java.time.Duration.ofMinutes(30), () -> {
			List<UUID> due = jdbc.sql("SELECT id FROM broadcasts WHERE status = 'SCHEDULED' AND scheduled_at <= now() ORDER BY scheduled_at")
				.query(UUID.class)
				.list();
			due.forEach(this::send);
		});
	}

	void send(UUID id) {
		Broadcast b = get(id);
		jdbc.sql("UPDATE broadcasts SET status = 'SENDING', updated_at = now() WHERE id = :id AND status = 'SCHEDULED'")
			.param("id", id)
			.update();
		List<UUID> people = new ArrayList<>(audience.resolve(b.segments()));
		int sent = 0;
		for (int i = 0; i < people.size(); i += BATCH) {
			List<UUID> batch = people.subList(i, Math.min(people.size(), i + BATCH));
			Integer done = tx.execute(status -> {
				int n = 0;
				for (UUID u : batch) {
					if (deliver(b, u, false)) {
						n++;
					}
				}
				return n;
			});
			sent += done == null ? 0 : done;
		}
		int total = sent;
		tx.executeWithoutResult(status -> {
			jdbc.sql("UPDATE broadcasts SET status = 'SENT', sent_at = now(), recipients = :n, updated_at = now() WHERE id = :id")
				.param("id", id)
				.param("n", total)
				.update();
			events.publishEvent(new com.hobbycenter.shared.admin.AdminActionRecorded(null, "admin.broadcast.sent",
					"BROADCAST", id, Map.of("recipients", total)));
		});
		log.info("Broadcast {} sent to {} people", id, sent);
	}

	/** Un aviso para una persona y sus entregas por los canales elegidos que acepta. */
	private boolean deliver(Broadcast b, UUID recipient, boolean test) {
		if (!test && !store.enabled(recipient, NotificationType.ANNOUNCEMENT, NotificationStore.IN_APP)) {
			return false;
		}
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("broadcastId", b.id().toString());
		payload.put("title", b.title());
		payload.put("body", b.body());
		if (b.link() != null) {
			payload.put("link", b.link());
		}
		if (test) {
			payload.put("test", true);
		}
		Instant now = clock.instant();
		UUID id = store.insert(recipient, NotificationType.ANNOUNCEMENT, null, payload, now);
		if (b.channels().contains("EMAIL") && store.channelEnabled(NotificationStore.EMAIL)
				&& (test || store.enabled(recipient, NotificationType.ANNOUNCEMENT, NotificationStore.EMAIL))) {
			deliveries.create(id, recipient, NotificationStore.EMAIL, now);
		}
		if (b.channels().contains("PUSH")) {
			boolean wants = test || store.enabled(recipient, NotificationType.ANNOUNCEMENT, NotificationStore.WEB_PUSH);
			if (wants && push.enabled() && store.channelEnabled(NotificationStore.WEB_PUSH)
					&& !deliveries.devices(recipient).isEmpty()) {
				deliveries.create(id, recipient, NotificationStore.WEB_PUSH, now);
			}
			boolean wantsMobile = test || store.enabled(recipient, NotificationType.ANNOUNCEMENT, NotificationStore.MOBILE_PUSH);
			if (wantsMobile && fcm.enabled() && store.channelEnabled(NotificationStore.MOBILE_PUSH)
					&& !deliveries.mobileDevices(recipient).isEmpty()) {
				deliveries.create(id, recipient, NotificationStore.MOBILE_PUSH, now);
			}
		}
		stream.push(recipient, store.unreadCount(recipient));
		return true;
	}

}
