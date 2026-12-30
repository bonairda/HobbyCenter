package com.hobbycenter.content.internal;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.configuration.AttributeValidator;
import com.hobbycenter.configuration.AttributeValidator.ValidationError;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.PublishedSchema;
import com.hobbycenter.content.ContentEvents.ItemDeleted;
import com.hobbycenter.content.ContentEvents.ItemMerged;
import com.hobbycenter.content.ContentEvents.ItemProposed;
import com.hobbycenter.content.ContentEvents.ItemPublished;
import com.hobbycenter.content.ContentEvents.ItemRejected;
import com.hobbycenter.content.ContentEvents.ItemUpdated;
import com.hobbycenter.content.ItemImporter;
import com.hobbycenter.content.internal.ItemDtos.CreateItemRequest;
import com.hobbycenter.content.internal.ItemDtos.FacetValueView;
import com.hobbycenter.content.internal.ItemDtos.FacetView;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.content.internal.ItemDtos.ItemDetailView;
import com.hobbycenter.content.internal.ItemDtos.ItemImageRequest;
import com.hobbycenter.content.internal.ItemDtos.ItemRelationView;
import com.hobbycenter.content.internal.ItemDtos.ItemSuggestionView;
import com.hobbycenter.content.internal.ItemDtos.PendingCountView;
import com.hobbycenter.content.internal.ItemDtos.UpdateItemRequest;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.shared.admin.AdminActionRecorded;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.HobbyCount;
import com.hobbycenter.shared.web.GlobalExceptionHandler.FieldErrorItem;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Casos de uso del catálogo: búsqueda pública, propuestas de usuarios, creación y
 * edición por administración, moderación y relaciones.
 */
@Service
@Transactional
class ItemService {

	static final String WRITE = "content.item.write";

	static final String MODERATE = "content.item.moderate";

	static final String PROPOSE = "content.propose";

	static final String PROPOSALS_PER_DAY = "content.max_proposals_per_day";

	private static final int MAX_IMAGES = 20;

	private final ItemRepository items;

	private final ItemRelationRepository relations;

	private final ItemSearch search;

	private final ItemViews views;

	private final HobbyCatalog catalog;

	private final AttributeValidator validator;

	private final FileCatalog files;

	private final EntitlementService entitlements;

	private final ApplicationEventPublisher events;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final CardSets cardSets;

	private final SetEditService setEdits;

	ItemService(ItemRepository items, ItemRelationRepository relations, ItemSearch search, ItemViews views,
			HobbyCatalog catalog, AttributeValidator validator, FileCatalog files, EntitlementService entitlements,
			ApplicationEventPublisher events, JdbcClient jdbc, Clock clock, CardSets cardSets,
			SetEditService setEdits) {
		this.items = items;
		this.relations = relations;
		this.search = search;
		this.views = views;
		this.catalog = catalog;
		this.validator = validator;
		this.files = files;
		this.entitlements = entitlements;
		this.events = events;
		this.jdbc = jdbc;
		this.clock = clock;
		this.cardSets = cardSets;
		this.setEdits = setEdits;
	}

	// --- Lectura pública --------------------------------------------------------

	/** Parámetros de la búsqueda pública ({@code GET /items}). */
	record PublicQuery(String hobby, String type, String q, String category, String tag, List<String> attr,
			String sort, int page, int size, ItemSearch.Released released) {
	}

	@Transactional(readOnly = true)
	private PublicSearch publicSearch(PublicQuery query) {
		List<ContentTypeSummary> publicTypes = catalog.publicContentTypes();
		UUID hobbyId = null;
		UUID typeId = null;
		PublishedSchema schema = null;
		Set<UUID> categoryIds = null;
		UUID tagId = null;
		if (has(query.hobby())) {
			hobbyId = catalog.activeHobby(query.hobby()).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		}
		if (has(query.type())) {
			UUID hobby = requireHobby(hobbyId, "type");
			ContentTypeSummary type = publicTypes.stream()
				.filter(t -> t.hobbyId().equals(hobby) && t.code().equals(query.type()))
				.findFirst()
				.orElseThrow(() -> ApiException.notFound("Content type"));
			typeId = type.id();
			schema = catalog.publishedSchema(typeId).orElseThrow(() -> ApiException.notFound("Schema"));
		}
		if (has(query.category())) {
			categoryIds = categoryWithDescendants(requireHobby(hobbyId, "category"), query.category());
		}
		if (has(query.tag())) {
			UUID hobby = requireHobby(hobbyId, "tag");
			tagId = catalog.tags(hobby)
				.stream()
				.filter(t -> t.slug().equals(query.tag()))
				.findFirst()
				.map(HobbyCatalog.TagSummary::id)
				.orElse(Ids.NONE);
		}
		List<ItemSearch.AttrFilter> filters = parseFilters(query.attr(), schema);
		ItemSearch.Sort sort = publicSort(query, hobbyId);
		boolean ratingFallback = sort == ItemSearch.Sort.TITLE && has(query.sort()) && sort(query.sort(), false) == ItemSearch.Sort.RATING;
		ItemSearch.Criteria criteria = new ItemSearch.Criteria(publicTypes.stream().map(ContentTypeSummary::id).toList(),
				hobbyId, typeId, query.q(), categoryIds, tagId, filters, Set.of(Item.Status.PUBLISHED), null,
				sort, !ratingFallback && descending(query.sort()), page(query.page()),
				size(query.size()), priceOf(publicTypes, hobbyId, typeId),
				query.released());
		return new PublicSearch(criteria, schema);
	}

	/** Atributo de precio de lo que se busca: solo en un hobby o tipo que lo tenga (cartas). */
	private static String priceOf(List<ContentTypeSummary> types, UUID hobbyId, UUID typeId) {
		return types.stream()
			.filter(t -> hobbyId != null && t.hobbyId().equals(hobbyId) && (typeId == null || t.id().equals(typeId)))
			.map(ContentTypeSummary::priceAttribute)
			.filter(java.util.Objects::nonNull)
			.findFirst()
			.orElse(null);
	}

	private record PublicSearch(ItemSearch.Criteria criteria, PublishedSchema schema) {
	}

