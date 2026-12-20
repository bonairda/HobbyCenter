package com.hobbycenter.shops.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Reservas en tiendas y su conversación (ADR-078). */
@RestController
@RequestMapping("/api/v1")
class ReservationsController {

	private final ReservationService reservations;

	private final ShopService shops;

	private final ProductService products;

	private final UserDirectory users;

	private final RateLimiter limiter;

	private final ShopInsights insights;

	private final ShopSalesService sales;

	ReservationsController(ReservationService reservations, ShopService shops, ProductService products,
			UserDirectory users, RateLimiter limiter, ShopInsights insights, ShopSalesService sales) {
		this.sales = sales;
		this.insights = insights;
		this.reservations = reservations;
		this.shops = shops;
		this.products = products;
		this.users = users;
		this.limiter = limiter;
	}

	record ReservationRequest(@Min(1) @Max(20) int quantity, @Size(max = 500) String message) {
	}

	record ReservationCompleteRequest(@Min(0) @Max(100_000_000) Integer amountCents) {
	}

	/** @param reason por qué se cancela: la otra parte lo lee en el aviso y en la conversación */
	record ReservationCancelRequest(@Size(max = 500) String reason) {
	}

	record ReservationMessageRequest(@NotBlank @Size(max = 2000) String body) {
	}

	/**
	 * Compra directa (ADR-107).
	 * @param fulfilment PICKUP (recoger en la tienda) o SHIPPING (envío)
	 * @param paymentMethod IN_STORE, CASH_ON_DELIVERY, BIZUM o TRANSFER (de los que acepte la tienda)
	 */
	record OrderRequest(@Min(1) @Max(20) int quantity, @NotBlank String fulfilment, @NotBlank String paymentMethod,
			@Size(max = 100) String shipName, @Size(max = 300) String shipAddress, @Size(max = 30) String shipPhone,
			@Size(max = 500) String message) {
	}

	record ShipOrderRequest(@Size(max = 100) String tracking) {
	}

	/** @param shippingCents coste del envío; null = gratis o a convenir */
	record ShopSalesView(@Schema(requiredMode = REQUIRED) List<String> paymentMethods,
			@Schema(requiredMode = REQUIRED) boolean ships, Integer shippingCents, String paymentInstructions) {
	}

