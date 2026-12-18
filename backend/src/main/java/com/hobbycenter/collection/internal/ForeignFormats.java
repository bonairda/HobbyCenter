package com.hobbycenter.collection.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.xml.SafeXml;

/**
 * Exportaciones de otras apps (ADR-105): Goodreads, Letterboxd y BoardGameGeek (CSV) y MyAnimeList
 * (XML). Se traducen a las columnas del importador de la colección (ADR-096) para que el resto
 * (emparejar con el catálogo, vista previa, guardar) sea el mismo. Las notas se pasan a la escala
 * de 1 a 10 y los estados a los genéricos (COMPLETED, IN_PROGRESS, PLANNED, ON_HOLD, DROPPED), que
 * luego se adaptan a los de cada hobby.
 */
final class ForeignFormats {

	/** Columnas de salida (nombres que entiende el importador). */
	static final List<String> HEADER = List.of("title", "code", "in_collection", "in_wishlist", "wishlist_priority",
			"tracking_status", "personal_rating", "started_at", "finished_at", "notes", "for_trade", "progress", "year");

	enum Format {

		AUTO, CSV, GOODREADS, LETTERBOXD, LETTERBOXD_WATCHLIST, BGG, MAL

	}

	/** @param source formato reconocido (CSV si es el propio del importador) */
	record Table(Format source, List<List<String>> rows) {
	}

	private ForeignFormats() {
	}

	/** Traduce el texto subido; con {@code AUTO} reconoce el formato por la cabecera. */
	static Table read(String text, Format format) {
		Format f = format == null ? Format.AUTO : format;
		String trimmed = text == null ? "" : text.stripLeading();
		if (f == Format.MAL || (f == Format.AUTO && trimmed.startsWith("<"))) {
			return new Table(Format.MAL, mal(trimmed));
		}
		List<List<String>> table = CsvReader.parse(text);
		if (table.isEmpty()) {
			return new Table(Format.CSV, table);
		}
		List<String> header = table.get(0).stream().map(h -> h.strip().toLowerCase(Locale.ROOT)).toList();
		if (f == Format.AUTO) {
			f = detect(header);
		}
		return switch (f) {
			case GOODREADS -> new Table(f, goodreads(table, header));
			case LETTERBOXD, LETTERBOXD_WATCHLIST -> new Table(f, letterboxd(table, header, f == Format.LETTERBOXD_WATCHLIST));
			case BGG -> new Table(f, bgg(table, header));
			default -> new Table(Format.CSV, table);
		};
	}

	static Format detect(List<String> header) {
		if (header.contains("book id") && header.contains("exclusive shelf")) {
			return Format.GOODREADS;
		}
		if (header.contains("letterboxd uri")) {
			return Format.LETTERBOXD;
		}
		if (header.contains("objectname") && header.contains("objectid")) {
			return Format.BGG;
		}
		return Format.CSV;
	}

	// --- Goodreads ----------------------------------------------------------------------------

	private static List<List<String>> goodreads(List<List<String>> table, List<String> h) {
		List<List<String>> out = start();
		for (List<String> r : table.subList(1, table.size())) {
			String shelf = get(r, h, "exclusive shelf").toLowerCase(Locale.ROOT);
			boolean toRead = shelf.equals("to-read");
			String status = switch (shelf) {
				case "read" -> "COMPLETED";
				case "currently-reading" -> "IN_PROGRESS";
				case "to-read" -> "";
				default -> shelf.contains("abandon") || shelf.contains("dnf") ? "DROPPED" : "";
			};
			boolean owned = number(get(r, h, "owned copies")) > 0;
			String code = isbn(get(r, h, "isbn13"));
			if (code.isEmpty()) {
				code = isbn(get(r, h, "isbn"));
			}
			out.add(withYear(row(get(r, h, "title"), code, !toRead && (owned || status.isEmpty()), toRead, "", status,
					scale(get(r, h, "my rating"), 5), "", date(get(r, h, "date read")), "", false), get(r, h, "original publication year")));
		}
		return out;
	}

	/** Goodreads exporta los ISBN como {@code ="9780439023481"}. */
	private static String isbn(String v) {
		return v.replace("=", "").replace("\"", "").strip();
	}

	// --- Letterboxd ---------------------------------------------------------------------------

