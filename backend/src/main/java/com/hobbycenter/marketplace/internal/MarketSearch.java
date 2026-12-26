package com.hobbycenter.marketplace.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.BrowseFilter;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.MarketFacetsView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingSummaryView;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Búsqueda del mercado (ADR-053, ADR-069): anuncios activos con filtros, orden y facetas. Sin los
 * anuncios de personas bloqueadas ni de hobbies sin el módulo de mercado. Separada de
 * {@link MarketplaceService} (anuncios, ofertas, transacciones), que da las filas y las vistas.
 */
@Service
@Transactional(readOnly = true)
class MarketSearch {

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final SocialGraph graph;

	private final Clock clock;

	private final UserDirectory users;

	private final MarketplaceService market;

	MarketSearch(JdbcClient jdbc, ItemCatalog items, HobbyCatalog hobbies, SocialGraph graph, Clock clock,
			UserDirectory users, MarketplaceService market) {
		this.users = users;
		this.jdbc = jdbc;
		this.items = items;
		this.hobbies = hobbies;
		this.graph = graph;
		this.clock = clock;
		this.market = market;
	}

	/** Anuncios activos, más recientes primero; sin los de usuarios bloqueados. */
	@Transactional(readOnly = true)
	PageResponse<ListingSummaryView> browse(BrowseFilter f, UUID viewer, int page, int size) {
		int p = Math.max(page, 0);
		int s = Math.clamp(size, 1, 60);
		String order = switch (f.sort() == null || f.sort().isBlank() ? "RECENT" : f.sort()) {
			case "RECENT" -> "id DESC";
			case "PRICE_ASC" -> "price_cents ASC NULLS LAST, id DESC";
			case "PRICE_DESC" -> "price_cents DESC NULLS LAST, id DESC";
			default -> throw ApiException.badRequest("validation", "sort: RECENT, PRICE_ASC or PRICE_DESC");
		};
		Where w = where(f, viewer, null);
		if (w == null) {
			return new PageResponse<>(List.of(), p, s, 0, 0);
		}
		long total = jdbc.sql("SELECT count(*) FROM marketplace_listings" + w.sql()).params(w.params()).query(Long.class).single();
		List<MarketplaceService.Listing> rows = jdbc.sql("SELECT * FROM marketplace_listings" + w.sql()
				+ " ORDER BY " + order + " LIMIT :limit OFFSET :offset")
			.params(w.params())
			.param("limit", s)
			.param("offset", (long) p * s)
			.query(market::listing)
			.list();
		return new PageResponse<>(market.summaries(rows), p, s, total, (int) Math.ceil(total / (double) s));
	}

	/**
	 * Filtros orgánicos del mercado (ADR-069): cuántos anuncios hay de cada hobby, tipo de
	 * contenido, estado, modalidad y entrega con la búsqueda actual. Cada dimensión se cuenta sin
	 * su propio filtro, para poder cambiar de opción; las opciones sin anuncios no aparecen.
	 */
	@Transactional(readOnly = true)
	MarketFacetsView facets(BrowseFilter f, UUID viewer) {
		Map<UUID, String> hobbySlugs = new HashMap<>();
		market.marketHobbies().forEach((id, h) -> hobbySlugs.put(id, h.slug()));
		Map<UUID, String> typeCodes = new HashMap<>();
		for (var t : hobbies.contentTypes()) {
			typeCodes.put(t.id(), t.code());
		}
		Map<String, Long> byHobby = count(f, viewer, "hobby", "hobby_id", v -> hobbySlugs.get((UUID) v));
		Map<String, Long> byType = count(f, viewer, "contentType", "content_type_id", v -> typeCodes.get((UUID) v));
		Map<String, Long> byCondition = count(f, viewer, "condition", "condition", v -> (String) v);
		Map<String, Long> byListingType = new java.util.TreeMap<>();
		Map<String, Long> raw = count(f, viewer, "type", "type", v -> (String) v);
		// «Venta o intercambio» cuenta en las dos
		long both = raw.getOrDefault("SALE_OR_TRADE", 0L);
		long sale = raw.getOrDefault("SALE", 0L) + both;
		long trade = raw.getOrDefault("TRADE", 0L) + both;
		if (sale > 0) {
			byListingType.put("SALE", sale);
		}
		if (trade > 0) {
			byListingType.put("TRADE", trade);
		}
		Map<String, Long> byShipping = new java.util.TreeMap<>();
		Where w = where(f, viewer, "shipping");
		if (w != null) {
			for (String option : MarketplaceService.SHIPPING) {
				long n = jdbc.sql("SELECT count(*) FROM marketplace_listings" + w.sql()
						+ " AND shipping @> CAST(:facetShipping AS jsonb)")
					.params(w.params())
					.param("facetShipping", "[\"" + option + "\"]")
					.query(Long.class)
					.single();
				if (n > 0) {
					byShipping.put(option, n);
				}
			}
		}
		Map<String, String> hobbyNames = new java.util.TreeMap<>();
		market.marketHobbies().values()
			.stream()
			.filter(h -> byHobby.containsKey(h.slug()))
			.forEach(h -> hobbyNames.put(h.slug(), com.hobbycenter.shared.i18n.I18n.resolve(h.name())));
		Map<String, String> typeNames = new java.util.TreeMap<>();
		for (var t : hobbies.contentTypes()) {
			if (byType.containsKey(t.code()) && (f.hobby() == null || f.hobby().isBlank() || t.hobbySlug().equals(f.hobby()))) {
				typeNames.putIfAbsent(t.code(), com.hobbycenter.shared.i18n.I18n.resolve(t.name()));
			}
		}
		return new MarketFacetsView(byHobby, byType, byCondition, byListingType, byShipping, hobbyNames, typeNames,
				parts(f, viewer));
	}

