package com.hobbycenter.collection.internal;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.content.ItemCatalog.SimilarItem;
import com.hobbycenter.content.ItemCatalog.Wanted;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.integration.MemberLists;
import com.hobbycenter.integration.MemberLists.ListEntry;
import com.hobbycenter.shared.web.ApiException;

/**
 * Traer una colección desde un CSV (ADR-096) en dos pasos. Primero se lee y se empareja cada fila con
 * el catálogo del hobby: por id del item, por código de barras o ISBN, o por el título (exacto o
 * parecido, que queda como dudoso). Después se guardan las filas que la persona confirma, sin
 * borrar lo que ya tenía (se mezcla con lo que hubiera). Acepta el CSV que exporta HobbyCenter y
 * cabeceras en español o en inglés.
 */
@Service
public class CollectionImportService {

	static final int MAX_ROWS = 2000;

	private static final int MAX_NOTES = 5000;

	/**
	 * MATCHED: seguro (id, código o mismo título); DOUBTFUL: título parecido; NEW: no está, pero se
	 * añade al catálogo al importarlo (listas de otras webs, ADR-135); NOT_FOUND: sin candidato.
	 */
	enum Match {

		MATCHED, DOUBTFUL, NEW, NOT_FOUND

	}

	/** @param detail edición y número de una carta, y el año: para saber cuál es */
	record Candidate(UUID itemId, String title, String contentType, String coverUrl, String detail) {
	}

	/** Una fila leída: lo que dice, con qué item se empareja y lo que se guardaría. */
	record PreviewRow(int line, String title, String code, Match match, Candidate candidate, UserItemRequest data,
			String error, String externalId) {

		PreviewRow(int line, String title, String code, Match match, Candidate candidate, UserItemRequest data,
				String error) {
			this(line, title, code, match, candidate, data, error, null);
		}

	}

	/**
	 * @param source formato reconocido: CSV, GOODREADS, LETTERBOXD, LETTERBOXD_WATCHLIST, BGG o MAL
	 * (ADR-105), o la web de la que viene la lista
	 * @param toAdd filas NEW
	 */
	record Preview(int total, int matched, int doubtful, int notFound, int invalid, List<PreviewRow> rows,
			String source, int toAdd) {
	}

	/** @param externalId en lugar de {@code itemId}, en las filas NEW */
	record ApplyRow(UUID itemId, UserItemRequest data, String externalId) {
	}

	record RowError(int index, UUID itemId, String error) {
	}

	record Result(int saved, List<RowError> errors) {
	}

	/** Nombres de columna aceptados (en minúsculas, sin acentos) → campo. */
	private static final Map<String, String> COLUMNS = new HashMap<>();

	static {
		alias("itemId", "item_id", "id", "item");
		alias("code", "code", "codigo", "barcode", "ean", "isbn", "upc", "codigo_de_barras");
		alias("title", "title", "titulo", "name", "nombre");
		alias("type", "type", "tipo");
		// Solo para reconocer el item (ADR-148)
		alias("year", "year", "ano", "anio", "release_year", "ano_lanzamiento", "lanzamiento");
		alias("set", "set", "set_name", "set_code", "edicion", "edition", "expansion");
		alias("number", "collector_number", "card_number", "number", "numero", "numero_carta");
		alias("inCollection", "in_collection", "coleccion", "en_coleccion", "owned", "tengo");
		alias("inWishlist", "in_wishlist", "wishlist", "deseos", "lista_de_deseos", "quiero");
		alias("wishlistPriority", "wishlist_priority", "prioridad", "priority");
		alias("trackingStatus", "tracking_status", "seguimiento", "estado_seguimiento", "status");
		alias("quantity", "quantity", "cantidad", "unidades", "qty");
		alias("condition", "condition", "condicion", "estado", "conservacion");
		alias("acquiredAt", "acquired_at", "fecha_compra", "comprado", "adquirido", "purchase_date");
		alias("price", "purchase_price", "precio", "price", "precio_compra");
		alias("currency", "currency", "moneda");
		alias("personalRating", "personal_rating", "nota", "rating", "valoracion", "puntuacion");
		alias("startedAt", "started_at", "empezado", "inicio");
		alias("finishedAt", "finished_at", "terminado", "fin");
		alias("languages", "languages", "language", "idiomas", "idioma", "lang");
		alias("location", "location", "ubicacion", "ubicación", "storage", "binder");
		alias("notes", "notes", "notas", "comentarios", "comments");
		alias("progress", "progress", "progreso", "episodio", "capitulo", "watched_episodes", "read_chapters");
		alias("forTrade", "for_trade", "para_intercambiar", "intercambio");
	}

