package com.hobbycenter.raffle.internal;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.raffle.RaffleWon;
import com.hobbycenter.raffle.internal.RaffleController.AdminRaffleView;
import com.hobbycenter.raffle.internal.RaffleController.RaffleRequest;
import com.hobbycenter.raffle.internal.RaffleController.RaffleSegment;
import com.hobbycenter.raffle.internal.RaffleController.RaffleState;
import com.hobbycenter.raffle.internal.RaffleController.RaffleView;
import com.hobbycenter.raffle.internal.RaffleController.RaffleWinnerView;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.admin.AdminActionRecorded;
import com.hobbycenter.shared.audience.Audience;
import com.hobbycenter.shared.cache.ShortMemory;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.menu.MenuCondition;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sorteos (ADR-323). Lo publicado y reciente se recuerda un rato: se pregunta en cada menú y al abrir la
 * app, y casi siempre no hay ninguno. Apuntarse es gratis y sacar los ganadores se hace una sola vez, con
 * la fila bloqueada.
 */
@Service
class RaffleService implements MenuCondition {

	private static final Logger log = LoggerFactory.getLogger(RaffleService.class);

	/** Terminado, sigue a la vista de quien participó. */
	private static final Duration AFTER = Duration.ofDays(30);

	private static final int MAX_PRIZES = 100;

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final Audience audience;

	private final UserDirectory users;

	private final FileCatalog files;

	private final JsonMapper json;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	private final ShortMemory<String, List<Raffle>> published = new ShortMemory<>(Duration.ofSeconds(30));

	RaffleService(JdbcClient jdbc, TransactionTemplate tx, Audience audience, UserDirectory users, FileCatalog files,
			JsonMapper json, Clock clock, ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.audience = audience;
		this.users = users;
		this.files = files;
		this.json = json;
		this.clock = clock;
		this.events = events;
	}

	private record Raffle(UUID id, Map<String, String> title, Map<String, String> text, Map<String, String> terms,
			UUID imageId, String link, List<Audience.Segment> segments, Instant startsAt, Instant endsAt, int prizes,
			boolean popup, boolean autoDraw, boolean published, Instant drawnAt) {

		boolean open(Instant now) {
			return published && drawnAt == null && !startsAt.isAfter(now) && endsAt.isAfter(now);
		}

		RaffleState state(Instant now) {
			return drawnAt != null ? RaffleState.DRAWN : !published ? RaffleState.DRAFT
					: startsAt.isAfter(now) ? RaffleState.SCHEDULED
							: endsAt.isAfter(now) ? RaffleState.OPEN : RaffleState.ENDED;
		}

	}

	private List<Raffle> rows(String where, Map<String, ?> params) {
		return jdbc.sql("""
				SELECT id, title_i18n::text AS title, text_i18n::text AS body, terms_i18n::text AS terms, image_file_id, link,
				       segments::text AS segments, starts_at, ends_at, prizes, popup, auto_draw, published, drawn_at
				FROM raffles
				""" + where)
			.params(params)
			.query((rs, n) -> new Raffle(rs.getObject("id", UUID.class), texts(rs.getString("title")),
					texts(rs.getString("body")), texts(rs.getString("terms")), rs.getObject("image_file_id", UUID.class),
					rs.getString("link"),
					json.readValue(rs.getString("segments"), new TypeReference<List<Audience.Segment>>() {
					}), rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("ends_at").toInstant(),
					rs.getInt("prizes"), rs.getBoolean("popup"), rs.getBoolean("auto_draw"), rs.getBoolean("published"),
					rs.getTimestamp("drawn_at") == null ? null : rs.getTimestamp("drawn_at").toInstant()))
			.list();
	}

	private Map<String, String> texts(String value) {
		return json.readValue(value, new TypeReference<Map<String, String>>() {
		});
	}

