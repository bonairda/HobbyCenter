package com.hobbycenter.content.internal;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.shared.web.ApiException;

/**
 * Calendario de lanzamientos (ADR-103): lo que sale cada mes en un hobby, por la fecha de
 * lanzamiento del catálogo. Solo items publicados de tipos públicos.
 */
@RestController
@RequestMapping("/api/v1")
class ReleaseCalendarController {

	static final int MAX_PER_MONTH = 300;

	private final JdbcClient jdbc;

	private final ItemRepository items;

	private final ItemViews views;

	private final HobbyCatalog catalog;

	ReleaseCalendarController(JdbcClient jdbc, ItemRepository items, ItemViews views, HobbyCatalog catalog) {
		this.jdbc = jdbc;
		this.items = items;
		this.views = views;
		this.catalog = catalog;
	}

	/** Lanzamientos de un mes ({@code yyyy-MM}, por defecto el actual), por fecha (como mucho 300). */
	@GetMapping("/hobbies/{slug}/releases")
	List<ItemCardView> listHobbyReleases(@PathVariable String slug, @RequestParam(required = false) String month,
			@RequestParam(required = false) String section) {
		catalog.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
		// Solo los tipos con esa sección (ADR-124): hoy, un atributo por hobby
		boolean bySection = section != null && !section.isBlank();
		String attribute = !bySection ? null
				: catalog.publicContentTypes()
					.stream()
					.filter(t -> t.hobbySlug().equals(slug) && t.setGrouping() != null && t.setGrouping().group() != null)
					.map(t -> t.setGrouping().group())
					.findFirst()
					.orElse(null);
		if (bySection && attribute == null) {
			return List.of();
		}
		List<UUID> types = catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbySlug().equals(slug))
			.map(ContentTypeSummary::id)
			.toList();
		if (types.isEmpty()) {
			return List.of();
		}
		YearMonth ym;
		try {
			ym = month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month);
		}
		catch (DateTimeParseException ex) {
			throw ApiException.badRequest("validation", "month: yyyy-MM");
		}
		LocalDate from = ym.atDay(1);
		List<UUID> ids = jdbc.sql("""
				SELECT id FROM items
				WHERE content_type_id IN (:types) AND status = 'PUBLISHED' AND deleted_at IS NULL
				  AND release_date >= :from AND release_date < :to
				  AND (CAST(:attr AS text) IS NULL OR attributes ->> CAST(:attr AS text) = :section)
				ORDER BY release_date, lower(title) LIMIT :limit
				""")
			.param("types", types)
			.param("from", Date.valueOf(from))
			.param("to", Date.valueOf(from.plusMonths(1)))
			.param("attr", attribute)
			.param("section", section)
			.param("limit", MAX_PER_MONTH)
			.query(UUID.class)
			.list();
		return ids.isEmpty() ? List.of() : views.inOrder(ids, items.findLive(ids), views::card);
	}

}