	private static void alias(String field, String... names) {
		for (String n : names) {
			COLUMNS.put(n, field);
		}
	}

	private final ItemCatalog items;

	private final HobbyCatalog catalog;

	private final HobbyRules rules;

	private final CollectionService collection;

	private final MemberLists lists;

	private final ImportAnswers answers;

	/** Igual para todos y se pide al abrir cada hobby (ADR-305). */
	private final com.hobbycenter.shared.cache.ShortMemory<String, List<HobbyListSource>> sourceMemory;

	CollectionImportService(ItemCatalog items, HobbyCatalog catalog, HobbyRules rules, CollectionService collection,
			MemberLists lists, ImportAnswers answers,
			@org.springframework.beans.factory.annotation.Value("${hobbycenter.catalog.memory:1m}") java.time.Duration memory) {
		this.sourceMemory = new com.hobbycenter.shared.cache.ShortMemory<>(memory);
		this.lists = lists;
		this.answers = answers;
		this.items = items;
		this.catalog = catalog;
		this.rules = rules;
		this.collection = collection;
	}

	/** Lee el CSV y empareja cada fila con el catálogo del hobby (no guarda nada). */
	Preview preview(String hobbySlug, String csv) {
		return preview(hobbySlug, null, csv, ForeignFormats.Format.AUTO);
	}

	/**
	 * Como {@link #preview(String, String)}, reconociendo además las exportaciones de otras apps
	 * (ADR-105), que se traducen a las columnas propias. Con {@code section}, solo sirven los items
	 * de esa sección del hobby (ADR-124).
	 */
	Preview preview(String hobbySlug, String section, String text, ForeignFormats.Format format) {
		HobbyCatalog.HobbySummary hobby = rules.activeHobby(hobbySlug).orElseThrow(() -> ApiException.notFound("Hobby"));
		ForeignFormats.Table translated = ForeignFormats.read(text, format);
		if (translated.source() == ForeignFormats.Format.MAL) {
			// Con el número de MyAnimeList de cada obra, como su lista en línea: también lo que aún no
			// está en el catálogo (ADR-160). Si AniList no está activo, queda emparejar por título.
			List<MemberLists.ExportEntry> exported = ForeignFormats.malEntries(text);
			if (exported.size() > MAX_ROWS) {
				throw ApiException.badRequest("csv-too-long", "At most " + MAX_ROWS + " rows");
			}
			Optional<List<ListEntry>> related = lists.fromMyAnimeListExport(hobby.id(), exported);
			if (related.isPresent()) {
				return entriesPreview(hobby, related.get(), translated.source().name());
			}
		}
		List<List<String>> table = translated.rows();
		List<String> states = rules.trackingStates(hobby).stream().map(HobbyRules.TrackingState::code).toList();
		if (table.isEmpty()) {
			throw ApiException.badRequest("csv-empty", "The file is empty");
		}
		Map<String, Integer> cols = columns(table.get(0));
		if (!cols.containsKey("itemId") && !cols.containsKey("code") && !cols.containsKey("title")) {
			throw ApiException.badRequest("csv-columns", "Columns needed: title, code or item_id");
		}
		if (table.size() - 1 > MAX_ROWS) {
			throw ApiException.badRequest("csv-too-long", "At most " + MAX_ROWS + " rows");
		}
		List<ContentTypeSummary> types = catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(hobby.id()) && (t.collectible() || t.trackable()))
			.toList();
		if (types.isEmpty()) {
			throw ApiException.unprocessable("module-disabled", "Collections are not enabled for this hobby");
		}

		record Raw(int line, Map<String, String> v) {
		}
		List<Raw> raws = new ArrayList<>();
		for (int i = 1; i < table.size(); i++) {
			List<String> r = table.get(i);
			Map<String, String> v = new HashMap<>();
			cols.forEach((field, idx) -> v.put(field, idx < r.size() ? clean(r.get(idx)) : ""));
			raws.add(new Raw(i + 1, v));
		}

