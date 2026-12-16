package com.hobbycenter.content.internal;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Añadir items escaneando (Fase 17, ADR-059): candidatos del catálogo de un hobby a partir
 * de un código de barras (EAN/UPC/ISBN) o del texto reconocido en una foto (nombre de una
 * carta). El usuario siempre confirma; al confirmar un código, se recuerda para el item
 * ({@code item_codes}) y el siguiente que lo escanee lo encuentra directamente.
 */
@Service
@Transactional(readOnly = true)
class ItemScanService {

	/** Códigos aprendidos que un usuario puede asociar por hora. */
	static final int CODES_PER_HOUR = 60;

	/** Búsquedas por texto por usuario y minuto (cada una compara con todo el catálogo del hobby). */
	static final int TEXT_SCANS_PER_MINUTE = 30;

	private static final int MAX_LINES = 12;

	private static final int MAX_RESULTS = 10;

	private final JdbcClient jdbc;

	private final ItemRepository items;

	private final ItemViews views;

	private final HobbyCatalog catalog;

	private final RateLimiter limiter;

	private final Clock clock;

	ItemScanService(JdbcClient jdbc, ItemRepository items, ItemViews views, HobbyCatalog catalog, RateLimiter limiter,
			Clock clock) {
		this.jdbc = jdbc;
		this.items = items;
		this.views = views;
		this.catalog = catalog;
		this.limiter = limiter;
		this.clock = clock;
	}

	// --- Código de barras ---------------------------------------------------------------

	/**
	 * Items publicados del hobby con ese código: los asociados por usuarios y los que lo
	 * tienen como valor de un atributo de texto (p.ej. {@code isbn}). Se prueban también las
	 * variantes equivalentes (UPC-A ↔ EAN-13, ISBN-10 ↔ ISBN-13).
	 */
	List<ItemCardView> byCode(String hobby, String section, String rawCode) {
		String code = normalize(rawCode);
		List<ContentTypeSummary> types = types(hobby);
		Set<String> variants = variants(code);
		Set<String> keys = new LinkedHashSet<>();
		for (ContentTypeSummary t : types) {
			catalog.publishedSchema(t.id())
				.ifPresent(s -> s.attributes()
					.stream()
					.filter(a -> a.type() == AttributeType.STRING)
					.forEach(a -> keys.add(a.key())));
		}
		List<String> conditions = new ArrayList<>();
		conditions.add("i.id IN (SELECT item_id FROM item_codes WHERE code IN (:codes))");
		Map<String, Object> params = new LinkedHashMap<>();
		int n = 0;
		for (String key : keys.stream().limit(40).toList()) {
			for (String v : variants) {
				// @> usa el índice GIN de attributes
				conditions.add("i.attributes @> jsonb_build_object(CAST(:k" + n + " AS text), CAST(:v" + n + " AS text))");
				params.put("k" + n, key);
				params.put("v" + n, v);
				n++;
			}
		}
		var spec = jdbc.sql("""
				SELECT i.id FROM items i
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)
				  AND (%s)%s
				ORDER BY lower(i.title), i.id
				LIMIT :limit
				""".formatted(String.join(" OR ", conditions), CardSets.IN_SECTION))
			.param("sectionAttr", CardSets.sectionAttribute(types, section))
			.param("section", section)
			.param("types", types.stream().map(ContentTypeSummary::id).toList())
			.param("codes", variants)
			.param("limit", MAX_RESULTS);
		for (Map.Entry<String, Object> p : params.entrySet()) {
			spec = spec.param(p.getKey(), p.getValue());
		}
		return cards(spec.query(UUID.class).list());
	}

	// --- Texto reconocido -----------------------------------------------------------------

