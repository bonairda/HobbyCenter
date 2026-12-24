package com.hobbycenter.engagement.internal;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.YearReview;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;

/**
 * «Tu año en HobbyCenter» (ADR-103): resumen de un año para compartir, sin datos privados. Junta lo
 * que da Collection (solo lo no privado y si la persona muestra su colección), las reseñas, los
 * logros desbloqueados y los retos cumplidos de ese año.
 */
@Service
@Transactional(readOnly = true)
class YearReviewService {

	/** Reseña destacada: el item, su nota y su hobby. */
	record Favorite(UUID itemId, String title, String hobby, String coverUrl, int rating) {
	}

	record Badge(String code, String name, String icon) {
	}

	/**
	 * @param collection null si la persona no muestra su colección
	 * @param reviewAverage null sin reseñas
	 */
	record Review(PublicUser user, int year, YearReview collection, long reviews, Double reviewAverage,
			List<Favorite> favorites, List<Badge> achievements, int goalsReached, int goals, Long privateSessions) {
	}

	private final JdbcClient jdbc;

	private final CollectionInsights collection;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final AchievementService achievements;

	YearReviewService(JdbcClient jdbc, CollectionInsights collection, ItemCatalog items, HobbyCatalog hobbies,
			AchievementService achievements) {
		this.jdbc = jdbc;
		this.collection = collection;
		this.items = items;
		this.hobbies = hobbies;
		this.achievements = achievements;
	}

	/** @param self quien mira es esa persona: se le dice cuántas entradas privadas de su diario no salen (ADR-180) */
	Review of(PublicUser owner, UUID hobbyId, int year, boolean self) {
		Timestamp from = Timestamp.from(LocalDate.of(year, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant());
		Timestamp to = Timestamp.from(LocalDate.of(year + 1, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant());
		YearReview coll = owner.showCollection() ? collection.yearReview(owner.id(), hobbyId, year) : null;

		record Rated(UUID itemId, int rating) {
		}
		List<Rated> rated = jdbc.sql("""
				SELECT item_id, rating FROM item_reviews
				WHERE user_id = :u AND deleted_at IS NULL AND created_at >= :from AND created_at < :to
				  AND (CAST(:hobby AS uuid) IS NULL OR hobby_id = CAST(:hobby AS uuid))
				ORDER BY rating DESC, created_at DESC
				""")
			.param("u", owner.id())
			.param("from", from)
			.param("to", to)
			.param("hobby", hobbyId)
			.query((rs, n) -> new Rated(rs.getObject(1, UUID.class), rs.getInt(2)))
			.list();
		Double average = rated.isEmpty() ? null
				: Math.round(rated.stream().mapToInt(Rated::rating).average().orElse(0) * 10) / 10.0;
		Map<UUID, String> slugs = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
		List<Rated> top = rated.stream().limit(6).toList();
		Map<UUID, ItemSummary> summaries = items.find(top.stream().map(Rated::itemId).toList());
		List<Favorite> favorites = new ArrayList<>();
		for (Rated r : top) {
			ItemSummary s = summaries.get(r.itemId());
			if (s != null && s.published() && slugs.containsKey(s.hobbyId()) && favorites.size() < 3) {
				String title = I18n.resolve(s.titleI18n());
				favorites.add(new Favorite(s.id(), title != null ? title : s.title(), slugs.get(s.hobbyId()),
						FileCatalog.thumbUrl(s.coverFileId()), r.rating()));
			}
		}

		List<Badge> badges = achievements.recent(owner.id(), 20)
			.stream()
			.filter(a -> a.unlockedAt().atZone(ZoneOffset.UTC).getYear() == year)
			.map(a -> new Badge(a.code(), I18n.resolve(a.name()), a.icon()))
			.toList();

		int[] goals = jdbc.sql("SELECT count(*), count(reached_at) FROM user_goals WHERE user_id = :u AND year = :y"
				+ " AND (CAST(:hobby AS uuid) IS NULL OR hobby_id = CAST(:hobby AS uuid))")
			.param("u", owner.id())
			.param("y", year)
			.param("hobby", hobbyId)
			.query((rs, n) -> new int[] { rs.getInt(1), rs.getInt(2) })
			.single();
		Long privateSessions = !self || coll == null ? null
				: Math.max(0, collection.yearCounts(owner.id(), hobbyId, year).sessions()
						- coll.hobbies().stream().filter(h -> hobbyId == null || h.hobbyId().equals(hobbyId)).mapToLong(CollectionInsights.HobbyYear::sessions).sum());
		return new Review(owner, year, coll, rated.size(), average, favorites, badges, goals[1], goals[0],
				privateSessions);
	}

}
