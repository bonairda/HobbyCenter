package com.hobbycenter.shops.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Productos de las tiendas, su plan y sus ofertas en la ficha de cada item (ADR-077). */
@RestController
@RequestMapping("/api/v1")
class ProductsController {

	private final ProductService products;

	private final ShopService shops;

	ProductsController(ProductService products, ShopService shops) {
		this.products = products;
		this.shops = shops;
	}

	/**
	 * Un item del catálogo ({@code itemId}) o, sin él, un producto propio (ADR-140): {@code title},
	 * {@code hobby} (slug), {@code section} si el hobby se divide, {@code description} y fotos subidas
	 * como {@code LISTING_PHOTO}. Al editar, el item no cambia; un producto propio con {@code itemId} pasa a ser
	 * ese item (ADR-355).
	 */
	record ProductRequest(UUID itemId, @Min(0) @Max(10_000_000) int priceCents,
			@Pattern(regexp = "^[A-Za-z]{3}$") String currency,
			@Pattern(regexp = "^(SEALED|MINT|NEAR_MINT|GOOD|PLAYED|POOR)$") String condition, @Min(0) @Max(100_000) int stock,
			@Size(max = 300) String note, Boolean visible, UUID editionId, @Size(max = 120) String title,
			@Size(max = 2000) String description, @Size(max = 60) String hobby, @Size(max = 60) String section,
			@Size(max = ProductService.MAX_PHOTOS) List<@NotNull UUID> photoFileIds) {

		ProductService.ProductData data() {
			ProductService.Custom custom = itemId != null ? null
					: new ProductService.Custom(title, hobby, section, description, photoFileIds);
			return new ProductService.ProductData(itemId, priceCents, currency, condition, stock, note,
					visible == null || visible, editionId, custom);
		}

	}

	/** @param id null en un producto propio (ADR-140): su nombre, hobby y primera foto van aquí */
	record ShopItemView(UUID id, @Schema(requiredMode = REQUIRED) String title, String hobby, String coverUrl) {
	}