	private Raffle one(UUID id, boolean lock) {
		return rows("WHERE id = :id" + (lock ? " FOR UPDATE" : ""), Map.of("id", id)).stream()
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Raffle"));
	}

	/** Publicados, empezados y sin caducar. */
	private List<Raffle> current() {
		Instant now = clock.instant();
		return published.get("", () -> rows("WHERE published AND ends_at > now() - interval '30 days' ORDER BY ends_at", Map.of()))
			.stream()
			.filter(r -> !r.startsAt().isAfter(now) && r.endsAt().plus(AFTER).isAfter(now))
			.toList();
	}

	private Set<UUID> mine(String table, UUID userId, List<Raffle> list) {
		return new HashSet<>(jdbc.sql("SELECT raffle_id FROM " + table + " WHERE user_id = :u AND raffle_id IN (:ids)")
			.param("u", userId)
			.param("ids", list.stream().map(Raffle::id).toList())
			.query(UUID.class)
			.list());
	}

	/** Los abiertos para esta persona y los terminados en los que participó. */
	private List<Raffle> visibleTo(UUID userId) {
		List<Raffle> list = current();
		if (list.isEmpty()) {
			return list;
		}
		Instant now = clock.instant();
		Set<UUID> entered = mine("raffle_entries", userId, list);
		return list.stream()
			.filter(r -> entered.contains(r.id()) || r.open(now) && audience.includes(r.segments(), userId))
			.toList();
	}

	@Override
	public String route() {
		return "/raffles";
	}

	@Override
	public boolean shows(UUID userId) {
		return !visibleTo(userId).isEmpty();
	}

	List<RaffleView> visible(UUID userId) {
		return views(userId, visibleTo(userId));
	}

	List<RaffleView> popup(UUID userId) {
		Instant now = clock.instant();
		List<Raffle> open = current().stream().filter(r -> r.popup() && r.open(now)).toList();
		if (open.isEmpty()) {
			return List.of();
		}
		Set<UUID> done = mine("raffle_views", userId, open);
		done.addAll(mine("raffle_entries", userId, open));
		return views(userId,
				open.stream()
					.filter(r -> !done.contains(r.id()) && audience.includes(r.segments(), userId))
					.limit(1)
					.toList());
	}

	void seen(UUID userId, UUID id) {
		jdbc.sql("""
				INSERT INTO raffle_views (raffle_id, user_id) SELECT id, :u FROM raffles WHERE id = :id AND published
				ON CONFLICT DO NOTHING
				""").param("id", id).param("u", userId).update();
	}

	RaffleView enter(UUID userId, UUID id) {
		return tx.execute(s -> {
			// Bloqueada: nadie se apunta mientras se sacan los ganadores
			Raffle r = one(id, true);
			if (!r.published() || !audience.includes(r.segments(), userId)) {
				throw ApiException.notFound("Raffle");
			}
			requireOpen(r);
			jdbc.sql("INSERT INTO raffle_entries (raffle_id, user_id) VALUES (:id, :u) ON CONFLICT DO NOTHING")
				.param("id", id)
				.param("u", userId)
				.update();
			return views(userId, List.of(r)).getFirst();
		});
	}

	RaffleView leave(UUID userId, UUID id) {
		return tx.execute(s -> {
			Raffle r = one(id, true);
			if (!r.published()) {
				throw ApiException.notFound("Raffle");
			}
			requireOpen(r);
			jdbc.sql("DELETE FROM raffle_entries WHERE raffle_id = :id AND user_id = :u")
				.param("id", id)
				.param("u", userId)
				.update();
			return views(userId, List.of(r)).getFirst();
		});
	}

	private void requireOpen(Raffle r) {
		if (!r.open(clock.instant())) {
			throw ApiException.conflict("raffle-closed", "This raffle is not open");
		}
	}

