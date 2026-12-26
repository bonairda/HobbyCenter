package com.hobbycenter.marketplace.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingBatchFailureView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingBatchRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingBatchView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.BrowseFilter;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.CounterRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.FeedbackRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingSummaryView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.ListingView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.MessageRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.MessageView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.OfferRequest;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.OfferView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.TransactionView;
import com.hobbycenter.marketplace.internal.MarketplaceDtos.UserFeedbackView;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/** Mercado v1 (ADR-053): anuncios, ofertas, transacciones, mensajes y valoraciones. */
@RestController
@RequestMapping("/api/v1")
class MarketplaceController {

	private final MarketplaceService service;

	private final MarketSearch search;

	MarketplaceController(MarketplaceService service, MarketSearch search) {
		this.search = search;
		this.service = service;
	}

	private static UUID viewer() {
		return CurrentUser.idIfPresent().orElse(null);
	}

	// --- Anuncios ------------------------------------------------------------------------------

	/**
	 * Anuncios activos.
	 * @param type SALE o TRADE (los de «venta o intercambio» salen en ambos)
	 * @param seller username del vendedor
	 * @param minPrice precio mínimo en céntimos (excluye los de solo intercambio)
	 * @param maxPrice precio máximo en céntimos (excluye los de solo intercambio)
	 * @param condition MINT, NEAR_MINT, GOOD, PLAYED o POOR
	 * @param location texto contenido en la ubicación
	 * @param shipping IN_PERSON o SHIPPING
	 * @param sort RECENT (por defecto), PRICE_ASC o PRICE_DESC
	 * @param contentType código del tipo de contenido (GAME, CARD…)
	 * @param section sección del hobby (p. ej. un juego de cartas, ADR-124)
	 */
	@GetMapping("/marketplace/listings")
	PageResponse<ListingSummaryView> searchListings(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) UUID item, @RequestParam(required = false) String type,
			@RequestParam(required = false) String q, @RequestParam(required = false) String seller,
			@RequestParam(required = false) Long minPrice, @RequestParam(required = false) Long maxPrice,
			@RequestParam(required = false) String condition, @RequestParam(required = false) String location,
			@RequestParam(required = false) String shipping, @RequestParam(required = false) String sort,
			@RequestParam(required = false) String contentType, @RequestParam(required = false) String section,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
		return search.browse(new BrowseFilter(hobby, item, type, q, seller, minPrice, maxPrice, condition, location,
				shipping, sort, contentType, section), viewer(), page, size);
	}

	/** Filtros orgánicos: anuncios por hobby, tipo de contenido, estado, modalidad y entrega (mismos parámetros). */
	@GetMapping("/marketplace/listings/facets")
	MarketplaceDtos.MarketFacetsView searchListingFacets(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String type, @RequestParam(required = false) String q,
			@RequestParam(required = false) String seller, @RequestParam(required = false) Long minPrice,
			@RequestParam(required = false) Long maxPrice, @RequestParam(required = false) String condition,
			@RequestParam(required = false) String location, @RequestParam(required = false) String shipping,
			@RequestParam(required = false) String contentType, @RequestParam(required = false) String section) {
		return search.facets(new BrowseFilter(hobby, null, type, q, seller, minPrice, maxPrice, condition, location,
				shipping, null, contentType, section), viewer());
	}

	@GetMapping("/marketplace/listings/{id}")
	ListingView getListing(@PathVariable UUID id) {
		return service.get(id, viewer());
	}

	@PostMapping("/marketplace/listings")
	@ResponseStatus(HttpStatus.CREATED)
	ListingView createListing(@RequestBody ListingRequest request) {
		return service.create(CurrentUser.id(), request);
	}

	/** Varios de una vez: cada uno se crea por su cuenta, y si uno no se puede, los demás siguen (ADR-338). */
	@PostMapping("/marketplace/listings/batch")
	ListingBatchView createListings(@RequestBody ListingBatchRequest request) {
		List<ListingRequest> listings = request.listings();
		if (listings == null || listings.isEmpty() || listings.size() > 50
				|| listings.stream().anyMatch(l -> l == null || l.itemId() == null)) {
			throw ApiException.badRequest("validation", "listings: 1-50, each with its itemId");
		}
		List<UUID> created = new java.util.ArrayList<>();
		List<ListingBatchFailureView> failures = new java.util.ArrayList<>();
		for (ListingRequest l : listings) {
			try {
				service.create(CurrentUser.id(), l);
				created.add(l.itemId());
			}
			catch (ApiException ex) {
				failures.add(new ListingBatchFailureView(l.itemId(), ex.type()));
			}
		}
		return new ListingBatchView(created, failures);
	}

	@PatchMapping("/marketplace/listings/{id}")
	ListingView updateListing(@PathVariable UUID id, @RequestBody ListingRequest request) {
		return service.update(id, CurrentUser.id(), request);
	}

	/** Retira el anuncio (sus ofertas pendientes caducan). */
	@DeleteMapping("/marketplace/listings/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void cancelListing(@PathVariable UUID id) {
		service.cancel(id, CurrentUser.id());
	}

	@GetMapping("/me/marketplace/listings")
	List<ListingSummaryView> listMyListings() {
		return service.mine(CurrentUser.id());
	}

	// --- Ofertas -------------------------------------------------------------------------------

	@GetMapping("/marketplace/listings/{id}/offers")
	List<OfferView> listListingOffers(@PathVariable UUID id) {
		return service.offers(id, CurrentUser.id());
	}

	@PostMapping("/marketplace/listings/{id}/offers")
	@ResponseStatus(HttpStatus.CREATED)
	OfferView makeOffer(@PathVariable UUID id, @RequestBody OfferRequest request) {
		return service.makeOffer(id, CurrentUser.id(), request);
	}

	@GetMapping("/me/marketplace/offers")
	List<OfferView> listMyOffers() {
		return service.myOffers(CurrentUser.id());
	}

	@PostMapping("/marketplace/offers/{id}/accept")
	OfferView acceptOffer(@PathVariable UUID id) {
		return service.accept(id, CurrentUser.id());
	}

	@PostMapping("/marketplace/offers/{id}/reject")
	OfferView rejectOffer(@PathVariable UUID id) {
		return service.reject(id, CurrentUser.id());
	}

	@PostMapping("/marketplace/offers/{id}/counter")
	@ResponseStatus(HttpStatus.CREATED)
	OfferView counterOffer(@PathVariable UUID id, @RequestBody CounterRequest request) {
		return service.counter(id, CurrentUser.id(), request);
	}

	@PostMapping("/marketplace/offers/{id}/withdraw")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void withdrawOffer(@PathVariable UUID id) {
		service.withdraw(id, CurrentUser.id());
	}

	// --- Transacciones -------------------------------------------------------------------------

	@GetMapping("/me/marketplace/transactions")
	List<TransactionView> listMyTransactions() {
		return service.myTransactions(CurrentUser.id());
	}

	@GetMapping("/marketplace/transactions/{id}")
	TransactionView getTransaction(@PathVariable UUID id) {
		return service.transaction(id, CurrentUser.id());
	}

	/** @param action ship (vendedor), complete (comprador), cancel (en AGREED) o dispute (en SHIPPED) */
	@PostMapping("/marketplace/transactions/{id}/{action}")
	TransactionView updateTransaction(@PathVariable UUID id, @PathVariable String action) {
		return service.act(id, CurrentUser.id(), action);
	}

	/** Con qué mando lo mío: empresa, número de seguimiento y fotos del paquete; vacío, se quita (ADR-331). */
	@PutMapping("/marketplace/transactions/{id}/shipment")
	TransactionView saveTransactionShipment(@PathVariable UUID id, @RequestBody MarketplaceDtos.ShipmentRequest request) {
		return service.saveShipment(id, CurrentUser.id(), request);
	}

	/** Aplica la transacción completada a mi colección (una vez). */
	@PostMapping("/marketplace/transactions/{id}/collection")
	TransactionView updateCollectionFromTransaction(@PathVariable UUID id) {
		return service.updateCollection(id, CurrentUser.id());
	}

	@GetMapping("/marketplace/transactions/{id}/messages")
	List<MessageView> listTransactionMessages(@PathVariable UUID id) {
		return service.messages(id, CurrentUser.id());
	}

	@PostMapping("/marketplace/transactions/{id}/messages")
	@ResponseStatus(HttpStatus.CREATED)
	MessageView postTransactionMessage(@PathVariable UUID id, @RequestBody MessageRequest request) {
		return service.postMessage(id, CurrentUser.id(), request.body());
	}

	@PostMapping("/marketplace/transactions/{id}/feedback")
	@ResponseStatus(HttpStatus.CREATED)
	TransactionView rateTransaction(@PathVariable UUID id, @RequestBody FeedbackRequest request) {
		return service.feedback(id, CurrentUser.id(), request);
	}

	/** Reputación y valoraciones recibidas. */
	@GetMapping("/users/{username}/feedback")
	UserFeedbackView getUserFeedback(@PathVariable String username, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return service.userFeedback(username, viewer(), page, size);
	}


	// --- Disputas (moderación) ---------------------------------------------------------------

	/** Disputas abiertas; con {@code all=true}, también las resueltas en los últimos 30 días. */
	@GetMapping("/admin/marketplace/disputes")
	@org.springframework.security.access.prepost.PreAuthorize("hasAuthority('marketplace.dispute.resolve')")
	List<MarketplaceDtos.DisputeView> listDisputes(@RequestParam(defaultValue = "false") boolean all) {
		return service.disputes(all);
	}

	@GetMapping("/admin/marketplace/disputes/{id}/messages")
	@org.springframework.security.access.prepost.PreAuthorize("hasAuthority('marketplace.dispute.resolve')")
	List<MarketplaceDtos.MessageView> listDisputeMessages(@PathVariable UUID id) {
		return service.disputeMessages(id);
	}

	/** Cierra una disputa: {@code COMPLETED} (a favor del vendedor) o {@code CANCELLED} (a favor del comprador). */
	@PostMapping("/admin/marketplace/disputes/{id}/resolve")
	@org.springframework.security.access.prepost.PreAuthorize("hasAuthority('marketplace.dispute.resolve')")
	MarketplaceDtos.DisputeView resolveDispute(@PathVariable UUID id,
			@RequestBody MarketplaceDtos.ResolveDisputeRequest r) {
		return service.resolveDispute(id, r.outcome(), r.note(), CurrentUser.id());
	}

}
