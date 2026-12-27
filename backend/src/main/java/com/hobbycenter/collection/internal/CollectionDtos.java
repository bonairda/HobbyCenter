package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Peticiones y respuestas de la API de Collection (Documentacion/05-api-rest.md#collection). */
final class CollectionDtos {

	private CollectionDtos() {
	}

	/**
	 * Datos mínimos de un item para pintar tarjetas.
	 * @param detail edición y número (cartas)
	 * @param market precio de mercado (cartas, ADR-187)
	 */
	record CollectionItemRef(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) String contentType,
			String contentTypeName, String contentTypeIcon, String coverUrl, LocalDate releaseDate, String detail,
			com.hobbycenter.content.ItemCatalog.MarketPrice market) {
	}

	/**
	 * Estado deseado de la relación con un item. En PUT, los campos null toman su valor
	 * por defecto; en PATCH, null = sin cambios y {@code trackingStatus: ""} lo quita.
	 * @param progress p.ej. {@code {"percent": 80}} o, si el tipo tiene unidades (ADR-121),
	 * {@code {"episode": 12}}: el porcentaje lo calcula el servidor. {@code count} vale por la principal
	 */
	record UserItemRequest(Boolean inCollection, Boolean inWishlist, Integer wishlistPriority, String trackingStatus,
			Map<String, Object> progress, Integer quantity, UserItem.Condition condition, LocalDate acquiredAt,
			Long purchasePriceCents, String currency, Integer personalRating, String notes,
			Map<String, Object> customAttributes, UserItem.Visibility visibility, LocalDate startedAt,
			LocalDate finishedAt, UUID editionId, Boolean clearEdition, Boolean forTrade,
			@Schema(description = "Copias por idioma ({\"ES\": 2}); null: no se cambia, vacío: se quitan") Map<String, Integer> languages,
			@Schema(description = "Dónde la guarda; null: no se cambia, vacío: se quita (ADR-249)") String location) {

		/** Sin ubicación (null: no se cambia). */
		UserItemRequest(Boolean inCollection, Boolean inWishlist, Integer wishlistPriority, String trackingStatus,
				Map<String, Object> progress, Integer quantity, UserItem.Condition condition, LocalDate acquiredAt,
				Long purchasePriceCents, String currency, Integer personalRating, String notes,
				Map<String, Object> customAttributes, UserItem.Visibility visibility, LocalDate startedAt,
				LocalDate finishedAt, UUID editionId, Boolean clearEdition, Boolean forTrade,
				Map<String, Integer> languages) {
			this(inCollection, inWishlist, wishlistPriority, trackingStatus, progress, quantity, condition, acquiredAt,
					purchasePriceCents, currency, personalRating, notes, customAttributes, visibility, startedAt,
					finishedAt, editionId, clearEdition, forTrade, languages, null);
		}

		/** Sin idiomas (null: no se cambian). */
		UserItemRequest(Boolean inCollection, Boolean inWishlist, Integer wishlistPriority, String trackingStatus,
				Map<String, Object> progress, Integer quantity, UserItem.Condition condition, LocalDate acquiredAt,
				Long purchasePriceCents, String currency, Integer personalRating, String notes,
				Map<String, Object> customAttributes, UserItem.Visibility visibility, LocalDate startedAt,
				LocalDate finishedAt, UUID editionId, Boolean clearEdition, Boolean forTrade) {
			this(inCollection, inWishlist, wishlistPriority, trackingStatus, progress, quantity, condition, acquiredAt,
					purchasePriceCents, currency, personalRating, notes, customAttributes, visibility, startedAt,
					finishedAt, editionId, clearEdition, forTrade, null, null);
		}

		/** Sin «para intercambiar» (null: no se cambia). */
		UserItemRequest(Boolean inCollection, Boolean inWishlist, Integer wishlistPriority, String trackingStatus,
				Map<String, Object> progress, Integer quantity, UserItem.Condition condition, LocalDate acquiredAt,
				Long purchasePriceCents, String currency, Integer personalRating, String notes,
				Map<String, Object> customAttributes, UserItem.Visibility visibility, LocalDate startedAt,
				LocalDate finishedAt, UUID editionId, Boolean clearEdition) {
			this(inCollection, inWishlist, wishlistPriority, trackingStatus, progress, quantity, condition, acquiredAt,
					purchasePriceCents, currency, personalRating, notes, customAttributes, visibility, startedAt,
					finishedAt, editionId, clearEdition, null, null, null);
		}

		/** Sin edición (la de antes de la Fase 26). */
		UserItemRequest(Boolean inCollection, Boolean inWishlist, Integer wishlistPriority, String trackingStatus,
				Map<String, Object> progress, Integer quantity, UserItem.Condition condition, LocalDate acquiredAt,
				Long purchasePriceCents, String currency, Integer personalRating, String notes,
				Map<String, Object> customAttributes, UserItem.Visibility visibility, LocalDate startedAt,
				LocalDate finishedAt) {
			this(inCollection, inWishlist, wishlistPriority, trackingStatus, progress, quantity, condition, acquiredAt,
					purchasePriceCents, currency, personalRating, notes, customAttributes, visibility, startedAt,
					finishedAt, null, null, null, null, null);
		}

	}

	/** @param exists false si el usuario aún no tiene relación con el item */
	record UserItemView(@Schema(requiredMode = REQUIRED) UUID itemId, @Schema(requiredMode = REQUIRED) boolean exists,
			CollectionItemRef item, @Schema(requiredMode = REQUIRED) boolean inCollection,
			@Schema(requiredMode = REQUIRED) boolean inWishlist, Integer wishlistPriority, String trackingStatus,
			@Schema(requiredMode = REQUIRED) Map<String, Object> progress, @Schema(requiredMode = REQUIRED) int quantity,
			String condition, LocalDate acquiredAt, Long purchasePriceCents, String currency, Integer personalRating,
			String notes, String visibility, LocalDate startedAt, LocalDate finishedAt, Instant updatedAt,
			@Schema(requiredMode = REQUIRED) int version,
			@Schema(requiredMode = REQUIRED, description = "Datos propios: pares nombre-valor") Map<String, Object> customAttributes,
			UUID editionId, String editionLabel,
			@Schema(requiredMode = REQUIRED, description = "Para intercambiar (ADR-104)") boolean forTrade,
			@Schema(requiredMode = REQUIRED, description = "La llevo a vender (ADR-232)") boolean forSale,
			@Schema(requiredMode = REQUIRED, description = "Unidades en las que se apunta el progreso; vacío: solo porcentaje") List<ProgressUnitView> units,
			@Schema(requiredMode = REQUIRED, description = "Copias por idioma (ADR-189)") Map<String, Integer> languages,
			@Schema(requiredMode = REQUIRED, description = "Idiomas que se pueden apuntar; vacío si no es una carta") List<String> languageOptions,
			@Schema(description = "Dónde la guarda (ADR-249)") String location) {
	}

	/**
	 * Unidad de progreso de un item (ADR-121); la primera es la principal.
	 * @param key clave dentro de {@code progress}
	 * @param total cuántas tiene; null si no se sabe (p. ej. en emisión)
	 * @param parts son partes sueltas, que se suman de una en una (episodios sí, páginas no)
	 */
	record ProgressUnitView(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) String label,
			@Schema(requiredMode = REQUIRED) String plural, Integer total,
			@Schema(requiredMode = REQUIRED) boolean parts) {
	}

	/** @param value por dónde va (0 = sin empezar) */
	record ProgressRequest(@NotBlank String unit, @NotNull Integer value) {
	}

	/** Lo que se muestra de la colección o wishlist de otra persona (sin precios ni notas). */
	record PublicUserItemView(@Schema(requiredMode = REQUIRED) CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) int quantity, String condition, Integer personalRating,
			Integer wishlistPriority, String trackingStatus) {
	}

	record HobbyCountView(@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) long count) {
	}

	record MoneyTotal(@Schema(requiredMode = REQUIRED) String currency, @Schema(requiredMode = REQUIRED) long amountCents) {
	}

	record CollectionStatsView(@Schema(requiredMode = REQUIRED) long collectionCount,
			@Schema(requiredMode = REQUIRED) long totalQuantity, @Schema(requiredMode = REQUIRED) long wishlistCount,
			@Schema(requiredMode = REQUIRED) long trackedCount, @Schema(requiredMode = REQUIRED) List<MoneyTotal> values,
			@Schema(requiredMode = REQUIRED) Map<String, Long> byStatus,
			@Schema(requiredMode = REQUIRED, description = "Cartas de la colección por idioma; NONE, con copias sin apuntar") Map<String, Long> byLanguage,
			@Schema(requiredMode = REQUIRED, description = "Items de la colección por ubicación (ADR-249)") Map<String, Long> byLocation) {
	}

	record FollowedHobbyView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String icon, String color, @Schema(requiredMode = REQUIRED) Instant followedAt) {
	}

	record TrackingStateView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String label) {
	}

	/** @param skipped los que ya estaban, los de otro hobby y los que ya no se publican */
	record ListAddedView(@Schema(requiredMode = REQUIRED) int added,
			@Schema(requiredMode = REQUIRED) int skipped) {
	}

	/** @param set seguirla como un set propio (ADR-116; necesita hobby). Null: no se cambia. */
	record ListRequest(@NotBlank String name, String description, UserList.Visibility visibility, boolean ranked,
			String hobby, Boolean set) {

		/** Sin cambiar si es un set. */
		ListRequest(String name, String description, UserList.Visibility visibility, boolean ranked, String hobby) {
			this(name, description, visibility, ranked, hobby, null);
		}

	}

	record ListItemRequest(String note) {
	}

	record ListOrderRequest(@NotNull List<UUID> itemIds) {
	}

	/** @param canEdit también puede añadir, quitar y ordenar (ADR-141) */
	record ListShareRequest(boolean canEdit) {
	}

	/** Persona con acceso a una lista (ADR-141). */
	record ListPersonView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			@Schema(requiredMode = REQUIRED) boolean canEdit, @Schema(requiredMode = REQUIRED) Instant sharedAt) {
	}

	/**
	 * @param containsItem si se pidió con {@code itemId}: si la lista contiene ese item
	 * @param canEdit puede añadir y quitar (las suyas, siempre)
	 * @param sharedWith con cuánta gente la comparte; solo en las suyas
	 * @param ownerUsername de quién es, en las que le han compartido
	 */
	record ListSummaryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String description, @Schema(requiredMode = REQUIRED) String visibility,
			@Schema(requiredMode = REQUIRED) boolean ranked, String hobby, @Schema(requiredMode = REQUIRED) int itemCount,
			Boolean containsItem, Instant updatedAt, @Schema(requiredMode = REQUIRED) boolean set,
			@Schema(requiredMode = REQUIRED) boolean canEdit, @Schema(requiredMode = REQUIRED) int sharedWith,
			String ownerUsername, String ownerDisplayName) {
	}

	/**
	 * Lista pública de otra persona (ADR-330).
	 * @param saves cuánta gente la ha guardado; @param saved si la tengo guardada; @param covers algunas portadas
	 */
	record DiscoveredListView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String description, @Schema(requiredMode = REQUIRED) boolean set,
			@Schema(requiredMode = REQUIRED) String ownerUsername, String ownerDisplayName,
			@Schema(requiredMode = REQUIRED) int itemCount, @Schema(requiredMode = REQUIRED) long saves,
			@Schema(requiredMode = REQUIRED) boolean saved, @Schema(requiredMode = REQUIRED) List<String> covers) {
	}

	record DiscoveredListPage(@Schema(requiredMode = REQUIRED) List<DiscoveredListView> content,
			@Schema(requiredMode = REQUIRED) int page, @Schema(requiredMode = REQUIRED) int size,
			@Schema(requiredMode = REQUIRED) int totalElements) {
	}

	/**
	 * @param addedBy quién lo puso; solo para quien participa en la lista
	 * @param facts sus valores en los atributos por los que se filtra (ADR-348)
	 */
	record ListEntryView(@Schema(requiredMode = REQUIRED) int position, String note,
			@Schema(requiredMode = REQUIRED) CollectionItemRef item, String addedBy,
			@Schema(requiredMode = REQUIRED) Map<String, List<String>> facts) {
	}

	record ListDetailView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String description, @Schema(requiredMode = REQUIRED) String visibility,
			@Schema(requiredMode = REQUIRED) boolean ranked, String hobby,
			@Schema(requiredMode = REQUIRED) String ownerUsername, String ownerDisplayName,
			@Schema(requiredMode = REQUIRED) boolean mine, @Schema(requiredMode = REQUIRED) List<ListEntryView> items,
			@Schema(requiredMode = REQUIRED, description = "Puede añadir, quitar y ordenar") boolean canEdit,
			@Schema(requiredMode = REQUIRED, description = "Se la han compartido") boolean shared,
			@Schema(requiredMode = REQUIRED, description = "La tengo guardada en Mis listas") boolean saved) {
	}

}