	@Transactional(readOnly = true)
	PageResponse<ItemCardView> searchPublic(PublicQuery query) {
		ItemSearch.Criteria criteria = publicSearch(query).criteria();
		return page(search.search(criteria), criteria, views::card);
	}

	/**
	 * Facetas del catálogo de un tipo: por cada atributo {@code filterable} de opciones
	 * (ENUM, MULTI_ENUM) o BOOLEAN, cuántos items publicados hay con cada valor según la
	 * búsqueda actual, y de cada cifra, entre qué valores están. Requiere {@code type}.
	 * @param keys solo estos atributos; null = todos
	 */
	@Transactional(readOnly = true)
	List<FacetView> facets(PublicQuery query, List<String> keys) {
		if (!has(query.type())) {
			throw ApiException.badRequest("validation", "type: required for facets");
		}
		PublicSearch ps = publicSearch(query);
		List<String> counted = new ArrayList<>();
		List<String> numeric = new ArrayList<>();
		for (AttributeDef def : ps.schema().attributes()) {
			if (def.filterable() && (keys == null || keys.isEmpty() || keys.contains(def.key()))) {
				switch (def.type()) {
					case ENUM, MULTI_ENUM, BOOLEAN -> counted.add(def.key());
					case INTEGER, DECIMAL, MONEY -> numeric.add(def.key());
					default -> {
					}
				}
			}
		}
		Map<String, Map<String, Long>> counts = search.facets(ps.criteria(), counted);
		Map<String, ItemSearch.Bounds> bounds = search.bounds(ps.criteria(), numeric);
		List<FacetView> out = new ArrayList<>();
		for (AttributeDef def : ps.schema().attributes()) {
			if (counted.contains(def.key())) {
				out.add(new FacetView(def.key(), counts.getOrDefault(def.key(), Map.of())
					.entrySet()
					.stream()
					.map(e -> new FacetValueView(e.getKey(), e.getValue()))
					.toList(), null, null));
			}
			else if (bounds.containsKey(def.key())) {
				ItemSearch.Bounds b = bounds.get(def.key());
				out.add(new FacetView(def.key(), List.of(), b.min(), b.max()));
			}
		}
		return out;
	}

	/** Items publicados por código de tipo en un hobby activo; los tipos sin items no aparecen. */
	@Transactional(readOnly = true)
	Map<String, Long> countByType(String hobby) {
		catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby"));
		Map<String, Long> out = new java.util.TreeMap<>();
		List<ContentTypeSummary> types = catalog.publicContentTypes().stream().filter(t -> t.hobbySlug().equals(hobby)).toList();
		if (types.isEmpty()) {
			return out;
		}
		Map<UUID, String> codes = types.stream().collect(java.util.stream.Collectors.toMap(ContentTypeSummary::id, ContentTypeSummary::code));
		jdbc.sql("""
				SELECT content_type_id, count(*) FROM items
				WHERE deleted_at IS NULL AND status = 'PUBLISHED' AND content_type_id IN (:types)
				GROUP BY content_type_id
				""")
			.param("types", codes.keySet())
			.query((rs, n) -> out.put(codes.get(rs.getObject(1, UUID.class)), rs.getLong(2)))
			.list();
		return out;
	}

	@Transactional(readOnly = true)
	List<ItemSuggestionView> autocomplete(String q, String hobby, String section, int limit) {
		UUID hobbyId = has(hobby)
				? catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id() : null;
		List<UUID> types = catalog.publicContentTypes().stream().map(ContentTypeSummary::id).toList();
		String attribute = CardSets.sectionAttribute(
				catalog.publicContentTypes().stream().filter(t -> t.hobbyId().equals(hobbyId)).toList(), section);
		List<UUID> ids = search.autocomplete(types, hobbyId, attribute, section, q, Math.clamp(limit, 1, 20));
		return views.inOrder(ids, items.findLive(ids), views::suggestion);
	}

	@Transactional(readOnly = true)
	ItemDetailView detail(UUID id) {
		Item item = visibleItem(id);
		return views.detail(item, relationViews(item.getId(), null), canEdit(item), canModerate());
	}

	@Transactional(readOnly = true)
	List<ItemRelationView> relationsOf(UUID id, ItemRelation.Type type) {
		Item item = visibleItem(id);
		return relationViews(item.getId(), type);
	}

	@Transactional(readOnly = true)
	PageResponse<ItemCardView> myProposals(UUID userId, String hobby, int page, int size) {
		UUID hobbyId = has(hobby)
				? catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id() : null;
		ItemSearch.Criteria criteria = new ItemSearch.Criteria(null, hobbyId, null, null, null, null, List.of(), Set.of(),
				userId, ItemSearch.Sort.CREATED_AT, true, page(page), size(size), null, ItemSearch.Released.ANY);
		return page(search.search(criteria), criteria, views::card);
	}

	@Transactional(readOnly = true)
	List<HobbyCount> myProposalsByHobby(UUID userId) {
		return HobbyCount.of(search.countByHobby(new ItemSearch.Criteria(null, null, null, null, null, null, List.of(),
				Set.of(), userId, ItemSearch.Sort.CREATED_AT, true, 0, 1, null, ItemSearch.Released.ANY)).entrySet(), catalog.hobbySlugs());
	}

	@Transactional(readOnly = true)
	List<HobbyCount> hobbiesMatching(String q) {
		if (!has(q) || q.strip().length() < 2) {
			return List.of();
		}
		List<HobbyCount> counts = HobbyCount.of(
				search.countByHobby(publicSearch(new PublicQuery(null, null, q, null, null, null, null, 0, 1,
						ItemSearch.Released.ANY)).criteria())
					.entrySet(),
				catalog.hobbySlugs());
		String best = autocomplete(q, null, null, 1).stream().map(ItemSuggestionView::hobby).findFirst().orElse(null);
		return counts.stream()
			.sorted(java.util.Comparator.comparing((HobbyCount c) -> !Objects.equals(c.hobby(), best))
				.thenComparing(HobbyCount::count, java.util.Comparator.reverseOrder()))
			.toList();
	}