	/** Anuncios por parte de cada hobby (ADR-270), con la búsqueda actual: es el submenú del filtro. */
	private List<MarketplaceDtos.MarketPartView> parts(BrowseFilter f, UUID viewer) {
		Where w = where(f, viewer, "hobby");
		if (w == null) {
			return List.of();
		}
		record Listed(UUID hobby, UUID type, UUID item, long count) {
		}
		Map<UUID, List<Listed>> byHobby = jdbc
			.sql("SELECT hobby_id AS hobby, content_type_id AS type, item_id AS item, count(*) AS count FROM marketplace_listings"
					+ w.sql() + " AND item_id IS NOT NULL GROUP BY 1, 2, 3")
			.params(w.params())
			.query(Listed.class)
			.list()
			.stream()
			.collect(java.util.stream.Collectors.groupingBy(Listed::hobby));
		List<MarketplaceDtos.MarketPartView> out = new java.util.ArrayList<>();
		market.marketHobbies().forEach((id, h) -> {
			List<Listed> listed = byHobby.getOrDefault(id, List.of());
			if (listed.isEmpty()) {
				return;
			}
			Set<UUID> ids = listed.stream().map(Listed::item).collect(java.util.stream.Collectors.toSet());
			var sections = items.sections(id);
			Map<UUID, String> sectionOf = sections.isEmpty() ? Map.of() : items.sectionOf(ids);
			for (var s : sections) {
				add(out, h.slug(), s.code(), s.label(), true,
						listed.stream()
							.filter(l -> s.code().equals(sectionOf.get(l.item())))
							.mapToLong(Listed::count)
							.sum());
			}
			if (sections.isEmpty()) {
				hobbies.contentTypes()
					.stream()
					.filter(t -> t.hobbySlug().equals(h.slug()))
					.forEach(t -> add(out, h.slug(), t.code(), t.name(), false,
							listed.stream().filter(l -> t.id().equals(l.type())).mapToLong(Listed::count).sum()));
			}
		});
		return out;
	}

	private static void add(List<MarketplaceDtos.MarketPartView> out, String hobby, String code,
			Map<String, String> name, boolean section, long count) {
		if (count > 0) {
			out.add(new MarketplaceDtos.MarketPartView(hobby, code, com.hobbycenter.shared.i18n.I18n.resolve(name),
					section, count));
		}
	}

	private Map<String, Long> count(BrowseFilter f, UUID viewer, String exclude, String column,
			java.util.function.Function<Object, String> label) {
		Map<String, Long> out = new java.util.TreeMap<>();
		Where w = where(f, viewer, exclude);
		if (w == null) {
			return out;
		}
		jdbc.sql("SELECT " + column + ", count(*) FROM marketplace_listings" + w.sql() + " AND " + column
				+ " IS NOT NULL GROUP BY " + column)
			.params(w.params())
			.query((rs, n) -> {
				String key = label.apply(rs.getObject(1));
				if (key != null) {
					out.merge(key, rs.getLong(2), Long::sum);
				}
				return null;
			})
			.list();
		return out;
	}

	private record Where(String sql, Map<String, Object> params) {
	}

