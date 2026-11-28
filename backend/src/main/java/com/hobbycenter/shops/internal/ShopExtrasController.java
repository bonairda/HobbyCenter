package com.hobbycenter.shops.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.time.LocalDate;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Importación CSV, eventos, reseñas, estadísticas y directorio de tiendas (ADR-080). */
@RestController
@RequestMapping("/api/v1")
class ShopExtrasController {

	private final InventoryImport importer;

	private final ShopEventService events;

	private final ShopInsights insights;

	private final ShopService shops;

	private final UserDirectory users;

	ShopExtrasController(InventoryImport importer, ShopEventService events, ShopInsights insights, ShopService shops,
			UserDirectory users) {
		this.importer = importer;
		this.events = events;
		this.insights = insights;
		this.shops = shops;
		this.users = users;
	}

	// --- CSV -----------------------------------------------------------------------------

	record InventoryImportRequest(@NotNull @Size(max = 500_000) String csv) {
	}

	record InventoryRowErrorView(@Schema(requiredMode = REQUIRED) int line, @Schema(requiredMode = REQUIRED) String value,
			@Schema(requiredMode = REQUIRED) String reason) {
	}

	record InventoryImportView(@Schema(requiredMode = REQUIRED) int created, @Schema(requiredMode = REQUIRED) int updated,
			@Schema(requiredMode = REQUIRED) List<InventoryRowErrorView> errors) {
	}

	@PostMapping("/shops/{id}/products/import")
	InventoryImportView importShopInventory(@PathVariable UUID id, @Valid @RequestBody InventoryImportRequest request) {
		InventoryImport.Report r = importer.run(id, CurrentUser.id(), request.csv());
		return new InventoryImportView(r.created(), r.updated(),
				r.errors().stream().map((e) -> new InventoryRowErrorView(e.line(), e.value(), e.reason())).toList());
	}

	// --- Eventos ---------------------------------------------------------------------------

	record ShopEventRequest(@NotBlank @Size(max = 120) String title, @Size(max = 2000) String description,
			@NotNull Instant startsAt, Instant endsAt, @Min(1) @Max(10_000) Integer capacity,
			@Min(0) @Max(1_000_000) Integer priceCents) {

		ShopEventService.EventData data() {
			return new ShopEventService.EventData(title, description, startsAt, endsAt, capacity, priceCents);
		}

	}