	private List<RaffleView> views(UUID userId, List<Raffle> list) {
		if (list.isEmpty()) {
			return List.of();
		}
		Instant now = clock.instant();
		Set<UUID> entered = mine("raffle_entries", userId, list);
		Map<UUID, Long> counts = counts("raffle_entries", list);
		Map<UUID, List<UUID>> winners = winners(list);
		Map<UUID, PublicUser> people = people(winners);
		return list.stream().map(r -> {
			List<UUID> won = winners.getOrDefault(r.id(), List.of());
			String terms = I18n.resolve(r.terms());
			return new RaffleView(r.id(), I18n.resolve(r.title()), Objects.requireNonNullElse(I18n.resolve(r.text()), ""),
					terms == null || terms.isBlank() ? null : terms, FileCatalog.url(r.imageId()), r.link(), r.endsAt(),
					r.prizes(), counts.getOrDefault(r.id(), 0L), r.open(now), r.drawnAt() != null, entered.contains(r.id()),
					won.contains(userId), named(won, people));
		}).toList();
	}

	private Map<UUID, Long> counts(String table, List<Raffle> list) {
		Map<UUID, Long> out = new HashMap<>();
		if (!list.isEmpty()) {
			jdbc.sql("SELECT raffle_id, count(*) AS n FROM " + table + " WHERE raffle_id IN (:ids) GROUP BY raffle_id")
				.param("ids", list.stream().map(Raffle::id).toList())
				.query(rs -> {
					out.put(rs.getObject(1, UUID.class), rs.getLong(2));
				});
		}
		return out;
	}

