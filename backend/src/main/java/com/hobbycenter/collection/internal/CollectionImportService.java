package com.hobbycenter.collection.internal;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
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

	/** MATCHED: seguro (id, código o mismo título); DOUBTFUL: título parecido; NOT_FOUND: sin candidato. */
	enum Match {

		MATCHED, DOUBTFUL, NOT_FOUND

	}

	record Candidate(UUID itemId, String title, String contentType, String coverUrl) {
	}

	/** Una fila leída: lo que dice, con qué item se empareja y lo que se guardaría. */
	record PreviewRow(int line, String title, String code, Match match, Candidate candidate, UserItemRequest data,
			String error) {
	}

	/** @param source formato reconocido: CSV, GOODREADS, LETTERBOXD, LETTERBOXD_WATCHLIST, BGG o MAL (ADR-105) */
	record Preview(int total, int matched, int doubtful, int notFound, int invalid, List<PreviewRow> rows,
			String source) {
	}

	record ApplyRow(UUID itemId, UserItemRequest data) {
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

	CollectionImportService(ItemCatalog items, HobbyCatalog catalog, HobbyRules rules, CollectionService collection) {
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
			.filter(t -> t.hobbyId().equals(hobby.id()) && t.collectible())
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
		Map<UUID, Set<String>> titlesByType = new LinkedHashMap<>();
		for (Raw r : raws) {
			if (resolved(r.v(), byCode, known) == null && !r.v().getOrDefault("title", "").isEmpty()) {
				for (ContentTypeSummary t : typesFor(r.v(), types, typeByCode)) {
					titlesByType.computeIfAbsent(t.id(), k -> new HashSet<>()).add(r.v().get("title"));
				}
			}
		}
		Map<UUID, Map<String, ItemSummary>> similar = new HashMap<>();
		titlesByType.forEach((typeId, titles) -> similar.put(typeId, items.similarTitles(typeId, section, titles)));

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
					ItemSummary found = similar.getOrDefault(t.id(), Map.of()).get(title);
					if (found != null) {
						item = found;
						match = normalize(ItemRefs.title(found)).equals(normalize(title)) ? Match.MATCHED : Match.DOUBTFUL;
						break;
					}
				}
			}
			switch (match) {
				case MATCHED -> matched++;
				case DOUBTFUL -> doubtful++;
				default -> notFound++;
			}
			rows.add(new PreviewRow(r.line(), title, code, match, item == null ? null : candidate(item), data, null));
		}
		return new Preview(rows.size(), matched, doubtful, notFound, invalid, rows, translated.source().name());
	}

	/** Guarda las filas confirmadas (mezclando con lo que ya hubiera); cada error va con su fila. */
	Result apply(UUID userId, List<ApplyRow> rows) {
		if (rows == null || rows.isEmpty()) {
			throw ApiException.badRequest("validation", "rows: at least one");
		}
		if (rows.size() > MAX_ROWS) {
			throw ApiException.badRequest("csv-too-long", "At most " + MAX_ROWS + " rows");
		}
		int saved = 0;
		List<RowError> errors = new ArrayList<>();
		for (int i = 0; i < rows.size(); i++) {
			ApplyRow r = rows.get(i);
			if (r.itemId() == null || r.data() == null) {
				errors.add(new RowError(i, r.itemId(), "validation"));
				continue;
			}
			try {
				collection.save(userId, r.itemId(), r.data(), false, null);
				saved++;
			}
			catch (ApiException ex) {
				errors.add(new RowError(i, r.itemId(), ex.type()));
			}
		}
		return new Result(saved, errors);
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
		return new Candidate(item.id(), ItemRefs.title(item), type, FileCatalog.thumbUrl(item.coverFileId()));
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
				date(v.get("finishedAt"), "finished_at"), null, null, bool(v.get("forTrade"), "for_trade"));
	}

	/** Equivalentes de los estados genéricos en los hobbies que los llaman de otra forma. */
	private static final Map<String, List<String>> STATUS_SYNONYMS = Map.of("IN_PROGRESS",
			List.of("IN_PROGRESS", "PLAYING", "READING", "WATCHING", "BUILDING", "PAINTING"), "PLANNED",
			List.of("PLANNED", "BACKLOG", "UNBUILT", "SEALED"), "BACKLOG", List.of("BACKLOG", "PLANNED"));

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