	// --- Administración: listados -------------------------------------------------

	@Transactional(readOnly = true)
	PageResponse<ItemCardView> adminSearch(String hobby, String section, String type, String q,
			Set<Item.Status> statuses, String sort, int page, int size) {
		UUID hobbyId = null;
		UUID typeId = null;
		if (has(hobby)) {
			hobbyId = catalog.contentTypes()
				.stream()
				.filter(t -> t.hobbySlug().equals(hobby))
				.findFirst()
				.map(ContentTypeSummary::hobbyId)
				.orElse(Ids.NONE);
		}
		if (has(type)) {
			UUID hobbyFilter = requireHobby(hobbyId, "type");
			typeId = catalog.contentTypes()
				.stream()
				.filter(t -> t.hobbyId().equals(hobbyFilter) && t.code().equals(type))
				.findFirst()
				.map(ContentTypeSummary::id)
				.orElse(Ids.NONE);
		}
		List<ItemSearch.AttrFilter> inSection = List.of();
		String attribute = has(hobby) ? CardSets.sectionAttribute(
				catalog.contentTypes().stream().filter(t -> t.hobbySlug().equals(hobby)).toList(), section) : null;
		if (attribute != null) {
			inSection = List.of(new ItemSearch.AttrFilter(attribute, AttributeType.ENUM,
					CardSets.NO_SECTION.equals(section) ? ItemSearch.MISSING : List.of(section), null, null));
		}
		boolean pendingQueue = statuses.equals(Set.of(Item.Status.PENDING_REVIEW)) && !has(sort);
		ItemSearch.Criteria criteria = new ItemSearch.Criteria(null, hobbyId, typeId, q, null, null, inSection,
				statuses, null, pendingQueue ? ItemSearch.Sort.CREATED_AT : sort(sort, has(q)),
				!pendingQueue && descending(sort), page(page), size(size), null,
				ItemSearch.Released.ANY);
		return page(search.search(criteria), criteria, views::card);
	}
	/** Propuestas pendientes de cada hobby y sección. */
	@Transactional(readOnly = true)
	List<PendingCountView> pendingCounts() {
		List<PendingCountView> out = new ArrayList<>();
		catalog.contentTypes().stream().collect(Collectors.groupingBy(ContentTypeSummary::hobbySlug,
				LinkedHashMap::new, Collectors.toList())).forEach((hobby, types) -> {
					Map<String, Long> bySection = new LinkedHashMap<>();
					for (ContentTypeSummary t : types) {
						search.pending(t.id(), t.sectionAttribute()).forEach((s, n) -> bySection.merge(s, n, Long::sum));
					}
					bySection.forEach((s, n) -> out.add(new PendingCountView(hobby, s.isEmpty() ? null : s, n)));
				});
		return out;
	}


	// --- Escritura ----------------------------------------------------------------

	/** Propuesta de un usuario: queda en PENDING_REVIEW (ADR-033). */
	ItemDetailView propose(CreateItemRequest r) {
		UUID userId = CurrentUser.id();
		ContentTypeSummary type = catalog.contentType(r.hobby(), r.type())
			.filter(ContentTypeSummary::isPublic)
			.orElseThrow(() -> ApiException.notFound("Content type"));
		long recent = items.countProposalsSince(userId, clock.instant().minus(Duration.ofDays(1)));
		entitlements.requireBelowLimit(userId, PROPOSALS_PER_DAY, recent);
		Item item = new Item(type.hobbyId(), type.id(), uniqueSlug(type.id(), r.title()), Item.Origin.USER,
				Item.Status.PENDING_REVIEW);
		apply(item, type, data(type, r, false));
		events.publishEvent(new ItemProposed(item.getId(), item.getHobbyId(), item.getContentTypeId(), userId));
		return detailOf(item);
	}

	/** Alta directa por administración: publicada. El hobby puede no estar activo aún. */
	ItemDetailView createPublished(CreateItemRequest r) {
		UUID adminId = CurrentUser.id();
		ContentTypeSummary type = catalog.contentType(r.hobby(), r.type())
			.orElseThrow(() -> ApiException.notFound("Content type"));
		Item item = new Item(type.hobbyId(), type.id(), uniqueSlug(type.id(), r.title()), Item.Origin.ADMIN,
				Item.Status.PUBLISHED);
		apply(item, type, data(type, r, true));
		events.publishEvent(new ItemPublished(item.getId(), item.getHobbyId(), item.getContentTypeId(), adminId, adminId));
		return detailOf(item);
	}

	ItemDetailView update(UUID id, UpdateItemRequest r, Integer expectedVersion) {
		Item item = liveItem(id);
		if (!canEdit(item)) {
			throw ApiException.forbidden("forbidden", "You cannot edit this item");
		}
		checkVersion(item, expectedVersion);
		ContentTypeSummary type = typeOf(item);
		boolean staff = CurrentUser.hasAuthority(WRITE) || CurrentUser.hasAuthority(MODERATE);
		Item.Data current = currentData(item);
		Item.Data next = data(type, new CreateItemRequest(null, null, coalesce(r.title(), current.title()),
				coalesce(r.titleI18n(), current.titleI18n()), coalesce(r.description(), current.description()),
				coalesce(r.attributes(), current.attributes()), coalesce(r.releaseDate(), current.releaseDate()),
				Boolean.TRUE.equals(r.removeCover()) ? null : coalesce(r.coverFileId(), current.coverFileId()),
				coalesce(r.categoryIds(), List.copyOf(current.categoryIds())), r.tags() != null ? r.tags()
						: tagSlugs(item), r.images() != null ? r.images() : imageRequests(item),
				coalesce(r.descriptionI18n(), current.descriptionI18n())),
				staff);
		if (item.getStatus() == Item.Status.REJECTED && !staff) {
			item.resubmit();
		}
		apply(item, type, next);
		events.publishEvent(new ItemUpdated(item.getId(), CurrentUser.id()));
		return detailOf(item);
	}

