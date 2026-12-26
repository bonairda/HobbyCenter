package com.hobbycenter.raffle.internal;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.raffle.RaffleInvited;
import com.hobbycenter.raffle.RaffleWon;
import com.hobbycenter.raffle.internal.RaffleController.AdminRaffleView;
import com.hobbycenter.raffle.internal.RaffleController.HostedRafflesView;
import com.hobbycenter.raffle.internal.RaffleController.RaffleAccess;
import com.hobbycenter.raffle.internal.RaffleController.RaffleHostBlock;
import com.hobbycenter.raffle.internal.RaffleController.RaffleHostView;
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
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shops.ShopTeams;
import com.hobbycenter.shops.ShopTeams.ShopName;
import com.hobbycenter.shops.ShopTeams.TeamShop;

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

	private static final int MAX_PEOPLE = 200;

	private static final Audience.Segment PREMIUM = new Audience.Segment("PREMIUM", null);

	/** Una tienda o una persona: cuántos sin sortear a la vez y cuánto dura uno como mucho (ADR-326). */
	private static final int MAX_HOSTED = 3;

	private static final Duration MAX_HOSTED_LENGTH = Duration.ofDays(90);

	private static final String SHOP_FEATURE = "shop.raffles";

	private static final String PERSON_FEATURE = "raffles.create";

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final Audience audience;

	private final UserDirectory users;

	private final FileCatalog files;

	private final JsonMapper json;

	private final Clock clock;

	private final EntitlementService entitlements;

	private final ShopTeams shops;

	private final SocialGraph graph;

	private final ContentGuard guard;

	private final ApplicationEventPublisher events;

	private final ShortMemory<String, List<Raffle>> published = new ShortMemory<>(Duration.ofSeconds(30));

	RaffleService(JdbcClient jdbc, TransactionTemplate tx, Audience audience, UserDirectory users, FileCatalog files,
			JsonMapper json, Clock clock, ApplicationEventPublisher events, EntitlementService entitlements,
			ShopTeams shops, SocialGraph graph, ContentGuard guard) {
		this.entitlements = entitlements;
		this.shops = shops;
		this.graph = graph;
		this.guard = guard;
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
			boolean popup, boolean autoDraw, boolean published, Instant drawnAt, UUID shopId, UUID ownerId,
			RaffleAccess access) {

		boolean hosted() {
			return shopId != null || ownerId != null;
		}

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
				       segments::text AS segments, starts_at, ends_at, prizes, popup, auto_draw, published, drawn_at,
				       shop_id, owner_id, access
				FROM raffles
				""" + where)
			.params(params)
			.query((rs, n) -> new Raffle(rs.getObject("id", UUID.class), texts(rs.getString("title")),
					texts(rs.getString("body")), texts(rs.getString("terms")), rs.getObject("image_file_id", UUID.class),
					rs.getString("link"),
					json.readValue(rs.getString("segments"), new TypeReference<List<Audience.Segment>>() {
					}), rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("ends_at").toInstant(),
					rs.getInt("prizes"), rs.getBoolean("popup"), rs.getBoolean("auto_draw"), rs.getBoolean("published"),
					rs.getTimestamp("drawn_at") == null ? null : rs.getTimestamp("drawn_at").toInstant(),
					rs.getObject("shop_id", UUID.class), rs.getObject("owner_id", UUID.class),
					RaffleAccess.valueOf(rs.getString("access"))))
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
		return published.get("", () -> live(rows("WHERE published AND ends_at > now() - interval '30 days' ORDER BY ends_at", Map.of())))
			.stream()
			.filter(r -> !r.startsAt().isAfter(now) && r.endsAt().plus(AFTER).isAfter(now))
			.toList();
	}

	/** Sin los de tiendas suspendidas ni los de personas que ya no están activas. */
	private List<Raffle> live(List<Raffle> list) {
		Map<UUID, RaffleHostView> hosts = hosts(list);
		return list.stream().filter(r -> !r.hosted() || hosts.containsKey(r.id())).toList();
	}

	/** Quién organiza cada uno (id del sorteo); los del equipo y los de quien ya no está activo no salen. */
	private Map<UUID, RaffleHostView> hosts(List<Raffle> list) {
		if (list.stream().noneMatch(Raffle::hosted)) {
			return Map.of();
		}
		Map<UUID, ShopName> names = shops
			.active(list.stream().map(Raffle::shopId).filter(Objects::nonNull).distinct().toList());
		List<UUID> owners = list.stream().map(Raffle::ownerId).filter(Objects::nonNull).distinct().toList();
		Map<UUID, PublicUser> people = owners.isEmpty() ? Map.of() : users.byIds(owners);
		Map<UUID, RaffleHostView> out = new HashMap<>();
		for (Raffle r : list) {
			ShopName shop = r.shopId() == null ? null : names.get(r.shopId());
			PublicUser person = r.ownerId() == null ? null : people.get(r.ownerId());
			if (shop != null) {
				out.put(r.id(), new RaffleHostView(shop.name(), "/s/" + shop.slug()));
			}
			else if (person != null) {
				out.put(r.id(), new RaffleHostView(name(person), "/u/" + person.username()));
			}
		}
		return out;
	}

	/** Quien lo organiza (o el equipo de la tienda) no participa. */
	private Set<UUID> organizers(Raffle r) {
		return r.ownerId() != null ? Set.of(r.ownerId()) : r.shopId() != null ? shops.members(r.shopId()) : Set.of();
	}

	/** De una persona con la que hay un bloqueo. */
	private boolean blocked(Raffle r, UUID userId) {
		return r.ownerId() != null && !r.ownerId().equals(userId) && graph.blocked(r.ownerId(), userId);
	}

	private Set<UUID> mine(String table, UUID userId, List<Raffle> list) {
		return new HashSet<>(jdbc.sql("SELECT raffle_id FROM " + table + " WHERE user_id = :u AND raffle_id IN (:ids)")
			.param("u", userId)
			.param("ids", list.stream().map(Raffle::id).toList())
			.query(UUID.class)
			.list());
	}

	/** De estos, los que son para esta persona, participe ya o no. */
	private List<Raffle> meant(List<Raffle> list, UUID userId) {
		List<Raffle> selected = list.stream().filter(r -> r.access() == RaffleAccess.SELECTED).toList();
		Set<UUID> invited = selected.isEmpty() ? Set.of() : mine("raffle_invites", userId, selected);
		return list.stream()
			.filter(r -> switch (r.access()) {
				case OPEN -> true;
				case PREMIUM -> audience.contains(PREMIUM, userId);
				// Quien lo organiza también lo ve
				case SELECTED -> invited.contains(r.id()) || organizers(r).contains(userId);
			})
			.filter(r -> audience.includes(r.segments(), userId) && !blocked(r, userId))
			.toList();
	}

	/** Los abiertos para esta persona y los terminados en los que participó. */
	private List<Raffle> visibleTo(UUID userId) {
		List<Raffle> list = current();
		if (list.isEmpty()) {
			return list;
		}
		Instant now = clock.instant();
		Set<UUID> entered = mine("raffle_entries", userId, list);
		Set<Raffle> open = new HashSet<>(meant(list.stream().filter(r -> r.open(now)).toList(), userId));
		return list.stream().filter(r -> entered.contains(r.id()) || open.contains(r)).toList();
	}

	@Override
	public String route() {
		return "/raffles";
	}

	@Override
	public boolean shows(UUID userId) {
		return !visibleTo(userId).isEmpty() || entitlements.has(userId, PERSON_FEATURE);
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
				meant(open.stream().filter(r -> !done.contains(r.id())).toList(), userId).stream()
					.filter(r -> !organizers(r).contains(userId))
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
			if (!r.published() || live(List.of(r)).isEmpty() || meant(List.of(r), userId).isEmpty()) {
				throw ApiException.notFound("Raffle");
			}
			requireOpen(r);
			if (organizers(r).contains(userId)) {
				throw ApiException.conflict("raffle-own", "You run this raffle");
			}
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
		Map<UUID, RaffleHostView> hosts = hosts(list);
		return list.stream().map(r -> {
			List<UUID> won = winners.getOrDefault(r.id(), List.of());
			String terms = I18n.resolve(r.terms());
			return new RaffleView(r.id(), I18n.resolve(r.title()), Objects.requireNonNullElse(I18n.resolve(r.text()), ""),
					terms == null || terms.isBlank() ? null : terms, FileCatalog.url(r.imageId()), r.link(), r.endsAt(),
					r.prizes(), counts.getOrDefault(r.id(), 0L), r.open(now), r.drawnAt() != null, entered.contains(r.id()),
					won.contains(userId), named(won, people), hosts.get(r.id()), organizers(r).contains(userId),
					r.access());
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

	private Map<UUID, List<UUID>> invited(List<Raffle> list) {
		List<UUID> ids = list.stream().filter(r -> r.access() == RaffleAccess.SELECTED).map(Raffle::id).toList();
		Map<UUID, List<UUID>> out = new HashMap<>();
		if (!ids.isEmpty()) {
			jdbc.sql("SELECT raffle_id, user_id FROM raffle_invites WHERE raffle_id IN (:ids)")
				.param("ids", ids)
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
			.map(p -> new RaffleWinnerView(p.username(), name(p), FileCatalog.thumbUrl(p.avatarFileId())))
			.toList();
	}

	private static String name(PublicUser p) {
		return p.displayName() == null ? p.username() : p.displayName();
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
		Map<UUID, List<UUID>> invited = invited(list);
		Map<UUID, PublicUser> guests = people(invited);
		Map<UUID, RaffleHostView> hosts = hosts(list);
		return list.stream()
			.map(r -> new AdminRaffleView(r.id(), r.title(), r.text(), r.terms(), r.imageId(), FileCatalog.url(r.imageId()),
					r.link(), r.segments().stream().map(x -> new RaffleSegment(x.key(), x.param())).toList(), r.startsAt(),
					r.endsAt(), r.prizes(), r.popup(), r.autoDraw(), r.published(), r.state(now),
					entries.getOrDefault(r.id(), 0L), seen.getOrDefault(r.id(), 0L),
					named(winners.getOrDefault(r.id(), List.of()), people), hosts.get(r.id()), r.access(),
					named(invited.getOrDefault(r.id(), List.of()), guests)))
			.toList();
	}

	AdminRaffleView save(UUID adminId, UUID existing, RaffleRequest r) {
		return save(adminId, existing, r, null);
	}

	/** Para quién se guarda: una tienda o una persona; null, el equipo de HobbyCenter. */
	private record Host(UUID shopId, UUID ownerId) {

		UUID id() {
			return shopId != null ? shopId : ownerId;
		}

	}

	/** @param host quien lo organiza, con sus límites; null, lo guarda la administración */
	private AdminRaffleView save(UUID userId, UUID existing, RaffleRequest r, Host host) {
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
		segments.forEach(x -> audience.contains(x, userId));
		RaffleAccess access = r.access() == null ? RaffleAccess.OPEN : r.access();
		Set<UUID> people = access == RaffleAccess.SELECTED ? chosen(userId, r) : Set.of();
		UUID id = existing == null ? Ids.newId() : existing;
		tx.executeWithoutResult(s -> {
			Instant starts = r.startsAt() == null ? clock.instant() : r.startsAt();
			Raffle before = existing == null ? null : one(id, true);
			if (before != null && before.drawnAt() != null) {
				throw ApiException.conflict("raffle-drawn", "The winners have already been drawn");
			}
			if (!r.endsAt().isAfter(starts)) {
				throw ApiException.badRequest("validation", "endsAt must be after startsAt");
			}
			if (host != null) {
				requireHostLimits(host, before, terms, starts, r, access, people);
			}
			jdbc.sql("""
					INSERT INTO raffles (id, title_i18n, text_i18n, terms_i18n, image_file_id, link, segments, starts_at, ends_at,
					  prizes, popup, auto_draw, published, created_by, shop_id, owner_id, access)
					VALUES (:id, CAST(:title AS jsonb), CAST(:text AS jsonb), CAST(:terms AS jsonb), :image, :link,
					  CAST(:segments AS jsonb), :starts, :ends, :prizes, :popup, :auto, :published, :by, :shop, :owner, :access)
					ON CONFLICT (id) DO UPDATE SET title_i18n = EXCLUDED.title_i18n, text_i18n = EXCLUDED.text_i18n,
					  terms_i18n = EXCLUDED.terms_i18n, image_file_id = EXCLUDED.image_file_id, link = EXCLUDED.link,
					  segments = EXCLUDED.segments, starts_at = EXCLUDED.starts_at, ends_at = EXCLUDED.ends_at,
					  prizes = EXCLUDED.prizes, popup = EXCLUDED.popup, auto_draw = EXCLUDED.auto_draw,
					  published = EXCLUDED.published, access = EXCLUDED.access, updated_at = now()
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
				.param("by", userId)
				.param("shop", host == null ? null : host.shopId(), java.sql.Types.OTHER)
				.param("owner", host == null ? null : host.ownerId(), java.sql.Types.OTHER)
				.param("access", access.name())
				.update();
			invite(id, people);
			if (host == null) {
				events.publishEvent(new AdminActionRecorded(userId,
						existing == null ? "admin.raffle.created" : "admin.raffle.updated", "RAFFLE", id,
						Map.of("title", title.get("es"), "published", Boolean.TRUE.equals(r.published()))));
			}
		});
		published.clear();
		notifyInvited();
		return adminViews(List.of(one(id, false))).getFirst();
	}

	// --- Personas elegidas (ADR-327) -----------------------------------------------------------

	/** Las elegidas, que tienen que existir; un bloqueo con quien organiza cuenta como que no existe. */
	private Set<UUID> chosen(UUID userId, RaffleRequest r) {
		List<String> names = r.people() == null ? List.of() : r.people();
		if (names.isEmpty() && Boolean.TRUE.equals(r.published()) || names.size() > MAX_PEOPLE) {
			throw ApiException.badRequest("raffle-people", "people: 1 to " + MAX_PEOPLE);
		}
		Set<UUID> hidden = graph.blockedEitherWay(userId);
		Set<UUID> out = new HashSet<>();
		for (String name : names) {
			out.add(users.byUsername(name)
				.map(PublicUser::id)
				.filter(id -> !hidden.contains(id))
				.orElseThrow(() -> ApiException.badRequest("raffle-person", "Unknown user: " + name)));
		}
		return out;
	}

	/** Deja solo a estas; a quien ya estaba no se le vuelve a avisar. */
	private void invite(UUID id, Set<UUID> people) {
		Set<UUID> old = new HashSet<>(jdbc.sql("SELECT user_id FROM raffle_invites WHERE raffle_id = :id")
			.param("id", id)
			.query(UUID.class)
			.list());
		for (UUID u : old) {
			if (!people.contains(u)) {
				jdbc.sql("DELETE FROM raffle_invites WHERE raffle_id = :id AND user_id = :u")
					.param("id", id)
					.param("u", u)
					.update();
			}
		}
		for (UUID u : people) {
			if (!old.contains(u)) {
				jdbc.sql("INSERT INTO raffle_invites (raffle_id, user_id) VALUES (:id, :u)")
					.param("id", id)
					.param("u", u)
					.update();
			}
		}
	}

	/** Avisa a las elegidas cuando el sorteo ya está abierto, una sola vez. */
	@Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT2M")
	void notifyInvited() {
		tx.executeWithoutResult(s -> {
			Map<UUID, List<UUID>> pending = new HashMap<>();
			// La actualización reparte el trabajo: dos instancias a la vez no avisan dos veces
			jdbc.sql("""
					UPDATE raffle_invites i SET notified_at = now() FROM raffles r
					WHERE r.id = i.raffle_id AND i.notified_at IS NULL AND r.access = 'SELECTED' AND r.published
					  AND r.drawn_at IS NULL AND r.starts_at <= now() AND r.ends_at > now()
					RETURNING i.raffle_id, i.user_id
					""").query(rs -> {
				pending.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getObject(2, UUID.class));
			});
			for (Raffle r : pending.isEmpty() ? List.<Raffle>of() : rows("WHERE id IN (:ids)", Map.of("ids", pending.keySet()))) {
				Set<UUID> own = organizers(r);
				Map<String, String> host = hostName(r);
				pending.get(r.id())
					.stream()
					.filter(u -> !own.contains(u))
					.forEach(u -> events.publishEvent(new RaffleInvited(r.id(), u, r.title(), host)));
			}
		});
	}

	private Map<String, String> hostName(Raffle r) {
		RaffleHostView host = hosts(List.of(r)).get(r.id());
		return host == null ? Map.of("es", "El equipo", "en", "The team") : Map.of("es", host.name(), "en", host.name());
	}

	// --- Los de una tienda o una persona (ADR-326) --------------------------------------------

	HostedRafflesView hosted(UUID userId, String shop) {
		Host host;
		RaffleHostBlock blocked;
		if (shop == null) {
			host = new Host(null, userId);
			blocked = entitlements.has(userId, PERSON_FEATURE) ? null : RaffleHostBlock.NOT_ENABLED;
		}
		else {
			TeamShop s = shops.require(userId, shop);
			host = new Host(s.id(), null);
			blocked = block(s);
		}
		return new HostedRafflesView(blocked,
				adminViews(rows("WHERE shop_id = :h OR owner_id = :h ORDER BY ends_at DESC", Map.of("h", host.id()))));
	}

	private RaffleHostBlock block(TeamShop s) {
		return !s.editor() ? RaffleHostBlock.NOT_EDITOR : !s.verified() ? RaffleHostBlock.NOT_VERIFIED
				: shops.has(s.id(), SHOP_FEATURE) ? null : RaffleHostBlock.NOT_ENABLED;
	}

	AdminRaffleView createHosted(UUID userId, String shop, RaffleRequest r) {
		Host host = shop == null ? new Host(null, userId) : new Host(shops.require(userId, shop).id(), null);
		return saveHosted(userId, host, null, r);
	}

	AdminRaffleView updateHosted(UUID userId, UUID id, RaffleRequest r) {
		return saveHosted(userId, hostOf(userId, one(id, false)), id, r);
	}

	/** Solo quien lo organiza; para los demás no existe. */
	private Host hostOf(UUID userId, Raffle r) {
		if (r.shopId() != null) {
			if (!shops.require(userId, r.shopId()).editor()) {
				throw forbidden();
			}
		}
		else if (!userId.equals(r.ownerId())) {
			throw ApiException.notFound("Raffle");
		}
		return new Host(r.shopId(), r.ownerId());
	}

	private static ApiException forbidden() {
		return new ApiException(HttpStatus.FORBIDDEN, "raffle-host", "You cannot run raffles");
	}

	/** Para todo el mundo, sin ventana (eso lo decide la administración) y con los ganadores al terminar. */
	private AdminRaffleView saveHosted(UUID userId, Host host, UUID existing, RaffleRequest r) {
		boolean allowed = host.shopId() == null ? entitlements.has(userId, PERSON_FEATURE)
				: block(shops.require(userId, host.shopId())) == null;
		if (!allowed) {
			throw forbidden();
		}
		Raffle before = existing == null ? null : one(existing, false);
		Set<String> texts = new LinkedHashSet<>();
		for (Map<String, String> t : List.of(orEmpty(r.title()), orEmpty(r.text()), orEmpty(r.terms()))) {
			t.values().stream().filter(Objects::nonNull).forEach(texts::add);
		}
		String all = String.join("\n", texts) + (r.link() == null ? "" : "\n" + r.link());
		guard.check(userId, ContentGuard.Kind.RAFFLE, all);
		AdminRaffleView saved = save(userId, existing, new RaffleRequest(r.title(), r.text(), r.terms(), r.imageId(),
				r.link(), before == null ? List.of()
						: before.segments().stream().map(x -> new RaffleSegment(x.key(), x.param())).toList(),
				r.startsAt(), r.endsAt(), r.prizes(), before != null && before.popup(), true, r.published(),
				r.access(), r.people()), host);
		guard.published(userId, ContentGuard.Kind.RAFFLE, saved.id(), all);
		return saved;
	}

	private static Map<String, String> orEmpty(Map<String, String> texts) {
		return texts == null ? Map.of() : texts;
	}

	/** Dentro de la transacción, con el sorteo ya bloqueado. */
	private void requireHostLimits(Host host, Raffle before, Map<String, String> terms, Instant starts, RaffleRequest r,
			RaffleAccess access, Set<UUID> people) {
		if (Boolean.TRUE.equals(r.published()) && !terms.containsKey("es")) {
			throw ApiException.badRequest("raffle-terms", "terms: es is required to publish");
		}
		if (r.endsAt().isAfter(starts.plus(MAX_HOSTED_LENGTH))) {
			throw ApiException.badRequest("raffle-too-long", "At most " + MAX_HOSTED_LENGTH.toDays() + " days");
		}
		if (before == null) {
			// Dos altas a la vez no se saltan el límite
			jdbc.sql("SELECT pg_advisory_xact_lock(hashtext(:h))").param("h", "raffle-" + host.id()).query().listOfRows();
			long waiting = jdbc.sql("SELECT count(*) FROM raffles WHERE drawn_at IS NULL AND (shop_id = :h OR owner_id = :h)")
				.param("h", host.id())
				.query(Long.class)
				.single();
			if (waiting >= MAX_HOSTED) {
				throw ApiException.conflict("raffle-limit", "At most " + MAX_HOSTED + " raffles at a time");
			}
			return;
		}
		// Con gente apuntada no se empeora lo prometido
		boolean worse = !Boolean.TRUE.equals(r.published()) || r.endsAt().isBefore(before.endsAt())
				|| (r.prizes() == null ? 1 : r.prizes()) < before.prizes() || !terms.equals(before.terms())
				|| !starts.equals(before.startsAt()) && starts.isAfter(clock.instant())
				|| access != before.access() && access != RaffleAccess.OPEN
				|| access == RaffleAccess.SELECTED && !people.containsAll(entrants(before.id()));
		if (worse && counts("raffle_entries", List.of(before)).containsKey(before.id())) {
			throw ApiException.conflict("raffle-started", "People have already joined");
		}
	}

	private List<UUID> entrants(UUID id) {
		return jdbc.sql("SELECT user_id FROM raffle_entries WHERE raffle_id = :id").param("id", id).query(UUID.class).list();
	}

	void deleteHosted(UUID userId, UUID id) {
		tx.executeWithoutResult(s -> {
			Raffle r = one(id, true);
			hostOf(userId, r);
			if (r.drawnAt() != null) {
				throw ApiException.conflict("raffle-drawn", "The winners have already been drawn");
			}
			jdbc.sql("DELETE FROM raffles WHERE id = :id").param("id", id).update();
		});
		published.clear();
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
			Set<UUID> alive = new HashSet<>(all.isEmpty() ? Set.of() : users.byIds(all).keySet());
			// Quien entró en el equipo de la tienda después de apuntarse
			alive.removeAll(organizers(r));
			List<UUID> winners = all.stream().filter(alive::contains).limit(r.prizes()).toList();
			if (!winners.isEmpty()) {
				jdbc.sql("UPDATE raffle_entries SET won = true WHERE raffle_id = :id AND user_id IN (:w)")
					.param("id", id)
					.param("w", winners)
					.update();
			}
			jdbc.sql("UPDATE raffles SET drawn_at = now(), updated_at = now() WHERE id = :id").param("id", id).update();
			Map<String, String> who = hostName(r);
			winners.forEach(w -> events.publishEvent(new RaffleWon(id, w, r.title(), who)));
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
		ClusterLock.exclusively("raffle.draw", Duration.ofMinutes(10), () -> live(rows(
				"WHERE published AND auto_draw AND drawn_at IS NULL AND ends_at <= now()", Map.of()))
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
