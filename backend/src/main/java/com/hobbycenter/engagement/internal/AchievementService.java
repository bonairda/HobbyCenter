package com.hobbycenter.engagement.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.StatusCount;
import com.hobbycenter.community.CommunityCatalog;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.engagement.EngagementCatalog.UnlockedAchievement;
import com.hobbycenter.engagement.EngagementEvents.AchievementUnlocked;
import com.hobbycenter.engagement.internal.EngagementDtos.AchievementAdminView;
import com.hobbycenter.engagement.internal.EngagementDtos.AchievementRequest;
import com.hobbycenter.engagement.internal.EngagementDtos.AchievementView;
import com.hobbycenter.engagement.internal.EngagementDtos.AchievementsView;
import com.hobbycenter.engagement.internal.EngagementDtos.Metric;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.databind.json.JsonMapper;

/**
 * Logros: definiciones con una regla {@code {metric, threshold}} sobre una métrica del
 * usuario (en un hobby o en todos). Se evalúan al llegar eventos que pueden cambiar la
 * métrica y al consultar los propios logros (así un logro nuevo se concede también a
 * quien ya cumplía la regla). Un logro desbloqueado no se pierde aunque la métrica baje
 * (ADR-049).
 */
@Service
@Transactional
class AchievementService {

	static final String MODULE = "ACHIEVEMENTS";

	private static final String COMPLETED = "COMPLETED";

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final HobbyCatalog hobbies;

	private final CollectionInsights collection;

	private final CommunityCatalog communities;

	private final ReviewService reviews;

	private final UserDirectory users;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	AchievementService(JdbcClient jdbc, JsonMapper json, HobbyCatalog hobbies, CollectionInsights collection,
			CommunityCatalog communities, ReviewService reviews, UserDirectory users, ApplicationEventPublisher events,
			Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.hobbies = hobbies;
		this.collection = collection;
		this.communities = communities;
		this.reviews = reviews;
		this.users = users;
		this.events = events;
		this.clock = clock;
	}

	record Achievement(UUID id, String code, UUID hobbyId, Map<String, String> name, Map<String, String> description,
			String icon, Metric metric, int threshold, int points, boolean active, int sortOrder,
			String frame) {
	}

	private Achievement map(ResultSet rs, int n) throws SQLException {
		Map<String, Object> rule = readMap(rs.getString("rule"));
		Metric metric;
		try {
			metric = Metric.valueOf(String.valueOf(rule.get("metric")));
		}
		catch (IllegalArgumentException ex) {
			metric = null; // regla con una métrica que ya no existe: no se evalúa
		}
		int threshold = rule.get("threshold") instanceof Number t ? t.intValue() : Integer.MAX_VALUE;
		return new Achievement(rs.getObject("id", UUID.class), rs.getString("code"), rs.getObject("hobby_id", UUID.class),
				strings(readMap(rs.getString("name_i18n"))), strings(readMap(rs.getString("description_i18n"))),
				rs.getString("icon"), metric, threshold, rs.getInt("points"), rs.getBoolean("active"),
				rs.getInt("sort_order"), rs.getString("frame"));
	}

	private List<Achievement> all() {
		return jdbc.sql("SELECT * FROM achievements ORDER BY sort_order, code").query(this::map).list();
	}

	/**
	 * Logros que cuentan ahora: activos, con métrica conocida y cuyo hobby (o alguno, si es
	 * global) tiene el módulo ACHIEVEMENTS.
	 */
	private List<Achievement> live() {
		List<HobbySummary> enabled = hobbies.activeHobbies().stream().filter(h -> h.moduleEnabled(MODULE)).toList();
		if (enabled.isEmpty()) {
			return List.of();
		}
		Set<UUID> ids = enabled.stream().map(HobbySummary::id).collect(Collectors.toSet());
		return all().stream()
			.filter(a -> a.active() && a.metric() != null && (a.hobbyId() == null || ids.contains(a.hobbyId())))
			.toList();
	}

	// --- Evaluación --------------------------------------------------------------------------

	/** Concede los logros de esas métricas que el usuario ya cumple. */
	void evaluate(UUID userId, Set<Metric> metrics) {
		evaluate(userId, metrics, new HashMap<>());
	}