	record ReservationShopView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String name, String logoUrl, String address, String city, String phone,
			String openingHours) {
	}

	record ReservationPersonView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl) {
	}

	/**
	 * @param asShop quien mira es del equipo de la tienda
	 * @param soldAmountCents importe de la venta (al completarla)
	 */
	record ReservationView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String status,
			@Schema(requiredMode = REQUIRED) int quantity, @Schema(requiredMode = REQUIRED) int priceCents,
			@Schema(requiredMode = REQUIRED) String currency, Integer soldAmountCents, String message,
			@Schema(requiredMode = REQUIRED) Instant createdAt, Instant confirmedAt, Instant completedAt,
			Instant expiresAt, @Schema(requiredMode = REQUIRED) ReservationShopView shop,
			@Schema(requiredMode = REQUIRED) ProductsController.ShopItemView item, ReservationPersonView customer,
			@Schema(requiredMode = REQUIRED) boolean asShop, @Schema(requiredMode = REQUIRED) boolean canConfirm,
			@Schema(requiredMode = REQUIRED) boolean canComplete, @Schema(requiredMode = REQUIRED) boolean canCancel,
			@Schema(requiredMode = REQUIRED) boolean canReview, @Schema(requiredMode = REQUIRED) String kind,
			String fulfilment, String paymentMethod, @Schema(requiredMode = REQUIRED) int shippingCents,
			@Schema(requiredMode = REQUIRED) int totalCents, String shipName, String shipAddress, String shipPhone,
			Instant paidAt, Instant shippedAt, String tracking, String paymentInstructions,
			@Schema(requiredMode = REQUIRED) boolean canMarkPaid, @Schema(requiredMode = REQUIRED) boolean canShip,
			@Schema(requiredMode = REQUIRED) boolean canReceive) {
	}

	record ReservationMessageView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String body,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) boolean asShop,
			ReservationPersonView author) {
	}

	@PostMapping("/shops/{id}/products/{productId}/reservations")
	@ResponseStatus(HttpStatus.CREATED)
	ReservationView createReservation(@PathVariable UUID id, @PathVariable UUID productId,
			@Valid @RequestBody ReservationRequest request) {
		UUID me = CurrentUser.id();
		if (!limiter.tryAcquire("shop-reservation|" + me, 20, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many reservations, try again later");
		}
		return views(List.of(reservations.create(me, id, productId, request.quantity(), request.message())), me).get(0);
	}

	/** Comprar directamente: aparta las existencias y se paga a la tienda (ADR-107). */
	@PostMapping("/shops/{id}/products/{productId}/orders")
	@ResponseStatus(HttpStatus.CREATED)
	ReservationView createShopOrder(@PathVariable UUID id, @PathVariable UUID productId,
			@Valid @RequestBody OrderRequest request) {
		UUID me = CurrentUser.id();
		if (!limiter.tryAcquire("shop-reservation|" + me, 20, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many orders, try again later");
		}
		return views(List.of(reservations.order(me, id, productId,
				new ReservationService.OrderData(request.quantity(), request.fulfilment(), request.paymentMethod(),
						request.shipName(), request.shipAddress(), request.shipPhone(), request.message()))), me).get(0);
	}

	@PostMapping("/reservations/{id}/paid")
	ReservationView markShopOrderPaid(@PathVariable UUID id) {
		UUID me = CurrentUser.id();
		return views(List.of(reservations.markPaid(id, me)), me).get(0);
	}

	@PostMapping("/reservations/{id}/ship")
	ReservationView shipShopOrder(@PathVariable UUID id, @Valid @RequestBody(required = false) ShipOrderRequest request) {
		UUID me = CurrentUser.id();
		return views(List.of(reservations.ship(id, me, request == null ? null : request.tracking())), me).get(0);
	}

	@PostMapping("/reservations/{id}/received")
	ReservationView receiveShopOrder(@PathVariable UUID id) {
		UUID me = CurrentUser.id();
		return views(List.of(reservations.received(id, me)), me).get(0);
	}

	/** Cómo vende la tienda: formas de pago, envío y su coste (público). */
	@GetMapping("/shops/{id}/sales")
	ShopSalesView getShopSales(@PathVariable UUID id) {
		ShopSalesService.Sales s = sales.get(id);
		return new ShopSalesView(List.copyOf(s.paymentMethods()), s.ships(), s.shippingCents(), null);
	}

	/** La configuración de venta para quien la edita (con las instrucciones de pago). */
	@GetMapping("/shops/{id}/sales/settings")
	ShopSalesView getShopSalesSettings(@PathVariable UUID id) {
		shops.requireRole(id, CurrentUser.id(), true);
		ShopSalesService.Sales s = sales.get(id);
		return new ShopSalesView(List.copyOf(s.paymentMethods()), s.ships(), s.shippingCents(), s.paymentInstructions());
	}

	@org.springframework.web.bind.annotation.PutMapping("/shops/{id}/sales")
	ShopSalesView updateShopSales(@PathVariable UUID id, @RequestBody ShopSalesView r) {
		ShopSalesService.Sales s = sales.update(id, CurrentUser.id(), new ShopSalesService.Sales(
				r.paymentMethods() == null ? java.util.Set.of() : java.util.Set.copyOf(r.paymentMethods()), r.ships(),
				r.shippingCents(), r.paymentInstructions()));
		return new ShopSalesView(List.copyOf(s.paymentMethods()), s.ships(), s.shippingCents(), s.paymentInstructions());
	}

	@GetMapping("/me/reservations")
	List<ReservationView> listMyReservations() {
		UUID me = CurrentUser.id();
		return views(reservations.mine(me), me);
	}

	@GetMapping("/shops/{id}/reservations")
	List<ReservationView> listShopReservations(@PathVariable UUID id,
			@RequestParam(defaultValue = "false") boolean open) {
		UUID me = CurrentUser.id();
		return views(reservations.forShop(id, me, open), me);
	}

	@GetMapping("/reservations/{id}")
	ReservationView getReservation(@PathVariable UUID id) {
		UUID me = CurrentUser.id();
		return views(List.of(reservations.get(id, me)), me).get(0);
	}

	@PostMapping("/reservations/{id}/confirm")
	ReservationView confirmReservation(@PathVariable UUID id) {
		UUID me = CurrentUser.id();
		return views(List.of(reservations.confirm(id, me)), me).get(0);
	}

	@PostMapping("/reservations/{id}/complete")
	ReservationView completeReservation(@PathVariable UUID id,
			@Valid @RequestBody(required = false) ReservationCompleteRequest request) {
		UUID me = CurrentUser.id();
		return views(List.of(reservations.complete(id, me, request == null ? null : request.amountCents())), me).get(0);
	}

	@PostMapping("/reservations/{id}/cancel")
	ReservationView cancelReservation(@PathVariable UUID id,
			@Valid @RequestBody(required = false) ReservationCancelRequest request) {
		UUID me = CurrentUser.id();
		return views(List.of(reservations.cancel(id, me, request == null ? null : request.reason())), me).get(0);
	}

	@GetMapping("/reservations/{id}/messages")
	List<ReservationMessageView> listReservationMessages(@PathVariable UUID id) {
		List<ReservationService.Message> list = reservations.messages(id, CurrentUser.id());
		Map<UUID, UserDirectory.PublicUser> known = users.byIds(list.stream().map(ReservationService.Message::authorId).toList());
		return list.stream().map((m) -> new ReservationMessageView(m.id(), m.body(), m.createdAt(), m.asShop(),
				person(known.get(m.authorId())))).toList();
	}

	@PostMapping("/reservations/{id}/messages")
	@ResponseStatus(HttpStatus.CREATED)
	ReservationMessageView postReservationMessage(@PathVariable UUID id,
			@Valid @RequestBody ReservationMessageRequest request) {
		UUID me = CurrentUser.id();
		if (!limiter.tryAcquire("shop-message|" + me, 60, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many messages, try again later");
		}
		ReservationService.Message m = reservations.post(id, me, request.body());
		return new ReservationMessageView(m.id(), m.body(), m.createdAt(), m.asShop(),
				person(users.byId(me).orElse(null)));
	}

	private static ReservationPersonView person(UserDirectory.PublicUser u) {
		return u == null ? null : new ReservationPersonView(u.username(), u.displayName(), FileCatalog.thumbUrl(u.avatarFileId()));
	}

	private List<ReservationView> views(List<ReservationService.Reservation> list, UUID viewer) {
		Map<UUID, ShopService.Shop> shopById = new HashMap<>();
		for (ReservationService.Reservation r : list) {
			shopById.computeIfAbsent(r.shopId(), (sid) -> shops.find(sid).orElse(null));
		}
		Map<UUID, ItemCatalog.ItemSummary> items = products
			.itemsOf(list.stream().map(ReservationService.Reservation::itemId).toList());
		Map<UUID, java.util.Optional<ProductService.Product>> custom = new HashMap<>();
		Map<UUID, UserDirectory.PublicUser> customers = users
			.byIds(list.stream().map(ReservationService.Reservation::userId).toList());
		Map<UUID, Boolean> member = new HashMap<>();
		Map<UUID, String> instructions = new HashMap<>();
		return list.stream().map((r) -> {
			ShopService.Shop s = shopById.get(r.shopId());
			boolean asShop = member.computeIfAbsent(r.shopId(), (sid) -> shops.role(sid, viewer).isPresent());
			ItemCatalog.ItemSummary i = r.itemId() == null ? null : items.get(r.itemId());
			ProductsController.ShopItemView item;
			if (r.itemId() == null) {
				// Producto propio (ADR-140): su primera foto, si sigue a la venta
				var p = custom.computeIfAbsent(r.productId(), products::product);
				item = new ProductsController.ShopItemView(null, r.itemTitle(),
						p.map(x -> products.hobbySlugById(x.hobbyId())).orElse(null),
						p.flatMap(x -> x.photos().stream().findFirst()).map(FileCatalog::thumbUrl).orElse(null));
			}
			else {
				item = new ProductsController.ShopItemView(r.itemId(), r.itemTitle(),
						i == null ? null : products.hobbySlug(i.contentTypeId()),
						i == null ? null : FileCatalog.thumbUrl(i.coverFileId()));
			}
			ReservationShopView shop = s == null ? new ReservationShopView(r.shopId(), "", "", null, null, null, null, null)
					: new ReservationShopView(s.id(), s.slug(), s.name(), FileCatalog.thumbUrl(s.logoFileId()), s.address(),
							s.city(), s.phone(), s.openingHours());
			return new ReservationView(r.id(), r.status(), r.quantity(), r.priceCents(), r.currency(),
					r.soldAmountCents(), r.message(), r.createdAt(), r.confirmedAt(), r.completedAt(), r.expiresAt(), shop,
					item, asShop ? person(customers.get(r.userId())) : null, asShop,
					asShop && "PENDING".equals(r.status()), asShop && "CONFIRMED".equals(r.status()),
					r.open() && (asShop || r.shippedAt() == null),
					!asShop && "COMPLETED".equals(r.status()) && !insights.reviewed(r.id()), r.kind(), r.fulfilment(),
					r.paymentMethod(), r.shippingCents(), r.total(), r.shipName(), r.shipAddress(), r.shipPhone(),
					r.paidAt(), r.shippedAt(), r.tracking(),
					r.order() && !asShop ? instructions.computeIfAbsent(r.shopId(), sid -> sales.get(sid).paymentInstructions())
							: null,
					asShop && r.order() && "CONFIRMED".equals(r.status()) && r.paidAt() == null,
					asShop && r.order() && "CONFIRMED".equals(r.status()) && "SHIPPING".equals(r.fulfilment())
							&& r.shippedAt() == null,
					!asShop && r.order() && "CONFIRMED".equals(r.status()) && r.shippedAt() != null);
		}).toList();
	}

}
