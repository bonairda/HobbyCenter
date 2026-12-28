package com.hobbycenter.collection.internal;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionStatsView;
import com.hobbycenter.collection.internal.CollectionDtos.FollowedHobbyView;
import com.hobbycenter.collection.internal.CollectionDtos.PublicUserItemView;
import com.hobbycenter.collection.internal.CollectionDtos.TrackingStateView;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemView;
import com.hobbycenter.entitlements.RequiresFeature;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

/** Colección, wishlist y seguimiento del usuario; hobbies que sigue; vistas públicas. */
@RestController
@RequestMapping("/api/v1")
class CollectionController {

	private final CollectionService service;

	private final RecommendationService recommendations;

	private final WishlistAlertService alerts;

	private final CollectionImportService importer;

	private final ValuationService valuation;

	private final BulkEditService bulk;

	private final ReleaseReminderService reminders;

	private final CardScanService scans;

	private final InventoryService inventory;

	CollectionController(CollectionService service, RecommendationService recommendations, WishlistAlertService alerts,
			CollectionImportService importer, ValuationService valuation,
			BulkEditService bulk, ReleaseReminderService reminders, CardScanService scans,
			InventoryService inventory) {
		this.inventory = inventory;
		this.scans = scans;
		this.reminders = reminders;
		this.bulk = bulk;
		this.valuation = valuation;
		this.importer = importer;
		this.alerts = alerts;
		this.service = service;
		this.recommendations = recommendations;
	}

	// --- Hobbies que sigo -----------------------------------------------------------

	@GetMapping("/me/hobbies")
	List<FollowedHobbyView> listFollowedHobbies() {
		return service.followedHobbies(CurrentUser.id());
	}

	@PutMapping("/me/hobbies/{slug}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void followHobby(@PathVariable String slug) {
		service.follow(CurrentUser.id(), slug);
	}

	@DeleteMapping("/me/hobbies/{slug}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unfollowHobby(@PathVariable String slug) {
		service.unfollow(CurrentUser.id(), slug);
	}

	/**
	 * Estados de seguimiento del hobby (configurables en su módulo TRACKING).
	 * @param type código de un tipo de contenido: solo sus estados, con sus nombres (ADR-163)
	 */
	@GetMapping("/hobbies/{slug}/tracking-states")
	List<TrackingStateView> listTrackingStates(@PathVariable String slug, @RequestParam(required = false) String type) {
		return service.trackingStates(slug, type);
	}

	// --- Mis items --------------------------------------------------------------------