	/**
	 * Condiciones de la búsqueda; {@code exclude} deja fuera un filtro (para las facetas).
	 * @return null si no puede haber resultados (sin hobbies con mercado o sin títulos que casen)
	 */
	private Where where(BrowseFilter f, UUID viewer, String exclude) {
		StringBuilder where = new StringBuilder(" WHERE status = 'ACTIVE' AND expires_at > :now");
		Map<String, Object> params = new HashMap<>();
		params.put("now", Timestamp.from(clock.instant()));
		Set<UUID> allowed = market.marketHobbies().keySet();
		if (allowed.isEmpty()) {
			return null;
		}
		String hobbySlug = f.hobby();
		if (!"hobby".equals(exclude) && hobbySlug != null && !hobbySlug.isBlank()) {
			HobbySummary h = hobbies.activeHobby(hobbySlug)
				.filter(x -> x.moduleEnabled(MarketplaceService.MODULE))
				.orElseThrow(() -> ApiException.notFound("Hobby"));
			where.append(" AND hobby_id = :hobby");
			params.put("hobby", h.id());
		}
		else {
			where.append(" AND hobby_id IN (:hobbies)");
			params.put("hobbies", allowed);
		}
		// Al contar los hobbies no cuentan ni la sección ni el tipo: son de uno solo
		if (!"hobby".equals(exclude) && f.section() != null && !f.section().isBlank()) {
			Set<UUID> listed = new java.util.HashSet<>(
					jdbc.sql("SELECT DISTINCT item_id FROM marketplace_listings WHERE status = 'ACTIVE' AND item_id IS NOT NULL")
						.query(UUID.class)
						.list());
			Set<UUID> inSection = items.inSection(listed, f.section());
			if (inSection.isEmpty()) {
				return null;
			}
			where.append(" AND item_id IN (:sectionItems)");
			params.put("sectionItems", inSection);
		}
		if (f.item() != null) {
			where.append(" AND item_id = :item");
			params.put("item", f.item());
		}
		if (!"contentType".equals(exclude) && !"hobby".equals(exclude) && f.contentType() != null && !f.contentType().isBlank()) {
			Set<UUID> typeIds = hobbies.contentTypes()
				.stream()
				.filter(t -> t.code().equals(f.contentType()))
				.map(t -> t.id())
				.collect(java.util.stream.Collectors.toSet());
			if (typeIds.isEmpty()) {
				return null;
			}
			where.append(" AND content_type_id IN (:types)");
			params.put("types", typeIds);
		}
		String type = f.type();
		if (!"type".equals(exclude) && type != null && !type.isBlank()) {
			if (!MarketplaceService.TYPES.contains(type)) {
				throw ApiException.badRequest("validation", "type: SALE, TRADE or SALE_OR_TRADE");
			}
			// Un anuncio «venta o intercambio» sale en ambos filtros
			where.append(" AND (type = :type OR type = 'SALE_OR_TRADE')");
			params.put("type", type);
		}
		if (f.seller() != null && !f.seller().isBlank()) {
			UUID sellerId = users.byUsername(f.seller()).map(PublicUser::id).orElse(new UUID(0, 0));
			where.append(" AND seller_id = :seller");
			params.put("seller", sellerId);
		}
		if (f.minPrice() != null && f.maxPrice() != null && f.minPrice() > f.maxPrice()) {
			throw ApiException.badRequest("validation", "minPrice: must not exceed maxPrice");
		}
		if (f.minPrice() != null) {
			where.append(" AND price_cents >= :minPrice");
			params.put("minPrice", f.minPrice());
		}
		if (f.maxPrice() != null) {
			where.append(" AND price_cents <= :maxPrice");
			params.put("maxPrice", f.maxPrice());
		}
		if (!"condition".equals(exclude) && f.condition() != null && !f.condition().isBlank()) {
			if (!MarketplaceService.CONDITIONS.contains(f.condition())) {
				throw ApiException.badRequest("validation", "condition: MINT, NEAR_MINT, GOOD, PLAYED or POOR");
			}
			where.append(" AND condition = :condition");
			params.put("condition", f.condition());
		}
		if (!"shipping".equals(exclude) && f.shipping() != null && !f.shipping().isBlank()) {
			if (!MarketplaceService.SHIPPING.contains(f.shipping())) {
				throw ApiException.badRequest("validation", "shipping: IN_PERSON or MarketplaceService.SHIPPING");
			}
			where.append(" AND shipping @> CAST(:shipping AS jsonb)");
			params.put("shipping", "[\"" + f.shipping() + "\"]");
		}
		if (f.location() != null && !f.location().isBlank()) {
			// Sin distinguir mayúsculas ni acentos; los comodines del usuario se escapan
			where.append(" AND hc_unaccent(lower(location)) LIKE '%' || hc_unaccent(lower(:location)) || '%' ESCAPE '\\'");
			params.put("location",
					f.location().strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"));
		}
		Set<UUID> blocked = viewer == null ? Set.of() : graph.blockedEitherWay(viewer);
		if (!blocked.isEmpty()) {
			where.append(" AND seller_id NOT IN (:blocked)");
			params.put("blocked", blocked);
		}
		if (f.q() != null && !f.q().isBlank()) {
			List<UUID> candidates = jdbc.sql("SELECT DISTINCT item_id FROM marketplace_listings" + where)
				.params(params)
				.query(UUID.class)
				.list();
			Set<UUID> matching = items.matchingTitle(candidates, f.q().strip());
			if (matching.isEmpty()) {
				return null;
			}
			where.append(" AND item_id IN (:matching)");
			params.put("matching", matching);
		}
		return new Where(where.toString(), params);
	}

}
