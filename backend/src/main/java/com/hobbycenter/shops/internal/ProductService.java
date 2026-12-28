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
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.web.ApiException;

/**
 * Productos de una tienda (ADR-077): un item del catálogo (solo de tipos vendibles) con precio,
 * estado y existencias. Se ven en la página de la tienda y en la ficha del item. Un producto propio
 * (pack, lote, caja…; ADR-140) no tiene item: lleva su nombre, hobby, sección, descripción y fotos.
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

	private final FileCatalog files;

	private final ContentGuard guard;

	ProductService(JdbcClient jdbc, ShopService shops, ItemCatalog items, HobbyCatalog hobbies,
			com.hobbycenter.collection.WishlistAlerts wishlistAlerts, FileCatalog files, ContentGuard guard) {
		this.wishlistAlerts = wishlistAlerts;
		this.files = files;
		this.guard = guard;
		this.jdbc = jdbc;
		this.shops = shops;
		this.items = items;
		this.hobbies = hobbies;
	}

	/**
	 * @param itemTitle nombre del item o, en un producto propio, el suyo
	 * @param photoFileIds fotos de un producto propio (JSON)
	 */
	record Product(UUID id, UUID shopId, UUID itemId, int priceCents, String currency, String condition, int stock,
			String note, boolean visible, Instant updatedAt, UUID editionId, String itemTitle, UUID hobbyId,
			String section, String description, String photoFileIds) {

		boolean custom() {
			return itemId == null;
		}

		List<UUID> photos() {
			return photoFileIds == null ? List.of()
					: UUID_PATTERN.matcher(photoFileIds).results().map((m) -> UUID.fromString(m.group())).toList();
		}

	}

	/**
	 * @param editionId edición que se vende (ADR-099), de las del item
	 * @param custom lo propio de un producto sin item (ADR-140); null con un item
	 */
	record ProductData(UUID itemId, int priceCents, String currency, String condition, int stock, String note,
			boolean visible, UUID editionId, Custom custom) {
	}

	/** Producto propio: nombre, hobby (slug), sección, descripción y hasta {@link #MAX_PHOTOS} fotos. */
	record Custom(String title, String hobby, String section, String description, List<UUID> photoFileIds) {
	}

	static final int MAX_PHOTOS = 6;

	private static final java.util.regex.Pattern UUID_PATTERN = java.util.regex.Pattern
		.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

	/** Oferta de una tienda para un item (ficha del item). */
	record Offer(UUID productId, UUID shopId, String slug, String name, UUID logoFileId, String city, boolean verified,
			boolean featured, int priceCents, String currency, String condition, int stock, String note) {
	}

	private static final String COLUMNS = "id, shop_id, item_id, price_cents, currency, condition, stock, note, visible,"
			+ " updated_at, edition_id, item_title, hobby_id, section, description, photo_file_ids::text AS photo_file_ids";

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
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_products p WHERE p.shop_id = :s"
				+ " AND EXISTS (SELECT 1 FROM shops s WHERE s.id = p.shop_id AND s.status = 'ACTIVE')"
				+ " AND p.visible AND p.stock > 0 ORDER BY p.updated_at DESC")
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
		Custom custom = null;
		UUID hobbyId;
		String title;
		String section = null;
		if (data.itemId() == null) {
			custom = validateCustom(userId, data.custom(), List.of());
			guard.check(userId, ContentGuard.Kind.PRODUCT, guarded(custom));
			hobbyId = hobbyId(custom.hobby());
			section = items.requireSection(hobbyId, custom.section());
			title = custom.title();
		}
		else {
			validateItem(data.itemId());
			validateEdition(data.itemId(), data.editionId());
			ItemCatalog.ItemSummary item = items.find(data.itemId()).orElseThrow();
			hobbyId = item.hobbyId();
			title = item.title();
		}
		Long limit = shops.shopLimit(shopId, MAX_PRODUCTS);
		if (limit != null && count(shopId) >= limit) {
			throw new ApiException(HttpStatus.CONFLICT, "shop-product-limit", "Product limit reached for this plan");
		}
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO shop_products (id, shop_id, item_id, hobby_id, item_title, price_cents, currency, condition, stock,
				                           note, visible, created_by, edition_id, section, description, photo_file_ids)
				VALUES (:id, :shop, :item, :hobby, :title, :price, :currency, :condition, :stock, :note, :visible, :user,
				        :edition, :section, :description, CAST(:photos AS jsonb))
				""").params(params(data, custom)).param("id", id).param("shop", shopId).param("user", userId)
			.param("hobby", hobbyId).param("title", title).param("section", section).update();
		Product created = find(id);
		if (custom != null) {
			guard.published(userId, ContentGuard.Kind.PRODUCT, id, guarded(custom));
		}
		announce(null, created);
		return created;
	}

	Product update(UUID shopId, UUID productId, UUID userId, ProductData data) {
		shops.requireRole(shopId, userId, true);
		Product before = product(productId).filter((p) -> p.shopId().equals(shopId))
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Product not found"));
		if (before.custom() && data.itemId() != null) {
			return link(before, data);
		}
		if (before.custom()) {
			Custom custom = validateCustom(userId, data.custom(), before.photos());
			// El texto pasa por ContentGuard (ADR-084) solo si cambia: no al tocar el precio o las existencias
			boolean newText = !guarded(custom).equals(guarded(new Custom(before.itemTitle(), null, null,
					before.description(), List.of())));
			if (newText) {
				guard.check(userId, ContentGuard.Kind.PRODUCT, guarded(custom));
			}
			UUID hobbyId = hobbyId(custom.hobby());
			String section = items.requireSection(hobbyId, custom.section());
			jdbc.sql("""
					UPDATE shop_products SET price_cents = :price, currency = :currency, condition = :condition,
					  stock = :stock, note = :note, visible = :visible, item_title = :title, hobby_id = :hobby,
					  section = :section, description = :description, photo_file_ids = CAST(:photos AS jsonb),
					  updated_at = now()
					WHERE id = :id AND shop_id = :shop
					""").params(params(data, custom)).param("title", custom.title()).param("hobby", hobbyId)
				.param("section", section).param("id", productId).param("shop", shopId).update();
			if (newText) {
				guard.published(userId, ContentGuard.Kind.PRODUCT, productId, guarded(custom));
			}
			return find(productId);
		}
		validateEdition(before.itemId(), data.editionId());
		jdbc.sql("""
				UPDATE shop_products SET price_cents = :price, currency = :currency, condition = :condition, stock = :stock,
				  note = :note, visible = :visible, edition_id = :edition, updated_at = now()
				WHERE id = :id AND shop_id = :shop
				""").params(params(data, null)).param("id", productId).param("shop", shopId).update();
		Product after = find(productId);
		announce(before, after);
		return after;
	}

	/**
	 * Un producto propio que ya está en el catálogo pasa a ser ese item, con sus reservas y pedidos (ADR-355).
	 * Su descripción queda de nota si no tenía otra.
	 */
	private Product link(Product before, ProductData data) {
		validateItem(data.itemId());
		validateEdition(data.itemId(), data.editionId());
		ItemCatalog.ItemSummary item = items.find(data.itemId()).orElseThrow();
		int linked = jdbc.sql("""
				UPDATE shop_products SET item_id = :item, hobby_id = :hobby, item_title = :title, section = NULL,
				  edition_id = :edition, price_cents = :price, currency = :currency, condition = :condition, stock = :stock,
				  note = coalesce(:note, left(description, 300)), visible = :visible, updated_at = now()
				WHERE id = :id AND item_id IS NULL
				""").params(params(data, null)).param("hobby", item.hobbyId()).param("title", item.title())
			.param("id", before.id()).update();
		if (linked > 0) {
			jdbc.sql("UPDATE shop_reservations SET item_id = :item WHERE product_id = :id AND item_id IS NULL")
				.param("item", item.id())
				.param("id", before.id())
				.update();
			announce(null, find(before.id()));
		}
		return find(before.id());
	}

	/**
	 * Avisa a quien tiene el item en su lista de deseos (ADR-095): cuando pasa a estar disponible
	 * (visible y con existencias) o, si ya lo estaba, cuando baja de precio. Solo tiendas activas.
	 */
	void announce(Product before, Product after) {
		if (after.custom() || !after.visible() || after.stock() <= 0) {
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
			boolean verified, UUID itemId, int priceCents, String currency, String condition, int stock, String itemTitle,
			UUID hobbyId, String photoFileIds) {

		/** Primera foto de un producto propio. */
		UUID photo() {
			return new Product(productId, shopId, itemId, priceCents, currency, condition, stock, null, true, null, null,
					itemTitle, hobbyId, null, null, photoFileIds).photos().stream().findFirst().orElse(null);
		}

	}

	/**
	 * Productos de tiendas para el mercado: de un hobby (opcional), de una de sus secciones (ADR-124,
	 * opcional) y cuyo título contiene {@code q}.
	 */
	@Transactional(readOnly = true)
	org.springframework.data.domain.Page<MarketOffer> market(UUID hobbyId, String section, String q, int page,
			int size) {
		StringBuilder where = new StringBuilder(" WHERE p.visible AND p.stock > 0 AND s.status = 'ACTIVE'");
		Map<String, Object> params = new HashMap<>();
		if (hobbyId != null) {
			where.append(" AND p.hobby_id = :hobby");
			params.put("hobby", hobbyId);
		}
		if (hobbyId != null && section != null && !section.isBlank()) {
			List<UUID> sold = jdbc.sql("""
					SELECT DISTINCT p.item_id FROM shop_products p
					WHERE p.hobby_id = :hobby AND p.item_id IS NOT NULL AND p.visible AND p.stock > 0
					""").param("hobby", hobbyId).query(UUID.class).list();
			Set<UUID> inSection = sold.isEmpty() ? Set.of() : items.inSection(sold, section);
			where.append(inSection.isEmpty() ? " AND p.section = :section"
					: " AND (p.item_id IN (:sectionItems) OR p.section = :section)");
			params.put("section", section);
			if (!inSection.isEmpty()) {
				params.put("sectionItems", inSection);
			}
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
				       p.price_cents, p.currency, p.condition, p.stock, p.item_title, p.hobby_id,
				       p.photo_file_ids::text AS photo_file_ids
				FROM shop_products p JOIN shops s ON s.id = p.shop_id""" + where
				+ " ORDER BY s.verified DESC, p.updated_at DESC LIMIT :limit OFFSET :offset")
			.params(params).query(MarketOffer.class).list();
		return new org.springframework.data.domain.PageImpl<>(content,
				org.springframework.data.domain.PageRequest.of(page, size), total);
	}

	@Transactional(readOnly = true)
	Map<UUID, ItemCatalog.ItemSummary> itemsOf(Collection<UUID> ids) {
		Set<UUID> known = ids.stream().filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
		return known.isEmpty() ? Map.of() : items.find(known);
	}

	/** Slug de un hobby por su id (el de un producto propio). */
	@Transactional(readOnly = true)
	String hobbySlugById(UUID hobbyId) {
		return hobbyId == null ? null
				: hobbies.activeHobbies().stream().filter((h) -> h.id().equals(hobbyId))
					.map(HobbyCatalog.HobbySummary::slug).findFirst().orElse(null);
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

	/**
	 * Un producto propio necesita nombre y un hobby activo; sus fotos, imágenes públicas subidas por
	 * quien edita como fotos de anuncio (las que ya tenía el producto valen aunque sean de otra persona
	 * del equipo).
	 */
	private Custom validateCustom(UUID userId, Custom custom, List<UUID> current) {
		if (custom == null || custom.title() == null || custom.title().isBlank()) {
			throw ApiException.badRequest("validation", "title: required without itemId");
		}
		if (custom.hobby() == null || hobbyId(custom.hobby()) == null) {
			throw ApiException.badRequest("validation", "hobby: required without itemId, an active hobby");
		}
		List<UUID> photos = custom.photoFileIds() == null ? List.of()
				: custom.photoFileIds().stream().filter(java.util.Objects::nonNull).distinct().toList();
		if (photos.size() > MAX_PHOTOS) {
			throw ApiException.badRequest("validation", "photoFileIds: at most " + MAX_PHOTOS);
		}
		for (UUID photo : photos) {
			if (current.contains(photo)) {
				continue;
			}
			boolean ok = files.find(photo)
				.filter((f) -> f.purpose() == FileCatalog.FilePurpose.LISTING_PHOTO && f.publicFile()
						&& userId.equals(f.ownerId()) && f.contentType().startsWith("image/"))
				.isPresent();
			if (!ok) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid-photo", "Photo must be your public image");
			}
		}
		String description = custom.description() == null || custom.description().isBlank() ? null
				: custom.description().strip();
		return new Custom(custom.title().strip(), custom.hobby(), custom.section(), description, photos);
	}

	private static String guarded(Custom c) {
		return c.description() == null ? c.title() : c.title() + "\n" + c.description();
	}

	private static Map<String, Object> params(ProductData d, Custom custom) {
		Map<String, Object> m = new HashMap<>();
		m.put("description", custom == null ? null : custom.description());
		m.put("photos", custom == null ? "[]"
				: custom.photoFileIds().stream().map((id) -> "\"" + id + "\"")
					.collect(java.util.stream.Collectors.joining(",", "[", "]")));
		m.put("item", d.itemId());
		m.put("price", d.priceCents());
		m.put("currency", d.currency() == null || d.currency().isBlank() ? "EUR" : d.currency().toUpperCase());
		m.put("condition", d.condition());
		m.put("stock", d.stock());
		m.put("note", d.note() == null || d.note().isBlank() ? null : d.note().strip());
		m.put("visible", d.visible());
		m.put("edition", custom == null ? d.editionId() : null);
		return m;
	}

}