	/**
	 * @param status código de estado de seguimiento, o {@code ANY} = con seguimiento
	 * @param sort {@code updated} (por defecto), {@code added}, {@code title},
	 * {@code priority}, {@code rating}
	 */
	/** Ids de mis items en colección y en wishlist (para marcar las tarjetas del catálogo). */
	record MyItemIdsView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) java.util.List<UUID> collection,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) java.util.List<UUID> wishlist,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED, description = "Estado de seguimiento por item") java.util.Map<UUID, String> tracking,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED, description = "Con recordatorio para cuando salgan (ADR-178)") java.util.List<UUID> reminders,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED, description = "Copias de lo que está repetido") java.util.Map<UUID, Integer> quantities,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED, description = "Leídas con el escáner, por revisar (ADR-214)") java.util.List<UUID> toReview) {
	}

	@GetMapping("/me/items/ids")
	MyItemIdsView listMyItemIds() {
		var rows = service.myItemIds(CurrentUser.id());
		return new MyItemIdsView(rows.get(true), rows.get(false), service.myTracking(CurrentUser.id()),
				reminders.of(CurrentUser.id()), service.myQuantities(CurrentUser.id()),
				scans.itemsToReview(CurrentUser.id()));
	}

	@GetMapping("/me/items")
	PageResponse<UserItemView> listMyItems(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section,
			@RequestParam(required = false) Boolean inCollection, @RequestParam(required = false) Boolean inWishlist,
			@RequestParam(required = false) String status, @RequestParam(required = false) String q,
			@Parameter(description = "Con al menos estas copias (2 = repetidos)") @RequestParam(required = false) Integer minQuantity,
			@Parameter(description = "Con estas copias como mucho") @RequestParam(required = false) Integer maxQuantity,
			@Parameter(description = "Con copias en ese idioma; NONE, sin idioma apuntado (cartas)") @RequestParam(required = false) String language,
			@Parameter(description = "Solo lo que se lleva a vender") @RequestParam(required = false) Boolean forSale,
			@Parameter(description = "Lo que se guarda ahí; NONE, sin ubicación (ADR-249)") @RequestParam(required = false) String location,
			@RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "24") int size) {
		return service.myItems(CurrentUser.id(),
				new CollectionService.MyItemsQuery(hobby, section, inCollection, inWishlist, status, q, minQuantity,
						maxQuantity, language, forSale, location, sort, page, size));
	}

	/** «Te puede interesar»: items de colecciones parecidas a la tuya (sin IA; ADR-064). */
	/** Los más coleccionados de un hobby (sin los que ya tiene quien mira). */
	@GetMapping("/items/popular")
	java.util.List<CollectionDtos.CollectionItemRef> listPopularItems(@RequestParam String hobby,
			@RequestParam(defaultValue = "12") int limit) {
		return recommendations.popular(hobby, CurrentUser.idIfPresent().orElse(null), limit);
	}

	@GetMapping("/me/recommendations")
	@RequiresFeature("recommendations")
	java.util.List<CollectionDtos.CollectionItemRef> listMyRecommendations(@RequestParam String hobby,
			@RequestParam(required = false) String section,
			@RequestParam(defaultValue = "8") int limit) {
		return recommendations.forUser(CurrentUser.id(), hobby, section, limit);
	}

	/** «No me interesa»: no se vuelve a proponer. */
	@PutMapping("/me/recommendations/{itemId}/dismissed")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void dismissRecommendation(@PathVariable UUID itemId) {
		recommendations.dismiss(CurrentUser.id(), itemId);
	}

	@DeleteMapping("/me/recommendations/{itemId}/dismissed")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void restoreRecommendation(@PathVariable UUID itemId) {
		recommendations.restore(CurrentUser.id(), itemId);
	}

	/** Cuánto tengo de cada hobby, de una vez: para elegir de cuál vender. */
	@GetMapping("/me/items/by-hobby")
	List<CollectionDtos.HobbyCountView> countMyItemsByHobby() {
		return service.countByHobby(CurrentUser.id());
	}

	@GetMapping("/me/items/stats")
	CollectionStatsView getMyItemStats(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section) {
		return service.stats(CurrentUser.id(), hobby, section);
	}

	@GetMapping(value = "/me/items/export", produces = "text/csv")
	@RequiresFeature("collection.export_csv")
	@ApiResponse(responseCode = "200", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
	ResponseEntity<byte[]> exportMyItems(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section) {
		byte[] csv = service.exportCsv(CurrentUser.id(), hobby, section).getBytes(StandardCharsets.UTF_8);
		String filename = "hobbycenter-" + (hobby == null || hobby.isBlank() ? "coleccion" : hobby) + ".csv";
		return ResponseEntity.ok()
			.contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
			.body(csv);
	}

	/** «¿Qué toca ahora?»: algo de lo pendiente o en pausa; 204 si no hay nada que empezar (ADR-336). */
	@GetMapping("/me/items/next")
	ResponseEntity<UserItemView> pickMyNextItem(@RequestParam String hobby, @RequestParam(required = false) String section,
			@Parameter(description = "Lo último propuesto") @RequestParam(required = false) UUID not) {
		return service.nextUp(CurrentUser.id(), hobby, section, not)
			.map(ResponseEntity::ok)
			.orElseGet(() -> ResponseEntity.noContent().build());
	}

	/** Lo que tengo en un hobby, con su foto, su estado y lo que vale: para el inventario en PDF (ADR-339). */
	@GetMapping("/me/items/inventory")
	@RequiresFeature("collection.export_csv")
	InventoryService.InventoryView getMyInventory(@RequestParam String hobby,
			@RequestParam(required = false) String section) {
		return inventory.of(CurrentUser.id(), service.rows(CurrentUser.id(), hobby, section));
	}

	/** Mi relación con un item ({@code exists: false} si aún no hay). */
	@GetMapping("/me/items/{itemId}")
	UserItemView getMyItem(@PathVariable UUID itemId) {
		return service.myItem(CurrentUser.id(), itemId);
	}

	/** Apunta por dónde voy (episodio, capítulo, tomo); empieza o termina el seguimiento si toca (ADR-121). */
	@PutMapping("/me/items/{itemId}/progress")
	UserItemView saveMyItemProgress(@PathVariable UUID itemId,
			@jakarta.validation.Valid @RequestBody CollectionDtos.ProgressRequest request) {
		return service.saveProgress(CurrentUser.id(), itemId, request.unit(), request.value());
	}

	@PutMapping("/me/items/{itemId}")
	UserItemView saveMyItem(@PathVariable UUID itemId, @RequestBody UserItemRequest request,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
		return service.saveByHand(CurrentUser.id(), itemId, request, true, version(ifMatch));
	}

	@PatchMapping("/me/items/{itemId}")
	UserItemView patchMyItem(@PathVariable UUID itemId, @RequestBody UserItemRequest request,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
		return service.saveByHand(CurrentUser.id(), itemId, request, false, version(ifMatch));
	}

	@DeleteMapping("/me/items/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeMyItem(@PathVariable UUID itemId) {
		service.remove(CurrentUser.id(), itemId);
	}

	// --- Valor (ADR-100) -------------------------------------------------------------------

	/** @param basis SALES (ventas de los últimos 90 días) o ASKING (lo que se pide ahora) */
	record ValueEstimateView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long valueCents,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String currency,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String basis,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int samples) {
	}

	record WeekPriceView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) java.time.LocalDate week,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long medianCents,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int samples) {
	}

	/** @param days lo que ha valido, cada vez que ha cambiado (ADR-194) */
	record PriceHistoryView(ValueEstimateView estimate,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String currency,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<WeekPriceView> weeks,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<DayValueView> days) {
	}

	record DayValueView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) java.time.LocalDate day,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long valueCents) {
	}

	/** @param valuedItems copias con precio conocido; {@code purchaseCents}: lo que pagaste por ellas (si lo anotaste) */
	record CollectionValueView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long valueCents,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String currency,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int valuedItems,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int totalItems,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) long purchaseCents,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<DayValueView> history) {
	}

	/** Histórico de precio de un item (ventas por semana del último año) y su valor estimado. */
	@GetMapping("/items/{itemId}/price-history")
	PriceHistoryView getItemPriceHistory(@PathVariable UUID itemId) {
		ValuationService.History h = valuation.history(itemId);
		ValuationService.Estimate e = h.estimate();
		return new PriceHistoryView(e == null ? null : new ValueEstimateView(e.valueCents(), e.currency(), e.basis(), e.samples()),
				h.currency(), h.weeks().stream().map(w -> new WeekPriceView(w.week(), w.medianCents(), w.samples())).toList(),
				valuation.priceDays(List.of(itemId)).getOrDefault(itemId, List.of())
					.stream()
					.filter(p -> p.currency().equals(h.currency()))
					.map(p -> new DayValueView(p.day(), p.cents()))
					.toList());
	}

	/** Valor estimado de mi colección (de un hobby o de toda) y cómo ha cambiado. */
	@GetMapping("/me/items/value")
	CollectionValueView getMyCollectionValue(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section) {
		java.util.UUID me = CurrentUser.id();
		boolean all = hobby == null || hobby.isBlank();
		ValuationService.CollectionValue v = valuation.collectionValue(me, service.rows(me, hobby, section), all);
		return new CollectionValueView(v.valueCents(), v.currency(), v.valuedItems(), v.totalItems(), v.purchaseCents(),
				all ? v.history().stream().map(d -> new DayValueView(d.day(), d.valueCents())).toList() : List.of());
	}

	// --- Edición en bloque (ADR-105) ------------------------------------------------------

	/**
	 * @param action STATUS, ADD_TO_LIST, VISIBILITY, FOR_TRADE, FOR_SALE, ATTRIBUTE, LANGUAGE, REMOVE_FROM_COLLECTION,
	 * REMOVE_FROM_WISHLIST o REMOVE; los demás campos según la acción
	 */
	record BulkEditRequest(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> itemIds,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BulkEditService.Action action, String trackingStatus,
			UUID listId, String visibility, Boolean forTrade, String attributeName, String attributeValue,
			String language, Boolean forSale, String location) {
	}

	record BulkFailureView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID itemId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String error) {
	}

	record BulkOutcomeView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int done,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<BulkFailureView> failures) {
	}

	/** @param to nombre nuevo; vacío, deja sin ubicación lo que se guardaba ahí */
	record LocationRename(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String from,
			String to) {
	}

	/** Cambia el nombre de un sitio en todo lo que se guarda en él (ADR-249). */
	@PutMapping("/me/items/locations")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void renameMyLocation(@RequestBody LocationRename r) {
		service.renameLocation(CurrentUser.id(), r.from(), r.to());
	}

	/** La misma acción sobre varios de mis items (hasta 500); los fallos vuelven con su item. */
	@PostMapping("/me/items/bulk")
	BulkOutcomeView bulkEditMyItems(@RequestBody BulkEditRequest r) {
		BulkEditService.Outcome o = bulk.apply(CurrentUser.id(), new BulkEditService.Request(r.itemIds(), r.action(),
				r.trackingStatus(), r.listId(), r.visibility(), r.forTrade(), r.attributeName(), r.attributeValue(),
				r.language(), r.forSale(), r.location()));
		return new BulkOutcomeView(o.done(),
				o.failures().stream().map(f -> new BulkFailureView(f.itemId(), f.error())).toList());
	}

	// --- Importar (ADR-096) --------------------------------------------------------------

	/**
	 * @param csv el fichero (CSV propio o exportación de otra app; el XML de MyAnimeList también)
	 * @param format AUTO (por defecto), CSV, GOODREADS, LETTERBOXD, LETTERBOXD_WATCHLIST, BGG o MAL (ADR-105)
	 */
	record CollectionImportRequest(@jakarta.validation.constraints.NotBlank String hobby,
			@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2_000_000) String csv,
			ForeignFormats.Format format, String section) {
	}

	record ImportCandidateView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) UUID itemId,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String title,
			String contentType, String coverUrl, String detail) {
	}

	/** @param match MATCHED, DOUBTFUL, NEW (se añade al catálogo con {@code externalId}) o NOT_FOUND; {@code error}: la fila no se puede leer (p. ej. invalid-quantity) */
	record ImportPreviewRowView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int line,
			String title, String code,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String match,
			ImportCandidateView candidate, UserItemRequest data, String error, String externalId) {
	}

	record ImportPreviewView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int total,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int matched,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int doubtful,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int notFound,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int invalid,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<ImportPreviewRowView> rows,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED, description = "Formato reconocido") String source,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int toAdd) {
	}

	/** @param externalId en lugar de {@code itemId}, en las filas NEW (hasta 20 por petición) */
	record ImportApplyRowRequest(UUID itemId, UserItemRequest data, String externalId) {
	}

	/**
	 * @param source la web de la lista, si hay filas NEW
	 * @param toCollection poner también en la colección lo visto o leído que se pueda tener
	 */
	record CollectionImportApplyRequest(List<ImportApplyRowRequest> rows, String source, Boolean toCollection) {
	}

	record ImportListSourceView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String code,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String name,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String hobby) {
	}

	/** @param username nombre de usuario en esa web, o la dirección de su perfil */
	record ImportListRequest(@jakarta.validation.constraints.NotBlank String hobby,
			@jakarta.validation.constraints.NotBlank String source,
			@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 200) String username) {
	}

	record ImportRowErrorView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int index,
			UUID itemId,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String error) {
	}

	record CollectionImportResultView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) int saved,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) List<ImportRowErrorView> errors) {
	}

	/** Lee un CSV y empareja cada fila con el catálogo del hobby (no guarda nada). */
	@PostMapping("/me/items/import/preview")
	ImportPreviewView previewCollectionImport(@jakarta.validation.Valid @RequestBody CollectionImportRequest r) {
		CurrentUser.id();
		return view(importer.preview(r.hobby(), r.section(), r.csv(), r.format()));
	}

	/** Webs de las que puedo traer mi lista en ese hobby (ADR-135); sin hobby, las de todos. */
	@GetMapping("/me/items/import/sources")
	List<ImportListSourceView> listImportSources(@RequestParam(required = false) String hobby) {
		CurrentUser.id();
		return importer.allListSources()
			.stream()
			.filter(s -> hobby == null || s.hobby().equals(hobby))
			.map(s -> new ImportListSourceView(s.code(), s.name(), s.hobby()))
			.toList();
	}

	/** Tipos de contenido de los que aún tiene sentido ofrecerme traer mis datos (ADR-352); vacío: no preguntar. */
	@GetMapping("/me/items/import/pending")
	List<String> listPendingImports(@RequestParam String hobby, @RequestParam(required = false) String section) {
		return importer.pendingImports(CurrentUser.id(), hobby, section);
	}

	record ImportOfferRequest(@jakarta.validation.constraints.NotBlank String hobby, String section) {
	}

	/** «Ahora no»: no volver a ofrecerlo ahí, en ningún dispositivo. */
	@PostMapping("/me/items/import/dismiss")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void dismissImportOffer(@jakarta.validation.Valid @RequestBody ImportOfferRequest r) {
		importer.dismissOffer(CurrentUser.id(), r.hobby(), r.section());
	}

	/** Lee mi lista pública de otra web y la empareja con el catálogo (no guarda nada). */
	@PostMapping("/me/items/import/list-preview")
	ImportPreviewView previewListImport(@jakarta.validation.Valid @RequestBody ImportListRequest r) {
		return view(importer.previewList(CurrentUser.id(), r.hobby(), r.source(), r.username()));
	}

	private static ImportPreviewView view(CollectionImportService.Preview p) {
		return new ImportPreviewView(p.total(), p.matched(), p.doubtful(), p.notFound(), p.invalid(), p.rows()
			.stream()
			.map(x -> new ImportPreviewRowView(x.line(), x.title(), x.code(), x.match().name(),
					x.candidate() == null ? null
							: new ImportCandidateView(x.candidate().itemId(), x.candidate().title(),
									x.candidate().contentType(), x.candidate().coverUrl(), x.candidate().detail()),
					x.data(), x.error(), x.externalId()))
			.toList(), p.source(), p.toAdd());
	}

	/** Guarda las filas confirmadas (se mezclan con lo que ya tuvieras de cada item). */
	@PostMapping("/me/items/import")
	CollectionImportResultView applyCollectionImport(@RequestBody CollectionImportApplyRequest r) {
		CollectionImportService.Result result = importer.apply(CurrentUser.id(),
				r.rows() == null ? List.of()
						: r.rows().stream().map(x -> new CollectionImportService.ApplyRow(x.itemId(), x.data(), x.externalId())).toList(),
				r.source(), Boolean.TRUE.equals(r.toCollection()));
		return new CollectionImportResultView(result.saved(),
				result.errors().stream().map(e -> new ImportRowErrorView(e.index(), e.itemId(), e.error())).toList());
	}

	/** @param maxPriceCents avisar solo por debajo de este precio (null: siempre) */
	record WishlistAlertView(@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) boolean enabled,
			Integer maxPriceCents,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED) String currency) {
	}

	record WishlistAlertRequest(boolean enabled, Integer maxPriceCents, String currency) {
	}

	/** Alerta de la lista de deseos para un item (ADR-095); sin ajustes, avisa siempre. */
	@GetMapping("/me/items/{itemId}/wishlist-alert")
	WishlistAlertView getMyWishlistAlert(@PathVariable UUID itemId) {
		WishlistAlertService.Settings s = alerts.settings(CurrentUser.id(), itemId);
		return new WishlistAlertView(s.enabled(), s.maxPriceCents(), s.currency());
	}

	@PutMapping("/me/items/{itemId}/wishlist-alert")
	WishlistAlertView saveMyWishlistAlert(@PathVariable UUID itemId, @RequestBody WishlistAlertRequest r) {
		WishlistAlertService.Settings s = alerts.save(CurrentUser.id(), itemId, r.enabled(), r.maxPriceCents(),
				r.currency());
		return new WishlistAlertView(s.enabled(), s.maxPriceCents(), s.currency());
	}

	/** «Avísame cuando salga» un item que todavía no ha salido (ADR-178). */
	@PutMapping("/me/items/{itemId}/release-reminder")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void addReleaseReminder(@PathVariable UUID itemId) {
		reminders.remind(CurrentUser.id(), itemId);
	}

	@DeleteMapping("/me/items/{itemId}/release-reminder")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeReleaseReminder(@PathVariable UUID itemId) {
		reminders.forget(CurrentUser.id(), itemId);
	}

	// --- Público ------------------------------------------------------------------------

	@GetMapping("/users/{username}/collection")
	PageResponse<PublicUserItemView> getUserCollection(@PathVariable String username,
			@RequestParam(required = false) String hobby, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "24") int size) {
		return service.publicShelf(username, CurrentUser.idIfPresent(), CollectionService.Shelf.COLLECTION, hobby,
				page, size);
	}

	@GetMapping("/users/{username}/wishlist")
	PageResponse<PublicUserItemView> getUserWishlist(@PathVariable String username,
			@RequestParam(required = false) String hobby, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "24") int size) {
		return service.publicShelf(username, CurrentUser.idIfPresent(), CollectionService.Shelf.WISHLIST, hobby, page,
				size);
	}

	private static Integer version(String ifMatch) {
		if (ifMatch == null || ifMatch.isBlank()) {
			return null;
		}
		try {
			return Integer.valueOf(ifMatch.trim().replaceFirst("^W/", "").replace("\"", ""));
		}
		catch (NumberFormatException ex) {
			throw ApiException.badRequest("invalid-if-match", "If-Match must be the version");
		}
	}

}
