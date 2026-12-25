package com.hobbycenter.engagement.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Vistas y peticiones de reseñas, estadísticas y logros (ADR-049). */
final class EngagementDtos {

	private EngagementDtos() {
	}

	// --- Reseñas -----------------------------------------------------------------------------

	record ReviewAuthorView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl,
			String avatarFrame) {
	}

	/** Item reseñado (en las reseñas de un usuario). */
	record ReviewItemView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby, String coverUrl) {
	}

	/**
	 * @param item solo en las reseñas de un usuario
	 * @param edited se editó después de publicarla
	 * @param mine es de quien la mira (puede editarla o borrarla)
	 */
	record ReviewView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) ReviewAuthorView author,
			@Schema(requiredMode = REQUIRED) int rating, String title, String body,
			@Schema(requiredMode = REQUIRED) boolean containsSpoilers, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) boolean edited, @Schema(requiredMode = REQUIRED) boolean mine, ReviewItemView item,
			@Schema(requiredMode = REQUIRED, description = "Votos «útil»") int helpfulCount,
			@Schema(requiredMode = REQUIRED) boolean votedByMe, @Schema(requiredMode = REQUIRED) int replyCount) {
	}

	/** Respuesta a una reseña. {@code canDelete}: su autor, el de la reseña o moderación. */
	record ReviewReplyView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) ReviewAuthorView author,
			@Schema(requiredMode = REQUIRED) String body, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) boolean canDelete) {
	}

	record ReviewReplyRequest(String body) {
	}

	/**
	 * @param average nota media (1-10, un decimal); null sin reseñas
	 * @param distribution número de reseñas con nota 1..10 (10 posiciones)
	 */
	record RatingSummaryView(Double average, @Schema(requiredMode = REQUIRED) long count,
			@Schema(requiredMode = REQUIRED) List<Long> distribution) {
	}

	/**
	 * Reseñas de un item: resumen, la propia y una página del resto.
	 * @param canReview quien mira puede escribir (o editar) su reseña
	 * @param mine reseña de quien mira (fuera de {@code content})
	 */
	record ItemReviewsView(@Schema(requiredMode = REQUIRED) RatingSummaryView summary,
			@Schema(requiredMode = REQUIRED) boolean canReview, ReviewView mine,
			@Schema(requiredMode = REQUIRED) List<ReviewView> content, @Schema(requiredMode = REQUIRED) int page,
			@Schema(requiredMode = REQUIRED) int size, @Schema(requiredMode = REQUIRED) long totalElements,
			@Schema(requiredMode = REQUIRED) int totalPages) {
	}

	/**
	 * Un episodio o capítulo (ADR-121).
	 * @param average nota media de la comunidad; null sin votos
	 * @param mine voto de quien mira
	 */
	record ItemPartView(@Schema(requiredMode = REQUIRED) int number, Double average,
			@Schema(requiredMode = REQUIRED) long votes, Integer mine) {
	}

	/**
	 * @param label qué se vota («Episodio»); null si este item no se vota por partes
	 * @param total cuántos tiene; null si no se sabe
	 * @param count cuántos se enseñan en total
	 */
	record ItemPartsView(String label, String plural, Integer total,
			@Schema(requiredMode = REQUIRED) List<ItemPartView> parts, @Schema(requiredMode = REQUIRED) int page,
			@Schema(requiredMode = REQUIRED) int size, @Schema(requiredMode = REQUIRED) int count,
			@Schema(requiredMode = REQUIRED) int totalPages) {
	}

	record PartRatingRequest(@Schema(requiredMode = REQUIRED) Integer rating) {
	}

	/**
	 * @param rating nota de 1 a 10
	 * @param title opcional, hasta 150 caracteres
	 * @param body opcional, hasta 10000 caracteres
	 */
	record ReviewRequest(Integer rating, String title, String body, Boolean containsSpoilers) {
	}

	// --- Logros ------------------------------------------------------------------------------

	/** Métricas sobre las que se definen los logros. */
	enum Metric {

		/** Items en colección. */
		COLLECTION_SIZE,
		/** Items en wishlist. */
		WISHLIST_SIZE,
		/** Items con seguimiento {@code COMPLETED}. */
		COMPLETED,
		/** Reseñas escritas. */
		REVIEWS,
		/** Mensajes en comunidades (de cualquier hobby). */
		COMMUNITY_POSTS,
		/** Retos anuales cumplidos (ADR-102). */
		GOALS_REACHED,
		/** Sets del catálogo completados (ADR-116; los propios no cuentan). */
		SETS_COMPLETED

	}

	/**
	 * Logro de un usuario.
	 * @param hobby slug si es de un hobby
	 * @param progress valor actual de la métrica (solo para el propio usuario)
	 * @param unlockedAt null si aún no lo tiene
	 */
	record AchievementView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			String description, @Schema(requiredMode = REQUIRED) String icon, @Schema(requiredMode = REQUIRED) int points,
			String hobby, @Schema(requiredMode = REQUIRED) int threshold, Long progress, Instant unlockedAt, String frame) {
	}

	/**
	 * Logros de un usuario. A otros solo se les muestran los desbloqueados.
	 * @param total logros activos que puede conseguir
	 */
	record AchievementsView(@Schema(requiredMode = REQUIRED) int unlocked, @Schema(requiredMode = REQUIRED) int total,
			@Schema(requiredMode = REQUIRED) int points, @Schema(requiredMode = REQUIRED) List<AchievementView> achievements) {
	}

	/**
	 * Logro en administración.
	 * @param hobby slug; null = de todos los hobbies
	 * @param unlockedCount usuarios que lo tienen
	 */
	record AchievementAdminView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String code,
			String hobby, @Schema(requiredMode = REQUIRED) Map<String, String> name,
			@Schema(requiredMode = REQUIRED) Map<String, String> description, @Schema(requiredMode = REQUIRED) String icon,
			@Schema(requiredMode = REQUIRED) Metric metric, @Schema(requiredMode = REQUIRED) int threshold,
			@Schema(requiredMode = REQUIRED) int points, @Schema(requiredMode = REQUIRED) boolean active,
			@Schema(requiredMode = REQUIRED) int sortOrder, @Schema(requiredMode = REQUIRED) long unlockedCount) {
	}

	/**
	 * @param code mayúsculas, dígitos y _ (no se puede cambiar)
	 * @param hobby slug de un hobby activo; null = de todos
	 * @param threshold valor de la métrica a alcanzar (1-100000)
	 */
	record AchievementRequest(String code, String hobby, Map<String, String> name, Map<String, String> description,
			String icon, Metric metric, Integer threshold, Integer points, Boolean active, Integer sortOrder) {
	}

	// --- Estadísticas ------------------------------------------------------------------------

	record HobbyStatsView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String icon, String color, @Schema(requiredMode = REQUIRED) long collection,
			@Schema(requiredMode = REQUIRED) long wishlist, @Schema(requiredMode = REQUIRED) long tracked,
			@Schema(requiredMode = REQUIRED) long completed, @Schema(requiredMode = REQUIRED) long reviews) {
	}

	record CountView(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) long count) {
	}

	/**
	 * Colección (solo si el dueño la muestra).
	 * @param addedPerMonth últimos 12 meses ({@code yyyy-MM})
	 * @param completedPerYear años con items terminados
	 * @param personalRatings puntuación personal 1..10 (10 posiciones)
	 */
	record UserCollectionStatsView(@Schema(requiredMode = REQUIRED) long collection,
			@Schema(requiredMode = REQUIRED) long wishlist, @Schema(requiredMode = REQUIRED) long tracked,
			@Schema(requiredMode = REQUIRED) long completed, @Schema(requiredMode = REQUIRED) List<HobbyStatsView> hobbies,
			@Schema(requiredMode = REQUIRED) List<CountView> addedPerMonth,
			@Schema(requiredMode = REQUIRED) List<CountView> completedPerYear,
			@Schema(requiredMode = REQUIRED) List<Long> personalRatings) {
	}

	/** Importe en céntimos de una moneda. */
	record MoneyAmountView(@Schema(requiredMode = REQUIRED) String currency, @Schema(requiredMode = REQUIRED) long cents) {
	}

	record HobbyValueView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			@Schema(requiredMode = REQUIRED) List<MoneyAmountView> amounts) {
	}

	record MonthSpendView(@Schema(requiredMode = REQUIRED) String month,
			@Schema(requiredMode = REQUIRED) List<MoneyAmountView> amounts) {
	}

	/**
	 * Estadísticas avanzadas (feature {@code stats.advanced}, solo para el propio usuario).
	 * @param total lo pagado por lo que hay en la colección, por moneda
	 * @param spentPerMonth últimos 12 meses por fecha de compra (o de alta)
	 */
	record AdvancedStatsView(@Schema(requiredMode = REQUIRED) List<MoneyAmountView> total,
			@Schema(requiredMode = REQUIRED) List<HobbyValueView> valueByHobby,
			@Schema(requiredMode = REQUIRED) List<MonthSpendView> spentPerMonth) {
	}

	/**
	 * Estadísticas de un usuario.
	 * @param collection null si no la muestra a quien mira
	 * @param reviews nota media y reparto de sus reseñas
	 * @param advanced solo para el propio usuario con la feature {@code stats.advanced}
	 * @param advancedLocked el propio usuario no tiene la feature (para ofrecer Premium)
	 */
	record UserStatsView(@Schema(requiredMode = REQUIRED) String username, String displayName,
			@Schema(requiredMode = REQUIRED) boolean self, UserCollectionStatsView collection,
			@Schema(requiredMode = REQUIRED) RatingSummaryView reviews, @Schema(requiredMode = REQUIRED) int achievements,
			@Schema(requiredMode = REQUIRED) int points, AdvancedStatsView advanced,
			@Schema(requiredMode = REQUIRED) boolean advancedLocked) {
	}

}