		// Emparejar por id, por código y por título
		Set<UUID> ids = new HashSet<>();
		Set<String> codes = new HashSet<>();
		for (Raw r : raws) {
			UUID id = uuid(r.v().get("itemId"));
			if (id != null) {
				ids.add(id);
			}
			String code = code(r.v().get("code"));
			if (!code.isEmpty()) {
				codes.add(code);
			}
		}
		Map<String, UUID> byCode = items.publishedByCodes(codes);
		ids.addAll(byCode.values());
		Map<UUID, ItemSummary> known = new HashMap<>(items.find(ids));
		Set<UUID> inSection = section == null || section.isBlank() ? known.keySet()
				: items.inSection(known.keySet(), section);
		Map<String, ContentTypeSummary> typeByCode = new HashMap<>();
		types.forEach(t -> typeByCode.put(t.code().toLowerCase(Locale.ROOT), t));

		// Títulos sin id ni código, por tipo (el de la fila o todos los del hobby)
		Map<UUID, Set<Wanted>> titlesByType = new LinkedHashMap<>();
		for (Raw r : raws) {
			if (resolved(r.v(), byCode, known) == null && !r.v().getOrDefault("title", "").isEmpty()) {
				for (ContentTypeSummary t : typesFor(r.v(), types, typeByCode)) {
					titlesByType.computeIfAbsent(t.id(), k -> new HashSet<>()).add(wanted(r.v()));
				}
			}
		}
		Map<UUID, Map<Wanted, SimilarItem>> similar = new HashMap<>();
		titlesByType.forEach((typeId, titles) -> similar.put(typeId, items.similarItems(typeId, section, titles)));

