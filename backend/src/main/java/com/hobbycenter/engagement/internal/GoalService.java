package com.hobbycenter.engagement.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.YearCounts;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.engagement.EngagementEvents.GoalReached;
import com.hobbycenter.engagement.internal.EngagementDtos.Metric;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;

/**
 * Retos anuales (ADR-102): «terminar 30», «añadir 20», «anotar 50 sesiones» en un año, de un
 * hobby o de todos. El progreso se calcula al leer con lo que da Collection; cuando llega un evento
 * que puede cambiarlo se comprueba si se ha cumplido, y entonces se avisa y cuenta para los logros.
 * Un reto cumplido sigue cumplido aunque la cifra baje.
 */
@Service
@Transactional
class GoalService {

	static final int MAX_GOALS_PER_YEAR = 20;

	enum GoalMetric {

		/** Items terminados (seguimiento COMPLETED). */
		COMPLETED,
		/** Items añadidos a la colección. */
		ADDED,
		/** Entradas del diario. */
		SESSIONS

	}

	record Goal(UUID id, UUID userId, int year, UUID hobbyId, GoalMetric metric, int target, Instant reachedAt) {
	}

	/** @param hobby slug (null = todos los hobbies) */
	record GoalProgress(Goal goal, String hobby, Map<String, String> hobbyName, long progress) {
	}

	private final JdbcClient jdbc;

	private final CollectionInsights collection;

	private final HobbyCatalog hobbies;

	private final AchievementService achievements;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	GoalService(JdbcClient jdbc, CollectionInsights collection, HobbyCatalog hobbies, AchievementService achievements,
			ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.collection = collection;
		this.hobbies = hobbies;
		this.achievements = achievements;
		this.events = events;
		this.clock = clock;
	}

	int currentYear() {
		return LocalDate.now(clock).getYear();
	}

