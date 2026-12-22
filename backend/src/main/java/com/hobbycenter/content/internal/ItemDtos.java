package com.hobbycenter.content.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Peticiones y respuestas de la API de items (Documentacion/05-api-rest.md#content). */
final class ItemDtos {

	private ItemDtos() {
	}

	record ItemImageRequest(@NotNull UUID fileId, ItemImage.Kind kind) {
	}

	/**
	 * @param hobby slug del hobby
	 * @param type código del tipo de contenido
	 * @param tags slugs de tags existentes
	 */
	record CreateItemRequest(@NotBlank String hobby, @NotBlank String type, @NotBlank String title,
			Map<String, String> titleI18n, String description, Map<String, Object> attributes, LocalDate releaseDate,
			UUID coverFileId, List<UUID> categoryIds, List<String> tags, List<ItemImageRequest> images,
			Map<String, String> descriptionI18n) {
	}

	/** Campos null = sin cambios. Una lista vacía vacía el campo. */
	record UpdateItemRequest(String title, Map<String, String> titleI18n, String description,
			Map<String, Object> attributes, LocalDate releaseDate, UUID coverFileId, Boolean removeCover,
			List<UUID> categoryIds, List<String> tags, List<ItemImageRequest> images, Map<String, String> descriptionI18n) {
	}

	/** @param section sección del hobby, si se divide (ADR-124) */
	record PendingCountView(@Schema(requiredMode = REQUIRED) String hobby, String section,
			@Schema(requiredMode = REQUIRED) long count) {
	}

	record RejectItemRequest(String reason) {
	}

	record MergeItemRequest(@NotNull UUID targetId) {
	}

	record CreateRelationRequest(@NotNull UUID targetId, @NotNull ItemRelation.Type type) {
	}

	/**
	 * Faceta del catálogo de un atributo filtrable: recuento por valor o, si es una cifra, el menor y el
	 * mayor (el dinero, en céntimos; ADR-231).
	 */
	record FacetView(@Schema(requiredMode = REQUIRED) String key,
			@Schema(requiredMode = REQUIRED) List<FacetValueView> values, java.math.BigDecimal min,
			java.math.BigDecimal max) {
	}

	record FacetValueView(@Schema(requiredMode = REQUIRED) String value, @Schema(requiredMode = REQUIRED) long count) {
	}

	record ItemCardView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String title, @Schema(requiredMode = REQUIRED) String hobby,
			@Schema(requiredMode = REQUIRED) String contentType, String contentTypeName, String contentTypeIcon,
			String coverUrl, LocalDate releaseDate, @Schema(requiredMode = REQUIRED) String status,
			@Schema(requiredMode = REQUIRED) Map<String, Object> attributes,
			@Schema(requiredMode = REQUIRED) Instant createdAt, java.math.BigDecimal ratingAvg,
			@Schema(requiredMode = REQUIRED) int ratingCount,
			@Schema(description = "Edición y número (cartas)") String detail,
			com.hobbycenter.content.ItemCatalog.MarketPrice market) {
	}

	record ItemImageView(@Schema(requiredMode = REQUIRED) UUID fileId, @Schema(requiredMode = REQUIRED) String url,
			@Schema(requiredMode = REQUIRED) String kind) {
	}

	record ItemCategoryRef(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			String name) {
	}

	record ItemTagRef(@Schema(requiredMode = REQUIRED) String slug, String name) {
	}

	/**
	 * @param direction OUTGOING: este item es {@code type} del otro (p.ej. EXPANSION_OF);
	 * INCOMING: el otro es {@code type} de este
	 */
	record ItemRelationView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String type,
			@Schema(requiredMode = REQUIRED) String direction, @Schema(requiredMode = REQUIRED) ItemCardView item) {
	}

	record ItemDetailView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) String title, @Schema(requiredMode = REQUIRED) String originalTitle,
			@Schema(requiredMode = REQUIRED) Map<String, String> titleI18n, String description,
			@Schema(requiredMode = REQUIRED, description = "Descripción por idioma; description es el texto original") Map<String, String> descriptionI18n,
			@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) String contentType,
			String contentTypeName, String contentTypeIcon, @Schema(requiredMode = REQUIRED) int schemaVersion,
			@Schema(requiredMode = REQUIRED) Map<String, Object> attributes, LocalDate releaseDate, UUID coverFileId,
			String coverUrl, @Schema(requiredMode = REQUIRED) List<ItemImageView> images,
			@Schema(requiredMode = REQUIRED) List<ItemCategoryRef> categories,
			@Schema(requiredMode = REQUIRED) List<ItemTagRef> tags,
			@Schema(requiredMode = REQUIRED) List<ItemRelationView> relations,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) String origin,
			UUID mergedIntoId, String reviewNote, UUID createdBy, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) Instant updatedAt, @Schema(requiredMode = REQUIRED) int version,
			@Schema(requiredMode = REQUIRED) boolean canEdit, @Schema(requiredMode = REQUIRED) boolean canModerate,
			com.hobbycenter.content.ItemCatalog.MarketPrice market) {
	}

	/** @param detail lo que lo distingue de otro con el mismo título: edición y número de una carta, y el año */
	record ItemSuggestionView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) String contentType,
			String contentTypeName, String coverUrl, String detail) {
	}

}