		List<PreviewRow> rows = new ArrayList<>();
		int matched = 0;
		int doubtful = 0;
		int notFound = 0;
		int invalid = 0;
		for (Raw r : raws) {
			Map<String, String> v = r.v();
			String title = v.getOrDefault("title", "");
			String code = code(v.get("code"));
			UserItemRequest data;
			try {
				data = data(v, cols, states);
			}
			catch (IllegalArgumentException ex) {
				rows.add(new PreviewRow(r.line(), title, code, Match.NOT_FOUND, null, null, ex.getMessage()));
				invalid++;
				continue;
			}
			ItemSummary item = resolved(v, byCode, known);
			Match match = item != null ? Match.MATCHED : Match.NOT_FOUND;
			if (item != null && !item.hobbyId().equals(hobby.id())) {
				rows.add(new PreviewRow(r.line(), title, code, Match.NOT_FOUND, null, data, "wrong-hobby"));
				invalid++;
				continue;
			}
			if (item != null && !inSection.contains(item.id())) {
				rows.add(new PreviewRow(r.line(), title, code, Match.NOT_FOUND, null, data, "wrong-section"));
				invalid++;
				continue;
			}
			if (item == null && !title.isEmpty()) {
				for (ContentTypeSummary t : typesFor(v, types, typeByCode)) {
					SimilarItem found = similar.getOrDefault(t.id(), Map.of()).get(wanted(v));
					if (found != null) {
						item = found.item();
						match = match(found, title);
						break;
					}
				}
			}
			switch (match) {
				case MATCHED -> matched++;
				case DOUBTFUL -> doubtful++;
				default -> notFound++;
			}
			rows.add(new PreviewRow(r.line(), title, code, match, item == null ? null : candidate(item),
					item == null ? data : fit(data, item), null));
		}
		return new Preview(rows.size(), matched, doubtful, notFound, invalid, rows, translated.source().name(), 0);
	}

	/** Lo que dice la fila del item que busca; un año que no se entiende no cuenta. */
	private static Wanted wanted(Map<String, String> v) {
		String year = v.getOrDefault("year", "").strip();
		return new Wanted(v.get("title"), year.matches("\\d{4}([-/].*)?") ? Integer.valueOf(year.substring(0, 4)) : null,
				blank(v.get("set")) ? null : v.get("set"), blank(v.get("number")) ? null : v.get("number"));
	}

	/** Seguro solo con el mismo título y sin dudas de año o edición (ADR-148); si no, lo confirma la persona. */
	private static Match match(SimilarItem found, String title) {
		return found.sure() && normalize(ItemRefs.title(found.item())).equals(normalize(title)) ? Match.MATCHED
				: Match.DOUBTFUL;
	}

	/** Todas las webs que se pueden leer ahora, con el hobby de cada una. */
	List<HobbyListSource> allListSources() {
		return sourceMemory.get("all", this::readListSources);
	}

	private List<HobbyListSource> readListSources() {
		return rules.activeHobbies()
			.stream()
			.filter(h -> h.moduleEnabled(HobbyRules.COLLECTION) || h.moduleEnabled(HobbyRules.TRACKING))
			.flatMap(h -> lists.sources(h.id()).stream().map(s -> new HobbyListSource(s.code(), s.name(), h.slug())))
			.toList();
	}

	record HobbyListSource(String code, String name, String hobby) {
	}

	/** Lee la lista pública de una persona en otra web y la empareja con el catálogo (no guarda nada). */
	Preview previewList(UUID userId, String hobbySlug, String source, String username) {
		HobbyCatalog.HobbySummary hobby = rules.activeHobby(hobbySlug).orElseThrow(() -> ApiException.notFound("Hobby"));
		return entriesPreview(hobby, lists.read(source, hobby.id(), username, userId), source);
	}

	/** Lo leído de otra web (su lista o su fichero), emparejado con el catálogo; lo que falta, para traerlo. */
	private Preview entriesPreview(HobbyCatalog.HobbySummary hobby, List<ListEntry> read, String source) {
		List<String> states = rules.trackingStates(hobby).stream().map(HobbyRules.TrackingState::code).toList();
		Map<String, ContentTypeSummary> types = new HashMap<>();
		catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(hobby.id()) && (t.collectible() || t.trackable()))
			.forEach(t -> types.put(t.code(), t));
		List<ListEntry> entries = read.stream().filter(e -> types.containsKey(e.type())).toList();
		Map<UUID, ItemSummary> known = items
			.find(entries.stream().map(ListEntry::itemId).filter(Objects::nonNull).collect(Collectors.toSet()));
		// Sin número que lo identifique en el catálogo, queda el título
		Map<String, Set<Wanted>> titles = new HashMap<>();
		entries.stream()
			.filter(e -> e.itemId() == null && e.externalId() == null && !blank(e.title()))
			.forEach(e -> titles.computeIfAbsent(e.type(), k -> new HashSet<>()).add(Wanted.title(e.title())));
		Map<String, Map<Wanted, SimilarItem>> similar = new HashMap<>();
		titles.forEach((type, t) -> similar.put(type, items.similarItems(types.get(type).id(), null, t)));

		List<PreviewRow> rows = new ArrayList<>();
		Map<Match, Integer> counts = new EnumMap<>(Match.class);
		for (ListEntry e : entries) {
			ItemSummary item = e.itemId() == null ? null : known.get(e.itemId());
			item = item != null && item.published() ? item : null;
			Match match = item != null ? Match.MATCHED : e.externalId() != null ? Match.NEW : Match.NOT_FOUND;
			if (match == Match.NOT_FOUND && e.itemId() == null) {
				SimilarItem found = similar.getOrDefault(e.type(), Map.of()).get(Wanted.title(e.title()));
				if (found != null) {
					item = found.item();
					match = match(found, e.title());
				}
			}
			counts.merge(match, 1, Integer::sum);
			rows.add(new PreviewRow(rows.size() + 1, e.title(), "", match, item == null ? null : candidate(item),
					data(e, states), null, match == Match.NEW ? e.externalId() : null));
		}
		return new Preview(rows.size(), counts.getOrDefault(Match.MATCHED, 0), counts.getOrDefault(Match.DOUBTFUL, 0),
				counts.getOrDefault(Match.NOT_FOUND, 0), 0, rows, source, counts.getOrDefault(Match.NEW, 0));
	}

	/**
	 * Esas listas dicen qué has visto o leído, no qué tienes: van al seguimiento. Si el hobby no tiene
	 * ese estado, a la lista de deseos o a la colección. Nada quita lo que ya hubiera.
	 */
	private static UserItemRequest data(ListEntry e, List<String> states) {
		String notes = e.notes() == null || e.notes().length() <= MAX_NOTES ? e.notes() : e.notes().substring(0, MAX_NOTES);
		String status = e.status() == null ? null : adaptStatus(e.status(), states);
		boolean planned = "PLANNED".equals(e.status());
		return new UserItemRequest(status == null && !planned ? Boolean.TRUE : null,
				status == null && planned ? Boolean.TRUE : null, null, status,
				e.progress() == null ? null : Map.of(ProgressRules.COUNT, e.progress()), null, null, null, null, null,
				e.rating(), notes, null, null, e.startedAt(), e.finishedAt(), null, null, null);
	}

	/** Lo mismo con otra respuesta a «¿lo tengo?». */
	private static UserItemRequest owned(UserItemRequest d, Boolean inCollection) {
		return new UserItemRequest(inCollection, d.inWishlist(), d.wishlistPriority(), d.trackingStatus(), d.progress(),
				d.quantity(), d.condition(), d.acquiredAt(), d.purchasePriceCents(), d.currency(), d.personalRating(),
				d.notes(), d.customAttributes(), d.visibility(), d.startedAt(), d.finishedAt(), d.editionId(),
				d.clearEdition(), d.forTrade(), d.languages());
	}

	/** Lo que solo se sigue (un anime, o un hobby sin colección) no puede estar en ella: basta con su estado. */
	private UserItemRequest fit(UserItemRequest d, ItemSummary item) {
		boolean collectible = catalog.contentType(item.contentTypeId()).map(ContentTypeSummary::collectible).orElse(true)
				&& rules.moduleEnabled(item.hobbyId(), HobbyRules.COLLECTION);
		return !collectible && Boolean.TRUE.equals(d.inCollection())
				&& (d.trackingStatus() != null || Boolean.TRUE.equals(d.inWishlist())) ? owned(d, null) : d;
	}

	/** Guarda las filas confirmadas (mezclando con lo que ya hubiera); cada error va con su fila. */
	Result apply(UUID userId, List<ApplyRow> rows, String source, boolean toCollection) {
		if (rows == null || rows.isEmpty()) {
			throw ApiException.badRequest("validation", "rows: at least one");
		}
		if (rows.size() > MAX_ROWS) {
			throw ApiException.badRequest("csv-too-long", "At most " + MAX_ROWS + " rows");
		}
		// Las fichas que faltan de un fichero de MyAnimeList se traen como las de su lista en línea
		Map<String, UUID> added = lists.importMissing(
				ForeignFormats.Format.MAL.name().equals(source) ? MemberLists.MYANIMELIST : source,
				rows.stream()
					.filter(r -> r.itemId() == null && !blank(r.externalId()))
					.map(ApplyRow::externalId)
					.toList(),
				userId);
		// «Ponerlo también en mi colección»: lo visto o leído que se puede tener, no lo pendiente
		Map<UUID, ItemSummary> known = items.find(java.util.stream.Stream
			.concat(rows.stream().map(ApplyRow::itemId).filter(Objects::nonNull), added.values().stream())
			.collect(Collectors.toSet()));
		int saved = 0;
		List<RowError> errors = new ArrayList<>();
		for (int i = 0; i < rows.size(); i++) {
			ApplyRow r = rows.get(i);
			UUID itemId = r.itemId() != null ? r.itemId() : r.externalId() == null ? null : added.get(r.externalId());
			if (itemId == null || r.data() == null) {
				errors.add(new RowError(i, itemId, r.externalId() == null ? "validation" : "list-item-unavailable"));
				continue;
			}
			try {
				ItemSummary item = known.get(itemId);
				UserItemRequest data = !toCollection || item == null || "PLANNED".equals(r.data().trackingStatus())
						|| Boolean.TRUE.equals(r.data().inWishlist()) ? r.data() : fit(owned(r.data(), true), item);
				collection.save(userId, itemId, collection.untilRelease(itemId, data), false, null);
				saved++;
			}
			catch (ApiException ex) {
				errors.add(new RowError(i, itemId, ex.type()));
			}
		}
		if (saved > 0) {
			brought(userId, source, known.values());
		}
		return new Result(saved, errors);
	}

	/** Ya no hay que ofrecerle traerlos (ADR-352). Una lista en línea se lee entera; Letterboxd solo lleva películas. */
	private void brought(UUID userId, String source, java.util.Collection<ItemSummary> saved) {
		answers.answer(userId, saved.stream().map(ItemSummary::contentTypeId).toList());
		if (source != null && !"LETTERBOXD".equals(source)) {
			allListSources().stream()
				.filter(s -> s.code().equals(source))
				.findFirst()
				.ifPresent(s -> answers.answer(userId, s.hobby(), null));
		}
	}

	List<String> pendingImports(UUID userId, String hobby, String section) {
		return answers.pending(userId, hobby, section);
	}

	void dismissOffer(UUID userId, String hobby, String section) {
		answers.answer(userId, hobby, section);
	}

	// --- Internos -----------------------------------------------------------------------

	private static ItemSummary resolved(Map<String, String> v, Map<String, UUID> byCode, Map<UUID, ItemSummary> known) {
		UUID id = uuid(v.get("itemId"));
		if (id == null) {
			id = byCode.get(code(v.get("code")));
		}
		ItemSummary item = id == null ? null : known.get(id);
		return item != null && item.published() ? item : null;
	}

	private static List<ContentTypeSummary> typesFor(Map<String, String> v, List<ContentTypeSummary> types,
			Map<String, ContentTypeSummary> byCode) {
		ContentTypeSummary t = byCode.get(v.getOrDefault("type", "").toLowerCase(Locale.ROOT));
		return t != null ? List.of(t) : types;
	}

	private Candidate candidate(ItemSummary item) {
		String type = catalog.contentType(item.contentTypeId()).map(ContentTypeSummary::code).orElse("");
		return new Candidate(item.id(), ItemRefs.title(item), type, FileCatalog.thumbUrl(item.coverFileId()),
				items.distinction(item));
	}

	/** Lo que se guardaría de la fila. Sin columnas de colección ni de deseos, va a la colección. */
	private static UserItemRequest data(Map<String, String> v, Map<String, Integer> cols, List<String> states) {
		Boolean inCollection = bool(v.get("inCollection"), "in_collection");
		Boolean inWishlist = bool(v.get("inWishlist"), "in_wishlist");
		if (!cols.containsKey("inCollection") && !cols.containsKey("inWishlist")) {
			inCollection = true;
		}
		Integer quantity = integer(v.get("quantity"), "quantity");
		UserItem.Condition condition = condition(v.get("condition"));
		Long price = price(v.get("price"));
		String currency = blank(v.get("currency")) ? (price == null ? null : "EUR")
				: v.get("currency").toUpperCase(Locale.ROOT);
		Integer rating = integer(v.get("personalRating"), "personal_rating");
		String status = blank(v.get("trackingStatus")) ? null
				: adaptStatus(v.get("trackingStatus").toUpperCase(Locale.ROOT), states);
		Integer count = integer(v.get("progress"), "progress");
		return new UserItemRequest(inCollection, inWishlist, integer(v.get("wishlistPriority"), "wishlist_priority"),
				status, count == null || count <= 0 ? null : Map.of(ProgressRules.COUNT, count), quantity, condition, date(v.get("acquiredAt"), "acquired_at"), price, currency, rating,
				blank(v.get("notes")) ? null : v.get("notes"), null, null, date(v.get("startedAt"), "started_at"),
				date(v.get("finishedAt"), "finished_at"), null, null, bool(v.get("forTrade"), "for_trade"),
				CardLanguages.parse(v.get("languages"), quantity == null ? 1 : quantity),
				blank(v.get("location")) ? null : v.get("location"));
	}

	/** Equivalentes de los estados genéricos en los hobbies que los llaman de otra forma. */
	private static final Map<String, List<String>> STATUS_SYNONYMS = Map.of("IN_PROGRESS",
			List.of("IN_PROGRESS", "PLAYING", "READING", "WATCHING", "BUILDING", "PAINTING"), "PLANNED",
			List.of("PLANNED", "BACKLOG", "UNBUILT", "SEALED"), "BACKLOG", List.of("BACKLOG", "PLANNED"), "FINISHED",
			List.of("COMPLETED"));

	/**
	 * Un estado genérico (de otra app o de un CSV) en el código del hobby: el mismo si existe; si no,
	 * su equivalente; si tampoco, sin estado.
	 */
	static String adaptStatus(String code, List<String> states) {
		if (states.contains(code)) {
			return code;
		}
		return STATUS_SYNONYMS.getOrDefault(code, List.of()).stream().filter(states::contains).findFirst().orElse(null);
	}

	private static Map<String, Integer> columns(List<String> header) {
		Map<String, Integer> cols = new HashMap<>();
		for (int i = 0; i < header.size(); i++) {
			String name = normalize(header.get(i)).replace(' ', '_');
			String field = COLUMNS.get(name);
			if (field != null) {
				cols.putIfAbsent(field, i);
			}
		}
		return cols;
	}

	/** Quita la comilla que pone la exportación delante de =, +, - o @ (protección de fórmulas). */
	private static String clean(String value) {
		String s = value == null ? "" : value.strip();
		return s.length() > 1 && s.charAt(0) == '\'' && "=+-@".indexOf(s.charAt(1)) >= 0 ? s.substring(1) : s;
	}

	static String normalize(String s) {
		String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		return n.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
	}

	private static String code(String value) {
		return value == null ? "" : value.replaceAll("[\\s-]", "");
	}

	private static UUID uuid(String value) {
		try {
			return blank(value) ? null : UUID.fromString(value.strip());
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static boolean blank(String s) {
		return s == null || s.isBlank();
	}

	private static Boolean bool(String value, String column) {
		if (blank(value)) {
			return null;
		}
		return switch (normalize(value)) {
			case "true", "1", "si", "yes", "x", "s", "y", "verdadero" -> true;
			case "false", "0", "no", "n", "falso" -> false;
			default -> throw new IllegalArgumentException("invalid-" + column);
		};
	}

	private static Integer integer(String value, String column) {
		if (blank(value)) {
			return null;
		}
		try {
			return new BigDecimal(value.replace(',', '.').strip()).intValueExact();
		}
		catch (ArithmeticException | NumberFormatException ex) {
			throw new IllegalArgumentException("invalid-" + column);
		}
	}

	private static Long price(String value) {
		if (blank(value)) {
			return null;
		}
		String s = value.replaceAll("[^0-9,.-]", "");
		// 1.234,56 → 1234.56; 12,5 → 12.5
		if (s.contains(",") && s.contains(".")) {
			s = s.lastIndexOf(',') > s.lastIndexOf('.') ? s.replace(".", "").replace(',', '.') : s.replace(",", "");
		}
		else {
			s = s.replace(',', '.');
		}
		try {
			BigDecimal amount = new BigDecimal(s);
			if (amount.signum() < 0) {
				throw new IllegalArgumentException("invalid-purchase_price");
			}
			return amount.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
		}
		catch (NumberFormatException | ArithmeticException ex) {
			throw new IllegalArgumentException("invalid-purchase_price");
		}
	}

	private static LocalDate date(String value, String column) {
		if (blank(value)) {
			return null;
		}
		String s = value.strip();
		try {
			if (s.matches("\\d{1,2}/\\d{1,2}/\\d{4}")) {
				String[] p = s.split("/");
				return LocalDate.of(Integer.parseInt(p[2]), Integer.parseInt(p[1]), Integer.parseInt(p[0]));
			}
			return LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s);
		}
		catch (RuntimeException ex) {
			throw new IllegalArgumentException("invalid-" + column);
		}
	}

	private static UserItem.Condition condition(String value) {
		if (blank(value)) {
			return null;
		}
		String n = normalize(value).replace(' ', '_').replace('-', '_').toUpperCase(Locale.ROOT);
		return switch (n) {
			case "MINT", "NUEVO", "PRECINTADO", "M" -> UserItem.Condition.MINT;
			case "NEAR_MINT", "COMO_NUEVO", "NM" -> UserItem.Condition.NEAR_MINT;
			case "GOOD", "BUENO", "BIEN", "G" -> UserItem.Condition.GOOD;
			case "PLAYED", "USADO", "JUGADO", "PL" -> UserItem.Condition.PLAYED;
			case "POOR", "MALO", "DANADO", "P" -> UserItem.Condition.POOR;
			default -> throw new IllegalArgumentException("invalid-condition");
		};
	}

}