	private static List<List<String>> letterboxd(List<List<String>> table, List<String> h, boolean watchlist) {
		List<List<String>> out = start();
		for (List<String> r : table.subList(1, table.size())) {
			String watched = date(get(r, h, "watched date"));
			if (watched.isEmpty() && !watchlist) {
				watched = date(get(r, h, "date"));
			}
			out.add(withYear(row(get(r, h, "name"), "", !watchlist, watchlist, "", watchlist ? "" : "COMPLETED",
					scale(get(r, h, "rating"), 5), "", watched, "", false), get(r, h, "year")));
		}
		return out;
	}

	// --- BoardGameGeek ------------------------------------------------------------------------

	private static List<List<String>> bgg(List<List<String>> table, List<String> h) {
		List<List<String>> out = start();
		for (List<String> r : table.subList(1, table.size())) {
			boolean own = flag(get(r, h, "own"));
			boolean wish = flag(get(r, h, "wishlist")) || flag(get(r, h, "wanttobuy"));
			if (!own && !wish) {
				continue; // Ni lo tiene ni lo quiere (jugado, tenido antes…)
			}
			String priority = get(r, h, "wishlistpriority");
			out.add(withYear(row(get(r, h, "objectname"), "", own, wish && !own,
					wish && !own && priority.matches("[1-5]") ? priority : "", "", scale(get(r, h, "rating"), 10), "",
					"", get(r, h, "comment"), own && flag(get(r, h, "fortrade"))), get(r, h, "yearpublished")));
		}
		return out;
	}

	// --- MyAnimeList --------------------------------------------------------------------------

	private static final Map<String, String> MAL_STATUS = Map.of("completed", "COMPLETED", "watching", "IN_PROGRESS",
			"reading", "IN_PROGRESS", "on-hold", "ON_HOLD", "dropped", "DROPPED", "plan to watch", "PLANNED",
			"plan to read", "PLANNED");

	private static List<List<String>> mal(String xml) {
		Document doc;
		try {
			doc = SafeXml.parse(xml);
		}
		catch (IllegalArgumentException ex) {
			throw ApiException.badRequest("import-format", "The file is not a valid MyAnimeList export");
		}
		List<List<String>> out = start();
		for (String tag : List.of("anime", "manga")) {
			NodeList entries = doc.getElementsByTagName(tag);
			for (int i = 0; i < entries.getLength(); i++) {
				Element e = (Element) entries.item(i);
				String title = SafeXml.text(e, tag.equals("anime") ? "series_title" : "manga_title");
				String status = MAL_STATUS.getOrDefault(SafeXml.text(e, "my_status").toLowerCase(Locale.ROOT), "");
				boolean planned = status.equals("PLANNED");
				String score = SafeXml.text(e, "my_score");
				out.add(row(title, "", !planned, planned, "", planned ? "" : status,
						score.equals("0") ? "" : scale(score, 10), date(SafeXml.text(e, "my_start_date")),
						date(SafeXml.text(e, "my_finish_date")), SafeXml.text(e, "my_comments"), false,
						planned ? "" : SafeXml.text(e, tag.equals("anime") ? "my_watched_episodes" : "my_read_chapters")));
			}
		}
		if (out.size() == 1 && doc.getElementsByTagName("myanimelist").getLength() == 0) {
			throw ApiException.badRequest("import-format", "The file is not a valid MyAnimeList export");
		}
		return out;
	}