	/** El autor retira su propuesta pendiente; administración borra cualquier item. */
	void delete(UUID id) {
		Item item = liveItem(id);
		boolean author = CurrentUser.idIfPresent().map(u -> u.equals(item.getCreatedBy())).orElse(false);
		boolean ownPending = author && item.getStatus() != Item.Status.PUBLISHED
				&& item.getStatus() != Item.Status.MERGED;
		if (!ownPending && !CurrentUser.hasAuthority(WRITE)) {
			throw ApiException.forbidden("forbidden", "You cannot delete this item");
		}
		item.markDeleted(clock.instant());
		events.publishEvent(new ItemDeleted(item.getId(), CurrentUser.id()));
	}

	// --- Importación (ItemImporter, ADR-043) ----------------------------------------

	/**
	 * Alta o actualización desde una integración. Los atributos que no pasan la
	 * validación del schema se descartan uno a uno en vez de rechazar el item.
	 */
	ItemImporter.ImportResult importItem(ItemImporter.ImportedItem r) {
		Item existing = r.existingId() == null ? null : items.findLive(r.existingId()).orElse(null);
		// Un item existente conserva su tipo aunque el proveedor lo reclasifique
		ContentTypeSummary type = existing != null ? typeOf(existing)
				: catalog.contentType(r.contentTypeId()).orElseThrow(() -> ApiException.notFound("Content type"));
		PublishedSchema schema = schemaOf(type);
		String title = r.title() == null ? "" : r.title().trim();
		if (title.isEmpty()) {
			throw ApiException.badRequest("validation", "title: required");
		}
		if (title.length() > 300) {
			title = title.substring(0, 300);
		}
		String description = r.description() == null || r.description().isBlank() ? null : r.description().trim();
		if (description != null && description.length() > 10_000) {
			description = description.substring(0, 10_000);
		}
		Map<String, Object> attributes = new LinkedHashMap<>(existing == null ? Map.of() : existing.getAttributes());
		if (r.attributes() != null) {
			r.attributes().forEach((k, v) -> {
				if (v == null || (v instanceof List<?> l && l.isEmpty())) {
					attributes.remove(k);
				}
				else {
					attributes.put(k, v);
				}
			});
		}
		List<String> dropped = new ArrayList<>();
		defaultSection(attributes, type, schema);
		releaseYear(attributes, r.releaseDate(), schema);
		for (FieldErrorItem e : attributeErrors(attributes, schema)) {
			String key = e.field().substring("attributes.".length());
			attributes.remove(key);
			if (!dropped.contains(key)) {
				dropped.add(key);
			}
		}
		List<ItemImage.Data> images = new ArrayList<>();
		if (r.screenshotFileIds() != null) {
			r.screenshotFileIds()
				.stream()
				.distinct()
				.limit(MAX_IMAGES)
				.forEach(f -> images.add(new ItemImage.Data(f, ItemImage.Kind.SCREENSHOT)));
		}
		else if (existing != null) {
			existing.getImages().forEach(i -> images.add(new ItemImage.Data(i.getFileId(), i.getKind())));
		}
		UUID cover = r.coverFileId() != null ? r.coverFileId() : existing == null ? null : existing.getCoverFileId();
		Item item = existing != null ? existing
				: new Item(type.hobbyId(), type.id(), uniqueSlug(type.id(), title), Item.Origin.INTEGRATION,
						Item.Status.PUBLISHED);
		Map<String, String> titleI18n = new LinkedHashMap<>(existing == null ? Map.of() : existing.getTitleI18n());
		if (r.titleI18n() != null) {
			r.titleI18n().forEach((lang, value) -> {
				if (com.hobbycenter.shared.i18n.I18n.LANGUAGES.contains(lang) && value != null && !value.isBlank()) {
					titleI18n.put(lang, value.strip().length() > 300 ? value.strip().substring(0, 300) : value.strip());
				}
			});
		}
		// Descripciones localizadas: las del proveedor sustituyen a las guardadas de ese idioma
		Map<String, String> descriptionI18n = new LinkedHashMap<>(existing == null ? Map.of() : existing.getDescriptionI18n());
		if (r.descriptionI18n() != null) {
			r.descriptionI18n().forEach((lang, value) -> {
				if (com.hobbycenter.shared.i18n.I18n.LANGUAGES.contains(lang) && value != null && !value.isBlank()) {
					descriptionI18n.put(lang, value.strip().length() > 10_000 ? value.strip().substring(0, 10_000) : value.strip());
				}
			});
		}
		Item.Data data = new Item.Data(title, titleI18n, description,
				attributes, schema.version(), r.releaseDate(), cover,
				existing == null ? Set.of() : existing.getCategoryIds(),
				existing == null ? Set.of() : existing.getTagIds(), images, descriptionI18n);
		apply(item, type, data);
		// Lo nuevo no se anuncia: a nadie hay que avisar y la importación ya queda en su trabajo y en la auditoría (ADR-272)
		if (existing != null) {
			events.publishEvent(new ItemUpdated(item.getId(), r.actorId()));
		}
		return new ItemImporter.ImportResult(item.getId(), existing == null, List.copyOf(dropped));
	}

	void relateImported(UUID sourceId, UUID targetId, ItemRelation.Type type) {
		if (sourceId.equals(targetId) || relations.exists(sourceId, targetId, type)) {
			return;
		}
		if (items.findLive(sourceId).isPresent() && items.findLive(targetId).isPresent()) {
			relations.save(new ItemRelation(sourceId, targetId, type, 0, clock.instant()));
		}
	}

	@Transactional(readOnly = true)
	boolean exists(UUID id) {
		return items.findLive(id).isPresent();
	}

	// --- Moderación ---------------------------------------------------------------

