package com.hobbycenter.engagement.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.configuration.HobbyCatalog.ProgressUnit;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.engagement.internal.EngagementDtos.ItemPartView;
import com.hobbycenter.engagement.internal.EngagementDtos.ItemPartsView;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/**
 * Votos de 1 a 10 por episodio o capítulo (ADR-121), en la unidad principal del tipo de contenido.
 * Como las reseñas, solo en items publicados de hobbies con el módulo REVIEWS. Se publica la media,
 * nunca quién votó qué.
 */
@Service
@Transactional
class PartRatingService {

	/** Tope cuando no se sabe cuántos hay (el mismo que el progreso). */
	private static final int MAX = 20_000;

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final Clock clock;

	PartRatingService(JdbcClient jdbc, ItemCatalog items, HobbyCatalog hobbies, Clock clock) {
		this.jdbc = jdbc;
		this.items = items;
		this.hobbies = hobbies;
		this.clock = clock;
	}

	/** Unidad que se vota de un item y cuántas tiene (null si no se sabe). */
	private record Votable(ItemSummary item, ProgressUnit unit, Integer total) {
	}

	/**
	 * Una página de episodios con su media y el voto propio. Sin total conocido llega hasta el último
	 * votado o hasta {@code upTo} (por dónde va quien mira).
	 * @param page página, o null para la que contiene {@code upTo}
	 */
	@Transactional(readOnly = true)
	ItemPartsView parts(UUID itemId, UUID viewer, Integer page, int size, int upTo) {
		Votable v = votable(itemId);
		int s = Math.clamp(size, 1, 100);
		if (v.unit() == null) {
			return new ItemPartsView(null, null, null, List.of(), 0, s, 0, 0);
		}
		int reached = Math.clamp(upTo, 0, MAX);
		int count = v.total() != null ? Math.min(v.total(), MAX) : Math.max(reached, jdbc.sql("""
				SELECT coalesce(max(number), 0) FROM item_part_ratings WHERE item_id = :item AND unit = :unit
				""").param("item", itemId).param("unit", v.unit().code()).query(Integer.class).single());
		int pages = (count + s - 1) / s;
		int p = Math.clamp(page != null ? page : (Math.max(reached, 1) - 1) / s, 0, Math.max(0, pages - 1));
		int from = p * s + 1;
		int to = Math.min(count, from + s - 1);
		Map<Integer, ItemPartView> voted = new HashMap<>();
		jdbc.sql("""
				SELECT number, round(avg(rating), 1), count(*), max(rating) FILTER (WHERE user_id = :viewer)
				FROM item_part_ratings WHERE item_id = :item AND unit = :unit AND number BETWEEN :from AND :to
				GROUP BY number
				""")
			.param("viewer", viewer == null ? new UUID(0, 0) : viewer)
			.param("item", itemId)
			.param("unit", v.unit().code())
			.param("from", from)
			.param("to", to)
			.query((rs, n) -> voted.put(rs.getInt(1),
					new ItemPartView(rs.getInt(1), rs.getDouble(2), rs.getLong(3), rs.getObject(4, Integer.class))))
			.list();
		List<ItemPartView> parts = new ArrayList<>();
		for (int n = from; n <= to; n++) {
			parts.add(voted.getOrDefault(n, new ItemPartView(n, null, 0, null)));
		}
		return new ItemPartsView(I18n.resolve(v.unit().label()), I18n.resolve(v.unit().plural()), v.total(), parts, p, s,
				count, pages);
	}

	/** Pone o cambia el voto propio de un episodio y devuelve cómo queda. */
	ItemPartView rate(UUID itemId, UUID userId, int number, Integer rating) {
		Votable v = requireVotable(itemId, number);
		if (rating == null || rating < 1 || rating > 10) {
			throw ApiException.badRequest("validation", "rating: 1-10");
		}
		jdbc.sql("""
				INSERT INTO item_part_ratings (item_id, unit, number, user_id, rating, created_at, updated_at)
				VALUES (:item, :unit, :number, :user, :rating, :now, :now)
				ON CONFLICT (item_id, unit, number, user_id) DO UPDATE SET rating = EXCLUDED.rating, updated_at = EXCLUDED.updated_at
				""")
			.param("item", itemId)
			.param("unit", v.unit().code())
			.param("number", number)
			.param("user", userId)
			.param("rating", rating)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		return part(v, number, rating);
	}

	ItemPartView unrate(UUID itemId, UUID userId, int number) {
		Votable v = requireVotable(itemId, number);
		jdbc.sql("DELETE FROM item_part_ratings WHERE item_id = :item AND unit = :unit AND number = :number AND user_id = :user")
			.param("item", itemId)
			.param("unit", v.unit().code())
			.param("number", number)
			.param("user", userId)
			.update();
		return part(v, number, null);
	}

	private ItemPartView part(Votable v, int number, Integer mine) {
		return jdbc.sql("""
				SELECT round(avg(rating), 1), count(*) FROM item_part_ratings
				WHERE item_id = :item AND unit = :unit AND number = :number
				""")
			.param("item", v.item().id())
			.param("unit", v.unit().code())
			.param("number", number)
			.query((rs, n) -> new ItemPartView(number, rs.getBigDecimal(1) == null ? null : rs.getDouble(1), rs.getLong(2), mine))
			.single();
	}

	/** Exportación RGPD. */
	@Transactional(readOnly = true)
	List<Map<String, Object>> export(UUID userId) {
		return jdbc.sql("SELECT item_id, unit, number, rating, updated_at FROM item_part_ratings WHERE user_id = :u ORDER BY item_id, unit, number")
			.param("u", userId)
			.query()
			.listOfRows();
	}

	void deleteAllOf(UUID userId) {
		jdbc.sql("DELETE FROM item_part_ratings WHERE user_id = :u").param("u", userId).update();
	}

	private Votable requireVotable(UUID itemId, int number) {
		Votable v = votable(itemId);
		if (v.unit() == null) {
			throw ApiException.unprocessable("module-disabled", "Parts of this item cannot be rated");
		}
		int max = v.total() == null ? MAX : v.total();
		if (number < 1 || number > max) {
			throw ApiException.badRequest("validation", "number: 1-" + max);
		}
		return v;
	}

	private Votable votable(UUID itemId) {
		ItemSummary item = items.find(itemId).filter(ItemSummary::published).orElseThrow(() -> ApiException.notFound("Item"));
		HobbySummary hobby = hobbies.activeHobbies()
			.stream()
			.filter(h -> h.id().equals(item.hobbyId()))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Item"));
		ProgressUnit unit = !hobby.moduleEnabled(ReviewService.MODULE) ? null
				: hobbies.contentType(item.contentTypeId())
					.map(ContentTypeSummary::code)
					.flatMap(code -> hobby.progressUnits(code).stream().findFirst())
					.filter(ProgressUnit::parts)
					.orElse(null);
		return new Votable(item, unit, unit == null ? null : unit.totalOf(item.attributes()));
	}

}
