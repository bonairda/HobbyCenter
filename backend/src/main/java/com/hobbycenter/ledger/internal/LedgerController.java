package com.hobbycenter.ledger.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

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

import com.hobbycenter.ledger.LedgerBooks.LedgerLotRequest;
import com.hobbycenter.ledger.LedgerBooks.LedgerLotView;
import com.hobbycenter.ledger.LedgerBooks.LedgerReportView;
import com.hobbycenter.ledger.LedgerBooks.LedgerSaleRequest;
import com.hobbycenter.ledger.LedgerBooks.LedgerStatsView;
import com.hobbycenter.ledger.LedgerBooks.Owner;
import com.hobbycenter.ledger.LedgerBooks.Query;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;

/** Mis compras y ventas (ADR-197). Las de una tienda, en {@code ShopLedgerController}. */
@RestController
@RequestMapping("/api/v1/me/ledger")
class LedgerController {

	private final LedgerService ledger;

	LedgerController(LedgerService ledger) {
		this.ledger = ledger;
	}

	/** @param sold true, lo vendido; false, lo que queda por vender; sin él, todo */
	@GetMapping("/lots")
	PageResponse<LedgerLotView> listMyLedger(@RequestParam(required = false) Boolean sold,
			@RequestParam(required = false) String hobby, @RequestParam(required = false) String q,
			@RequestParam(required = false) Integer year, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "30") int size) {
		return ledger.lots(me(), new Query(sold, hobby, q, year, page, size));
	}

	@GetMapping("/stats")
	LedgerStatsView getMyLedgerStats(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) Integer year, @RequestParam(required = false) String currency) {
		return ledger.stats(me(), hobby, year, currency);
	}

	/** El balance de un día o de varios (sin fechas, hoy) con todo lo comprado y vendido. */
	@GetMapping("/report")
	LedgerReportView getMyLedgerReport(@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) String currency) {
		return ledger.report(me(), from, to, hobby, currency);
	}

	@PostMapping("/lots")
	@ResponseStatus(HttpStatus.CREATED)
	LedgerLotView addToMyLedger(@Valid @RequestBody LedgerLotRequest request) {
		return ledger.add(me(), request);
	}

	record LedgerImportView(@Schema(requiredMode = REQUIRED) int added) {
	}

	/** Trae lo que tengo en la colección con su precio de compra y aún no está apuntado aquí. */
	@PostMapping("/from-collection")
	LedgerImportView fillMyLedgerFromCollection() {
		return new LedgerImportView(ledger.fromCollection(CurrentUser.id()));
	}

	@PutMapping("/lots/{id}")
	LedgerLotView updateMyLedgerLot(@PathVariable UUID id, @Valid @RequestBody LedgerLotRequest request) {
		return ledger.update(me(), id, request);
	}

	@PostMapping("/lots/{id}/sell")
	LedgerLotView sellMyLedgerLot(@PathVariable UUID id, @Valid @RequestBody LedgerSaleRequest request) {
		return ledger.sell(me(), id, request);
	}

	@PostMapping("/lots/{id}/reopen")
	LedgerLotView reopenMyLedgerLot(@PathVariable UUID id) {
		return ledger.reopen(me(), id);
	}

	@DeleteMapping("/lots/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteMyLedgerLot(@PathVariable UUID id) {
		ledger.delete(me(), id);
	}

	private static Owner me() {
		return Owner.user(CurrentUser.id());
	}

}