	ItemDetailView publish(UUID id) {
		Item item = liveItem(id);
		if (item.getStatus() != Item.Status.PENDING_REVIEW && item.getStatus() != Item.Status.REJECTED) {
			throw ApiException.unprocessable("invalid-status", "Only pending or rejected items can be published");
		}
		ContentTypeSummary type = typeOf(item);
		PublishedSchema schema = schemaOf(type);
		List<FieldErrorItem> errors = attributeErrors(item.getAttributes(), schema);
		if (!errors.isEmpty()) {
			// El schema cambió desde la propuesta: hay que corregir el item antes (ADR-032)
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid-attributes",
					"The item does not match the current schema", Map.of("errors", errors));
		}
		UUID moderator = CurrentUser.id();
		item.publish(moderator, clock.instant());
		events.publishEvent(new ItemPublished(item.getId(), item.getHobbyId(), item.getContentTypeId(),
				item.getCreatedBy(), moderator));
		return detailOf(item);
	}

	ItemDetailView reject(UUID id, String reason) {
		Item item = liveItem(id);
		if (item.getStatus() != Item.Status.PENDING_REVIEW) {
			throw ApiException.unprocessable("invalid-status", "Only pending items can be rejected");
		}
		String note = reason == null || reason.isBlank() ? null : reason.trim();
		if (note != null && note.length() > 500) {
			throw ApiException.badRequest("validation", "reason: maximum 500 characters");
		}
		UUID moderator = CurrentUser.id();
		item.reject(note, moderator, clock.instant());
		events.publishEvent(new ItemRejected(item.getId(), item.getCreatedBy(), note, moderator));
		return detailOf(item);
	}

	/** Marca el item como duplicado de {@code targetId} (mismo tipo, publicado). */
	ItemDetailView merge(UUID id, UUID targetId) {
		Item item = liveItem(id);
		Item target = liveItem(targetId);
		if (item.getId().equals(target.getId())) {
			throw ApiException.unprocessable("invalid-merge", "An item cannot be merged into itself");
		}
		if (item.getStatus() == Item.Status.MERGED) {
			throw ApiException.unprocessable("invalid-status", "The item is already merged");
		}
		if (!target.isPublished() || !target.getContentTypeId().equals(item.getContentTypeId())) {
			throw ApiException.unprocessable("invalid-merge", "The target must be a published item of the same type");
		}
		UUID moderator = CurrentUser.id();
		item.mergeInto(target.getId(), moderator, clock.instant());
		// Las ediciones pasan al item que queda, salvo las que ya tenga con el mismo nombre (ADR-099);
		// las copias que apuntan a esas siguen mostrando su nombre (se buscan por id)
		jdbc.sql("""
				UPDATE item_editions e SET item_id = :target
				WHERE e.item_id = :source AND e.deleted_at IS NULL
				  AND NOT EXISTS (SELECT 1 FROM item_editions t WHERE t.item_id = :target AND t.deleted_at IS NULL
				                  AND lower(t.label) = lower(e.label))
				""").param("target", target.getId()).param("source", item.getId()).update();
		cardSets.coverMerged(item.getId(), target.getId());
		setEdits.itemMerged(item.getId(), target.getId());
		events.publishEvent(new ItemMerged(item.getId(), target.getId(), moderator));
		return detailOf(item);
	}

	// --- Portada de una expansión (ADR-173) -------------------------------------------

	void chooseSetCover(UUID id) {
		if (!liveItem(id).isPublished()) {
			throw ApiException.unprocessable("invalid-status", "Only published items can be a cover");
		}
		cardSets.chooseCover(id);
		events.publishEvent(new AdminActionRecorded(CurrentUser.id(), "admin.set-cover.chosen", "ITEM", id, Map.of()));
	}

	void clearSetCover(UUID id) {
		liveItem(id);
		cardSets.clearCover(id);
		events.publishEvent(new AdminActionRecorded(CurrentUser.id(), "admin.set-cover.cleared", "ITEM", id, Map.of()));
	}

	// --- Relaciones ---------------------------------------------------------------

	ItemRelationView addRelation(UUID sourceId, UUID targetId, ItemRelation.Type type) {
		Item source = liveItem(sourceId);
		Item target = liveItem(targetId);
		if (source.getId().equals(target.getId())) {
			throw ApiException.unprocessable("invalid-relation", "An item cannot be related to itself");
		}
		if (relations.exists(source.getId(), target.getId(), type)) {
			throw ApiException.conflict("relation-exists", "The relation already exists");
		}
		ItemRelation relation = relations
			.save(new ItemRelation(source.getId(), target.getId(), type, 0, clock.instant()));
		return new ItemRelationView(relation.getId(), type.name(), "OUTGOING", views.card(target));
	}

	void removeRelation(UUID relationId) {
		relations.delete(relations.findById(relationId).orElseThrow(() -> ApiException.notFound("Relation")));
	}

	// --- Internos -----------------------------------------------------------------

	private ItemDetailView detailOf(Item item) {
		return views.detail(item, relationViews(item.getId(), null), canEdit(item), canModerate());
	}

	private List<ItemRelationView> relationViews(UUID itemId, ItemRelation.Type type) {
		List<ItemRelation> all = relations.findForItem(itemId)
			.stream()
			.filter(r -> type == null || r.getType() == type)
			.toList();
		Set<UUID> otherIds = all.stream()
			.map(r -> r.getSourceItemId().equals(itemId) ? r.getTargetItemId() : r.getSourceItemId())
			.collect(Collectors.toSet());
		Map<UUID, Item> others = items.findLive(otherIds)
			.stream()
			.filter(i -> i.isPublished() || canModerate())
			.collect(Collectors.toMap(Item::getId, i -> i));
		List<ItemRelationView> result = new ArrayList<>();
		for (ItemRelation r : all) {
			boolean outgoing = r.getSourceItemId().equals(itemId);
			Item other = others.get(outgoing ? r.getTargetItemId() : r.getSourceItemId());
			if (other != null) {
				result.add(new ItemRelationView(r.getId(), r.getType().name(), outgoing ? "OUTGOING" : "INCOMING",
						views.card(other)));
			}
		}
		return result;
	}

	private Item liveItem(UUID id) {
		return items.findLive(id).orElseThrow(() -> ApiException.notFound("Item"));
	}

	/** Un item se ve si está publicado (o fusionado) en un tipo público, o si eres su autor o staff. */
	private Item visibleItem(UUID id) {
		Item item = liveItem(id);
		boolean publicItem = (item.isPublished() || item.getStatus() == Item.Status.MERGED)
				&& catalog.contentType(item.getContentTypeId()).map(ContentTypeSummary::isPublic).orElse(false);
		if (publicItem || isAuthor(item) || canModerate()) {
			return item;
		}
		throw ApiException.notFound("Item");
	}

	private static boolean isAuthor(Item item) {
		return CurrentUser.idIfPresent().map(u -> u.equals(item.getCreatedBy())).orElse(false);
	}

	private static boolean canModerate() {
		return CurrentUser.hasAuthority(MODERATE) || CurrentUser.hasAuthority(WRITE);
	}

	/**
	 * Administración edita cualquier item; moderación, los no publicados; el autor, su
	 * propuesta mientras no esté publicada.
	 */
	private static boolean canEdit(Item item) {
		if (item.getStatus() == Item.Status.MERGED) {
			return false;
		}
		if (CurrentUser.hasAuthority(WRITE)) {
			return true;
		}
		boolean unpublished = item.getStatus() == Item.Status.PENDING_REVIEW
				|| item.getStatus() == Item.Status.REJECTED;
		return unpublished && (CurrentUser.hasAuthority(MODERATE) || isAuthor(item));
	}

	private static void checkVersion(Item item, Integer expected) {
		if (expected != null && expected != item.getVersion()) {
			throw ApiException.conflict("version-conflict", "The resource was modified by someone else");
		}
	}

	private ContentTypeSummary typeOf(Item item) {
		return catalog.contentType(item.getContentTypeId())
			.orElseThrow(() -> ApiException.unprocessable("type-not-available", "The content type no longer exists"));
	}

	private PublishedSchema schemaOf(ContentTypeSummary type) {
		return catalog.publishedSchema(type.id())
			.orElseThrow(() -> ApiException.unprocessable("type-not-published", "The content type has no published schema"));
	}

	/**
	 * Recalcula el índice de búsqueda de todos los items de un tipo (al publicarse una versión
	 * de su schema pueden cambiar los atributos {@code searchable}). Por lotes de 200.
	 * @return items reindexados
	 */
	int reindexType(UUID contentTypeId) {
		var schema = catalog.publishedSchema(contentTypeId);
		if (schema.isEmpty()) {
			return 0;
		}
		List<AttributeDef> defs = schema.get().attributes();
		int done = 0;
		UUID after = new UUID(0, 0);
		while (true) {
			List<UUID> ids = jdbc.sql("""
					SELECT id FROM items WHERE content_type_id = :t AND deleted_at IS NULL AND id > :after ORDER BY id LIMIT 200
					""").param("t", contentTypeId).param("after", after).query(UUID.class).list();
			if (ids.isEmpty()) {
				return done;
			}
			for (Item item : items.findLive(ids)) {
				index(item, defs);
			}
			done += ids.size();
			after = ids.getLast();
		}
	}

	/** Guarda (el item nuevo recibe su id) y recalcula el índice de búsqueda. */
	private void apply(Item item, ContentTypeSummary type, Item.Data data) {
		item.apply(data);
		items.saveAndFlush(item);
		index(item, schemaOf(type).attributes());
	}

	/** Valida la petición contra el schema publicado actual y las taxonomías del hobby. */
	private Item.Data data(ContentTypeSummary type, CreateItemRequest r, boolean staff) {
		String title = r.title() == null ? "" : r.title().trim();
		if (title.isEmpty() || title.length() > 300) {
			throw ApiException.badRequest("validation", "title: required, maximum 300 characters");
		}
		Map<String, String> titleI18n = I18n.validate("titleI18n", r.titleI18n(), false);
		String description = r.description() == null || r.description().isBlank() ? null : r.description().trim();
		if (description != null && description.length() > 10_000) {
			throw ApiException.badRequest("validation", "description: maximum 10000 characters");
		}
		PublishedSchema schema = schemaOf(type);
		Map<String, Object> attributes = new LinkedHashMap<>();
		if (r.attributes() != null) {
			r.attributes().forEach((k, v) -> {
				if (v != null) {
					attributes.put(k, v);
				}
			});
		}
		defaultSection(attributes, type, schema);
		releaseYear(attributes, r.releaseDate(), schema);
		List<FieldErrorItem> errors = attributeErrors(attributes, schema);
		if (!errors.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation", "Invalid attributes", Map.of("errors", errors));
		}
		Set<UUID> categoryIds = categories(type.hobbyId(), r.categoryIds());
		Set<UUID> tagIds = tags(type.hobbyId(), r.tags());
		UUID uploader = CurrentUser.id();
		if (r.coverFileId() != null) {
			checkImage(r.coverFileId(), uploader, staff);
		}
		List<ItemImage.Data> images = new ArrayList<>();
		if (r.images() != null) {
			if (r.images().size() > MAX_IMAGES) {
				throw ApiException.badRequest("validation", "images: maximum " + MAX_IMAGES);
			}
			Set<UUID> seen = new HashSet<>();
			for (ItemImageRequest image : r.images()) {
				if (image == null || image.fileId() == null || !seen.add(image.fileId())) {
					continue;
				}
				checkImage(image.fileId(), uploader, staff);
				images.add(new ItemImage.Data(image.fileId(),
						image.kind() == null ? ItemImage.Kind.PHOTO : image.kind()));
			}
		}
		Map<String, String> descriptionI18n = I18n.validate("descriptionI18n", r.descriptionI18n(), false);
		if (descriptionI18n.values().stream().anyMatch(v -> v != null && v.length() > 10_000)) {
			throw ApiException.badRequest("validation", "descriptionI18n: maximum 10000 characters");
		}
		return new Item.Data(title, titleI18n, description, attributes, schema.version(), r.releaseDate(),
				r.coverFileId(), categoryIds, tagIds, images, descriptionI18n);
	}

	/**
	 * Sin sección, un item no saldría en ninguna pantalla de su hobby. Si una de las posibles se llama
	 * como el tipo (ANIME, MANGA), es esa (ADR-195); el juego de una carta no se puede suponer.
	 */
	private static void defaultSection(Map<String, Object> attributes, ContentTypeSummary type, PublishedSchema schema) {
		String key = type.sectionAttribute();
		if (key == null || attributes.get(key) != null) {
			return;
		}
		schema.attributes()
			.stream()
			.filter(a -> a.key().equals(key) && a.options() != null)
			.flatMap(a -> a.options().stream())
			.filter(o -> o.value().equals(type.code()))
			.findFirst()
			.ifPresent(o -> attributes.put(key, o.value()));
	}

	/** El año, para filtrar por él, sale de la fecha de salida: no hay que apuntarlo dos veces (ADR-231). */
	private static void releaseYear(Map<String, Object> attributes, java.time.LocalDate released, PublishedSchema schema) {
		if (released != null && schema.attributes()
			.stream()
			.anyMatch(a -> a.key().equals("year") && a.type() == AttributeType.ENUM
					&& (a.options() == null || a.options().isEmpty()))) {
			attributes.put("year", String.valueOf(released.getYear()));
		}
	}

	/** Errores del validador más referencias ITEM_REF a items inexistentes. */
	private List<FieldErrorItem> attributeErrors(Map<String, Object> attributes, PublishedSchema schema) {
		List<FieldErrorItem> errors = new ArrayList<>();
		for (ValidationError e : validator.validate(attributes, schema.attributes())) {
			errors.add(new FieldErrorItem("attributes." + e.key(), e.code(), e.code()));
		}
		for (AttributeDef def : schema.attributes()) {
			if (def.type() == AttributeType.ITEM_REF && attributes.get(def.key()) instanceof String ref
					&& errors.stream().noneMatch(e -> e.field().equals("attributes." + def.key()))) {
				boolean exists;
				try {
					exists = items.findLive(UUID.fromString(ref)).isPresent();
				}
				catch (IllegalArgumentException ex) {
					exists = false;
				}
				if (!exists) {
					errors.add(new FieldErrorItem("attributes." + def.key(), "INVALID_REFERENCE", "INVALID_REFERENCE"));
				}
			}
		}
		return errors;
	}

	private Set<UUID> categories(UUID hobbyId, List<UUID> requested) {
		if (requested == null || requested.isEmpty()) {
			return Set.of();
		}
		Set<UUID> known = catalog.categories(hobbyId)
			.stream()
			.map(HobbyCatalog.CategorySummary::id)
			.collect(Collectors.toSet());
		Set<UUID> result = new LinkedHashSet<>();
		for (UUID id : requested) {
			if (id == null || !known.contains(id)) {
				throw ApiException.badRequest("unknown-category", "Unknown category: " + id);
			}
			result.add(id);
		}
		return result;
	}

	private Set<UUID> tags(UUID hobbyId, List<String> slugs) {
		if (slugs == null || slugs.isEmpty()) {
			return Set.of();
		}
		Map<String, UUID> known = new HashMap<>();
		// Los tags del hobby prevalecen sobre los globales con el mismo slug
		catalog.tags(hobbyId)
			.stream()
			.sorted((a, b) -> Boolean.compare(a.hobbyId() != null, b.hobbyId() != null))
			.forEach(t -> known.put(t.slug(), t.id()));
		Set<UUID> result = new LinkedHashSet<>();
		for (String slug : slugs) {
			UUID id = slug == null ? null : known.get(slug);
			if (id == null) {
				throw ApiException.badRequest("unknown-tag", "Unknown tag: " + slug);
			}
			result.add(id);
		}
		return result;
	}

	private void checkImage(UUID fileId, UUID uploader, boolean staff) {
		FileCatalog.StoredFile file = files.find(fileId)
			.orElseThrow(() -> ApiException.badRequest("invalid-file", "Unknown file: " + fileId));
		if (file.purpose() != FilePurpose.ITEM_IMAGE || !file.publicFile()
				|| (!staff && !file.ownerId().equals(uploader))) {
			throw ApiException.badRequest("invalid-file", "The file cannot be used as an item image: " + fileId);
		}
	}

	private Item.Data currentData(Item item) {
		return new Item.Data(item.getTitle(), item.getTitleI18n(), item.getDescription(), item.getAttributes(),
				item.getSchemaVersion(), item.getReleaseDate(), item.getCoverFileId(), item.getCategoryIds(),
				item.getTagIds(), List.of(), item.getDescriptionI18n());
	}

	private List<String> tagSlugs(Item item) {
		Map<UUID, String> slugs = catalog.tags(item.getHobbyId())
			.stream()
			.collect(Collectors.toMap(HobbyCatalog.TagSummary::id, HobbyCatalog.TagSummary::slug));
		return item.getTagIds().stream().map(slugs::get).filter(Objects::nonNull).toList();
	}

	private static List<ItemImageRequest> imageRequests(Item item) {
		return item.getImages().stream().map(i -> new ItemImageRequest(i.getFileId(), i.getKind())).toList();
	}

	/**
	 * Recalcula {@code search_vector}: título (peso A), títulos traducidos y atributos
	 * {@code searchable} con sus etiquetas (B), descripción (D).
	 */
	private void index(Item item, List<AttributeDef> defs) {
		List<String> extra = new ArrayList<>(item.getTitleI18n().values());
		for (AttributeDef def : defs) {
			if (!def.searchable()) {
				continue;
			}
			Object value = item.getAttributes().get(def.key());
			List<Object> values = value instanceof List<?> list ? new ArrayList<>(list)
					: value == null ? List.of() : List.of(value);
			for (Object v : values) {
				if (v instanceof String s) {
					extra.add(s);
					def.options()
						.stream()
						.filter(o -> o.value().equals(s))
						.forEach(o -> extra.addAll(o.label().values()));
				}
				else if (v instanceof Number || v instanceof Boolean) {
					extra.add(v.toString());
				}
			}
		}
		jdbc.sql("""
				UPDATE items SET search_vector =
				    setweight(to_tsvector('simple', hc_unaccent(lower(:title))), 'A')
				 || setweight(to_tsvector('simple', hc_unaccent(lower(:extra))), 'B')
				 || setweight(to_tsvector('simple', hc_unaccent(lower(:description))), 'D')
				WHERE id = :id
				""")
			.param("title", item.getTitle())
			.param("extra", String.join(" ", extra))
			.param("description", item.getDescription() == null ? "" : item.getDescription())
			.param("id", item.getId())
			.update();
	}

	private String uniqueSlug(UUID typeId, String title) {
		String base = slugify(title);
		Set<String> taken = new HashSet<>(items.similarSlugs(typeId, base));
		if (!taken.contains(base)) {
			return base;
		}
		int n = 2;
		while (taken.contains(base + "-" + n)) {
			n++;
		}
		return base + "-" + n;
	}

	static String slugify(String title) {
		String ascii = Normalizer.normalize(title == null ? "" : title, Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "-")
			.replaceAll("(^-+|-+$)", "");
		if (ascii.length() > 300) {
			ascii = ascii.substring(0, 300).replaceAll("-+$", "");
		}
		return ascii.isEmpty() ? "item" : ascii;
	}

	private Set<UUID> categoryWithDescendants(UUID hobbyId, String slug) {
		List<HobbyCatalog.CategorySummary> all = catalog.categories(hobbyId);
		Optional<HobbyCatalog.CategorySummary> root = all.stream().filter(c -> c.slug().equals(slug)).findFirst();
		if (root.isEmpty()) {
			return Set.of(Ids.NONE);
		}
		Set<UUID> result = new LinkedHashSet<>();
		List<UUID> frontier = new ArrayList<>(List.of(root.get().id()));
		while (!frontier.isEmpty()) {
			UUID current = frontier.remove(0);
			if (result.add(current)) {
				all.stream().filter(c -> current.equals(c.parentId())).forEach(c -> frontier.add(c.id()));
			}
		}
		return result;
	}

	/** {@code attr=clave:v1|v2} (cualquiera) o {@code attr=clave:min..max} (rango). */
	private static List<ItemSearch.AttrFilter> parseFilters(List<String> attr, PublishedSchema schema) {
		if (attr == null || attr.isEmpty()) {
			return List.of();
		}
		if (schema == null) {
			throw ApiException.badRequest("type-required", "Attribute filters require the type parameter");
		}
		List<ItemSearch.AttrFilter> filters = new ArrayList<>();
		for (String raw : attr) {
			int colon = raw == null ? -1 : raw.indexOf(':');
			if (colon <= 0 || colon == raw.length() - 1) {
				throw ApiException.badRequest("invalid-filter", "Expected attr=key:value");
			}
			String key = raw.substring(0, colon);
			String spec = raw.substring(colon + 1);
			AttributeDef def = schema.attributes()
				.stream()
				.filter(d -> d.key().equals(key) && d.filterable())
				.findFirst()
				.orElseThrow(() -> ApiException.badRequest("attribute-not-filterable",
						"Attribute is not filterable: " + key));
			int range = spec.indexOf("..");
			if (range >= 0) {
				String min = spec.substring(0, range).trim();
				String max = spec.substring(range + 2).trim();
				filters.add(new ItemSearch.AttrFilter(key, def.type(), List.of(), min.isEmpty() ? null : min,
						max.isEmpty() ? null : max));
			}
			else {
				List<String> values = java.util.Arrays.stream(spec.split(java.util.regex.Pattern.quote("|")))
					.map(String::trim)
					.filter(s -> !s.isEmpty())
					.limit(20)
					.toList();
				filters.add(new ItemSearch.AttrFilter(key, def.type(), values, null, null));
			}
		}
		return filters;
	}

	private <T> PageResponse<T> page(ItemSearch.Result result, ItemSearch.Criteria c,
			java.util.function.Function<Item, T> mapper) {
		List<T> content = views.inOrder(result.ids(), items.findLive(result.ids()), mapper);
		int totalPages = (int) ((result.total() + c.size() - 1) / c.size());
		return new PageResponse<>(content, c.page(), c.size(), result.total(), totalPages);
	}

	/** Ordenar por valoración no tiene sentido en un hobby con las reseñas apagadas: se ordena por título. */
	private ItemSearch.Sort publicSort(PublicQuery query, UUID hobbyId) {
		// Sin elegir orden, por relevancia: buscando, lo que mejor coincide; si no, lo más popular
		ItemSearch.Sort sort = has(query.sort()) ? sort(query.sort(), has(query.q())) : ItemSearch.Sort.RELEVANCE;
		if (sort == ItemSearch.Sort.RATING && hobbyId != null && !views.reviewsEnabled(hobbyId)) {
			return ItemSearch.Sort.TITLE;
		}
		return sort;
	}

	private static ItemSearch.Sort sort(String sort, boolean hasQuery) {
		String field = sort == null ? "" : sort.split(",")[0].trim();
		return switch (field) {
			case "title" -> ItemSearch.Sort.TITLE;
			case "releaseDate" -> ItemSearch.Sort.RELEASE_DATE;
			case "createdAt" -> ItemSearch.Sort.CREATED_AT;
			case "rating" -> ItemSearch.Sort.RATING;
			case "relevance" -> ItemSearch.Sort.RELEVANCE;
			case "price" -> ItemSearch.Sort.PRICE;
			case "" -> hasQuery ? ItemSearch.Sort.RELEVANCE : ItemSearch.Sort.TITLE;
			default -> throw ApiException.badRequest("invalid-sort", "Unknown sort: " + field);
		};
	}

	private static boolean descending(String sort) {
		return sort != null && sort.toLowerCase(Locale.ROOT).endsWith(",desc");
	}

	private static int page(int page) {
		return Math.max(0, page);
	}

	private static int size(int size) {
		return size <= 0 ? 24 : Math.min(size, 100);
	}

	private static UUID requireHobby(UUID hobbyId, String param) {
		if (hobbyId == null) {
			throw ApiException.badRequest("hobby-required", "The " + param + " filter requires the hobby parameter");
		}
		return hobbyId;
	}

	private static boolean has(String s) {
		return s != null && !s.isBlank();
	}

	private static <T> T coalesce(T value, T fallback) {
		return value != null ? value : fallback;
	}

	/** Id que no existe: un filtro por algo desconocido no devuelve resultados. */
	private static final class Ids {

		static final UUID NONE = new UUID(0, 0);

	}

}
