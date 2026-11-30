package com.hobbycenter.shops.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;

/**
 * Productos de una tienda (ADR-077): un item del catálogo (solo de tipos vendibles) con precio,
 * estado y existencias. Se ven en la página de la tienda y en la ficha del item.
 */
@Service
@Transactional
class ProductService {

	static final String MAX_PRODUCTS = "shop.max_products";

	private final JdbcClient jdbc;

	private final ShopService shops;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final com.hobbycenter.collection.WishlistAlerts wishlistAlerts;

	ProductService(JdbcClient jdbc, ShopService shops, ItemCatalog items, HobbyCatalog hobbies,
			com.hobbycenter.collection.WishlistAlerts wishlistAlerts) {
		this.wishlistAlerts = wishlistAlerts;
		this.jdbc = jdbc;
		this.shops = shops;
		this.items = items;
		this.hobbies = hobbies;
	}

	record Product(UUID id, UUID shopId, UUID itemId, int priceCents, String currency, String condition, int stock,
			String note, boolean visible, Instant updatedAt, UUID editionId) {
	}

	/** @param editionId edición que se vende (ADR-099), de las del item */
	record ProductData(UUID itemId, int priceCents, String currency, String condition, int stock, String note,
			boolean visible, UUID editionId) {
	}

	/** Oferta de una tienda para un item (ficha del item). */
	record Offer(UUID productId, UUID shopId, String slug, String name, UUID logoFileId, String city, boolean verified,
			boolean featured, int priceCents, String currency, String condition, int stock, String note) {
	}

	private static final String COLUMNS = "id, shop_id, item_id, price_cents, currency, condition, stock, note, visible, updated_at, edition_id";

	@Transactional(readOnly = true)
	List<Product> list(UUID shopId, UUID userId) {
		shops.requireRole(shopId, userId, false);
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_products WHERE shop_id = :s ORDER BY updated_at DESC")
			.param("s", shopId)
			.query(Product.class)
			.list();
	}

	/** Catálogo público: visibles y con existencias, de una tienda activa. */
	@Transactional(readOnly = true)
	List<Product> publicList(UUID shopId) {
		return jdbc.sql("SELECT p.id, p.shop_id, p.item_id, p.price_cents, p.currency, p.condition, p.stock, p.note,"
				+ " p.visible, p.updated_at, p.edition_id FROM shop_products p JOIN shops s ON s.id = p.shop_id"
				+ " WHERE p.shop_id = :s AND s.status = 'ACTIVE' AND p.visible AND p.stock > 0 ORDER BY p.updated_at DESC")
			.param("s", shopId)
			.query(Product.class)
			.list();
	}

	@Transactional(readOnly = true)
	long count(UUID shopId) {
		return jdbc.sql("SELECT count(*) FROM shop_products WHERE shop_id = :s").param("s", shopId).query(Long.class).single();
	}

