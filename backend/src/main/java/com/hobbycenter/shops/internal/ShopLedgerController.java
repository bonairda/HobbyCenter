package com.hobbycenter.shops.internal;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.ledger.LedgerBooks;
import com.hobbycenter.ledger.LedgerBooks.LedgerLotRequest;
import com.hobbycenter.ledger.LedgerBooks.LedgerLotView;
import com.hobbycenter.ledger.LedgerBooks.LedgerReportView;
import com.hobbycenter.ledger.LedgerBooks.LedgerSaleRequest;
import com.hobbycenter.ledger.LedgerBooks.LedgerStatsView;
import com.hobbycenter.ledger.LedgerBooks.Owner;
import com.hobbycenter.ledger.LedgerBooks.Query;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;

import jakarta.validation.Valid;

/**
 * Compras y ventas de una tienda (ADR-197). Lo ve todo el equipo; lo cambian el propietario y los
 * encargados.
 */
@RestController
@RequestMapping("/api/v1/shops/{shopId}/ledger")
class ShopLedgerController {

	private final LedgerBooks ledger;

	private final ShopService shops;

	ShopLedgerController(LedgerBooks ledger, ShopService shops) {
		this.ledger = ledger;
		this.shops = shops;
	}

	@GetMapping("/lots")
	PageResponse<LedgerLotView> listShopLedger(@PathVariable UUID shopId, @RequestParam(required = false) Boolean sold,
			@RequestParam(required = false) String hobby, @RequestParam(required = false) String q,
			@RequestParam(required = false) Integer year, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "30") int size) {
		return ledger.lots(shop(shopId, false), new Query(sold, hobby, q, year, page, size));
	}

	@GetMapping("/stats")
	LedgerStatsView getShopLedgerStats(@PathVariable UUID shopId, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) Integer year, @RequestParam(required = false) String currency) {
		return ledger.stats(shop(shopId, false), hobby, year, currency);
	}

	/** El balance de un día o de varios (sin fechas, hoy) con todo lo comprado y vendido. */
	@GetMapping("/report")
	LedgerReportView getShopLedgerReport(@PathVariable UUID shopId, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) String currency) {
		return ledger.report(shop(shopId, false), from, to, hobby, currency);
	}

	@PostMapping("/lots")
	@ResponseStatus(HttpStatus.CREATED)
	LedgerLotView addToShopLedger(@PathVariable UUID shopId, @Valid @RequestBody LedgerLotRequest request) {
		return ledger.add(shop(shopId, true), request);
	}

	@PutMapping("/lots/{id}")
	LedgerLotView updateShopLedgerLot(@PathVariable UUID shopId, @PathVariable UUID id,
			@Valid @RequestBody LedgerLotRequest request) {
		return ledger.update(shop(shopId, true), id, request);
	}

	@PostMapping("/lots/{id}/sell")
	LedgerLotView sellShopLedgerLot(@PathVariable UUID shopId, @PathVariable UUID id,
			@Valid @RequestBody LedgerSaleRequest request) {
		return ledger.sell(shop(shopId, true), id, request);
	}

	@PostMapping("/lots/{id}/reopen")
	LedgerLotView reopenShopLedgerLot(@PathVariable UUID shopId, @PathVariable UUID id) {
		return ledger.reopen(shop(shopId, true), id);
	}

	@DeleteMapping("/lots/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteShopLedgerLot(@PathVariable UUID shopId, @PathVariable UUID id) {
		ledger.delete(shop(shopId, true), id);
	}

	private Owner shop(UUID shopId, boolean edit) {
		shops.requireRole(shopId, CurrentUser.id(), edit);
		return Owner.shop(shopId);
	}

}
