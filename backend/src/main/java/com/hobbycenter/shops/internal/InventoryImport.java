package com.hobbycenter.shops.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;

/**
 * Importar el inventario de una tienda desde un CSV (ADR-080, Tienda Pro): cada fila es un
 * código de barras o ISBN (o el id del item), un precio y unas existencias, con estado opcional.
 * Crea o actualiza el producto de ese item y devuelve qué filas no se han podido emparejar.
 */
@Service
@Transactional
class InventoryImport {

	static final int MAX_ROWS = 2000;

	static final String FEATURE = "shop.inventory.import";

	private static final Set<String> CONDITIONS = Set.of("SEALED", "MINT", "NEAR_MINT", "GOOD", "PLAYED", "POOR");

	private final JdbcClient jdbc;

	private final ShopService shops;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final ProductService products;

	InventoryImport(JdbcClient jdbc, ShopService shops, ItemCatalog items, HobbyCatalog hobbies,
			ProductService products) {
		this.products = products;
		this.jdbc = jdbc;
		this.shops = shops;
		this.items = items;
		this.hobbies = hobbies;
	}

	record RowError(int line, String value, String reason) {
	}

	record Report(int created, int updated, List<RowError> errors) {
	}

	private record Row(int line, String key, Integer priceCents, Integer stock, String condition) {
	}