	@Transactional(readOnly = true)
	List<GoalProgress> list(UUID userId, int year) {
		Map<UUID, HobbySummary> byId = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, h -> h));
		Map<String, YearCounts> counts = new HashMap<>();
		return goals(userId, year).stream()
			.filter(g -> g.hobbyId() == null || byId.containsKey(g.hobbyId()))
			.map(g -> {
				HobbySummary h = g.hobbyId() == null ? null : byId.get(g.hobbyId());
				return new GoalProgress(g, h == null ? null : h.slug(), h == null ? null : h.name(),
						progress(g, counts));
			})
			.toList();
	}

	GoalProgress create(UUID userId, Integer year, String hobby, GoalMetric metric, int target) {
		int y = year == null ? currentYear() : year;
		if (y < currentYear() - 1 || y > currentYear() + 1) {
			throw ApiException.badRequest("validation", "year: last, this or next year");
		}
		if (metric == null) {
			throw ApiException.badRequest("validation", "metric: required");
		}
		validTarget(target);
		UUID hobbyId = hobby == null || hobby.isBlank() ? null
				: hobbies.activeHobby(hobby).map(HobbySummary::id).orElseThrow(() -> ApiException.notFound("Hobby"));
		if (goals(userId, y).size() >= MAX_GOALS_PER_YEAR) {
			throw ApiException.unprocessable("too-many-goals", "Up to 20 goals per year");
		}
		UUID id = Ids.newId();
		try {
			jdbc.sql("""
					INSERT INTO user_goals (id, user_id, year, hobby_id, metric, target, created_at)
					VALUES (:id, :u, :y, :h, :m, :t, :now)
					""")
				.param("id", id)
				.param("u", userId)
				.param("y", y)
				.param("h", hobbyId)
				.param("m", metric.name())
				.param("t", target)
				.param("now", Timestamp.from(clock.instant()))
				.update();
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("goal-exists", "You already have that goal for that year");
		}
		evaluate(userId);
		return one(userId, id);
	}

	/** Cambia la meta; si ya no se llega a la nueva, el reto vuelve a estar en curso. */
	GoalProgress update(UUID userId, UUID id, int target) {
		validTarget(target);
		Goal g = find(userId, id);
		jdbc.sql("UPDATE user_goals SET target = :t, reached_at = CASE WHEN :t > target THEN NULL ELSE reached_at END WHERE id = :id")
			.param("t", target)
			.param("id", g.id())
			.update();
		evaluate(userId);
		return one(userId, id);
	}

	void delete(UUID userId, UUID id) {
		find(userId, id);
		jdbc.sql("DELETE FROM user_goals WHERE id = :id").param("id", id).update();
	}

	/** Marca como cumplidos los retos que ya llegan a su meta, avisa y evalúa los logros. */
	void evaluate(UUID userId) {
		List<Goal> open = jdbc.sql("SELECT * FROM user_goals WHERE user_id = :u AND reached_at IS NULL")
			.param("u", userId)
			.query(this::map)
			.list();
		if (open.isEmpty()) {
			return;
		}
		Map<String, YearCounts> counts = new HashMap<>();
		boolean any = false;
		for (Goal g : open) {
			if (progress(g, counts) >= g.target()) {
				int updated = jdbc.sql("UPDATE user_goals SET reached_at = :now WHERE id = :id AND reached_at IS NULL")
					.param("now", Timestamp.from(clock.instant()))
					.param("id", g.id())
					.update();
				if (updated > 0) {
					any = true;
					String hobby = g.hobbyId() == null ? null
							: hobbies.activeHobbies().stream().filter(h -> h.id().equals(g.hobbyId()))
								.map(HobbySummary::slug).findFirst().orElse(null);
					events.publishEvent(new GoalReached(userId, g.id(), g.year(), g.metric().name(), g.target(), hobby));
				}
			}
		}
		if (any) {
			achievements.evaluate(userId, EnumSet.of(Metric.GOALS_REACHED));
		}
	}

	List<Map<String, Object>> export(UUID userId) {
		return jdbc.sql("SELECT year, hobby_id, metric, target, reached_at, created_at FROM user_goals WHERE user_id = :u ORDER BY year, created_at")
			.param("u", userId)
			.query()
			.listOfRows();
	}

	void deleteAllOf(UUID userId) {
		jdbc.sql("DELETE FROM user_goals WHERE user_id = :u").param("u", userId).update();
	}

	// --- Internos -----------------------------------------------------------------------

	private long progress(Goal g, Map<String, YearCounts> cache) {
		// Los retos de un mismo hobby y año comparten recuento
		YearCounts c = cache.computeIfAbsent(g.year() + "/" + g.hobbyId(), k -> collection.yearCounts(g.userId(), g.hobbyId(), g.year()));
		return switch (g.metric()) {
			case COMPLETED -> c.completed();
			case ADDED -> c.added();
			case SESSIONS -> c.sessions();
		};
	}

	private List<Goal> goals(UUID userId, int year) {
		return jdbc.sql("SELECT * FROM user_goals WHERE user_id = :u AND year = :y ORDER BY created_at")
			.param("u", userId)
			.param("y", year)
			.query(this::map)
			.list();
	}

	private Goal find(UUID userId, UUID id) {
		return jdbc.sql("SELECT * FROM user_goals WHERE id = :id AND user_id = :u")
			.param("id", id)
			.param("u", userId)
			.query(this::map)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Goal"));
	}

	private GoalProgress one(UUID userId, UUID id) {
		Goal g = find(userId, id);
		return list(userId, g.year()).stream()
			.filter(p -> p.goal().id().equals(id))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Goal"));
	}

	private static void validTarget(int target) {
		if (target < 1 || target > 100_000) {
			throw ApiException.badRequest("validation", "target: 1-100000");
		}
	}

	private Goal map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		Timestamp reached = rs.getTimestamp("reached_at");
		return new Goal(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class), rs.getInt("year"),
				rs.getObject("hobby_id", UUID.class), GoalMetric.valueOf(rs.getString("metric")), rs.getInt("target"),
				reached == null ? null : reached.toInstant());
	}

}
