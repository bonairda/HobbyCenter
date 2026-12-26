package com.hobbycenter.shops.internal;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;

/**
 * Reseñas de tiendas, estadísticas (Tienda Pro) y directorio con «cerca de mí» (ADR-080).
 */
@Service
@Transactional
class ShopInsights {

	static final String STATS = "shop.stats";

	/** Radio de «cerca de mí». */
	static final double NEAR_KM = 50;

	private final JdbcClient jdbc;

	private final ShopService shops;

	private final Clock clock;

	ShopInsights(JdbcClient jdbc, ShopService shops, Clock clock) {
		this.jdbc = jdbc;
		this.shops = shops;
		this.clock = clock;
	}

	// --- Visitas -----------------------------------------------------------------------

	/** Una visita a la página pública (contada por día). */
	void countView(UUID shopId) {
		jdbc.sql("""
				INSERT INTO shop_daily_views (shop_id, day, views) VALUES (:s, :d, 1)
				ON CONFLICT (shop_id, day) DO UPDATE SET views = shop_daily_views.views + 1
				""").param("s", shopId).param("d", LocalDate.now(clock.withZone(ZoneOffset.UTC))).update();
	}

	// --- Reseñas -----------------------------------------------------------------------

	record Review(UUID id, UUID shopId, UUID userId, int rating, String body, Instant createdAt) {
	}

	/** Solo quien compró (reserva vendida), una por reserva. */
	Review review(UUID reservationId, UUID userId, int rating, String body) {
		record R(UUID shopId, UUID userId, String status) {
		}
		R r = jdbc.sql("SELECT shop_id, user_id, status FROM shop_reservations WHERE id = :id").param("id", reservationId)
			.query(R.class).optional()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Reservation not found"));
		if (!r.userId().equals(userId)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Reservation not found");
		}
		if (!"COMPLETED".equals(r.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "review-not-allowed", "Only completed purchases can be reviewed");
		}
		UUID id = Ids.newId();
		int inserted = jdbc.sql("""
				INSERT INTO shop_reviews (id, shop_id, user_id, reservation_id, rating, body) VALUES (:id, :s, :u, :r, :rating, :body)
				ON CONFLICT (reservation_id) DO NOTHING
				""").param("id", id).param("s", r.shopId()).param("u", userId).param("r", reservationId)
			.param("rating", rating).param("body", body == null || body.isBlank() ? null : body.strip()).update();
		if (inserted == 0) {
			throw new ApiException(HttpStatus.CONFLICT, "already-reviewed", "You already reviewed this purchase");
		}
		return jdbc.sql("SELECT id, shop_id, user_id, rating, body, created_at FROM shop_reviews WHERE id = :id")
			.param("id", id).query(Review.class).single();
	}

	@Transactional(readOnly = true)
	boolean reviewed(UUID reservationId) {
		return jdbc.sql("SELECT count(*) FROM shop_reviews WHERE reservation_id = :r").param("r", reservationId)
			.query(Long.class).single() > 0;
	}

	@Transactional(readOnly = true)
	List<Review> reviews(UUID shopId) {
		return jdbc.sql("SELECT id, shop_id, user_id, rating, body, created_at FROM shop_reviews WHERE shop_id = :s ORDER BY created_at DESC LIMIT 50")
			.param("s", shopId).query(Review.class).list();
	}

	// --- Estadísticas ------------------------------------------------------------------

	record DayViews(LocalDate day, int views) {
	}

	record StatusCount(String status, int count) {
	}

	/** @param itemId null en un producto propio (ADR-140) */
	record TopProduct(UUID itemId, String title, int sold) {
	}

	record Stats(int views30d, List<DayViews> views, List<StatusCount> reservations, int sales30d, long revenue30dCents,
			List<TopProduct> top, int upcomingSignups) {
	}