	private void evaluate(UUID userId, Set<Metric> metrics, Map<String, Long> values) {
		List<Achievement> candidates = live().stream().filter(a -> metrics.contains(a.metric())).toList();
		if (candidates.isEmpty()) {
			return;
		}
		Set<UUID> unlocked = unlockedIds(userId);
		for (Achievement a : candidates) {
			if (unlocked.contains(a.id())) {
				continue;
			}
			long value = value(userId, a, values);
			if (value >= a.threshold()) {
				unlock(userId, a, value);
			}
		}
	}

	private void unlock(UUID userId, Achievement a, long value) {
		int inserted = jdbc.sql("""
				INSERT INTO user_achievements (user_id, achievement_id, unlocked_at, progress)
				VALUES (:u, :a, :now, CAST(:progress AS jsonb))
				ON CONFLICT DO NOTHING
				""")
			.param("u", userId)
			.param("a", a.id())
			.param("now", Timestamp.from(clock.instant()))
			.param("progress", "{\"value\": " + value + "}")
			.update();
		if (inserted > 0) {
			String username = users.byId(userId).map(PublicUser::username).orElse(null);
			events.publishEvent(new AchievementUnlocked(userId, username, a.id(), a.code(), a.name(), a.icon(), a.points()));
		}
	}

	/** Valor de la métrica del logro (con caché por métrica y hobby durante una evaluación). */
	private long value(UUID userId, Achievement a, Map<String, Long> cache) {
		return cache.computeIfAbsent(a.metric() + "/" + a.hobbyId(), k -> switch (a.metric()) {
			case COLLECTION_SIZE -> collection.summary(userId, a.hobbyId(), false).collectionCount();
			case WISHLIST_SIZE -> collection.summary(userId, a.hobbyId(), false).wishlistCount();
			case COMPLETED -> collection.statusCounts(userId, a.hobbyId(), false)
				.stream()
				.filter(s -> s.code().equals(COMPLETED))
				.mapToLong(StatusCount::count)
				.sum();
			case REVIEWS -> reviews.count(userId, a.hobbyId());
			case COMMUNITY_POSTS -> communities.postCount(userId);
			case GOALS_REACHED -> jdbc.sql("SELECT count(*) FROM user_goals WHERE user_id = :u AND reached_at IS NOT NULL")
				.param("u", userId)
				.query(Long.class)
				.single();
			case SETS_COMPLETED -> collection.completedSets(userId, a.hobbyId());
		});
	}

	private Set<UUID> unlockedIds(UUID userId) {
		return Set.copyOf(jdbc.sql("SELECT achievement_id FROM user_achievements WHERE user_id = :u")
			.param("u", userId)
			.query(UUID.class)
			.list());
	}

