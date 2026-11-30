package com.hobbycenter.shops.internal;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.web.ApiException;

/**
 * Cómo vende cada tienda en la compra directa (ADR-107): formas de pago que acepta (siempre a la
 * tienda; el dinero no pasa por HobbyCenter), si envía y cuánto cuesta el envío, e instrucciones de
 * pago que ve quien compra (p. ej., el número de Bizum).
 */
@Service
@Transactional
class ShopSalesService {

	static final List<String> METHODS = List.of("IN_STORE", "CASH_ON_DELIVERY", "BIZUM", "TRANSFER");

	/** @param shippingCents coste del envío (null = gratis o a convenir) */
	record Sales(Set<String> paymentMethods, boolean ships, Integer shippingCents, String paymentInstructions) {
	}

	private final JdbcClient jdbc;

	private final ShopService shops;

	ShopSalesService(JdbcClient jdbc, ShopService shops) {
		this.jdbc = jdbc;
		this.shops = shops;
	}

	@Transactional(readOnly = true)
	Sales get(UUID shopId) {
		return jdbc.sql("SELECT sale_payment_methods, ships, shipping_cents, payment_instructions FROM shops WHERE id = :id")
			.param("id", shopId)
			.query((rs, n) -> new Sales(parse(rs.getString(1)), rs.getBoolean(2), (Integer) rs.getObject(3),
					rs.getString(4)))
			.optional()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Shop not found"));
	}

	Sales update(UUID shopId, UUID userId, Sales s) {
		shops.requireRole(shopId, userId, true);
		Set<String> methods = s.paymentMethods() == null ? Set.of() : new LinkedHashSet<>(s.paymentMethods());
		if (methods.isEmpty() || !METHODS.containsAll(methods)) {
			throw ApiException.badRequest("validation", "paymentMethods: at least one of " + METHODS);
		}
		if (!s.ships() && methods.contains("CASH_ON_DELIVERY")) {
			throw ApiException.badRequest("validation", "Cash on delivery needs shipping");
		}
		if (s.shippingCents() != null && (s.shippingCents() < 0 || s.shippingCents() > 100_000)) {
			throw ApiException.badRequest("validation", "shippingCents: 0-100000");
		}
		String instructions = s.paymentInstructions() == null || s.paymentInstructions().isBlank() ? null
				: s.paymentInstructions().strip();
		if (instructions != null && instructions.length() > 500) {
			throw ApiException.badRequest("validation", "paymentInstructions: max 500 characters");
		}
		jdbc.sql("""
				UPDATE shops SET sale_payment_methods = :m, ships = :ships, shipping_cents = :cost,
				       payment_instructions = :instr, updated_at = now()
				WHERE id = :id
				""")
			.param("m", METHODS.stream().filter(methods::contains).reduce((a, b) -> a + "," + b).orElse("IN_STORE"))
			.param("ships", s.ships())
			.param("cost", s.ships() ? s.shippingCents() : null, java.sql.Types.INTEGER)
			.param("instr", instructions, java.sql.Types.VARCHAR)
			.param("id", shopId)
			.update();
		return get(shopId);
	}

	private static Set<String> parse(String csv) {
		return new LinkedHashSet<>(Arrays.stream(csv == null ? new String[0] : csv.split(","))
			.map(String::strip)
			.filter(METHODS::contains)
			.toList());
	}

}