	/**
	 * Lo mismo que {@link #mal(String)}, con el número de MyAnimeList de cada obra y si es manga: con
	 * él se encuentra en AniList aunque no esté aún en el catálogo (ADR-159).
	 */
	static List<com.hobbycenter.integration.MemberLists.ExportEntry> malEntries(String xml) {
		Document doc;
		try {
			doc = SafeXml.parse(xml == null ? "" : xml.stripLeading());
		}
		catch (IllegalArgumentException ex) {
			throw ApiException.badRequest("import-format", "The file is not a valid MyAnimeList export");
		}
		List<com.hobbycenter.integration.MemberLists.ExportEntry> out = new ArrayList<>();
		for (String tag : List.of("anime", "manga")) {
			boolean manga = tag.equals("manga");
			NodeList entries = doc.getElementsByTagName(tag);
			for (int i = 0; i < entries.getLength(); i++) {
				Element e = (Element) entries.item(i);
				String status = MAL_STATUS.get(SafeXml.text(e, "my_status").toLowerCase(Locale.ROOT));
				String rating = scale(SafeXml.text(e, "my_score"), 10);
				String progress = SafeXml.text(e, manga ? "my_read_chapters" : "my_watched_episodes").strip();
				String started = date(SafeXml.text(e, "my_start_date"));
				String finished = date(SafeXml.text(e, "my_finish_date"));
				String notes = SafeXml.text(e, "my_comments").strip();
				out.add(new com.hobbycenter.integration.MemberLists.ExportEntry(manga,
						SafeXml.text(e, manga ? "manga_mangadb_id" : "series_animedb_id").strip(),
						SafeXml.text(e, manga ? "manga_title" : "series_title"), status,
						rating.isEmpty() ? null : Integer.valueOf(rating),
						progress.matches("[1-9]\\d{0,5}") ? Integer.valueOf(progress) : null,
						started.isEmpty() ? null : LocalDate.parse(started),
						finished.isEmpty() ? null : LocalDate.parse(finished), notes.isEmpty() ? null : notes));
			}
		}
		return out;
	}

	// --- Comunes ------------------------------------------------------------------------------

	private static List<List<String>> start() {
		List<List<String>> out = new ArrayList<>();
		out.add(HEADER);
		return out;
	}

	private static List<String> row(String title, String code, boolean inCollection, boolean inWishlist,
			String priority, String status, String rating, String started, String finished, String notes,
			boolean forTrade) {
		return row(title, code, inCollection, inWishlist, priority, status, rating, started, finished, notes, forTrade, "");
	}

	private static List<String> row(String title, String code, boolean inCollection, boolean inWishlist,
			String priority, String status, String rating, String started, String finished, String notes,
			boolean forTrade, String progress) {
		return List.of(title, code, yes(inCollection), yes(inWishlist), priority, status, rating, started, finished,
				notes == null ? "" : notes, yes(forTrade), progress, "");
	}

	/** El año de salida, para no confundir dos con el mismo título (ADR-148). */
	private static List<String> withYear(List<String> row, String year) {
		List<String> out = new ArrayList<>(row);
		out.set(HEADER.indexOf("year"), year);
		return out;
	}

	/** «No» va vacío: lo que otra app no dice no quita nada de lo que ya hay en la colección. */
	private static String yes(boolean value) {
		return value ? "true" : "";
	}

	private static String get(List<String> r, List<String> header, String column) {
		int i = header.indexOf(column);
		return i < 0 || i >= r.size() || r.get(i) == null ? "" : r.get(i).strip();
	}

	/** Nota de 0..{@code max} (con decimales) a 1..10; vacía si no hay nota. */
	static String scale(String value, int max) {
		if (value == null || value.isBlank()) {
			return "";
		}
		try {
			BigDecimal v = new BigDecimal(value.strip().replace(',', '.'));
			if (v.signum() <= 0) {
				return "";
			}
			int ten = v.multiply(BigDecimal.TEN).divide(BigDecimal.valueOf(max), 0, RoundingMode.HALF_UP).intValue();
			return String.valueOf(Math.clamp(ten, 1, 10));
		}
		catch (NumberFormatException ex) {
			return ""; // «N/A» en BoardGameGeek
		}
	}

	private static double number(String value) {
		try {
			return Double.parseDouble(value.strip());
		}
		catch (NumberFormatException ex) {
			return 0;
		}
	}

	private static boolean flag(String value) {
		return value.equals("1") || value.equalsIgnoreCase("true");
	}

	private static final List<DateTimeFormatter> DATES = List.of(DateTimeFormatter.ISO_LOCAL_DATE,
			DateTimeFormatter.ofPattern("yyyy/MM/dd"), DateTimeFormatter.ofPattern("yyyy/M/d"));

	/** Fechas de las exportaciones a ISO; vacía si no hay (MyAnimeList usa 0000-00-00). */
	static String date(String value) {
		if (value == null || value.isBlank() || value.startsWith("0000")) {
			return "";
		}
		String v = value.strip();
		if (v.length() > 10 && v.charAt(10) == ' ') {
			v = v.substring(0, 10);
		}
		for (DateTimeFormatter f : DATES) {
			try {
				return LocalDate.parse(v, f).toString();
			}
			catch (DateTimeParseException ex) {
				// probar el siguiente
			}
		}
		return "";
	}

}