	Report run(UUID shopId, UUID userId, String csv) {
		shops.requireRole(shopId, userId, true);
		if (!shops.shopHas(shopId, FEATURE)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "shop-pro-required", "This needs Shop Pro");
		}
		List<String> lines = csv == null ? List.of() : csv.lines().filter((l) -> !l.isBlank()).toList();
		if (lines.isEmpty()) {
			throw ApiException.badRequest("csv-empty", "The file is empty");
		}
		char sep = lines.get(0).chars().filter((c) -> c == ';').count() > lines.get(0).chars().filter((c) -> c == ',').count()
				? ';' : ',';
		String[] header = split(lines.get(0), sep);
		Map<String, Integer> cols = columns(header);
		int start = cols.isEmpty() ? 0 : 1;
		if (cols.isEmpty()) {
			// Sin cabecera: código, precio, existencias, estado
			cols = Map.of("key", 0, "price", 1, "stock", 2, "condition", 3);
		}
		if (!cols.containsKey("key") || !cols.containsKey("price")) {
			throw ApiException.badRequest("csv-columns", "Columns needed: code (or item) and price");
		}
		if (lines.size() - start > MAX_ROWS) {
			throw ApiException.badRequest("csv-too-long", "At most " + MAX_ROWS + " rows");
		}
		List<RowError> errors = new ArrayList<>();
		List<Row> rows = new ArrayList<>();
		for (int i = start; i < lines.size(); i++) {
			String[] f = split(lines.get(i), sep);
			String key = cell(f, cols.get("key"));
			Integer price = cents(cell(f, cols.get("price")));
			String stockText = cell(f, cols.get("stock"));
			Integer stock = stockText.isEmpty() ? Integer.valueOf(1) : intOrNull(stockText);
			String condition = cell(f, cols.get("condition")).toUpperCase(Locale.ROOT).replace(' ', '_');
			if (key.isEmpty()) {
				errors.add(new RowError(i + 1, "", "missing-code"));
			}
			else if (price == null) {
				errors.add(new RowError(i + 1, key, "invalid-price"));
			}
			else if (stock == null || stock < 0) {
				errors.add(new RowError(i + 1, key, "invalid-stock"));
			}
			else {
				rows.add(new Row(i + 1, key, price, stock, CONDITIONS.contains(condition) ? condition : null));
			}
		}
		// Emparejar: id del item o código de barras/ISBN
		Set<String> codes = new HashSet<>();
		rows.forEach((r) -> {
			if (uuid(r.key()) == null) {
				codes.add(r.key().replaceAll("[\\s-]", ""));
			}
		});
		Map<String, UUID> byCode = items.publishedByCodes(codes);
		Map<UUID, ItemCatalog.ItemSummary> summaries = items.find(rows.stream().map((r) -> {
			UUID id = uuid(r.key());
			return id != null ? id : byCode.get(r.key().replaceAll("[\\s-]", ""));
		}).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet()));
		Map<UUID, UUID> existing = new HashMap<>();
		jdbc.sql("SELECT item_id, id FROM shop_products WHERE shop_id = :s AND item_id IS NOT NULL")
			.param("s", shopId)
			.query((rs, n) -> existing.put(rs.getObject("item_id", UUID.class), rs.getObject("id", UUID.class)))
			.list();
		int created = 0;
		int updated = 0;
		for (Row r : rows) {
			UUID itemId = uuid(r.key()) != null ? uuid(r.key()) : byCode.get(r.key().replaceAll("[\\s-]", ""));
			ItemCatalog.ItemSummary item = itemId == null ? null : summaries.get(itemId);
			if (item == null || !item.published()) {
				errors.add(new RowError(r.line(), r.key(), "not-found"));
				continue;
			}
			if (!hobbies.contentType(item.contentTypeId()).map(HobbyCatalog.ContentTypeSummary::sellable).orElse(false)) {
				errors.add(new RowError(r.line(), r.key(), "not-sellable"));
				continue;
			}
			UUID productId = existing.get(item.id());
			if (productId != null) {
				ProductService.Product before = products.product(productId).orElse(null);
				jdbc.sql("""
						UPDATE shop_products SET price_cents = :p, stock = :s, condition = coalesce(:c, condition), updated_at = now()
						WHERE id = :id
						""").param("p", r.priceCents()).param("s", r.stock()).param("c", r.condition()).param("id", productId)
					.update();
				if (before != null) {
					products.product(productId).ifPresent(after -> products.announce(before, after));
				}
				updated++;
			}
			else {
				UUID id = Ids.newId();
				jdbc.sql("""
						INSERT INTO shop_products (id, shop_id, item_id, hobby_id, item_title, price_cents, condition, stock, created_by)
						VALUES (:id, :shop, :item, :hobby, :title, :p, :c, :s, :user)
						""").param("id", id).param("shop", shopId).param("item", item.id()).param("hobby", item.hobbyId())
					.param("title", item.title()).param("p", r.priceCents()).param("c", r.condition()).param("s", r.stock())
					.param("user", userId).update();
				existing.put(item.id(), id);
				products.product(id).ifPresent(after -> products.announce(null, after));
				created++;
			}
		}
		errors.sort(java.util.Comparator.comparingInt(RowError::line));
		return new Report(created, updated, errors.size() > 200 ? errors.subList(0, 200) : errors);
	}

	/** Columnas por su nombre en la cabecera (es/en); vacío si la primera fila no es cabecera. */
	private static Map<String, Integer> columns(String[] header) {
		Map<String, Integer> cols = new HashMap<>();
		for (int i = 0; i < header.length; i++) {
			String h = header[i].strip().toLowerCase(Locale.ROOT);
			switch (h) {
				case "code", "codigo", "código", "ean", "isbn", "barcode", "item", "item_id", "id" -> cols.putIfAbsent("key", i);
				case "price", "precio", "pvp" -> cols.put("price", i);
				case "stock", "existencias", "cantidad", "quantity", "unidades" -> cols.put("stock", i);
				case "condition", "estado" -> cols.put("condition", i);
				default -> {
				}
			}
		}
		return cols;
	}

	private static String[] split(String line, char sep) {
		List<String> out = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		boolean quoted = false;
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (c == '"') {
				if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
					cur.append('"');
					i++;
				}
				else {
					quoted = !quoted;
				}
			}
			else if (c == sep && !quoted) {
				out.add(cur.toString());
				cur.setLength(0);
			}
			else {
				cur.append(c);
			}
		}
		out.add(cur.toString());
		return out.toArray(String[]::new);
	}

	private static String cell(String[] f, Integer i) {
		return i == null || i >= f.length ? "" : f[i].strip();
	}

	/** «19,99», «19.99» o «1.234,50» en céntimos. */
	static Integer cents(String text) {
		String t = text.replace("€", "").replace(" ", "").strip();
		if (t.isEmpty()) {
			return null;
		}
		if (t.contains(",") && t.contains(".")) {
			t = t.lastIndexOf(',') > t.lastIndexOf('.') ? t.replace(".", "").replace(',', '.') : t.replace(",", "");
		}
		else {
			t = t.replace(',', '.');
		}
		try {
			BigDecimal v = new BigDecimal(t);
			if (v.signum() < 0 || v.compareTo(BigDecimal.valueOf(100_000)) > 0) {
				return null;
			}
			return v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).intValueExact();
		}
		catch (ArithmeticException | NumberFormatException ex) {
			return null;
		}
	}

	private static Integer intOrNull(String t) {
		try {
			return Integer.valueOf(t.strip());
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	private static UUID uuid(String t) {
		try {
			return t.length() == 36 ? UUID.fromString(t) : null;
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
