package com.hobbycenter.marketplace.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Vistas y peticiones del mercado (ADR-053). */
final class MarketplaceDtos {

	private MarketplaceDtos() {
	}

	/**
	 * Usuario del mercado con su reputación.
	 * @param rating media de valoraciones recibidas (1-5, un decimal); null sin valoraciones
	 */
	/**
	 * Disputa para moderación.
	 * @param resolution BUYER_CONFIRMED, SELLER_REFUNDED, MODERATOR_SELLER o MODERATOR_BUYER; null si sigue abierta
	 */
	record DisputeView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) MarketItemView item,
			@Schema(requiredMode = REQUIRED) TraderView seller, @Schema(requiredMode = REQUIRED) TraderView buyer,
			Long amountCents, @Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) String status, Instant disputedAt, String resolution, String resolutionNote,
			Instant resolvedAt, @Schema(requiredMode = REQUIRED) List<ShipmentView> shipments) {
	}

	record ResolveDisputeRequest(@Schema(requiredMode = REQUIRED) String outcome, String note) {
	}

	record TraderView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			Double rating, @Schema(requiredMode = REQUIRED) long ratingCount) {
	}

	/**
	 * @param detail lo que lo distingue de otros con su título: edición y número de una carta, o el año
	 * @param valueCents precio de mercado, si se sabe
	 */
	record MarketItemView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby, String coverUrl, String detail, Long valueCents,
			String valueCurrency) {
	}

	/** Anuncio en listados. */
	record ListingSummaryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) MarketItemView item,
			@Schema(requiredMode = REQUIRED) String type, Long priceCents, @Schema(requiredMode = REQUIRED) String currency,
			String condition, String location, String photoUrl, @Schema(requiredMode = REQUIRED) String status,
			@Schema(requiredMode = REQUIRED) TraderView seller, @Schema(requiredMode = REQUIRED) Instant createdAt,
			String editionLabel, @Schema(requiredMode = REQUIRED, description = "Unidades que quedan") int quantity) {
	}

	/**
	 * Anuncio completo.
	 * @param mine es de quien lo mira
	 * @param pendingOffers ofertas pendientes de responder (solo para el vendedor)
	 * @param canOffer quien mira puede hacer una oferta
	 */
	record ListingView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) MarketItemView item,
			@Schema(requiredMode = REQUIRED) String type, Long priceCents, @Schema(requiredMode = REQUIRED) String currency,
			String condition, String description, @Schema(requiredMode = REQUIRED) int quantity,
			@Schema(requiredMode = REQUIRED) List<String> shipping, String location,
			@Schema(requiredMode = REQUIRED) List<String> photoUrls, @Schema(requiredMode = REQUIRED) List<UUID> photoFileIds,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) TraderView seller,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) Instant expiresAt,
			@Schema(requiredMode = REQUIRED) boolean mine, @Schema(requiredMode = REQUIRED) int pendingOffers,
			@Schema(requiredMode = REQUIRED) boolean canOffer, UUID editionId, String editionLabel) {
	}

	/**
	 * @param type SALE, TRADE o SALE_OR_TRADE
	 * @param priceCents obligatorio salvo en TRADE
	 * @param shipping IN_PERSON y/o SHIPPING
	 * @param photoFileIds hasta 6 fotos subidas con propósito LISTING_PHOTO
	 */
	/** Filtros de {@code GET /marketplace/listings} (no es un DTO de la API). */
	/**
	 * @param contentType código del tipo de contenido (p. ej. GAME, CARD)
	 * @param section sección del hobby (p. ej. un juego de cartas, ADR-124)
	 */
	record BrowseFilter(String hobby, UUID item, String type, String q, String seller, Long minPrice, Long maxPrice,
			String condition, String location, String shipping, String sort, String contentType, String section) {
	}

	/**
	 * Recuento de anuncios por opción con la búsqueda actual (solo las que tienen alguno).
	 * @param hobbies por slug; @param contentTypes por código; @param types SALE / TRADE
	 */
	record MarketFacetsView(@Schema(requiredMode = REQUIRED) Map<String, Long> hobbies,
			@Schema(requiredMode = REQUIRED) Map<String, Long> contentTypes,
			@Schema(requiredMode = REQUIRED) Map<String, Long> conditions,
			@Schema(requiredMode = REQUIRED) Map<String, Long> types,
			@Schema(requiredMode = REQUIRED) Map<String, Long> shipping,
			@Schema(requiredMode = REQUIRED, description = "Nombre de cada hobby (slug → nombre)") Map<String, String> hobbyNames,
			@Schema(requiredMode = REQUIRED, description = "Nombre de cada tipo (código → nombre)") Map<String, String> contentTypeNames,
			@Schema(requiredMode = REQUIRED,
					description = "Anuncios de cada parte de un hobby, sin los filtros de hobby, sección ni tipo") List<MarketPartView> parts) {
	}

	/**
	 * Una parte de un hobby con anuncios (ADR-270): su sección (el juego de las cartas) o, si no va por
	 * secciones, el tipo de contenido.
	 */
	record MarketPartView(@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) String name, @Schema(requiredMode = REQUIRED) boolean section,
			@Schema(requiredMode = REQUIRED) long count) {
	}

	/** Varios anuncios a la vez (ADR-338), hasta 50. */
	record ListingBatchRequest(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ListingRequest> listings) {
	}

	record ListingBatchFailureView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID itemId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String error) {
	}

	/** @param created items anunciados; los demás vuelven con su motivo */
	record ListingBatchView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> created,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ListingBatchFailureView> failures) {
	}

	/** @param editionId edición que se vende (ADR-099), de las del item */
	record ListingRequest(UUID itemId, String type, Long priceCents, String currency, String condition,
			String description, Integer quantity, List<String> shipping, String location, List<UUID> photoFileIds,
			UUID editionId) {
	}

	/**
	 * Oferta o contraoferta.
	 * @param buyer comprador de la negociación
	 * @param author quien la hizo (el vendedor en una contraoferta)
	 * @param canRespond quien mira puede aceptarla, rechazarla o contraofertar
	 * @param canWithdraw quien mira puede retirarla
	 * @param transactionId transacción creada al aceptarla
	 */
	record OfferView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UUID listingId,
			@Schema(requiredMode = REQUIRED) MarketItemView item, @Schema(requiredMode = REQUIRED) TraderView buyer,
			@Schema(requiredMode = REQUIRED) TraderView author, Long amountCents,
			@Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) List<MarketItemView> offeredItems, String message,
			@Schema(requiredMode = REQUIRED) String status, UUID parentOfferId,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) boolean canRespond,
			@Schema(requiredMode = REQUIRED) boolean canWithdraw, UUID transactionId,
			@Schema(requiredMode = REQUIRED, description = "Unidades del anuncio que se piden") int quantity) {
	}

	/**
	 * @param amountCents dinero por todas las unidades que se piden
	 * @param offeredItemIds items de la colección del comprador para intercambio
	 * @param quantity unidades que se piden del anuncio (1 si no se dice)
	 */
	record OfferRequest(Long amountCents, List<UUID> offeredItemIds, String message, Integer quantity) {
	}

	/** @param quantity unidades de la contraoferta (las mismas si no se dice) */
	record CounterRequest(Long amountCents, String message, Integer quantity) {
	}

	/**
	 * Transacción (el acuerdo entre las partes; el pago lo hacen fuera de la plataforma).
	 * @param role SELLER o BUYER según quien mira
	 */
	record TransactionView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UUID listingId,
			@Schema(requiredMode = REQUIRED) MarketItemView item, @Schema(requiredMode = REQUIRED) TraderView seller,
			@Schema(requiredMode = REQUIRED) TraderView buyer, Long amountCents,
			@Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) List<MarketItemView> offeredItems,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) String role,
			@Schema(requiredMode = REQUIRED) Instant createdAt, Instant shippedAt, Instant completedAt,
			Instant cancelledAt, Instant disputedAt, @Schema(requiredMode = REQUIRED) boolean canShip,
			@Schema(requiredMode = REQUIRED) boolean canComplete, @Schema(requiredMode = REQUIRED) boolean canCancel,
			@Schema(requiredMode = REQUIRED) boolean canDispute, @Schema(requiredMode = REQUIRED) boolean canReview,
			FeedbackView myFeedback, FeedbackView theirFeedback,
			@Schema(requiredMode = REQUIRED, description = "Unidades del acuerdo") int quantity,
			@Schema(requiredMode = REQUIRED, description = "Completada y sin traspasar aún a mi colección") boolean canUpdateCollection,
			@Schema(description = "Cuándo envió el comprador lo que da a cambio") Instant buyerShippedAt,
			@Schema(requiredMode = REQUIRED, description = "Puede decir que ha enviado lo que da a cambio") boolean canShipMine,
			@Schema(requiredMode = REQUIRED, description = "La otra parte ya valoró; se ve al valorar") boolean feedbackWaiting,
			@Schema(requiredMode = REQUIRED, description = "Con qué ha mandado cada parte lo suyo") List<ShipmentView> shipments,
			@Schema(requiredMode = REQUIRED, description = "Mando algo y puedo apuntar cómo va") boolean canEditShipment) {
	}

	/** @param role quién lo manda: SELLER o BUYER (en un intercambio) */
	record ShipmentView(@Schema(requiredMode = REQUIRED) String role, String carrier, String tracking,
			@Schema(requiredMode = REQUIRED) List<ShipmentPhotoView> photos) {
	}

	record ShipmentPhotoView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String url,
			@Schema(requiredMode = REQUIRED) String thumbUrl) {
	}

	record ShipmentRequest(String carrier, String tracking, List<UUID> photoFileIds) {
	}

	record MessageView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) TraderView author,
			@Schema(requiredMode = REQUIRED) String body, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) boolean mine) {
	}

	record MessageRequest(String body) {
	}

	/** @param role papel de quien valora en la transacción: SELLER o BUYER */
	record FeedbackView(@Schema(requiredMode = REQUIRED) TraderView from, @Schema(requiredMode = REQUIRED) int rating,
			String comment, @Schema(requiredMode = REQUIRED) String role, @Schema(requiredMode = REQUIRED) Instant createdAt,
			MarketItemView item) {
	}

	record FeedbackRequest(Integer rating, String comment) {
	}

	/** Reputación de un usuario y sus últimas valoraciones. */
	record UserFeedbackView(@Schema(requiredMode = REQUIRED) TraderView user, @Schema(requiredMode = REQUIRED) long sales,
			@Schema(requiredMode = REQUIRED) long purchases, @Schema(requiredMode = REQUIRED) List<FeedbackView> content,
			@Schema(requiredMode = REQUIRED) int page, @Schema(requiredMode = REQUIRED) int totalPages) {
	}

}