	/**
	 * Candidatos para el texto reconocido en una foto: por cada línea, títulos parecidos
	 * (trigramas) o contenidos en ella; ordenados por la mejor coincidencia.
	 */
	List<ItemCardView> byText(String hobby, String section, String text) {
		List<ContentTypeSummary> types = types(hobby);
		List<String> lines = lines(text);
		if (lines.isEmpty()) {
			return List.of();
		}
		if (!limiter.tryAcquire("item-scan-text|" + CurrentUser.id(), TEXT_SCANS_PER_MINUTE, Duration.ofMinutes(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many scans, try again later");
		}
		List<UUID> ids = jdbc.sql("""
				SELECT t.id FROM (
				  SELECT i.id, i.title, hc_unaccent(lower(i.title)) AS norm,
				         trim(regexp_replace(hc_unaccent(lower(i.title)), '[^a-z0-9]+', ' ', 'g')) AS words
				  FROM items i
				  WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)
				    AND (CAST(:sectionAttr AS text) IS NULL OR i.attributes ->> CAST(:sectionAttr AS text) = :section)
				) t
				CROSS JOIN (SELECT unnest(string_to_array(:lines, E'\\n')) AS line) l
				WHERE t.norm % l.line
				   OR (length(t.words) >= 4 AND ' ' || l.line || ' ' LIKE '% ' || t.words || ' %')
				GROUP BY t.id, t.title
				ORDER BY max(CASE WHEN ' ' || l.line || ' ' LIKE '% ' || t.words || ' %' THEN 1.0
				                  ELSE similarity(t.norm, l.line) END) DESC, lower(t.title), t.id
				LIMIT :limit
				""")
			.param("types", types.stream().map(ContentTypeSummary::id).toList())
			.param("sectionAttr", CardSets.sectionAttribute(types, section))
			.param("section", section)
			.param("lines", String.join("\n", lines))
			.param("limit", MAX_RESULTS)
			.query(UUID.class)
			.list();
		return cards(ids);
	}

	/** Líneas útiles del texto: en minúsculas, sin acentos ni signos, de 3 a 80 caracteres. */
	static List<String> lines(String text) {
		if (text == null) {
			return List.of();
		}
		Set<String> out = new LinkedHashSet<>();
		for (String raw : text.split("\\R")) {
			String line = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
				.replaceAll("\\p{M}+", "")
				.toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9]+", " ")
				.strip();
			if (line.length() > 80) {
				line = line.substring(0, 80).strip();
			}
			if (line.length() >= 3 && line.chars().filter(Character::isLetter).count() >= 3) {
				out.add(line);
			}
			if (out.size() == MAX_LINES) {
				break;
			}
		}
		return List.copyOf(out);
	}

	// --- Posibles duplicados -------------------------------------------------------------

	/**
	 * Items publicados del mismo tipo con un título parecido (trigramas, similitud ≥ 0,4) al del
	 * item dado; para que quien revisa una propuesta vea si ya existe (ADR-062).
	 */
	List<ItemCardView> similar(UUID itemId) {
		Item item = items.findLive(itemId).orElseThrow(() -> ApiException.notFound("Item"));
		List<UUID> ids = jdbc.sql("""
				SELECT i.id FROM items i
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id = :type AND i.id <> :id
				  AND similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:title))) >= 0.4
				ORDER BY similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:title))) DESC, i.id
				LIMIT 5
				""")
			.param("type", item.getContentTypeId())
			.param("id", itemId)
			.param("title", item.getTitle())
			.query(UUID.class)
			.list();
		return cards(ids);
	}

	// --- Códigos aprendidos -----------------------------------------------------------------

	/** Recuerda que el código escaneado corresponde a este item (lo confirma el usuario). */
	@Transactional
	void addCode(UUID itemId, String rawCode) {
		String code = normalize(rawCode);
		Item item = items.findLive(itemId).filter(Item::isPublished).orElseThrow(() -> ApiException.notFound("Item"));
		boolean publicType = catalog.contentType(item.getContentTypeId()).map(ContentTypeSummary::isPublic).orElse(false);
		if (!publicType) {
			throw ApiException.notFound("Item");
		}
		UUID user = CurrentUser.id();
		if (!limiter.tryAcquire("item-code|" + user, CODES_PER_HOUR, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many codes, try again later");
		}
		jdbc.sql("""
				INSERT INTO item_codes (code, item_id, added_by, created_at) VALUES (:code, :item, :user, :now)
				ON CONFLICT (code, item_id) DO NOTHING
				""")
			.param("code", code)
			.param("item", itemId)
			.param("user", user)
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.update();
	}

	List<String> codes(UUID itemId) {
		return jdbc.sql("SELECT code FROM item_codes WHERE item_id = :item ORDER BY created_at, code")
			.param("item", itemId)
			.query(String.class)
			.list();
	}

	@Transactional
	void removeCode(UUID itemId, String code) {
		int removed = jdbc.sql("DELETE FROM item_codes WHERE item_id = :item AND code = :code")
			.param("item", itemId)
			.param("code", code == null ? "" : code.strip().toUpperCase(Locale.ROOT))
			.update();
		if (removed == 0) {
			throw ApiException.notFound("Code");
		}
	}

	// --- Utilidades ---------------------------------------------------------------------------

	/** Dígitos de un EAN-8, UPC-A, EAN-13 o ITF-14, o un ISBN-10 (puede acabar en X). */
	static String normalize(String raw) {
		String code = raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
		if (!code.matches("\\d{8,14}") && !code.matches("\\d{9}[\\dX]")) {
			throw ApiException.badRequest("invalid-code", "code: 8-14 digits (EAN, UPC, ISBN)");
		}
		return code;
	}

	/** El código y sus equivalentes: UPC-A ↔ EAN-13 con 0 delante, ISBN-10 ↔ ISBN-13 (978). */
	static Set<String> variants(String code) {
		Set<String> out = new LinkedHashSet<>();
		out.add(code);
		if (code.length() == 12) {
			out.add("0" + code);
		}
		if (code.length() == 13 && code.startsWith("0")) {
			out.add(code.substring(1));
		}
		if (code.length() == 10) {
			String isbn13 = "978" + code.substring(0, 9);
			out.add(isbn13 + ean13Check(isbn13));
		}
		if (code.length() == 13 && code.startsWith("978")) {
			String body = code.substring(3, 12);
			out.add(body + isbn10Check(body));
		}
		return out;
	}

	private static int ean13Check(String twelve) {
		int sum = 0;
		for (int i = 0; i < 12; i++) {
			sum += (twelve.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
		}
		return (10 - sum % 10) % 10;
	}

	private static String isbn10Check(String nine) {
		int sum = 0;
		for (int i = 0; i < 9; i++) {
			sum += (nine.charAt(i) - '0') * (10 - i);
		}
		int check = (11 - sum % 11) % 11;
		return check == 10 ? "X" : String.valueOf(check);
	}

	private List<ContentTypeSummary> types(String hobby) {
		if (hobby == null || hobby.isBlank()) {
			throw ApiException.badRequest("validation", "hobby: required");
		}
		catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby"));
		List<ContentTypeSummary> types = catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbySlug().equals(hobby))
			.toList();
		if (types.isEmpty()) {
			throw ApiException.notFound("Hobby");
		}
		return types;
	}

	private List<ItemCardView> cards(List<UUID> ids) {
		return ids.isEmpty() ? List.of() : views.inOrder(ids, items.findLive(ids), views::card);
	}

}
