package com.hobbycenter.dashboard.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardRatingView;

/** Valoraciones de los paneles públicos (ADR-262) y el orden en que salen. */
@Component
class DashboardRatings {

	enum Sort {
		RATING, RECENT
	}

	static final DashboardRatingView NONE = new DashboardRatingView(0, 0, null);

	private static final String SHARED = """
			FROM dashboards d
			WHERE d.deleted_at IS NULL AND d.visibility = 'PUBLIC' AND d.user_id <> :viewer
			  AND EXISTS (SELECT 1 FROM dashboard_widgets w WHERE w.dashboard_id = d.id)
			  AND (CAST(:hobby AS uuid) IS NULL OR d.hobby_id = CAST(:hobby AS uuid)) AND (NOT :home OR d.hobby_id IS NULL)
			""";

	private final JdbcClient jdbc;

	DashboardRatings(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Los públicos de las demás personas, sin los vacíos; {@code home}, solo los de Inicio, que no son de un hobby. Por valoración, la media se acerca a 3,5
	 * cuando hay pocos votos (como si hubiera tres más): un único 5 no gana a veinte 4,8.
	 */
	List<UUID> shared(UUID viewer, UUID hobby, boolean home, UUID owner, Sort sort) {
		String order = sort == Sort.RECENT ? "" : """
				(SELECT (sum(r.stars) + 10.5) / (count(*) + 3) FROM dashboard_ratings r WHERE r.dashboard_id = d.id
				 HAVING count(*) > 0) DESC NULLS LAST,
				""";
		return jdbc
			.sql("SELECT d.id " + SHARED + " AND (CAST(:owner AS uuid) IS NULL OR d.user_id = CAST(:owner AS uuid)) ORDER BY "
					+ order + " d.updated_at DESC, d.id LIMIT 200")
			.param("viewer", viewer)
			.param("hobby", hobby)
			.param("home", home)
			.param("owner", owner)
			.query(UUID.class)
			.list();
	}

	/** De quién son, y cuántos tiene cada quien. */
	Map<UUID, Integer> owners(UUID viewer, UUID hobby, boolean home) {
		Map<UUID, Integer> out = new HashMap<>();
		jdbc.sql("SELECT d.user_id, count(*) AS n " + SHARED + " GROUP BY d.user_id")
			.param("viewer", viewer)
			.param("hobby", hobby)
			.param("home", home)
			.query((rs, i) -> out.put(rs.getObject("user_id", UUID.class), rs.getInt("n")))
			.list();
		return out;
	}

	/** @param viewer quien mira (null = sin sesión), para saber qué puso */
	Map<UUID, DashboardRatingView> of(Collection<UUID> dashboards, UUID viewer) {
		Map<UUID, DashboardRatingView> out = new HashMap<>();
		if (dashboards.isEmpty()) {
			return out;
		}
		jdbc.sql("""
				SELECT dashboard_id, round(avg(stars), 1) AS average, count(*) AS n,
				       max(stars) FILTER (WHERE user_id = CAST(:viewer AS uuid)) AS mine
				FROM dashboard_ratings WHERE dashboard_id IN (:ids) GROUP BY dashboard_id
				""")
			.param("ids", dashboards)
			.param("viewer", viewer)
			.query((rs, i) -> out.put(rs.getObject("dashboard_id", UUID.class),
					new DashboardRatingView(rs.getDouble("average"), rs.getInt("n"), rs.getObject("mine", Integer.class))))
			.list();
		return out;
	}

	void rate(UUID dashboard, UUID user, int stars) {
		jdbc.sql("""
				INSERT INTO dashboard_ratings (dashboard_id, user_id, stars) VALUES (:d, :u, :s)
				ON CONFLICT (dashboard_id, user_id) DO UPDATE SET stars = excluded.stars, rated_at = now()
				""").param("d", dashboard).param("u", user).param("s", stars).update();
	}

	void clear(UUID dashboard, UUID user) {
		jdbc.sql("DELETE FROM dashboard_ratings WHERE dashboard_id = :d AND user_id = :u")
			.param("d", dashboard)
			.param("u", user)
			.update();
	}

}
