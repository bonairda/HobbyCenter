package com.hobbycenter.dashboard.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Peticiones y respuestas de la API de Dashboard (Documentacion/05-api-rest.md#dashboard). */
final class DashboardDtos {

	private DashboardDtos() {
	}

	/**
	 * @param templateId opcional: copia los widgets de la plantilla (los no disponibles se omiten)
	 * @param copyOf opcional: lo mismo, de un panel público de otra persona (ADR-200)
	 */
	record CreateDashboardRequest(@NotBlank @Size(max = 80) String name, String hobby, String part, UUID templateId,
			UUID copyOf) {
	}

	/**
	 * Widget en el orden de colocación. {@code id} de un widget ya guardado para
	 * conservarlo; null = nuevo. La posición (x, y) la calcula el servidor.
	 */
	record WidgetPlacement(UUID id, @NotBlank String widget, int w, int h, Map<String, Object> config) {
	}

	/**
	 * Guarda el dashboard entero. {@code version}: la leída (409 si alguien lo cambió).
	 * @param part categoría del hobby (un juego de cartas, el manga…; ADR-245)
	 */
	record DashboardRequest(@NotBlank @Size(max = 80) String name, String hobby, String part, Dashboard.Visibility visibility,
			boolean isDefault, String theme, Integer version,
			@NotNull @Size(max = 60) List<@Valid WidgetPlacement> widgets) {
	}

	record ShareTemplateRequest(@NotBlank @Size(max = 80) String name, @Size(max = 300) String description) {
	}

	record WidgetPreviewRequest(@NotBlank String widget, String hobby, String part, Map<String, Object> config) {
	}

	/**
	 * @param hobby lo que mira este widget: lo del panel o lo de la sección en la que está (ADR-245), con su
	 * categoría ({@code part}); null = todos los hobbies
	 */
	record DashboardWidgetView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String widget,
			@Schema(requiredMode = REQUIRED) String name, @Schema(requiredMode = REQUIRED) int x,
			@Schema(requiredMode = REQUIRED) int y, @Schema(requiredMode = REQUIRED) int w,
			@Schema(requiredMode = REQUIRED) int h, @Schema(requiredMode = REQUIRED) Map<String, Object> config,
			String hobby, String hobbyName, String hobbyColor, String part, String partName) {
	}

	/**
	 * @param themeAccent color de acento del tema (null = el del hobby o el de la app)
	 * @param themeTokens resto de tokens del tema: superficie clara y oscura, radio y cabecera
	 * @param mine lo está viendo su dueño
	 * @param myCopy la copia que ya tiene quien mira (null = ninguna)
	 */
	record DashboardView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String hobby, String hobbyName, String hobbyColor, String part, String partName,
			@Schema(requiredMode = REQUIRED) String visibility,
			@Schema(requiredMode = REQUIRED) boolean isDefault, String theme, String themeAccent,
			@Schema(requiredMode = REQUIRED) Map<String, Object> themeTokens,
			@Schema(requiredMode = REQUIRED) boolean mine, @Schema(requiredMode = REQUIRED) String ownerUsername,
			String ownerDisplayName, @Schema(requiredMode = REQUIRED) int version,
			@Schema(requiredMode = REQUIRED) List<DashboardWidgetView> widgets, Instant updatedAt,
			@Schema(requiredMode = REQUIRED) DashboardRatingView rating, UUID myCopy) {
	}

	/** @param average de 1 a 5, con un decimal (0 sin votos); {@code mine}: lo que ha puesto quien mira */
	record DashboardRatingView(@Schema(requiredMode = REQUIRED) double average, @Schema(requiredMode = REQUIRED) int count,
			Integer mine) {
	}

	record DashboardRatingRequest(@jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(5) int stars) {
	}

	/** Alguien con paneles públicos, para filtrar por persona. */
	record SharedDashboardOwnerView(@Schema(requiredMode = REQUIRED) String username,
			@Schema(requiredMode = REQUIRED) String displayName, @Schema(requiredMode = REQUIRED) int count) {
	}

	/** Un panel público de otra persona, para verlo o copiarlo. {@code widgets}: sus nombres, en orden; {@code myCopy}: mi copia, si ya la tengo. */
	record SharedDashboardView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String hobby, String hobbyName, @Schema(requiredMode = REQUIRED) String ownerUsername,
			@Schema(requiredMode = REQUIRED) String ownerDisplayName, @Schema(requiredMode = REQUIRED) List<String> widgets,
			@Schema(requiredMode = REQUIRED) DashboardRatingView rating, UUID myCopy) {
	}

	record DashboardSummaryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String hobby, String hobbyName, String part, String partName, @Schema(requiredMode = REQUIRED) String visibility,
			@Schema(requiredMode = REQUIRED) boolean isDefault, @Schema(requiredMode = REQUIRED) int widgetCount,
			Instant updatedAt) {
	}

	/** @param unavailable INACTIVE, MODULE_DISABLED o ENTITLEMENT_REQUIRED; null = se puede añadir */
	record WidgetOptionView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			String module, @Schema(requiredMode = REQUIRED) Map<String, Object> configSchema,
			@Schema(requiredMode = REQUIRED) int defaultW, @Schema(requiredMode = REQUIRED) int defaultH,
			@Schema(requiredMode = REQUIRED) int minW, @Schema(requiredMode = REQUIRED) int minH, String unavailable) {
	}

	record ThemeOptionView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			String accent, @Schema(requiredMode = REQUIRED) boolean available) {
	}

	record TemplateView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			String description, String hobby, @Schema(requiredMode = REQUIRED) List<String> widgets,
			String authorUsername, @Schema(requiredMode = REQUIRED) boolean system,
			@Schema(requiredMode = REQUIRED) boolean isPublic, Instant createdAt,
			@Schema(requiredMode = REQUIRED, description = "Compartida por un usuario y aún sin revisar") boolean pendingReview) {
	}

	record TemplateVisibilityRequest(boolean isPublic) {
	}

	// --- Datos de widgets -------------------------------------------------------------

	enum WidgetState {

		/** Con datos. */
		OK,
		/** La sección es privada para quien mira (ADR-038). */
		PRIVATE,
		/** El widget ya no está disponible (módulo, catálogo o entitlement). */
		UNAVAILABLE

	}

	record MoneyView(@Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) long amountCents) {
	}

	/** @param wishlistCount null si la wishlist no es visible; values vacío en vista pública */
	record SummaryData(@Schema(requiredMode = REQUIRED) long collectionCount,
			@Schema(requiredMode = REQUIRED) long totalQuantity, Long wishlistCount,
			@Schema(requiredMode = REQUIRED) long trackedCount, @Schema(requiredMode = REQUIRED) long hobbyCount,
			@Schema(requiredMode = REQUIRED) List<MoneyView> values) {
	}

	record WidgetItemView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) String contentType,
			String coverUrl, Integer wishlistPriority, String trackingStatus, Integer progressPercent,
			Instant since) {
	}

	record StatusCountView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String label,
			@Schema(requiredMode = REQUIRED) long count) {
	}

	record HobbyChipView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String icon, String color) {
	}

	/**
	 * Datos de un widget; solo viene relleno el campo que usa su tipo: {@code summary}
	 * (COLLECTION_SUMMARY), {@code items} (NOW_PLAYING, WISHLIST_TOP, RECENTLY_ADDED),
	 * {@code statuses} (TRACKING_STATS), {@code hobbies} (MY_HOBBIES) o {@code text}
	 * (NOTE).
	 * @param statusLabel nombre del estado que muestra NOW_PLAYING («Jugando», «Viendo»…): hace de título (ADR-172)
	 */
	/**
	 * @param activities widget MY_ACTIVITY
	 * @param communities widget MY_COMMUNITIES
	 */
	record WidgetDataView(@Schema(requiredMode = REQUIRED) String widget,
			@Schema(requiredMode = REQUIRED) WidgetState state, SummaryData summary, List<WidgetItemView> items,
			String statusLabel, List<StatusCountView> statuses, List<HobbyChipView> hobbies, String text,
			List<WidgetActivityView> activities, List<WidgetCommunityView> communities, List<WidgetNewsView> news,
			List<WidgetAchievementView> achievements, List<WidgetGoalView> goals, WidgetMoneyView money) {

		WidgetDataView(String widget, WidgetState state, SummaryData summary, List<WidgetItemView> items,
				String statusLabel, List<StatusCountView> statuses, List<HobbyChipView> hobbies, String text,
				List<WidgetActivityView> activities, List<WidgetCommunityView> communities, List<WidgetNewsView> news,
				List<WidgetAchievementView> achievements, List<WidgetGoalView> goals) {
			this(widget, state, summary, items, statusLabel, statuses, hobbies, text, activities, communities, news,
					achievements, goals, null);
		}

		static WidgetDataView money(String widget, WidgetMoneyView money) {
			return new WidgetDataView(widget, WidgetState.OK, null, null, null, null, null, null, null, null, null, null,
					null, money);
		}

		WidgetDataView(String widget, WidgetState state, SummaryData summary, List<WidgetItemView> items,
				String statusLabel, List<StatusCountView> statuses, List<HobbyChipView> hobbies, String text,
				List<WidgetActivityView> activities, List<WidgetCommunityView> communities, List<WidgetNewsView> news,
				List<WidgetAchievementView> achievements) {
			this(widget, state, summary, items, statusLabel, statuses, hobbies, text, activities, communities, news,
					achievements, null);
		}

		WidgetDataView(String widget, WidgetState state, SummaryData summary, List<WidgetItemView> items,
				String statusLabel, List<StatusCountView> statuses, List<HobbyChipView> hobbies, String text) {
			this(widget, state, summary, items, statusLabel, statuses, hobbies, text, null, null, null, null, null);
		}

		WidgetDataView(String widget, WidgetState state, List<WidgetActivityView> activities,
				List<WidgetCommunityView> communities, List<WidgetNewsView> news) {
			this(widget, state, null, null, null, null, null, null, activities, communities, news, null);
		}

		static WidgetDataView empty(String widget, WidgetState state) {
			return new WidgetDataView(widget, state, null, null, null, null, null, null, null, null, null, null);
		}

	}

	/**
	 * Entrada del widget «Noticias».
	 * @param url enlace a la noticia original
	 * @param hobby slug del hobby
	 */
	record WidgetNewsView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String url, String imageUrl, @Schema(requiredMode = REQUIRED) String source,
			String hobby, @Schema(requiredMode = REQUIRED) Instant publishedAt) {
	}

	/** Entrada del widget «Logros» (nombre ya resuelto al idioma de quien mira). */
	record WidgetAchievementView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			@Schema(requiredMode = REQUIRED) String icon, @Schema(requiredMode = REQUIRED) int points,
			@Schema(requiredMode = REQUIRED) Instant unlockedAt) {
	}

	/** Entrada del widget «Mis comunidades». */
	record WidgetCommunityView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			@Schema(requiredMode = REQUIRED) String visibility, @Schema(requiredMode = REQUIRED) int memberCount,
			@Schema(requiredMode = REQUIRED) String role, String avatarUrl, Instant lastPostAt) {
	}

	/** Entrada del widget «Mi actividad». */
	record WidgetActivityView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String verb,
			String objectTitle, String statusLabel, UUID itemId, String hobby, String coverUrl,
			@Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	/** Widgets SPENDING y COLLECTION_VALUE (ADR-194). @param previousCents el mismo tramo del periodo anterior */
	record WidgetMoneyView(@Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) String period, @Schema(requiredMode = REQUIRED) long spentCents,
			@Schema(requiredMode = REQUIRED) long previousCents, @Schema(requiredMode = REQUIRED) long valueCents,
			Long valueChangeCents, @Schema(requiredMode = REQUIRED) long paidCents,
			@Schema(requiredMode = REQUIRED) List<WidgetMoneyPointView> points) {
	}

	record WidgetMoneyPointView(@Schema(requiredMode = REQUIRED) java.time.LocalDate start,
			@Schema(requiredMode = REQUIRED) long spentCents, Long valueCents) {
	}

	/** Reto anual (widget «Mis retos», ADR-102). @param hobbyName null si es de todos los hobbies */
	record WidgetGoalView(@Schema(requiredMode = REQUIRED) String metric, String label, String hobby, String hobbyName,
			@Schema(requiredMode = REQUIRED) int target, @Schema(requiredMode = REQUIRED) long progress,
			java.time.Instant reachedAt) {
	}

}
