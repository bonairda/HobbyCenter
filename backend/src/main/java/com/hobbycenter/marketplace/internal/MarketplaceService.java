package com.hobbycenter.marketplace.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.Owned;
import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.marketplace.MarketplaceEvents.MessagePosted;
import com.hobbycenter.marketplace.MarketplaceEvents.OfferAccepted;
import com.hobbycenter.marketplace.MarketplaceEvents.OfferReceived;
import com.hobbycenter.marketplace.MarketplaceEvents.OfferRejected;
import com.hobbycenter.marketplace.MarketplaceEvents.TransactionUpdated;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.BrowseFilter;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.MarketFacetsView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.CounterRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.FeedbackRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.FeedbackView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingSummaryView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.MarketItemView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.MessageView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.OfferRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.OfferView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.TraderView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.DisputeView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.TransactionView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.UserFeedbackView;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mercado v1 (ADR-053): anuncios desde la colección, negociación por ofertas y
 * contraofertas, transacción que registra el acuerdo ({@code AGREED → SHIPPED → COMPLETED},
 * o {@code CANCELLED} / {@code DISPUTED}), mensajes entre las partes y valoraciones. La
 * plataforma no interviene en el pago (ADR-011).
 */
@Service
@Transactional
class MarketplaceService {

	static final String MODULE = "MARKETPLACE";

	static final Duration LISTING_TTL = Duration.ofDays(60);

	private static final int MAX_PHOTOS = 6;

	private static final Set<String> TYPES = Set.of("SALE", "TRADE", "SALE_OR_TRADE");

	private static final Set<String> CONDITIONS = Set.of("MINT", "NEAR_MINT", "GOOD", "PLAYED", "POOR");

	private static final Set<String> SHIPPING = Set.of("IN_PERSON", "SHIPPING");

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final CollectionInsights collection;

	private final CollectionTransfers transfers;

	private final EntitlementService entitlements;

	private final FileCatalog files;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final com.hobbycenter.shared.safety.ContentGuard guard;

	private final com.hobbycenter.collection.WishlistAlerts wishlistAlerts;

	MarketplaceService(JdbcClient jdbc, JsonMapper json, ItemCatalog items, HobbyCatalog hobbies,
			CollectionInsights collection, CollectionTransfers transfers, EntitlementService entitlements,
			FileCatalog files, UserDirectory users, SocialGraph graph, ApplicationEventPublisher events, Clock clock, com.hobbycenter.shared.safety.ContentGuard guard,
			com.hobbycenter.collection.WishlistAlerts wishlistAlerts) {
		this.wishlistAlerts = wishlistAlerts;
		this.guard = guard;
		this.transfers = transfers;
		this.jdbc = jdbc;
		this.json = json;
		this.items = items;
		this.hobbies = hobbies;
		this.collection = collection;
		this.entitlements = entitlements;
		this.files = files;
		this.users = users;
		this.graph = graph;
		this.events = events;
		this.clock = clock;
	}

	// --- Filas ---------------------------------------------------------------------------------

	record Listing(UUID id, UUID sellerId, UUID userItemId, UUID itemId, UUID hobbyId, String type, Long priceCents,
			String currency, String condition, String description, int quantity, List<String> shipping, String location,
			List<UUID> photos, String status, Instant expiresAt, Instant createdAt) {
	}

	private Listing listing(ResultSet rs, int n) throws SQLException {
		return new Listing(rs.getObject("id", UUID.class), rs.getObject("seller_id", UUID.class),
				rs.getObject("user_item_id", UUID.class), rs.getObject("item_id", UUID.class),
				rs.getObject("hobby_id", UUID.class), rs.getString("type"), (Long) rs.getObject("price_cents"),
				rs.getString("currency"), rs.getString("condition"), rs.getString("description"), rs.getInt("quantity"),
				readList(rs.getString("shipping"), new TypeReference<List<String>>() {
				}), rs.getString("location"), readList(rs.getString("photo_file_ids"), new TypeReference<List<UUID>>() {
				}), rs.getString("status"), instant(rs, "expires_at"), instant(rs, "created_at"));
	}

	record Offer(UUID id, UUID listingId, UUID buyerId, UUID authorId, Long amountCents, List<UUID> offeredItems,
			String message, String status, UUID parentOfferId, Instant createdAt) {
	}

	private Offer offer(ResultSet rs, int n) throws SQLException {
		return new Offer(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
				rs.getObject("buyer_id", UUID.class), rs.getObject("author_id", UUID.class),
				(Long) rs.getObject("amount_cents"), readList(rs.getString("offered_item_ids"),
						new TypeReference<List<UUID>>() {
						}),
				rs.getString("message"), rs.getString("status"), rs.getObject("parent_offer_id", UUID.class),
				instant(rs, "created_at"));
	}

	record Tx(UUID id, UUID listingId, UUID offerId, UUID sellerId, UUID buyerId, Long amountCents, String currency,
			List<UUID> offeredItems, String status, Instant createdAt, Instant shippedAt, Instant completedAt,
			Instant cancelledAt, Instant disputedAt, Instant sellerCollectionAt, Instant buyerCollectionAt) {
	}

	private Tx tx(ResultSet rs, int n) throws SQLException {
		return new Tx(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
				rs.getObject("offer_id", UUID.class), rs.getObject("seller_id", UUID.class),
				rs.getObject("buyer_id", UUID.class), (Long) rs.getObject("amount_cents"), rs.getString("currency"),
				readList(rs.getString("offered_item_ids"), new TypeReference<List<UUID>>() {
				}), rs.getString("status"), instant(rs, "created_at"), instant(rs, "shipped_at"),
				instant(rs, "completed_at"), instant(rs, "cancelled_at"), instant(rs, "disputed_at"),
				instant(rs, "seller_collection_at"), instant(rs, "buyer_collection_at"));
	}