	record ShopEventShopView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String logoUrl, String city) {
	}

	/**
	 * @param spotsLeft plazas libres (null = sin límite)
	 */
	record ShopEventView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			String description, @Schema(requiredMode = REQUIRED) Instant startsAt, Instant endsAt, Integer capacity,
			Integer spotsLeft, Integer priceCents, @Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) int signups,
			@Schema(requiredMode = REQUIRED) boolean signedUp, @Schema(requiredMode = REQUIRED) boolean canManage,
			@Schema(requiredMode = REQUIRED) ShopEventShopView shop) {
	}

	record AttendeeView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl) {
	}

	@GetMapping("/shops/{slug}/events")
	List<ShopEventView> listShopEvents(@PathVariable String slug, @RequestParam(defaultValue = "false") boolean all) {
		ShopService.Shop shop = shopBySlug(slug);
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		boolean member = shops.role(shop.id(), viewer).isPresent();
		return events.forShop(shop.id(), all && member).stream().map((e) -> view(e, viewer)).toList();
	}

	/** Próximos eventos de todas las tiendas. */
	@GetMapping("/shop-events")
	List<ShopEventView> listUpcomingShopEvents(@RequestParam(defaultValue = "12") int limit) {
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		return events.upcoming(Math.clamp(limit, 1, 50)).stream().map((e) -> view(e, viewer)).toList();
	}

	@GetMapping("/shop-events/{id}")
	ShopEventView getShopEvent(@PathVariable UUID id) {
		return view(events.get(id), CurrentUser.idIfPresent().orElse(null));
	}

	@PostMapping("/shops/{id}/events")
	@ResponseStatus(HttpStatus.CREATED)
	ShopEventView createShopEvent(@PathVariable UUID id, @Valid @RequestBody ShopEventRequest request) {
		UUID me = CurrentUser.id();
		return view(events.create(id, me, request.data()), me);
	}

	@PutMapping("/shop-events/{id}")
	ShopEventView updateShopEvent(@PathVariable UUID id, @Valid @RequestBody ShopEventRequest request) {
		UUID me = CurrentUser.id();
		return view(events.update(id, me, request.data()), me);
	}

	@PostMapping("/shop-events/{id}/cancel")
	ShopEventView cancelShopEvent(@PathVariable UUID id) {
		UUID me = CurrentUser.id();
		return view(events.cancel(id, me), me);
	}

	@PutMapping("/shop-events/{id}/signup")
	ShopEventView signUpShopEvent(@PathVariable UUID id) {
		UUID me = CurrentUser.id();
		return view(events.signUp(id, me), me);
	}

	@DeleteMapping("/shop-events/{id}/signup")
	ShopEventView leaveShopEvent(@PathVariable UUID id) {
		UUID me = CurrentUser.id();
		return view(events.leave(id, me), me);
	}

	/** Quién se ha apuntado (equipo de la tienda). */
	@GetMapping("/shop-events/{id}/signups")
	List<AttendeeView> listShopEventSignups(@PathVariable UUID id) {
		ShopEventService.ShopEvent e = events.get(id);
		shops.requireRole(e.shopId(), CurrentUser.id(), false);
		List<UUID> ids = events.signups(id);
		Map<UUID, UserDirectory.PublicUser> known = users.byIds(ids);
		return ids.stream().map(known::get).filter(java.util.Objects::nonNull)
			.map((u) -> new AttendeeView(u.username(), u.displayName(), FileCatalog.thumbUrl(u.avatarFileId()))).toList();
	}

	private ShopEventView view(ShopEventService.ShopEvent e, UUID viewer) {
		ShopService.Shop s = shops.find(e.shopId()).orElseThrow();
		boolean manage = viewer != null && shops.role(s.id(), viewer).map(ShopRole::canEdit).orElse(false);
		return new ShopEventView(e.id(), e.title(), e.description(), e.startsAt(), e.endsAt(), e.capacity(),
				e.capacity() == null ? null : Math.max(0, e.capacity() - e.signups()), e.priceCents(), e.currency(),
				e.status(), e.signups(), events.signedUp(e.id(), viewer), manage,
				new ShopEventShopView(s.slug(), s.name(), FileCatalog.thumbUrl(s.logoFileId()), s.city()));
	}

	// --- Reseñas ---------------------------------------------------------------------------

	record ShopReviewRequest(@Min(1) @Max(5) int rating, @Size(max = 1000) String body) {
	}

	record ShopReviewView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) int rating,
			String body, @Schema(requiredMode = REQUIRED) Instant createdAt, AttendeeView author) {
	}

	@PostMapping("/reservations/{id}/review")
	@ResponseStatus(HttpStatus.CREATED)
	ShopReviewView reviewReservation(@PathVariable UUID id, @Valid @RequestBody ShopReviewRequest request) {
		UUID me = CurrentUser.id();
		ShopInsights.Review r = insights.review(id, me, request.rating(), request.body());
		return review(r, users.byId(me).orElse(null));
	}

	@GetMapping("/shops/{slug}/reviews")
	List<ShopReviewView> listShopReviews(@PathVariable String slug) {
		List<ShopInsights.Review> list = insights.reviews(shopBySlug(slug).id());
		Map<UUID, UserDirectory.PublicUser> known = users.byIds(list.stream().map(ShopInsights.Review::userId).toList());
		return list.stream().map((r) -> review(r, known.get(r.userId()))).toList();
	}

	private static ShopReviewView review(ShopInsights.Review r, UserDirectory.PublicUser u) {
		return new ShopReviewView(r.id(), r.rating(), r.body(), r.createdAt(),
				u == null ? null : new AttendeeView(u.username(), u.displayName(), FileCatalog.thumbUrl(u.avatarFileId())));
	}

	// --- Estadísticas ----------------------------------------------------------------------

	record DayViewsView(@Schema(requiredMode = REQUIRED) LocalDate day, @Schema(requiredMode = REQUIRED) int views) {
	}

	record ShopStatusCountView(@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) int count) {
	}

	record TopProductView(@Schema(requiredMode = REQUIRED) UUID itemId, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) int sold) {
	}

	record ShopStatsView(@Schema(requiredMode = REQUIRED) int views30d,
			@Schema(requiredMode = REQUIRED) List<DayViewsView> views,
			@Schema(requiredMode = REQUIRED) List<ShopStatusCountView> reservations,
			@Schema(requiredMode = REQUIRED) int sales30d, @Schema(requiredMode = REQUIRED) long revenue30dCents,
			@Schema(requiredMode = REQUIRED) List<TopProductView> top,
			@Schema(requiredMode = REQUIRED) int upcomingSignups) {
	}

	@GetMapping("/shops/{id}/stats")
	ShopStatsView getShopStats(@PathVariable UUID id) {
		ShopInsights.Stats s = insights.stats(id, CurrentUser.id());
		return new ShopStatsView(s.views30d(), s.views().stream().map((v) -> new DayViewsView(v.day(), v.views())).toList(),
				s.reservations().stream().map((r) -> new ShopStatusCountView(r.status(), r.count())).toList(), s.sales30d(),
				s.revenue30dCents(), s.top().stream().map((t) -> new TopProductView(t.itemId(), t.title(), t.sold())).toList(),
				s.upcomingSignups());
	}

	// --- Directorio --------------------------------------------------------------------------

	/**
	 * @param distanceKm distancia aproximada (solo buscando por posición)
	 * @param featured tienda destacada (Tienda Pro)
	 */
	record ShopCardView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String logoUrl, String city, @Schema(requiredMode = REQUIRED) boolean verified,
			@Schema(requiredMode = REQUIRED) boolean featured, Double distanceKm, Double ratingAvg,
			@Schema(requiredMode = REQUIRED) int ratingCount, @Schema(requiredMode = REQUIRED) int products) {
	}

	/** Tiendas cerca de una posición (lat/lng, redondeada y sin guardar) o por nombre o ciudad. */
	@GetMapping("/shops")
	List<ShopCardView> listShops(@RequestParam(required = false) Double lat, @RequestParam(required = false) Double lng,
			@RequestParam(required = false) String q) {
		if ((lat == null) != (lng == null) || (lat != null && (Math.abs(lat) > 90 || Math.abs(lng) > 180))) {
			throw ApiException.badRequest("validation", "lat and lng go together");
		}
		return insights.directory(lat, lng, q, 30).stream()
			.map((e) -> new ShopCardView(e.slug(), e.name(), FileCatalog.thumbUrl(e.logoFileId()), e.city(), e.verified(),
					shops.shopHas(e.id(), "shop.featured"),
					e.distanceKm() == null ? null : Math.round(e.distanceKm() * 10) / 10.0, e.ratingAvg(), e.ratingCount(),
					e.products()))
			.toList();
	}

	private ShopService.Shop shopBySlug(String slug) {
		ShopService.Shop s = shops.bySlug(slug)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found"));
		if (!"ACTIVE".equals(s.status())) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found");
		}
		return s;
	}

}