	/**
	 * @param custom producto propio, sin item (ADR-140)
	 * @param photoUrls sus fotos, en grande
	 */
	record ProductView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) ShopItemView item,
			@Schema(requiredMode = REQUIRED) int priceCents, @Schema(requiredMode = REQUIRED) String currency,
			String condition, @Schema(requiredMode = REQUIRED) int stock, String note,
			@Schema(requiredMode = REQUIRED) boolean visible, @Schema(requiredMode = REQUIRED) Instant updatedAt,
			UUID editionId, String editionLabel, @Schema(requiredMode = REQUIRED) boolean custom, String description,
			String section, @Schema(requiredMode = REQUIRED) List<UUID> photoFileIds,
			@Schema(requiredMode = REQUIRED) List<String> photoUrls) {
	}

	/**
	 * @param productLimit máximo de productos (null = sin límite)
	 * @param pro algún propietario tiene «Tienda Pro»
	 */
	record ShopPlanView(@Schema(requiredMode = REQUIRED) boolean pro, @Schema(requiredMode = REQUIRED) long products,
			Long productLimit, @Schema(requiredMode = REQUIRED) List<String> features) {
	}

	record ShopOfferView(@Schema(requiredMode = REQUIRED) UUID productId, @Schema(requiredMode = REQUIRED) UUID shopId,
			@Schema(requiredMode = REQUIRED) String shopSlug,
			@Schema(requiredMode = REQUIRED) String shopName, String logoUrl, String city,
			@Schema(requiredMode = REQUIRED) boolean verified, @Schema(requiredMode = REQUIRED) boolean featured,
			@Schema(requiredMode = REQUIRED) int priceCents, @Schema(requiredMode = REQUIRED) String currency,
			String condition, @Schema(requiredMode = REQUIRED) int stock, String note) {
	}

	private static final List<String> PRO_FEATURES = List.of("shop.inventory.import", "shop.events", "shop.featured",
			"shop.stats");

	@GetMapping("/shops/{id}/plan")
	ShopPlanView getShopPlan(@PathVariable UUID id) {
		shops.requireRole(id, CurrentUser.id(), false);
		List<String> features = PRO_FEATURES.stream().filter((f) -> shops.shopHas(id, f)).toList();
		return new ShopPlanView(shops.shopHas(id, "shop.featured"), products.count(id),
				shops.shopLimit(id, ProductService.MAX_PRODUCTS), features);
	}

	@GetMapping("/shops/{id}/products")
	List<ProductView> listShopProducts(@PathVariable UUID id) {
		return views(products.list(id, CurrentUser.id()));
	}

	/** Productos a la venta en la página pública de la tienda. */
	@GetMapping("/shops/{slug}/catalog")
	List<ProductView> listShopCatalog(@PathVariable String slug) {
		ShopService.Shop shop = shops.bySlug(slug)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found"));
		return views(products.publicList(shop.id()));
	}

	@PostMapping("/shops/{id}/products")
	@ResponseStatus(HttpStatus.CREATED)
	ProductView createShopProduct(@PathVariable UUID id, @Valid @RequestBody ProductRequest request) {
		return views(List.of(products.create(id, CurrentUser.id(), request.data()))).get(0);
	}

	@PutMapping("/shops/{id}/products/{productId}")
	ProductView updateShopProduct(@PathVariable UUID id, @PathVariable UUID productId,
			@Valid @RequestBody ProductRequest request) {
		return views(List.of(products.update(id, productId, CurrentUser.id(), request.data()))).get(0);
	}

	@DeleteMapping("/shops/{id}/products/{productId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteShopProduct(@PathVariable UUID id, @PathVariable UUID productId) {
		products.delete(id, productId, CurrentUser.id());
	}

	/** Oferta de tienda en el mercado (ADR-078). */
	record MarketShopOfferView(@Schema(requiredMode = REQUIRED) UUID productId, @Schema(requiredMode = REQUIRED) UUID shopId,
			@Schema(requiredMode = REQUIRED) String shopSlug, @Schema(requiredMode = REQUIRED) String shopName,
			String logoUrl, String city, @Schema(requiredMode = REQUIRED) boolean verified,
			@Schema(requiredMode = REQUIRED) ShopItemView item, @Schema(requiredMode = REQUIRED) int priceCents,
			@Schema(requiredMode = REQUIRED) String currency, String condition, @Schema(requiredMode = REQUIRED) int stock) {
	}

	/**
	 * Productos de tiendas en el mercado, filtrables por hobby, sección (ADR-124) y texto.
	 *
	 * @param section sección del hobby (p. ej. un juego de cartas)
	 */
	@GetMapping("/shop-offers")
	com.hobbycenter.shared.web.PageResponse<MarketShopOfferView> listShopOffers(
			@org.springframework.web.bind.annotation.RequestParam(required = false) String hobby,
			@org.springframework.web.bind.annotation.RequestParam(required = false) String section,
			@org.springframework.web.bind.annotation.RequestParam(required = false) String q,
			@org.springframework.web.bind.annotation.RequestParam(defaultValue = "0") int page,
			@org.springframework.web.bind.annotation.RequestParam(defaultValue = "24") int size) {
		UUID hobbyId = hobby == null || hobby.isBlank() ? null : products.hobbyId(hobby);
		if (hobby != null && !hobby.isBlank() && hobbyId == null) {
			return new com.hobbycenter.shared.web.PageResponse<>(List.of(), 0, size, 0, 0);
		}
		var result = products.market(hobbyId, section, q, Math.max(0, page), Math.clamp(size, 1, 60));
		Map<UUID, ItemCatalog.ItemSummary> items = products
			.itemsOf(result.getContent().stream().map(ProductService.MarketOffer::itemId).toList());
		return com.hobbycenter.shared.web.PageResponse.of(result, (o) -> {
			ShopItemView item = o.itemId() == null
					? new ShopItemView(null, o.itemTitle(), products.hobbySlugById(o.hobbyId()),
							FileCatalog.thumbUrl(o.photo()))
					: itemView(o.itemId(), items.get(o.itemId()));
			return new MarketShopOfferView(o.productId(), o.shopId(), o.slug(), o.name(),
					FileCatalog.thumbUrl(o.logoFileId()), o.city(), o.verified(), item, o.priceCents(), o.currency(),
					o.condition(), o.stock());
		});
	}

	/** Tiendas que venden un item (ficha del item). */
	@GetMapping("/items/{id}/shop-offers")
	List<ShopOfferView> listItemShopOffers(@PathVariable UUID id) {
		return products.offers(id)
			.stream()
			.map((o) -> new ShopOfferView(o.productId(), o.shopId(), o.slug(), o.name(), FileCatalog.thumbUrl(o.logoFileId()),
					o.city(), o.verified(), o.featured(), o.priceCents(), o.currency(), o.condition(), o.stock(),
					o.note()))
			.toList();
	}

	private List<ProductView> views(List<ProductService.Product> list) {
		Map<UUID, ItemCatalog.ItemSummary> items = products
			.itemsOf(list.stream().map(ProductService.Product::itemId).toList());
		Map<UUID, String> editions = products.editionLabels(list.stream().map(ProductService.Product::editionId).toList());
		return list.stream().map((p) -> {
			List<UUID> photos = p.photos();
			ShopItemView item = p.custom()
					? new ShopItemView(null, p.itemTitle(), products.hobbySlugById(p.hobbyId()),
							FileCatalog.thumbUrl(photos.isEmpty() ? null : photos.getFirst()))
					: itemView(p.itemId(), items.get(p.itemId()));
			return new ProductView(p.id(), item, p.priceCents(), p.currency(), p.condition(), p.stock(), p.note(),
					p.visible(), p.updatedAt(), p.editionId(), editions.get(p.editionId()), p.custom(), p.description(),
					p.section(), photos, photos.stream().map(FileCatalog::url).toList());
		}).toList();
	}

	private ShopItemView itemView(UUID id, ItemCatalog.ItemSummary i) {
		return i == null ? new ShopItemView(id, "—", null, null)
				: new ShopItemView(i.id(), i.titleI18n() == null || i.titleI18n().isEmpty() ? i.title()
						: I18n.resolve(i.titleI18n()), products.hobbySlug(i.contentTypeId()),
						FileCatalog.thumbUrl(i.coverFileId()));
	}

}