	private Map<UUID, List<UUID>> winners(List<Raffle> list) {
		List<UUID> drawn = list.stream().filter(r -> r.drawnAt() != null).map(Raffle::id).toList();
		Map<UUID, List<UUID>> out = new HashMap<>();
		if (!drawn.isEmpty()) {
			jdbc.sql("SELECT raffle_id, user_id FROM raffle_entries WHERE won AND raffle_id IN (:ids)")
				.param("ids", drawn)
				.query(rs -> {
					out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getObject(2, UUID.class));
				});
		}
		return out;
	}

	private Map<UUID, PublicUser> people(Map<UUID, List<UUID>> winners) {
		Set<UUID> ids = new HashSet<>();
		winners.values().forEach(ids::addAll);
		return ids.isEmpty() ? Map.of() : users.byIds(ids);
	}

	private static List<RaffleWinnerView> named(List<UUID> ids, Map<UUID, PublicUser> people) {
		return ids.stream()
			.map(people::get)
			.filter(Objects::nonNull)
			.map(p -> new RaffleWinnerView(p.username(), p.displayName() == null ? p.username() : p.displayName(),
					FileCatalog.thumbUrl(p.avatarFileId())))
			.toList();
	}

	// --- Administración ---------------------------------------------------------------------

	List<AdminRaffleView> all() {
		return adminViews(rows("ORDER BY ends_at DESC", Map.of()));
	}

	private List<AdminRaffleView> adminViews(List<Raffle> list) {
		Instant now = clock.instant();
		Map<UUID, Long> entries = counts("raffle_entries", list);
		Map<UUID, Long> seen = counts("raffle_views", list);
		Map<UUID, List<UUID>> winners = winners(list);
		Map<UUID, PublicUser> people = people(winners);
		return list.stream()
			.map(r -> new AdminRaffleView(r.id(), r.title(), r.text(), r.terms(), r.imageId(), FileCatalog.url(r.imageId()),
					r.link(), r.segments().stream().map(x -> new RaffleSegment(x.key(), x.param())).toList(), r.startsAt(),
					r.endsAt(), r.prizes(), r.popup(), r.autoDraw(), r.published(), r.state(now),
					entries.getOrDefault(r.id(), 0L), seen.getOrDefault(r.id(), 0L),
					named(winners.getOrDefault(r.id(), List.of()), people)))
			.toList();
	}

	AdminRaffleView save(UUID adminId, UUID existing, RaffleRequest r) {
		Map<String, String> title = clean(r.title(), 120);
		Map<String, String> text = clean(r.text(), 2000);
		Map<String, String> terms = clean(r.terms(), 5000);
		if (!title.containsKey("es")) {
			throw ApiException.badRequest("validation", "title: es is required");
		}
		if (r.endsAt() == null) {
			throw ApiException.badRequest("validation", "endsAt is required");
		}
		int prizes = r.prizes() == null ? 1 : r.prizes();
		if (prizes < 1 || prizes > MAX_PRIZES) {
			throw ApiException.badRequest("validation", "prizes: 1 to " + MAX_PRIZES);
		}
		String link = link(r.link());
		if (r.imageId() != null && files.find(r.imageId()).filter(f -> f.publicFile()).isEmpty()) {
			throw ApiException.badRequest("validation", "imageId: unknown image");
		}
		List<Audience.Segment> segments = r.segments() == null ? List.of()
				: r.segments().stream().map(x -> new Audience.Segment(x.key(), x.param())).toList();
		// Un segmento que no existe se rechaza al guardar, no cuando entre la gente
		audience.includes(segments, adminId);
		segments.forEach(x -> audience.contains(x, adminId));
		UUID id = existing == null ? Ids.newId() : existing;
		tx.executeWithoutResult(s -> {
			Instant starts = r.startsAt() == null ? clock.instant() : r.startsAt();
			if (existing != null && one(id, true).drawnAt() != null) {
				throw ApiException.conflict("raffle-drawn", "The winners have already been drawn");
			}
			if (!r.endsAt().isAfter(starts)) {
				throw ApiException.badRequest("validation", "endsAt must be after startsAt");
			}
			jdbc.sql("""
					INSERT INTO raffles (id, title_i18n, text_i18n, terms_i18n, image_file_id, link, segments, starts_at, ends_at,
					  prizes, popup, auto_draw, published, created_by)
					VALUES (:id, CAST(:title AS jsonb), CAST(:text AS jsonb), CAST(:terms AS jsonb), :image, :link,
					  CAST(:segments AS jsonb), :starts, :ends, :prizes, :popup, :auto, :published, :by)
					ON CONFLICT (id) DO UPDATE SET title_i18n = EXCLUDED.title_i18n, text_i18n = EXCLUDED.text_i18n,
					  terms_i18n = EXCLUDED.terms_i18n, image_file_id = EXCLUDED.image_file_id, link = EXCLUDED.link,
					  segments = EXCLUDED.segments, starts_at = EXCLUDED.starts_at, ends_at = EXCLUDED.ends_at,
					  prizes = EXCLUDED.prizes, popup = EXCLUDED.popup, auto_draw = EXCLUDED.auto_draw,
					  published = EXCLUDED.published, updated_at = now()
					""")
				.param("id", id)
				.param("title", json.writeValueAsString(title))
				.param("text", json.writeValueAsString(text))
				.param("terms", json.writeValueAsString(terms))
				.param("image", r.imageId(), java.sql.Types.OTHER)
				.param("link", link, java.sql.Types.VARCHAR)
				.param("segments", json.writeValueAsString(segments))
				.param("starts", Timestamp.from(starts))
				.param("ends", Timestamp.from(r.endsAt()))
				.param("prizes", prizes)
				.param("popup", !Boolean.FALSE.equals(r.popup()))
				.param("auto", Boolean.TRUE.equals(r.autoDraw()))
				.param("published", Boolean.TRUE.equals(r.published()))
				.param("by", adminId)
				.update();
			events.publishEvent(new AdminActionRecorded(adminId,
					existing == null ? "admin.raffle.created" : "admin.raffle.updated", "RAFFLE", id,
					Map.of("title", title.get("es"), "published", Boolean.TRUE.equals(r.published()))));
		});
		published.clear();
		return adminViews(List.of(one(id, false))).getFirst();
	}

	private static Map<String, String> clean(Map<String, String> texts, int max) {
		Map<String, String> out = new HashMap<>();
		if (texts != null) {
			texts.forEach((lang, value) -> {
				if (value != null && !value.isBlank()) {
					if (value.length() > max || !List.of("es", "en").contains(lang)) {
						throw ApiException.badRequest("validation", "texts: es/en, max. " + max);
					}
					out.put(lang, value.strip());
				}
			});
		}
		return out;
	}

	/** Una ruta de la app o una web segura: nada de {@code javascript:} ni de {@code //otra.web}. */
	private static String link(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		String link = value.strip();
		if (link.length() <= 500 && !link.contains("\\")) {
			if (link.startsWith("/") && !link.startsWith("//")) {
				return link;
			}
			try {
				URI uri = URI.create(link);
				if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null) {
					return link;
				}
			}
			catch (IllegalArgumentException e) {
				// No es una dirección: se rechaza abajo
			}
		}
		throw ApiException.badRequest("raffle-link", "link: an app path or an https address");
	}

	void delete(UUID adminId, UUID id) {
		Raffle r = one(id, false);
		tx.executeWithoutResult(s -> {
			jdbc.sql("DELETE FROM raffles WHERE id = :id").param("id", id).update();
			events.publishEvent(new AdminActionRecorded(adminId, "admin.raffle.deleted", "RAFFLE", id,
					Map.of("title", r.title().get("es"))));
		});
		published.clear();
	}

	/** @param adminId quién lo pide; null, solo al terminar */
	AdminRaffleView draw(UUID adminId, UUID id) {
		tx.executeWithoutResult(s -> {
			Raffle r = one(id, true);
			if (r.drawnAt() != null) {
				throw ApiException.conflict("raffle-drawn", "The winners have already been drawn");
			}
			if (r.state(clock.instant()) != RaffleState.ENDED) {
				throw ApiException.conflict("raffle-not-ended", "The raffle has not ended yet");
			}
			// Solo cuentas que siguen activas; gen_random_uuid es aleatorio del bueno
			List<UUID> all = jdbc
				.sql("SELECT user_id FROM raffle_entries WHERE raffle_id = :id ORDER BY gen_random_uuid()")
				.param("id", id)
				.query(UUID.class)
				.list();
			Set<UUID> alive = all.isEmpty() ? Set.of() : users.byIds(all).keySet();
			List<UUID> winners = all.stream().filter(alive::contains).limit(r.prizes()).toList();
			if (!winners.isEmpty()) {
				jdbc.sql("UPDATE raffle_entries SET won = true WHERE raffle_id = :id AND user_id IN (:w)")
					.param("id", id)
					.param("w", winners)
					.update();
			}
			jdbc.sql("UPDATE raffles SET drawn_at = now(), updated_at = now() WHERE id = :id").param("id", id).update();
			winners.forEach(w -> events.publishEvent(new RaffleWon(id, w, r.title())));
			if (adminId != null) {
				events.publishEvent(new AdminActionRecorded(adminId, "admin.raffle.drawn", "RAFFLE", id,
						Map.of("title", r.title().get("es"), "entries", all.size(), "winners", winners.size())));
			}
		});
		published.clear();
		return adminViews(List.of(one(id, false))).getFirst();
	}

	/** Los que se sortean solos, al poco de terminar. */
	@Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT2M")
	void drawEnded() {
		ClusterLock.exclusively("raffle.draw", Duration.ofMinutes(10), () -> rows(
				"WHERE published AND auto_draw AND drawn_at IS NULL AND ends_at <= now()", Map.of())
			.forEach(r -> {
				try {
					draw(null, r.id());
				}
				catch (RuntimeException e) {
					log.warn("No se ha podido sacar los ganadores del sorteo {}: {}", r.id(), e.toString());
				}
			}));
	}

}