	private Map<UUID, Instant> unlockedAt(UUID userId) {
		Map<UUID, Instant> out = new HashMap<>();
		jdbc.sql("SELECT achievement_id, unlocked_at FROM user_achievements WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> out.put(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant()))
			.list();
		return out;
	}

	// --- Lectura -----------------------------------------------------------------------------

	/**
	 * Logros de un usuario. El propio ve también los que le faltan, con su progreso (y se
	 * le conceden los que ya cumple); los demás, solo los desbloqueados.
	 */
	AchievementsView of(PublicUser owner, boolean self) {
		Map<String, Long> cache = new HashMap<>();
		if (self) {
			evaluate(owner.id(), EnumSet.allOf(Metric.class), cache);
		}
		List<Achievement> live = live();
		Map<UUID, Instant> unlocked = unlockedAt(owner.id());
		Map<UUID, String> slugs = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
		List<AchievementView> views = new ArrayList<>();
		int points = 0;
		int count = 0;
		for (Achievement a : live) {
			Instant at = unlocked.get(a.id());
			if (at != null) {
				points += a.points();
				count++;
			}
			if (at == null && !self) {
				continue;
			}
			Long progress = self ? Math.min(value(owner.id(), a, cache), a.threshold()) : null;
			views.add(new AchievementView(a.code(), I18n.resolve(a.name()), blankToNull(I18n.resolve(a.description())),
					a.icon(), a.points(), a.hobbyId() == null ? null : slugs.get(a.hobbyId()), a.threshold(), progress, at,
					a.frame()));
		}
		// Primero los desbloqueados (más recientes arriba), luego el resto en su orden
		views.sort((x, y) -> {
			if ((x.unlockedAt() == null) != (y.unlockedAt() == null)) {
				return x.unlockedAt() == null ? 1 : -1;
			}
			return x.unlockedAt() == null ? 0 : y.unlockedAt().compareTo(x.unlockedAt());
		});
		return new AchievementsView(count, live.size(), points, views);
	}

	/** Recuento y puntos de los logros desbloqueados que siguen contando. */
	int[] totals(UUID userId) {
		Map<UUID, Instant> unlocked = unlockedAt(userId);
		int count = 0;
		int points = 0;
		for (Achievement a : live()) {
			if (unlocked.containsKey(a.id())) {
				count++;
				points += a.points();
			}
		}
		return new int[] { count, points };
	}

	List<UnlockedAchievement> recent(UUID userId, int limit) {
		Map<UUID, Achievement> live = live().stream().collect(Collectors.toMap(Achievement::id, a -> a));
		return jdbc.sql("SELECT achievement_id, unlocked_at FROM user_achievements WHERE user_id = :u ORDER BY unlocked_at DESC")
			.param("u", userId)
			.query((rs, n) -> Map.entry(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant()))
			.list()
			.stream()
			.filter(e -> live.containsKey(e.getKey()))
			.limit(Math.clamp(limit, 1, 1000))
			.map(e -> {
				Achievement a = live.get(e.getKey());
				return new UnlockedAchievement(a.code(), a.name(), a.icon(), a.points(), e.getValue());
			})
			.toList();
	}

	List<Map<String, Object>> export(UUID userId) {
		Map<UUID, Achievement> byId = all().stream().collect(Collectors.toMap(Achievement::id, a -> a));
		List<Map<String, Object>> out = new ArrayList<>();
		unlockedAt(userId).forEach((id, at) -> {
			Achievement a = byId.get(id);
			if (a != null) {
				out.add(Map.of("code", a.code(), "unlockedAt", at.toString()));
			}
		});
		return out;
	}

	void deleteAllOf(UUID userId) {
		jdbc.sql("DELETE FROM user_achievements WHERE user_id = :u").param("u", userId).update();
	}

	// --- Administración ----------------------------------------------------------------------

	List<AchievementAdminView> adminList() {
		Map<UUID, String> slugs = allHobbySlugs();
		Map<UUID, Long> counts = new HashMap<>();
		jdbc.sql("SELECT achievement_id, count(*) FROM user_achievements GROUP BY achievement_id")
			.query((rs, n) -> counts.put(rs.getObject(1, UUID.class), rs.getLong(2)))
			.list();
		return all().stream()
			.map(a -> new AchievementAdminView(a.id(), a.code(), a.hobbyId() == null ? null : slugs.get(a.hobbyId()),
					a.name(), a.description(), a.icon(), Objects.requireNonNullElse(a.metric(), Metric.COLLECTION_SIZE),
					a.threshold(), a.points(), a.active(), a.sortOrder(), counts.getOrDefault(a.id(), 0L)))
			.toList();
	}

	private Map<UUID, String> allHobbySlugs() {
		return hobbies.activeHobbies().stream().collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
	}

	AchievementAdminView create(AchievementRequest r, UUID actor) {
		String code = r.code() == null ? "" : r.code().trim().toUpperCase(java.util.Locale.ROOT);
		if (!code.matches("[A-Z0-9_]{2,40}")) {
			throw ApiException.badRequest("validation", "code: 2-40 characters A-Z, 0-9 or _");
		}
		Valid v = validate(r);
		UUID id = Ids.newId();
		try {
			jdbc.sql("""
					INSERT INTO achievements (id, code, hobby_id, name_i18n, description_i18n, icon, rule, points,
					                          active, sort_order, created_by, updated_by)
					VALUES (:id, :code, :hobby, CAST(:name AS jsonb), CAST(:desc AS jsonb), :icon, CAST(:rule AS jsonb),
					        :points, :active, :sort, :actor, :actor)
					""")
				.param("id", id)
				.param("code", code)
				.param("hobby", v.hobbyId())
				.param("name", write(v.name()))
				.param("desc", write(v.description()))
				.param("icon", v.icon())
				.param("rule", write(v.rule()))
				.param("points", v.points())
				.param("active", r.active() == null || r.active())
				.param("sort", r.sortOrder() == null ? 0 : r.sortOrder())
				.param("actor", actor)
				.update();
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("code-taken", "An achievement with that code already exists");
		}
		return admin(id);
	}

	AchievementAdminView update(UUID id, AchievementRequest r, UUID actor) {
		Achievement current = find(id);
		Valid v = validate(r);
		jdbc.sql("""
				UPDATE achievements SET hobby_id = :hobby, name_i18n = CAST(:name AS jsonb),
				       description_i18n = CAST(:desc AS jsonb), icon = :icon, rule = CAST(:rule AS jsonb),
				       points = :points, active = :active, sort_order = :sort, updated_at = now(),
				       updated_by = :actor, version = version + 1
				WHERE id = :id
				""")
			.param("id", id)
			.param("hobby", v.hobbyId())
			.param("name", write(v.name()))
			.param("desc", write(v.description()))
			.param("icon", v.icon())
			.param("rule", write(v.rule()))
			.param("points", v.points())
			.param("active", r.active() == null ? current.active() : r.active())
			.param("sort", r.sortOrder() == null ? current.sortOrder() : r.sortOrder())
			.param("actor", actor)
			.update();
		return admin(id);
	}

	/** Borra el logro y los desbloqueos de los usuarios. */
	void delete(UUID id) {
		find(id);
		jdbc.sql("DELETE FROM achievements WHERE id = :id").param("id", id).update();
	}

	private AchievementAdminView admin(UUID id) {
		return adminList().stream()
			.filter(a -> a.id().equals(id))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Achievement"));
	}

	private Achievement find(UUID id) {
		return jdbc.sql("SELECT * FROM achievements WHERE id = :id")
			.param("id", id)
			.query(this::map)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Achievement"));
	}

	private record Valid(UUID hobbyId, Map<String, String> name, Map<String, String> description, String icon,
			Map<String, Object> rule, int points) {
	}

	private Valid validate(AchievementRequest r) {
		Map<String, String> name = I18n.validate("name", r.name(), true);
		Map<String, String> description = I18n.validate("description", r.description() == null ? Map.of() : r.description(),
				false);
		UUID hobbyId = null;
		if (r.hobby() != null && !r.hobby().isBlank()) {
			hobbyId = hobbies.activeHobby(r.hobby())
				.map(HobbySummary::id)
				.orElseThrow(() -> ApiException.badRequest("validation", "hobby: unknown or inactive hobby"));
		}
		if (r.metric() == null) {
			throw ApiException.badRequest("validation", "metric: required");
		}
		int threshold = r.threshold() == null ? 0 : r.threshold();
		if (threshold < 1 || threshold > 100000) {
			throw ApiException.badRequest("validation", "threshold: 1-100000");
		}
		int points = r.points() == null ? 10 : r.points();
		if (points < 0 || points > 1000) {
			throw ApiException.badRequest("validation", "points: 0-1000");
		}
		String icon = r.icon() == null || r.icon().isBlank() ? "emoji_events" : r.icon().trim();
		if (!icon.matches("[a-z0-9_]{1,40}")) {
			throw ApiException.badRequest("validation", "icon: a Material icon name");
		}
		return new Valid(hobbyId, name, description, icon, Map.of("metric", r.metric().name(), "threshold", threshold),
				points);
	}

	// --- JSON --------------------------------------------------------------------------------

	@SuppressWarnings("unchecked")
	private Map<String, Object> readMap(String s) {
		if (s == null || s.isBlank()) {
			return Map.of();
		}
		return json.readValue(s, Map.class);
	}

	private String write(Object o) {
		return json.writeValueAsString(o);
	}

	private static Map<String, String> strings(Map<String, Object> m) {
		Map<String, String> out = new HashMap<>();
		m.forEach((k, v) -> out.put(k, String.valueOf(v)));
		return out;
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}

}