	// --- Anuncios ------------------------------------------------------------------------------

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
		List<Listing> rows = jdbc.sql("SELECT * FROM marketplace_listings" + w.sql()
				+ " ORDER BY " + order + " LIMIT :limit OFFSET :offset")
			.params(w.params())
			.param("limit", s)
			.param("offset", (long) p * s)
			.query(this::listing)
			.list();
		return new PageResponse<>(summaries(rows), p, s, total, (int) Math.ceil(total / (double) s));
	}

	/**
	 * Filtros orgánicos del mercado (ADR-069): cuántos anuncios hay de cada hobby, tipo de
	 * contenido, estado, modalidad y entrega con la búsqueda actual. Cada dimensión se cuenta sin
	 * su propio filtro, para poder cambiar de opción; las opciones sin anuncios no aparecen.
	 */
	@Transactional(readOnly = true)
	MarketFacetsView facets(BrowseFilter f, UUID viewer) {
		Map<UUID, String> hobbySlugs = new HashMap<>();
		marketHobbies().forEach((id, h) -> hobbySlugs.put(id, h.slug()));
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
			for (String option : SHIPPING) {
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
		marketHobbies().values()
			.stream()
			.filter(h -> byHobby.containsKey(h.slug()))
			.forEach(h -> hobbyNames.put(h.slug(), com.hobbycenter.shared.i18n.I18n.resolve(h.name())));
		Map<String, String> typeNames = new java.util.TreeMap<>();
		for (var t : hobbies.contentTypes()) {
			if (byType.containsKey(t.code()) && (f.hobby() == null || f.hobby().isBlank() || t.hobbySlug().equals(f.hobby()))) {
				typeNames.putIfAbsent(t.code(), com.hobbycenter.shared.i18n.I18n.resolve(t.name()));
			}
		}
		return new MarketFacetsView(byHobby, byType, byCondition, byListingType, byShipping, hobbyNames, typeNames);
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
		Set<UUID> allowed = marketHobbies().keySet();
		if (allowed.isEmpty()) {
			return null;
		}
		String hobbySlug = f.hobby();
		if (!"hobby".equals(exclude) && hobbySlug != null && !hobbySlug.isBlank()) {
			HobbySummary h = hobbies.activeHobby(hobbySlug)
				.filter(x -> x.moduleEnabled(MODULE))
				.orElseThrow(() -> ApiException.notFound("Hobby"));
			where.append(" AND hobby_id = :hobby");
			params.put("hobby", h.id());
		}
		else {
			where.append(" AND hobby_id IN (:hobbies)");
			params.put("hobbies", allowed);
		}
		if (f.item() != null) {
			where.append(" AND item_id = :item");
			params.put("item", f.item());
		}
		if (!"contentType".equals(exclude) && f.contentType() != null && !f.contentType().isBlank()) {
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
			if (!TYPES.contains(type)) {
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
			if (!CONDITIONS.contains(f.condition())) {
				throw ApiException.badRequest("validation", "condition: MINT, NEAR_MINT, GOOD, PLAYED or POOR");
			}
			where.append(" AND condition = :condition");
			params.put("condition", f.condition());
		}
		if (!"shipping".equals(exclude) && f.shipping() != null && !f.shipping().isBlank()) {
			if (!SHIPPING.contains(f.shipping())) {
				throw ApiException.badRequest("validation", "shipping: IN_PERSON or SHIPPING");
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

	/** Anuncios propios en cualquier estado. */
	@Transactional(readOnly = true)
	List<ListingSummaryView> mine(UUID sellerId) {
		return summaries(jdbc.sql("SELECT * FROM marketplace_listings WHERE seller_id = :u ORDER BY id DESC LIMIT 200")
			.param("u", sellerId)
			.query(this::listing)
			.list());
	}

	@Transactional(readOnly = true)
	ListingView get(UUID id, UUID viewer) {
		Listing l = findListing(id);
		boolean mine = l.sellerId().equals(viewer);
		if (!mine && (!"ACTIVE".equals(l.status()) && !"RESERVED".equals(l.status())
				|| viewer != null && graph.blocked(l.sellerId(), viewer))) {
			// Un anuncio cerrado solo lo ven sus partes (vendedor y comprador con transacción)
			boolean party = viewer != null && jdbc.sql(
					"SELECT count(*) > 0 FROM marketplace_transactions WHERE listing_id = :l AND buyer_id = :v")
				.param("l", id)
				.param("v", viewer)
				.query(Boolean.class)
				.single();
			if (!party) {
				throw ApiException.notFound("Listing");
			}
		}
		int pending = mine ? jdbc.sql("""
				SELECT count(*) FROM marketplace_offers WHERE listing_id = :l AND status = 'PENDING' AND author_id <> :u
				""").param("l", id).param("u", viewer).query(Integer.class).single() : 0;
		boolean canOffer = viewer != null && !mine && "ACTIVE".equals(l.status()) && l.expiresAt().isAfter(clock.instant())
				&& !graph.blocked(l.sellerId(), viewer)
				// Con una negociación abierta se sigue en ella (contraoferta o retirar), no con otra oferta
				&& !jdbc.sql("""
						SELECT count(*) > 0 FROM marketplace_offers WHERE listing_id = :l AND buyer_id = :v AND status = 'PENDING'
						""").param("l", id).param("v", viewer).query(Boolean.class).single();
		Map<UUID, MarketItemView> item = itemViews(List.of(l.itemId()));
		return new ListingView(l.id(), item.getOrDefault(l.itemId(), missingItem(l.itemId())), l.type(), l.priceCents(),
				l.currency(), l.condition(), l.description(), l.quantity(), l.shipping(), l.location(),
				l.photos().stream().map(FileCatalog::url).toList(), l.photos(), effectiveStatus(l),
				traders(List.of(l.sellerId())).get(l.sellerId()), l.createdAt(), l.expiresAt(), mine, pending, canOffer);
	}

	ListingView create(UUID sellerId, ListingRequest r) {
		entitlements.require(sellerId, "marketplace.sell");
		long live = jdbc.sql("SELECT count(*) FROM marketplace_listings WHERE seller_id = :u AND status IN ('ACTIVE', 'RESERVED')")
			.param("u", sellerId)
			.query(Long.class)
			.single();
		entitlements.requireBelowLimit(sellerId, "marketplace.max_active_listings", live);
		if (r.itemId() == null) {
			throw ApiException.badRequest("validation", "itemId: required");
		}
		ItemSummary item = items.find(r.itemId())
			.filter(ItemSummary::published)
			.orElseThrow(() -> ApiException.notFound("Item"));
		if (!marketHobbies().containsKey(item.hobbyId())) {
			throw ApiException.unprocessable("module-disabled", "The marketplace is not enabled in this hobby");
		}
		// Solo los tipos que se pueden vender (p. ej. el anime se sigue, no se vende; ADR-069)
		if (!hobbies.contentType(item.contentTypeId()).map(t -> t.sellable()).orElse(false)) {
			throw ApiException.unprocessable("not-sellable", "Items of this type cannot be sold");
		}
		Owned owned = collection.owned(sellerId, List.of(item.id()))
			.get(item.id());
		if (owned == null) {
			throw ApiException.unprocessable("not-in-collection", "You can only sell items from your collection");
		}
		Valid v = validate(sellerId, r, owned, null);
		if (v.description() != null && !v.description().isBlank()) {
			guard.check(sellerId, com.hobbycenter.shared.safety.ContentGuard.Kind.LISTING, v.description());
		}
		UUID id = Ids.newId();
		try {
			jdbc.sql("""
					INSERT INTO marketplace_listings (id, seller_id, user_item_id, item_id, hobby_id, content_type_id, type,
					       price_cents, currency, condition, description, quantity, shipping, location, photo_file_ids,
					       expires_at, created_by, updated_by)
					VALUES (:id, :seller, :ui, :item, :hobby, :contentType, :type, :price, :currency, :condition,
					        :description, :quantity, CAST(:shipping AS jsonb), :location, CAST(:photos AS jsonb), :expires,
					        :seller, :seller)
					""")
				.param("id", id)
				.param("contentType", item.contentTypeId())
				.param("seller", sellerId)
				.param("ui", owned.userItemId())
				.param("item", item.id())
				.param("hobby", item.hobbyId())
				.param("type", v.type())
				.param("price", v.price())
				.param("currency", v.currency())
				.param("condition", v.condition())
				.param("description", v.description())
				.param("quantity", v.quantity())
				.param("shipping", write(v.shipping()))
				.param("location", v.location())
				.param("photos", write(v.photos()))
				.param("expires", Timestamp.from(clock.instant().plus(LISTING_TTL)))
				.update();
		}
		catch (org.springframework.dao.DuplicateKeyException ex) {
			throw ApiException.conflict("listing-exists", "You already have a live listing for this item");
		}
		if (v.description() != null && !v.description().isBlank()) {
			guard.published(sellerId, com.hobbycenter.shared.safety.ContentGuard.Kind.LISTING, id, v.description());
		}
		// Quien lo tiene en su lista de deseos se entera (ADR-095)
		wishlistAlerts.itemAvailable(item.id(), com.hobbycenter.collection.WishlistAlerts.Kind.MARKETPLACE_LISTING,
				v.price(), v.currency(), null, "/marketplace/" + id, sellerId);
		return get(id, sellerId);
	}

	ListingView update(UUID id, UUID sellerId, ListingRequest r) {
		Listing l = ownListing(id, sellerId);
		if (!"ACTIVE".equals(l.status())) {
			throw ApiException.unprocessable("listing-closed", "Only active listings can be edited");
		}
		Owned owned = collection.owned(sellerId, List.of(l.itemId())).get(l.itemId());
		if (owned == null) {
			throw ApiException.unprocessable("not-in-collection", "The item is no longer in your collection");
		}
		Valid v = validate(sellerId, r, owned, l);
		jdbc.sql("""
				UPDATE marketplace_listings SET type = :type, price_cents = :price, currency = :currency,
				       condition = :condition, description = :description, quantity = :quantity,
				       shipping = CAST(:shipping AS jsonb), location = :location, photo_file_ids = CAST(:photos AS jsonb),
				       updated_at = now(), updated_by = :seller, version = version + 1
				WHERE id = :id
				""")
			.param("id", id)
			.param("seller", sellerId)
			.param("type", v.type())
			.param("price", v.price())
			.param("currency", v.currency())
			.param("condition", v.condition())
			.param("description", v.description())
			.param("quantity", v.quantity())
			.param("shipping", write(v.shipping()))
			.param("location", v.location())
			.param("photos", write(v.photos()))
			.update();
		return get(id, sellerId);
	}

	/** Retira el anuncio (y expiran sus ofertas pendientes). */
	void cancel(UUID id, UUID sellerId) {
		Listing l = ownListing(id, sellerId);
		if ("RESERVED".equals(l.status())) {
			throw ApiException.unprocessable("listing-reserved", "Cancel the agreed transaction first");
		}
		if (!"ACTIVE".equals(l.status())) {
			throw ApiException.unprocessable("listing-closed", "The listing is already closed");
		}
		close(id, "CANCELLED");
	}

	private void close(UUID listingId, String status) {
		jdbc.sql("UPDATE marketplace_listings SET status = :s, updated_at = now(), version = version + 1 WHERE id = :id")
			.param("s", status)
			.param("id", listingId)
			.update();
		jdbc.sql("""
				UPDATE marketplace_offers SET status = 'EXPIRED', responded_at = now()
				WHERE listing_id = :id AND status = 'PENDING'
				""").param("id", listingId).update();
	}

	/** Caduca los anuncios activos vencidos (tarea diaria). */
	int expire() {
		List<UUID> ids = jdbc.sql("SELECT id FROM marketplace_listings WHERE status = 'ACTIVE' AND expires_at <= :now")
			.param("now", Timestamp.from(clock.instant()))
			.query(UUID.class)
			.list();
		ids.forEach(id -> close(id, "EXPIRED"));
		return ids.size();
	}

	private record Valid(String type, Long price, String currency, String condition, String description, int quantity,
			List<String> shipping, String location, List<UUID> photos) {
	}

	private Valid validate(UUID sellerId, ListingRequest r, Owned owned, Listing current) {
		String type = r.type() == null ? "SALE" : r.type();
		if (!TYPES.contains(type)) {
			throw ApiException.badRequest("validation", "type: SALE, TRADE or SALE_OR_TRADE");
		}
		Long price = "TRADE".equals(type) ? null : r.priceCents();
		if (!"TRADE".equals(type) && (price == null || price < 0 || price > 100_000_000L)) {
			throw ApiException.badRequest("validation", "priceCents: required for a sale (0-100000000)");
		}
		String currency = r.currency() == null || r.currency().isBlank() ? "EUR"
				: r.currency().strip().toUpperCase(java.util.Locale.ROOT);
		if (!currency.matches("[A-Z]{3}")) {
			throw ApiException.badRequest("validation", "currency: ISO 4217 code");
		}
		String condition = r.condition() == null || r.condition().isBlank() ? owned.condition() : r.condition();
		if (condition != null && !CONDITIONS.contains(condition)) {
			throw ApiException.badRequest("validation", "condition: MINT, NEAR_MINT, GOOD, PLAYED or POOR");
		}
		String description = blankToNull(r.description());
		if (description != null && description.length() > 2000) {
			throw ApiException.badRequest("validation", "description: maximum 2000 characters");
		}
		int quantity = r.quantity() == null ? 1 : r.quantity();
		if (quantity < 1 || quantity > owned.quantity()) {
			throw ApiException.badRequest("validation", "quantity: 1-" + owned.quantity() + " (what you own)");
		}
		List<String> shipping = r.shipping() == null || r.shipping().isEmpty() ? List.of("IN_PERSON", "SHIPPING")
				: List.copyOf(new LinkedHashSet<>(r.shipping()));
		if (!SHIPPING.containsAll(shipping)) {
			throw ApiException.badRequest("validation", "shipping: IN_PERSON and/or SHIPPING");
		}
		String location = blankToNull(r.location());
		if (location != null && location.length() > 100) {
			throw ApiException.badRequest("validation", "location: maximum 100 characters");
		}
		List<UUID> photos = r.photoFileIds() == null ? List.of() : List.copyOf(new LinkedHashSet<>(r.photoFileIds()));
		if (photos.size() > MAX_PHOTOS) {
			throw ApiException.badRequest("validation", "photoFileIds: at most " + MAX_PHOTOS);
		}
		Set<UUID> previous = current == null ? Set.of() : Set.copyOf(current.photos());
		for (UUID photo : photos) {
			if (previous.contains(photo)) {
				continue;
			}
			boolean ok = files.find(photo)
				.filter(f -> f.purpose() == FilePurpose.LISTING_PHOTO && f.publicFile() && f.ownerId().equals(sellerId))
				.isPresent();
			if (!ok) {
				throw ApiException.badRequest("invalid-file", "A photo is not a listing photo uploaded by you");
			}
		}
		return new Valid(type, price, currency, condition, description, quantity, shipping, location, photos);
	}

	// --- Ofertas -------------------------------------------------------------------------------

	/** Ofertas de un anuncio: el vendedor ve todas; un comprador, solo su negociación. */
	@Transactional(readOnly = true)
	List<OfferView> offers(UUID listingId, UUID viewer) {
		Listing l = findListing(listingId);
		boolean seller = l.sellerId().equals(viewer);
		List<Offer> rows = jdbc.sql("SELECT * FROM marketplace_offers WHERE listing_id = :l"
				+ (seller ? "" : " AND buyer_id = :v") + " ORDER BY id DESC")
			.param("l", listingId)
			.params(seller ? Map.of() : Map.of("v", viewer))
			.query(this::offer)
			.list();
		return offerViews(rows, viewer);
	}

	/** Ofertas en las que participa el usuario (como comprador o como vendedor). */
	@Transactional(readOnly = true)
	List<OfferView> myOffers(UUID userId) {
		List<Offer> rows = jdbc.sql("""
				SELECT o.* FROM marketplace_offers o JOIN marketplace_listings l ON l.id = o.listing_id
				WHERE o.buyer_id = :u OR l.seller_id = :u ORDER BY o.id DESC LIMIT 200
				""").param("u", userId).query(this::offer).list();
		return offerViews(rows, userId);
	}

	OfferView makeOffer(UUID listingId, UUID buyerId, OfferRequest r) {
		Listing l = findListing(listingId);
		if (l.sellerId().equals(buyerId)) {
			throw ApiException.unprocessable("own-listing", "You cannot make an offer on your own listing");
		}
		if (graph.blocked(l.sellerId(), buyerId)) {
			throw ApiException.forbidden("user-blocked", "You cannot trade with this user");
		}
		if (!"ACTIVE".equals(l.status()) || !l.expiresAt().isAfter(clock.instant())) {
			throw ApiException.unprocessable("listing-closed", "The listing is not active");
		}
		List<UUID> offered = r.offeredItemIds() == null ? List.of() : List.copyOf(new LinkedHashSet<>(r.offeredItemIds()));
		if ("SALE".equals(l.type()) && !offered.isEmpty()) {
			throw ApiException.badRequest("validation", "offeredItemIds: this listing is for sale only");
		}
		if ("TRADE".equals(l.type()) && offered.isEmpty()) {
			throw ApiException.badRequest("validation", "offeredItemIds: this listing is for trade only");
		}
		if (r.amountCents() == null && offered.isEmpty()) {
			throw ApiException.badRequest("validation", "amountCents or offeredItemIds: required");
		}
		if (r.amountCents() != null && (r.amountCents() < 0 || r.amountCents() > 100_000_000L)) {
			throw ApiException.badRequest("validation", "amountCents: 0-100000000");
		}
		if (offered.size() > 10) {
			throw ApiException.badRequest("validation", "offeredItemIds: at most 10");
		}
		if (!offered.isEmpty() && !collection.owned(buyerId, offered).keySet().containsAll(offered)) {
			throw ApiException.unprocessable("not-in-collection", "You can only offer items from your collection");
		}
		String message = message(r.message());
		UUID id = Ids.newId();
		try {
			insertOffer(id, listingId, buyerId, buyerId, r.amountCents(), offered, message, null);
		}
		catch (org.springframework.dao.DuplicateKeyException ex) {
			throw ApiException.conflict("offer-exists", "You already have an open offer on this listing");
		}
		events.publishEvent(new OfferReceived(l.sellerId(), buyerId, listingId, id, title(l.itemId())));
		return offerViews(List.of(findOffer(id)), buyerId).getFirst();
	}

	private void insertOffer(UUID id, UUID listingId, UUID buyerId, UUID authorId, Long amount, List<UUID> offered,
			String message, UUID parent) {
		jdbc.sql("""
				INSERT INTO marketplace_offers (id, listing_id, buyer_id, author_id, amount_cents, offered_item_ids,
				                                message, parent_offer_id)
				VALUES (:id, :l, :b, :a, :amount, CAST(:items AS jsonb), :msg, :parent)
				""")
			.param("id", id)
			.param("l", listingId)
			.param("b", buyerId)
			.param("a", authorId)
			.param("amount", amount)
			.param("items", write(offered))
			.param("msg", message)
			.param("parent", parent)
			.update();
	}

	/** Acepta una oferta: crea la transacción y reserva el anuncio. */
	OfferView accept(UUID offerId, UUID userId) {
		Offer o = respondable(offerId, userId);
		Listing l = findListing(o.listingId());
		if (!"ACTIVE".equals(l.status())) {
			throw ApiException.unprocessable("listing-closed", "The listing is not active");
		}
		setOfferStatus(o.id(), "ACCEPTED");
		UUID txId = Ids.newId();
		jdbc.sql("""
				INSERT INTO marketplace_transactions (id, listing_id, offer_id, seller_id, buyer_id, amount_cents, currency,
				                                      offered_item_ids)
				VALUES (:id, :l, :o, :s, :b, :amount, :currency, CAST(:items AS jsonb))
				""")
			.param("id", txId)
			.param("l", l.id())
			.param("o", o.id())
			.param("s", l.sellerId())
			.param("b", o.buyerId())
			.param("amount", o.amountCents())
			.param("currency", l.currency())
			.param("items", write(o.offeredItems()))
			.update();
		close(l.id(), "RESERVED");
		events.publishEvent(new OfferAccepted(o.authorId(), userId, txId, title(l.itemId())));
		return offerViews(List.of(findOffer(o.id())), userId).getFirst();
	}

	OfferView reject(UUID offerId, UUID userId) {
		Offer o = respondable(offerId, userId);
		setOfferStatus(o.id(), "REJECTED");
		Listing l = findListing(o.listingId());
		events.publishEvent(new OfferRejected(o.authorId(), userId, l.id(), title(l.itemId())));
		return offerViews(List.of(findOffer(o.id())), userId).getFirst();
	}

	/** Contraoferta: la oferta queda COUNTERED y nace otra de quien responde. */
	OfferView counter(UUID offerId, UUID userId, CounterRequest r) {
		Offer o = respondable(offerId, userId);
		Listing l = findListing(o.listingId());
		if (!"ACTIVE".equals(l.status())) {
			throw ApiException.unprocessable("listing-closed", "The listing is not active");
		}
		if (r.amountCents() == null || r.amountCents() < 0 || r.amountCents() > 100_000_000L) {
			throw ApiException.badRequest("validation", "amountCents: required (0-100000000)");
		}
		setOfferStatus(o.id(), "COUNTERED");
		UUID id = Ids.newId();
		insertOffer(id, l.id(), o.buyerId(), userId, r.amountCents(), o.offeredItems(), message(r.message()), o.id());
		events.publishEvent(new OfferReceived(o.authorId(), userId, l.id(), id, title(l.itemId())));
		return offerViews(List.of(findOffer(id)), userId).getFirst();
	}

	void withdraw(UUID offerId, UUID userId) {
		Offer o = findOffer(offerId);
		if (!o.authorId().equals(userId) || !"PENDING".equals(o.status())) {
			throw ApiException.unprocessable("offer-closed", "Only your own pending offers can be withdrawn");
		}
		setOfferStatus(o.id(), "WITHDRAWN");
	}

	/** Oferta pendiente que le toca responder a {@code userId} (la otra parte de quien la hizo). */
	private Offer respondable(UUID offerId, UUID userId) {
		Offer o = findOffer(offerId);
		Listing l = findListing(o.listingId());
		boolean party = userId.equals(l.sellerId()) || userId.equals(o.buyerId());
		if (!party) {
			throw ApiException.notFound("Offer");
		}
		if (!"PENDING".equals(o.status()) || o.authorId().equals(userId)) {
			throw ApiException.unprocessable("offer-closed", "This offer is not waiting for your answer");
		}
		return o;
	}

	private void setOfferStatus(UUID id, String status) {
		jdbc.sql("UPDATE marketplace_offers SET status = :s, responded_at = now() WHERE id = :id")
			.param("s", status)
			.param("id", id)
			.update();
	}

	// --- Transacciones -------------------------------------------------------------------------

	@Transactional(readOnly = true)
	List<TransactionView> myTransactions(UUID userId) {
		return txViews(jdbc.sql("""
				SELECT * FROM marketplace_transactions WHERE seller_id = :u OR buyer_id = :u ORDER BY id DESC LIMIT 200
				""").param("u", userId).query(this::tx).list(), userId);
	}

	@Transactional(readOnly = true)
	TransactionView transaction(UUID id, UUID userId) {
		return txViews(List.of(partyTx(id, userId)), userId).getFirst();
	}

	/** Cambio de estado por una de las partes: ship, complete, cancel o dispute. */
	TransactionView act(UUID id, UUID userId, String action) {
		Tx t = partyTx(id, userId);
		boolean seller = t.sellerId().equals(userId);
		String next;
		String column;
		switch (action) {
			case "ship" -> {
				require(seller && "AGREED".equals(t.status()), "Only the seller can mark an agreed transaction as shipped");
				next = "SHIPPED";
				column = "shipped_at";
			}
			case "complete" -> {
				// En disputa, el comprador la cierra confirmando que todo está bien
				require(!seller && ("AGREED".equals(t.status()) || "SHIPPED".equals(t.status())
						|| "DISPUTED".equals(t.status())), "Only the buyer can confirm the reception");
				next = "COMPLETED";
				column = "completed_at";
			}
			case "cancel" -> {
				// En disputa, el vendedor la cierra aceptando la devolución o el reembolso
				require("AGREED".equals(t.status()) || (seller && "DISPUTED".equals(t.status())),
						"Only agreed transactions can be cancelled");
				next = "CANCELLED";
				column = "cancelled_at";
			}
			case "dispute" -> {
				require("SHIPPED".equals(t.status()), "Only shipped transactions can be disputed");
				next = "DISPUTED";
				column = "disputed_at";
			}
			default -> throw ApiException.notFound("Action");
		}
		String resolution = "DISPUTED".equals(t.status()) ? ("COMPLETED".equals(next) ? "BUYER_CONFIRMED" : "SELLER_REFUNDED")
				: null;
		jdbc.sql("UPDATE marketplace_transactions SET status = :s, " + column
				+ " = now(), updated_at = now(), version = version + 1, resolution = coalesce(:resolution, resolution),"
				+ " resolved_at = CASE WHEN :resolution IS NULL THEN resolved_at ELSE now() END,"
				+ " resolved_by = CASE WHEN :resolution IS NULL THEN resolved_by ELSE CAST(:user AS uuid) END WHERE id = :id")
			.param("s", next)
			.param("resolution", resolution, java.sql.Types.VARCHAR)
			.param("user", userId)
			.param("id", id)
			.update();
		closeListing(t, next);
		UUID other = seller ? t.buyerId() : t.sellerId();
		Listing l = findListing(t.listingId());
		events.publishEvent(new TransactionUpdated(other, userId, id, title(l.itemId()), next));
		return transaction(id, userId);
	}

	/** Al completar, el anuncio queda vendido; al cancelar, vuelve a estar activo (si no ha caducado). */
	private void closeListing(Tx t, String next) {
		Listing l = findListing(t.listingId());
		if ("COMPLETED".equals(next)) {
			jdbc.sql("UPDATE marketplace_listings SET status = 'SOLD', updated_at = now() WHERE id = :id")
				.param("id", l.id())
				.update();
		}
		else if ("CANCELLED".equals(next)) {
			// El anuncio vuelve a estar activo si no ha caducado
			jdbc.sql("""
					UPDATE marketplace_listings SET status = CASE WHEN expires_at > now() THEN 'ACTIVE' ELSE 'EXPIRED' END,
					       updated_at = now()
					WHERE id = :id AND status = 'RESERVED'
					""").param("id", l.id()).update();
		}
	}

	// --- Disputas (moderación) -----------------------------------------------------------------

	/** Disputas abiertas (y las resueltas recientes si {@code all}), las más antiguas primero. */
	@Transactional(readOnly = true)
	List<DisputeView> disputes(boolean all) {
		List<Tx> rows = jdbc.sql("SELECT * FROM marketplace_transactions WHERE status = 'DISPUTED'"
				+ (all ? " OR (disputed_at IS NOT NULL AND resolved_at > now() - interval '30 days')" : "")
				+ " ORDER BY disputed_at, id LIMIT 200")
			.query(this::tx)
			.list();
		List<DisputeView> out = new ArrayList<>();
		for (Tx t : rows) {
			TransactionView v = txViews(List.of(t), t.buyerId()).getFirst();
			Resolution r = resolution(t.id());
			out.add(new DisputeView(t.id(), v.item(), v.seller(), v.buyer(), v.amountCents(), v.currency(), v.status(),
					t.disputedAt(), r.resolution(), r.note(), r.at()));
		}
		return out;
	}

	@Transactional(readOnly = true)
	List<MessageView> disputeMessages(UUID id) {
		Tx t = disputedOrResolved(id);
		return messages(id, t.buyerId()).stream()
			.map(m -> new MessageView(m.id(), m.author(), m.body(), m.createdAt(), false))
			.toList();
	}

	/**
	 * Resuelve una disputa desde moderación: {@code COMPLETED} (a favor del vendedor: la venta se
	 * da por hecha) o {@code CANCELLED} (a favor del comprador: se anula). Se avisa a las dos partes.
	 */
	DisputeView resolveDispute(UUID id, String outcome, String note, UUID moderatorId) {
		Tx t = disputedOrResolved(id);
		if (!"DISPUTED".equals(t.status())) {
			throw ApiException.conflict("dispute-closed", "The dispute is already closed");
		}
		if (!"COMPLETED".equals(outcome) && !"CANCELLED".equals(outcome)) {
			throw ApiException.badRequest("validation", "outcome: COMPLETED or CANCELLED");
		}
		String clean = note == null || note.isBlank() ? null : note.strip();
		if (clean != null && clean.length() > 1000) {
			throw ApiException.badRequest("validation", "note: max 1000 characters");
		}
		String column = "COMPLETED".equals(outcome) ? "completed_at" : "cancelled_at";
		jdbc.sql("UPDATE marketplace_transactions SET status = :s, " + column + " = now(), updated_at = now(),"
				+ " version = version + 1, resolution = :resolution, resolution_note = :note, resolved_at = now(),"
				+ " resolved_by = :moderator WHERE id = :id AND status = 'DISPUTED'")
			.param("s", outcome)
			.param("resolution", "COMPLETED".equals(outcome) ? "MODERATOR_SELLER" : "MODERATOR_BUYER")
			.param("note", clean, java.sql.Types.VARCHAR)
			.param("moderator", moderatorId)
			.param("id", id)
			.update();
		closeListing(t, outcome);
		String title = title(findListing(t.listingId()).itemId());
		events.publishEvent(new TransactionUpdated(t.sellerId(), moderatorId, id, title, outcome));
		events.publishEvent(new TransactionUpdated(t.buyerId(), moderatorId, id, title, outcome));
		return disputes(true).stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
	}

	private record Resolution(String resolution, String note, Instant at) {
	}

	private Resolution resolution(UUID id) {
		return jdbc.sql("SELECT resolution, resolution_note, resolved_at FROM marketplace_transactions WHERE id = :id")
			.param("id", id)
			.query((rs, n) -> new Resolution(rs.getString(1), rs.getString(2), instant(rs, "resolved_at")))
			.single();
	}

	private Tx disputedOrResolved(UUID id) {
		return jdbc.sql("SELECT * FROM marketplace_transactions WHERE id = :id AND disputed_at IS NOT NULL")
			.param("id", id)
			.query(this::tx)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Dispute"));
	}

	@Transactional(readOnly = true)
	List<MessageView> messages(UUID id, UUID userId) {
		partyTx(id, userId);
		record Row(UUID id, UUID author, String body, Instant createdAt) {
		}
		List<Row> rows = jdbc.sql("SELECT id, author_id, body, created_at FROM marketplace_messages WHERE transaction_id = :t ORDER BY id")
			.param("t", id)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
					rs.getTimestamp(4).toInstant()))
			.list();
		Map<UUID, TraderView> people = traders(rows.stream().map(Row::author).collect(Collectors.toSet()));
		return rows.stream()
			.map(r -> new MessageView(r.id(), people.getOrDefault(r.author(), ghost()), r.body(), r.createdAt(),
					r.author().equals(userId)))
			.toList();
	}

	MessageView postMessage(UUID id, UUID userId, String body) {
		Tx t = partyTx(id, userId);
		String text = body == null ? "" : body.strip();
		if (text.isEmpty() || text.length() > 2000) {
			throw ApiException.badRequest("validation", "body: 1-2000 characters");
		}
		guard.check(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.MESSAGE, text);
		UUID messageId = Ids.newId();
		jdbc.sql("INSERT INTO marketplace_messages (id, transaction_id, author_id, body) VALUES (:id, :t, :a, :b)")
			.param("id", messageId)
			.param("t", id)
			.param("a", userId)
			.param("b", text)
			.update();
		UUID other = t.sellerId().equals(userId) ? t.buyerId() : t.sellerId();
		events.publishEvent(new MessagePosted(other, userId, id, title(findListing(t.listingId()).itemId())));
		return messages(id, userId).getLast();
	}

	/**
	 * Traspaso a la colección de quien lo pide, una vez y con la transacción completada: el
	 * vendedor resta el item vendido y suma los recibidos en intercambio; el comprador al revés
	 * (con el precio por unidad y la fecha de hoy si el item es nuevo en su colección).
	 */
	TransactionView updateCollection(UUID id, UUID userId) {
		Tx t = partyTx(id, userId);
		if (!"COMPLETED".equals(t.status())) {
			throw ApiException.unprocessable("transaction-open", "Only completed transactions update the collection");
		}
		boolean seller = t.sellerId().equals(userId);
		String column = seller ? "seller_collection_at" : "buyer_collection_at";
		int marked = jdbc.sql("UPDATE marketplace_transactions SET " + column + " = now(), updated_at = now() WHERE id = :id AND "
				+ column + " IS NULL")
			.param("id", id)
			.update();
		if (marked == 0) {
			throw ApiException.conflict("collection-updated", "Your collection was already updated for this transaction");
		}
		Listing l = findListing(t.listingId());
		if (seller) {
			transfers.giveAway(userId, l.itemId(), l.quantity());
			t.offeredItems().forEach(i -> transfers.receive(userId, i, 1, null, null, today()));
		}
		else {
			Long unit = t.amountCents() == null ? null : Math.round(t.amountCents() / (double) l.quantity());
			transfers.receive(userId, l.itemId(), l.quantity(), unit, t.currency(), today());
			t.offeredItems().forEach(i -> transfers.giveAway(userId, i, 1));
		}
		return transaction(id, userId);
	}

	private java.time.LocalDate today() {
		return java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC);
	}

	private Map<UUID, Integer> listingQuantities(Collection<UUID> listingIds) {
		Map<UUID, Integer> out = new HashMap<>();
		jdbc.sql("SELECT id, quantity FROM marketplace_listings WHERE id IN (:ids)")
			.param("ids", listingIds)
			.query((rs, n) -> out.put(rs.getObject(1, UUID.class), rs.getInt(2)))
			.list();
		return out;
	}

	TransactionView feedback(UUID id, UUID userId, FeedbackRequest r) {
		Tx t = partyTx(id, userId);
		if (!"COMPLETED".equals(t.status())) {
			throw ApiException.unprocessable("transaction-open", "You can rate only completed transactions");
		}
		if (r.rating() == null || r.rating() < 1 || r.rating() > 5) {
			throw ApiException.badRequest("validation", "rating: 1-5");
		}
		String comment = blankToNull(r.comment());
		if (comment != null && comment.length() > 1000) {
			throw ApiException.badRequest("validation", "comment: maximum 1000 characters");
		}
		UUID to = t.sellerId().equals(userId) ? t.buyerId() : t.sellerId();
		try {
			jdbc.sql("""
					INSERT INTO marketplace_feedback (id, transaction_id, from_user_id, to_user_id, rating, comment)
					VALUES (:id, :t, :f, :to, :r, :c)
					""")
				.param("id", Ids.newId())
				.param("t", id)
				.param("f", userId)
				.param("to", to)
				.param("r", r.rating())
				.param("c", comment)
				.update();
		}
		catch (org.springframework.dao.DuplicateKeyException ex) {
			throw ApiException.conflict("feedback-exists", "You already rated this transaction");
		}
		return transaction(id, userId);
	}

	@Transactional(readOnly = true)
	UserFeedbackView userFeedback(String username, UUID viewer, int page, int size) {
		PublicUser u = users.byUsername(username)
			.filter(x -> x.id().equals(viewer) || viewer == null || !graph.blocked(x.id(), viewer))
			.orElseThrow(() -> ApiException.notFound("User"));
		int p = Math.max(page, 0);
		int s = Math.clamp(size, 1, 50);
		long total = jdbc.sql("SELECT count(*) FROM marketplace_feedback WHERE to_user_id = :u")
			.param("u", u.id())
			.query(Long.class)
			.single();
		record Row(UUID from, UUID tx, int rating, String comment, Instant at) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT from_user_id, transaction_id, rating, comment, created_at FROM marketplace_feedback
				WHERE to_user_id = :u ORDER BY created_at DESC LIMIT :limit OFFSET :offset
				""")
			.param("u", u.id())
			.param("limit", s)
			.param("offset", (long) p * s)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3),
					rs.getString(4), rs.getTimestamp(5).toInstant()))
			.list();
		Map<UUID, Tx> txs = new HashMap<>();
		if (!rows.isEmpty()) {
			jdbc.sql("SELECT * FROM marketplace_transactions WHERE id IN (:ids)")
				.param("ids", rows.stream().map(Row::tx).toList())
				.query(this::tx)
				.list()
				.forEach(t -> txs.put(t.id(), t));
		}
		Map<UUID, UUID> listingItems = listingItems(txs.values().stream().map(Tx::listingId).toList());
		Map<UUID, MarketItemView> itemViews = itemViews(listingItems.values());
		Set<UUID> people = new HashSet<>(rows.stream().map(Row::from).toList());
		people.add(u.id());
		Map<UUID, TraderView> traders = traders(people);
		List<FeedbackView> content = rows.stream().map(r -> {
			Tx t = txs.get(r.tx());
			String role = t != null && t.sellerId().equals(r.from()) ? "SELLER" : "BUYER";
			MarketItemView item = t == null ? null : itemViews.get(listingItems.get(t.listingId()));
			return new FeedbackView(traders.getOrDefault(r.from(), ghost()), r.rating(), r.comment(), role, r.at(), item);
		}).toList();
		long sales = jdbc.sql("SELECT count(*) FROM marketplace_transactions WHERE seller_id = :u AND status = 'COMPLETED'")
			.param("u", u.id())
			.query(Long.class)
			.single();
		long purchases = jdbc.sql("SELECT count(*) FROM marketplace_transactions WHERE buyer_id = :u AND status = 'COMPLETED'")
			.param("u", u.id())
			.query(Long.class)
			.single();
		return new UserFeedbackView(traders.get(u.id()), sales, purchases, content, p, (int) Math.ceil(total / (double) s));
	}

	// --- Moderación y RGPD ---------------------------------------------------------------------

	Optional<Listing> listingById(UUID id) {
		return jdbc.sql("SELECT * FROM marketplace_listings WHERE id = :id").param("id", id).query(this::listing).optional();
	}

	boolean removeListing(UUID id) {
		Optional<Listing> l = listingById(id).filter(x -> "ACTIVE".equals(x.status()));
		l.ifPresent(x -> close(x.id(), "CANCELLED"));
		return l.isPresent();
	}

	String title(UUID itemId) {
		return items.find(itemId).map(MarketplaceService::localizedTitle).orElse("—");
	}

	/** Al anonimizar: retira sus anuncios activos, cierra sus ofertas pendientes y borra el texto de sus mensajes. */
	void anonymize(UUID userId) {
		jdbc.sql("SELECT id FROM marketplace_listings WHERE seller_id = :u AND status = 'ACTIVE'")
			.param("u", userId)
			.query(UUID.class)
			.list()
			.forEach(id -> close(id, "CANCELLED"));
		jdbc.sql("UPDATE marketplace_offers SET status = 'WITHDRAWN', responded_at = now() WHERE buyer_id = :u AND status = 'PENDING'")
			.param("u", userId)
			.update();
		jdbc.sql("UPDATE marketplace_messages SET body = '[eliminado]' WHERE author_id = :u").param("u", userId).update();
		jdbc.sql("UPDATE marketplace_feedback SET comment = NULL WHERE from_user_id = :u").param("u", userId).update();
	}

	Map<String, Object> export(UUID userId) {
		Map<String, Object> data = new java.util.LinkedHashMap<>();
		data.put("listings", jdbc.sql("""
				SELECT id, item_id, type, price_cents, currency, condition, description, status, created_at
				FROM marketplace_listings WHERE seller_id = :u ORDER BY id
				""").param("u", userId).query().listOfRows());
		data.put("offers", jdbc.sql("""
				SELECT id, listing_id, amount_cents, message, status, created_at FROM marketplace_offers
				WHERE author_id = :u ORDER BY id
				""").param("u", userId).query().listOfRows());
		data.put("transactions", jdbc.sql("""
				SELECT id, listing_id, CASE WHEN seller_id = :u THEN 'SELLER' ELSE 'BUYER' END AS role, amount_cents,
				       currency, status, created_at, completed_at
				FROM marketplace_transactions WHERE seller_id = :u OR buyer_id = :u ORDER BY id
				""").param("u", userId).query().listOfRows());
		data.put("messages", jdbc.sql("""
				SELECT transaction_id, body, created_at FROM marketplace_messages WHERE author_id = :u ORDER BY id
				""").param("u", userId).query().listOfRows());
		data.put("feedbackGiven", jdbc.sql("""
				SELECT transaction_id, rating, comment, created_at FROM marketplace_feedback WHERE from_user_id = :u
				""").param("u", userId).query().listOfRows());
		return data;
	}

	// --- Vistas --------------------------------------------------------------------------------

	private List<ListingSummaryView> summaries(List<Listing> rows) {
		Map<UUID, MarketItemView> itemViews = itemViews(rows.stream().map(Listing::itemId).toList());
		Map<UUID, TraderView> people = traders(rows.stream().map(Listing::sellerId).collect(Collectors.toSet()));
		return rows.stream().map(l -> {
			MarketItemView item = itemViews.getOrDefault(l.itemId(), missingItem(l.itemId()));
			String photo = l.photos().isEmpty() ? item.coverUrl() : FileCatalog.thumbUrl(l.photos().getFirst());
			return new ListingSummaryView(l.id(), item, l.type(), l.priceCents(), l.currency(), l.condition(),
					l.location(), photo, effectiveStatus(l), people.getOrDefault(l.sellerId(), ghost()), l.createdAt());
		}).toList();
	}

	private List<OfferView> offerViews(List<Offer> rows, UUID viewer) {
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<UUID, Listing> listings = new HashMap<>();
		jdbc.sql("SELECT * FROM marketplace_listings WHERE id IN (:ids)")
			.param("ids", rows.stream().map(Offer::listingId).collect(Collectors.toSet()))
			.query(this::listing)
			.list()
			.forEach(l -> listings.put(l.id(), l));
		Set<UUID> itemIds = new HashSet<>();
		listings.values().forEach(l -> itemIds.add(l.itemId()));
		rows.forEach(o -> itemIds.addAll(o.offeredItems()));
		Map<UUID, MarketItemView> itemViews = itemViews(itemIds);
		Set<UUID> people = new HashSet<>();
		rows.forEach(o -> {
			people.add(o.buyerId());
			people.add(o.authorId());
		});
		Map<UUID, TraderView> traders = traders(people);
		Map<UUID, UUID> txByOffer = new HashMap<>();
		jdbc.sql("SELECT offer_id, id FROM marketplace_transactions WHERE offer_id IN (:ids)")
			.param("ids", rows.stream().map(Offer::id).toList())
			.query((rs, n) -> txByOffer.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list();
		List<OfferView> out = new ArrayList<>();
		for (Offer o : rows) {
			Listing l = listings.get(o.listingId());
			boolean party = viewer != null && (viewer.equals(o.buyerId()) || viewer.equals(l.sellerId()));
			boolean pending = "PENDING".equals(o.status());
			out.add(new OfferView(o.id(), o.listingId(), itemViews.getOrDefault(l.itemId(), missingItem(l.itemId())),
					traders.getOrDefault(o.buyerId(), ghost()), traders.getOrDefault(o.authorId(), ghost()), o.amountCents(),
					l.currency(), o.offeredItems().stream().map(i -> itemViews.getOrDefault(i, missingItem(i))).toList(),
					o.message(), o.status(), o.parentOfferId(), o.createdAt(), party && pending && !o.authorId().equals(viewer),
					pending && o.authorId().equals(viewer), txByOffer.get(o.id())));
		}
		return out;
	}

	private List<TransactionView> txViews(List<Tx> rows, UUID viewer) {
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<UUID, UUID> listingItems = listingItems(rows.stream().map(Tx::listingId).toList());
		Map<UUID, Integer> quantities = listingQuantities(rows.stream().map(Tx::listingId).toList());
		Set<UUID> itemIds = new HashSet<>(listingItems.values());
		rows.forEach(t -> itemIds.addAll(t.offeredItems()));
		Map<UUID, MarketItemView> itemViews = itemViews(itemIds);
		Set<UUID> people = new HashSet<>();
		rows.forEach(t -> {
			people.add(t.sellerId());
			people.add(t.buyerId());
		});
		Map<UUID, TraderView> traders = traders(people);
		record Fb(UUID tx, UUID from, int rating, String comment, Instant at) {
		}
		List<Fb> feedback = jdbc.sql("SELECT transaction_id, from_user_id, rating, comment, created_at FROM marketplace_feedback WHERE transaction_id IN (:ids)")
			.param("ids", rows.stream().map(Tx::id).toList())
			.query((rs, n) -> new Fb(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3),
					rs.getString(4), rs.getTimestamp(5).toInstant()))
			.list();
		List<TransactionView> out = new ArrayList<>();
		for (Tx t : rows) {
			boolean seller = t.sellerId().equals(viewer);
			MarketItemView item = itemViews.getOrDefault(listingItems.get(t.listingId()), missingItem(t.listingId()));
			FeedbackView mine = null;
			FeedbackView theirs = null;
			for (Fb f : feedback) {
				if (!f.tx().equals(t.id())) {
					continue;
				}
				FeedbackView v = new FeedbackView(traders.getOrDefault(f.from(), ghost()), f.rating(), f.comment(),
						f.from().equals(t.sellerId()) ? "SELLER" : "BUYER", f.at(), item);
				if (f.from().equals(viewer)) {
					mine = v;
				}
				else {
					theirs = v;
				}
			}
			String s = t.status();
			out.add(new TransactionView(t.id(), t.listingId(), item, traders.getOrDefault(t.sellerId(), ghost()),
					traders.getOrDefault(t.buyerId(), ghost()), t.amountCents(), t.currency(),
					t.offeredItems().stream().map(i -> itemViews.getOrDefault(i, missingItem(i))).toList(), s,
					seller ? "SELLER" : "BUYER", t.createdAt(), t.shippedAt(), t.completedAt(), t.cancelledAt(),
					t.disputedAt(), seller && "AGREED".equals(s),
					!seller && ("AGREED".equals(s) || "SHIPPED".equals(s) || "DISPUTED".equals(s)),
					"AGREED".equals(s) || (seller && "DISPUTED".equals(s)), "SHIPPED".equals(s), "COMPLETED".equals(s) && mine == null, mine, theirs,
					quantities.getOrDefault(t.listingId(), 1),
					"COMPLETED".equals(s) && (seller ? t.sellerCollectionAt() : t.buyerCollectionAt()) == null));
		}
		return out;
	}

	/** Usuarios con su reputación (media y número de valoraciones recibidas). */
	private Map<UUID, TraderView> traders(Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		Map<UUID, double[]> ratings = new HashMap<>();
		jdbc.sql("SELECT to_user_id, avg(rating), count(*) FROM marketplace_feedback WHERE to_user_id IN (:ids) GROUP BY to_user_id")
			.param("ids", ids)
			.query((rs, n) -> ratings.put(rs.getObject(1, UUID.class), new double[] { rs.getDouble(2), rs.getLong(3) }))
			.list();
		Map<UUID, TraderView> out = new HashMap<>();
		users.byIds(ids).forEach((id, u) -> {
			double[] r = ratings.get(id);
			out.put(id, new TraderView(u.username(), u.displayName(), FileCatalog.thumbUrl(u.avatarFileId()),
					r == null ? null : Math.round(r[0] * 10) / 10.0, r == null ? 0 : (long) r[1]));
		});
		return out;
	}

	private static TraderView ghost() {
		return new TraderView("—", null, null, null, 0);
	}

	private Map<UUID, MarketItemView> itemViews(Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		Map<UUID, String> slugs = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
		Map<UUID, MarketItemView> out = new HashMap<>();
		items.find(ids).forEach((id, i) -> out.put(id, new MarketItemView(id, localizedTitle(i),
				slugs.getOrDefault(i.hobbyId(), ""), FileCatalog.thumbUrl(i.coverFileId()))));
		return out;
	}

	private static MarketItemView missingItem(UUID id) {
		return new MarketItemView(id, "—", "", null);
	}

	private Map<UUID, UUID> listingItems(Collection<UUID> listingIds) {
		if (listingIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, UUID> out = new HashMap<>();
		jdbc.sql("SELECT id, item_id FROM marketplace_listings WHERE id IN (:ids)")
			.param("ids", listingIds)
			.query((rs, n) -> out.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list();
		return out;
	}

	/** Hobbies activos con el módulo MARKETPLACE. */
	private Map<UUID, HobbySummary> marketHobbies() {
		return hobbies.activeHobbies()
			.stream()
			.filter(h -> h.moduleEnabled(MODULE))
			.collect(Collectors.toMap(HobbySummary::id, h -> h));
	}

	private String effectiveStatus(Listing l) {
		return "ACTIVE".equals(l.status()) && !l.expiresAt().isAfter(clock.instant()) ? "EXPIRED" : l.status();
	}

	private static String localizedTitle(ItemSummary i) {
		String t = i.titleI18n() == null || i.titleI18n().isEmpty() ? null : I18n.resolve(i.titleI18n());
		return t == null || t.isBlank() ? i.title() : t;
	}

	// --- Búsquedas y utilidades ----------------------------------------------------------------

	private Listing findListing(UUID id) {
		return listingById(id).orElseThrow(() -> ApiException.notFound("Listing"));
	}

	private Listing ownListing(UUID id, UUID sellerId) {
		Listing l = findListing(id);
		if (!l.sellerId().equals(sellerId)) {
			throw ApiException.notFound("Listing");
		}
		return l;
	}

	private Offer findOffer(UUID id) {
		return jdbc.sql("SELECT * FROM marketplace_offers WHERE id = :id")
			.param("id", id)
			.query(this::offer)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Offer"));
	}

	private Tx partyTx(UUID id, UUID userId) {
		Tx t = jdbc.sql("SELECT * FROM marketplace_transactions WHERE id = :id")
			.param("id", id)
			.query(this::tx)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Transaction"));
		if (!t.sellerId().equals(userId) && !t.buyerId().equals(userId)) {
			throw ApiException.notFound("Transaction");
		}
		return t;
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw ApiException.unprocessable("invalid-transition", message);
		}
	}

	private static String message(String m) {
		String text = blankToNull(m);
		if (text != null && text.length() > 1000) {
			throw ApiException.badRequest("validation", "message: maximum 1000 characters");
		}
		return text;
	}

	private <T> List<T> readList(String s, TypeReference<List<T>> type) {
		return s == null || s.isBlank() ? List.of() : json.readValue(s, type);
	}

	private String write(Object o) {
		return json.writeValueAsString(o);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp t = rs.getTimestamp(column);
		return t == null ? null : t.toInstant();
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

}