	@Transactional(readOnly = true)
	Stats stats(UUID shopId, UUID userId) {
		shops.requireRole(shopId, userId, false);
		if (!shops.shopHas(shopId, STATS)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "shop-pro-required", "This needs Shop Pro");
		}
		Instant since = clock.instant().minus(java.time.Duration.ofDays(30));
		List<DayViews> views = jdbc.sql("SELECT day, views FROM shop_daily_views WHERE shop_id = :s AND day >= :d ORDER BY day")
			.param("s", shopId).param("d", LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(29))
			.query(DayViews.class).list();
		List<StatusCount> reservations = jdbc.sql("""
				SELECT status, count(*)::int AS count FROM shop_reservations WHERE shop_id = :s AND created_at >= :since
				GROUP BY status ORDER BY status
				""").param("s", shopId).param("since", java.sql.Timestamp.from(since)).query(StatusCount.class).list();
		record Sales(int sales, long revenue) {
		}
		Sales sales = jdbc.sql("""
				SELECT count(*)::int AS sales, coalesce(sum(sold_amount_cents), 0)::bigint AS revenue FROM shop_reservations
				WHERE shop_id = :s AND status = 'COMPLETED' AND completed_at >= :since
				""").param("s", shopId).param("since", java.sql.Timestamp.from(since)).query(Sales.class).single();
		List<TopProduct> top = jdbc.sql("""
				SELECT max(item_id::text)::uuid AS item_id, max(item_title) AS title, sum(quantity)::int AS sold
				FROM shop_reservations
				WHERE shop_id = :s AND status = 'COMPLETED' AND completed_at >= :since
				GROUP BY coalesce(item_id, product_id) ORDER BY sold DESC LIMIT 5
				""").param("s", shopId).param("since", java.sql.Timestamp.from(since)).query(TopProduct.class).list();
		int signups = jdbc.sql("""
				SELECT count(*)::int FROM shop_event_signups g JOIN shop_events e ON e.id = g.event_id
				WHERE e.shop_id = :s AND e.status = 'ACTIVE' AND e.starts_at >= :now
				""").param("s", shopId).param("now", java.sql.Timestamp.from(clock.instant())).query(Integer.class).single();
		return new Stats(views.stream().mapToInt(DayViews::views).sum(), views, reservations, sales.sales(), sales.revenue(),
				top, signups);
	}

	// --- Directorio y «cerca de mí» -----------------------------------------------------

	record DirectoryEntry(UUID id, String slug, String name, UUID logoFileId, String city, boolean verified,
			Double distanceKm, Double ratingAvg, int ratingCount, int products) {
	}

	/** @param featured destacada (Tienda Pro) */
	record Listed(DirectoryEntry entry, boolean featured) {
	}

	/**
	 * Con coordenadas, las tiendas a menos de {@link #NEAR_KM} km por distancia; si no, por texto
	 * (nombre o ciudad). La posición de quien busca se redondea (~1 km) y no se guarda.
	 */
	@Transactional(readOnly = true)
	List<Listed> directory(Double lat, Double lng, String q, int limit) {
		StringBuilder sql = new StringBuilder("""
				SELECT * FROM (
				  SELECT s.id, s.slug, s.name, s.logo_file_id, s.city, s.verified,
				         CASE WHEN CAST(:lat AS float8) IS NULL OR s.latitude IS NULL THEN NULL ELSE
				           6371 * 2 * asin(sqrt(power(sin(radians(s.latitude - CAST(:lat AS float8)) / 2), 2)
				             + cos(radians(CAST(:lat AS float8))) * cos(radians(s.latitude))
				             * power(sin(radians(s.longitude - CAST(:lng AS float8)) / 2), 2))) END AS distance_km,
				         (SELECT round(avg(r.rating)::numeric, 1)::float8 FROM shop_reviews r WHERE r.shop_id = s.id) AS rating_avg,
				         (SELECT count(*) FROM shop_reviews r WHERE r.shop_id = s.id)::int AS rating_count,
				         (SELECT count(*) FROM shop_products p WHERE p.shop_id = s.id AND p.visible AND p.stock > 0)::int AS products
				  FROM shops s WHERE s.status = 'ACTIVE'
				) x WHERE true""");
		java.util.Map<String, Object> params = new java.util.HashMap<>();
		params.put("lat", lat == null ? null : Math.round(lat * 100) / 100.0);
		params.put("lng", lng == null ? null : Math.round(lng * 100) / 100.0);
		if (lat != null && lng != null) {
			sql.append(" AND distance_km <= :radius");
			params.put("radius", NEAR_KM);
		}
		if (q != null && !q.isBlank()) {
			sql.append(" AND (lower(name) LIKE :q OR lower(coalesce(city, '')) LIKE :q)");
			params.put("q", "%" + q.strip().toLowerCase(java.util.Locale.ROOT).replace("%", "").replace("_", "") + "%");
		}
		sql.append(lat != null && lng != null ? " ORDER BY distance_km" : " ORDER BY verified DESC, products DESC, name");
		sql.append(" LIMIT :limit");
		params.put("limit", Math.max(limit * 2, limit));
		List<DirectoryEntry> rows = jdbc.sql(sql.toString()).params(params).query(DirectoryEntry.class).list();
		// Las destacadas (Tienda Pro) primero, conservando el orden dentro de cada grupo
		java.util.Set<UUID> featured = shops.shopsHaving(rows.stream().map(DirectoryEntry::id).toList(), "shop.featured");
		return rows.stream()
			.map(e -> new Listed(e, featured.contains(e.id())))
			.sorted(java.util.Comparator.comparing(e -> !e.featured()))
			.limit(limit)
			.toList();
	}

}