	Product create(UUID shopId, UUID userId, ProductData data) {
		shops.requireRole(shopId, userId, true);
		validateItem(data.itemId());
		validateEdition(data.itemId(), data.editionId());
		Long limit = shops.shopLimit(shopId, MAX_PRODUCTS);
		if (limit != null && count(shopId) >= limit) {
			throw new ApiException(HttpStatus.CONFLICT, "shop-product-limit", "Product limit reached for this plan");
		}
		ItemCatalog.ItemSummary item = items.find(data.itemId()).orElseThrow();
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO shop_products (id, shop_id, item_id, hobby_id, item_title, price_cents, currency, condition, stock,
				                           note, visible, created_by, edition_id)
				VALUES (:id, :shop, :item, :hobby, :title, :price, :currency, :condition, :stock, :note, :visible, :user,
				        :edition)
				""").params(params(data)).param("id", id).param("shop", shopId).param("user", userId)
			.param("hobby", item.hobbyId()).param("title", item.title()).update();
		Product created = find(id);
		announce(null, created);
		return created;
	}

	Product update(UUID shopId, UUID productId, UUID userId, ProductData data) {
		shops.requireRole(shopId, userId, true);
		Product before = product(productId).orElse(null);
		validateEdition(before == null ? data.itemId() : before.itemId(), data.editionId());
		int n = jdbc.sql("""
				UPDATE shop_products SET price_cents = :price, currency = :currency, condition = :condition, stock = :stock,
				  note = :note, visible = :visible, edition_id = :edition, updated_at = now()
				WHERE id = :id AND shop_id = :shop
				""").params(params(data)).param("id", productId).param("shop", shopId).update();
		if (n == 0) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Product not found");
		}
		Product after = find(productId);
		announce(before, after);
		return after;
	}

	/**
	 * Avisa a quien tiene el item en su lista de deseos (ADR-095): cuando pasa a estar disponible
	 * (visible y con existencias) o, si ya lo estaba, cuando baja de precio. Solo tiendas activas.
	 */
	void announce(Product before, Product after) {
		if (!after.visible() || after.stock() <= 0) {
			return;
		}
		boolean wasAvailable = before != null && before.visible() && before.stock() > 0;
		boolean cheaper = wasAvailable && after.priceCents() < before.priceCents()
				&& after.currency().equals(before.currency());
		if (wasAvailable && !cheaper) {
			return;
		}
		record Shop(String name, String slug) {
		}
		jdbc.sql("SELECT name, slug FROM shops WHERE id = :id AND status = 'ACTIVE'")
			.param("id", after.shopId())
			.query(Shop.class)
			.optional()
			.ifPresent(shop -> wishlistAlerts.itemAvailable(after.itemId(),
					cheaper ? com.hobbycenter.collection.WishlistAlerts.Kind.SHOP_PRICE_DROP
							: com.hobbycenter.collection.WishlistAlerts.Kind.SHOP_PRODUCT,
					(long) after.priceCents(), after.currency(), shop.name(), "/s/" + shop.slug(), null));
	}

	@Transactional(readOnly = true)
	java.util.Optional<Product> product(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_products WHERE id = :id").param("id", id).query(Product.class).optional();
	}

	void delete(UUID shopId, UUID productId, UUID userId) {
		shops.requireRole(shopId, userId, true);
		jdbc.sql("DELETE FROM shop_products WHERE id = :id AND shop_id = :shop")
			.param("id", productId)
			.param("shop", shopId)
			.update();
	}

	/** Tiendas que venden el item: primero las destacadas (Tienda Pro), después las verificadas y por precio. */
	@Transactional(readOnly = true)
	List<Offer> offers(UUID itemId) {
		List<Offer> raw = jdbc.sql("""
				SELECT p.id AS product_id, s.id AS shop_id, s.slug, s.name, s.logo_file_id, s.city, s.verified,
				       false AS featured, p.price_cents, p.currency, p.condition, p.stock, p.note
				FROM shop_products p JOIN shops s ON s.id = p.shop_id
				WHERE p.item_id = :item AND p.visible AND p.stock > 0 AND s.status = 'ACTIVE'
				ORDER BY s.verified DESC, p.price_cents
				LIMIT 50
				""").param("item", itemId).query(Offer.class).list();
		Map<UUID, Boolean> featured = new HashMap<>();
		return raw.stream()
			.map((o) -> new Offer(o.productId(), o.shopId(), o.slug(), o.name(), o.logoFileId(), o.city(), o.verified(),
					featured.computeIfAbsent(o.shopId(), (id) -> shops.shopHas(id, "shop.featured")), o.priceCents(),
					o.currency(), o.condition(), o.stock(), o.note()))
			.sorted(java.util.Comparator.comparing((Offer o) -> !o.featured()))
			.toList();
	}

	/** Oferta de tienda en el mercado. */
	record MarketOffer(UUID productId, UUID shopId, String slug, String name, UUID logoFileId, String city,
			boolean verified, UUID itemId, int priceCents, String currency, String condition, int stock) {
	}

	/** Productos de tiendas para el mercado: de un hobby (opcional) y cuyo título contiene {@code q}. */
	@Transactional(readOnly = true)
	org.springframework.data.domain.Page<MarketOffer> market(UUID hobbyId, String q, int page, int size) {
		StringBuilder where = new StringBuilder(" WHERE p.visible AND p.stock > 0 AND s.status = 'ACTIVE'");
		Map<String, Object> params = new HashMap<>();
		if (hobbyId != null) {
			where.append(" AND p.hobby_id = :hobby");
			params.put("hobby", hobbyId);
		}
		if (q != null && !q.isBlank()) {
			where.append(" AND lower(p.item_title) LIKE :q");
			params.put("q", "%" + q.strip().toLowerCase(java.util.Locale.ROOT).replace("%", "").replace("_", "") + "%");
		}
		long total = jdbc.sql("SELECT count(*) FROM shop_products p JOIN shops s ON s.id = p.shop_id" + where)
			.params(params).query(Long.class).single();
		params.put("limit", size);
		params.put("offset", (long) page * size);
		List<MarketOffer> content = jdbc.sql("""
				SELECT p.id AS product_id, s.id AS shop_id, s.slug, s.name, s.logo_file_id, s.city, s.verified, p.item_id,
				       p.price_cents, p.currency, p.condition, p.stock
				FROM shop_products p JOIN shops s ON s.id = p.shop_id""" + where
				+ " ORDER BY s.verified DESC, p.updated_at DESC LIMIT :limit OFFSET :offset")
			.params(params).query(MarketOffer.class).list();
		return new org.springframework.data.domain.PageImpl<>(content,
				org.springframework.data.domain.PageRequest.of(page, size), total);
	}

	@Transactional(readOnly = true)
	Map<UUID, ItemCatalog.ItemSummary> itemsOf(Collection<UUID> ids) {
		return ids.isEmpty() ? Map.of() : items.find(Set.copyOf(ids));
	}

	@Transactional(readOnly = true)
	UUID hobbyId(String slug) {
		return hobbies.activeHobbies().stream().filter((h) -> h.slug().equals(slug)).map(HobbyCatalog.HobbySummary::id)
			.findFirst().orElse(null);
	}

	@Transactional(readOnly = true)
	String hobbySlug(UUID contentTypeId) {
		return hobbies.contentType(contentTypeId).map(HobbyCatalog.ContentTypeSummary::hobbySlug).orElse(null);
	}

	private Product find(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_products WHERE id = :id").param("id", id).query(Product.class).single();
	}

	private void validateEdition(UUID itemId, UUID editionId) {
		if (editionId == null) {
			return;
		}
		var e = items.editionsById(List.of(editionId)).get(editionId);
		if (e == null || !e.itemId().equals(itemId)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation", "editionId: not an edition of this item");
		}
	}

	/** Nombres de las ediciones de unos productos. */
	Map<UUID, String> editionLabels(java.util.Collection<UUID> ids) {
		Map<UUID, String> out = new HashMap<>();
		items.editionsById(ids.stream().filter(java.util.Objects::nonNull).toList())
			.values()
			.forEach(e -> out.put(e.id(), e.label()));
		return out;
	}

	/** Solo items publicados de tipos que se pueden vender (ADR-069). */
	private void validateItem(UUID itemId) {
		ItemCatalog.ItemSummary item = items.find(itemId)
			.filter(ItemCatalog.ItemSummary::published)
			.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "item-not-found", "Item not found"));
		if (!hobbies.contentType(item.contentTypeId()).map(HobbyCatalog.ContentTypeSummary::sellable).orElse(false)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "not-sellable", "Items of this type cannot be sold");
		}
	}

	private static Map<String, Object> params(ProductData d) {
		Map<String, Object> m = new HashMap<>();
		m.put("item", d.itemId());
		m.put("price", d.priceCents());
		m.put("currency", d.currency() == null || d.currency().isBlank() ? "EUR" : d.currency().toUpperCase());
		m.put("condition", d.condition());
		m.put("stock", d.stock());
		m.put("note", d.note() == null || d.note().isBlank() ? null : d.note().strip());
		m.put("visible", d.visible());
		m.put("edition", d.editionId());
		return m;
	}

}
