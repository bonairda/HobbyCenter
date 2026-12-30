package com.hobbycenter.ledger.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.List;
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
import com.hobbycenter.ledger.LedgerBooks.LedgerSalesRequest;
import com.hobbycenter.ledger.LedgerBooks.LedgerStatsView;
import com.hobbycenter.ledger.LedgerBooks.LedgerWorthPointView;
import com.hobbycenter.ledger.LedgerBooks.LedgerPurchaseRequest;
import com.hobbycenter.ledger.TradeBooks;
import com.hobbycenter.ledger.TradeBooks.LedgerLinkRequest;
import com.hobbycenter.ledger.TradeBooks.LedgerLinkView;
import com.hobbycenter.ledger.TradeBooks.LedgerTradePointView;
import com.hobbycenter.ledger.TradeBooks.LedgerTradeRequest;
import com.hobbycenter.ledger.TradeBooks.LedgerTradeStatsView;
import com.hobbycenter.ledger.TradeBooks.LedgerTradeView;
import com.hobbycenter.ledger.TradeBooks.LedgerQuoteView;
import com.hobbycenter.ledger.LedgerBooks.Owner;
import com.hobbycenter.ledger.LedgerBooks.Query;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.HobbyCount;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;

/** Mis compras y ventas (ADR-197). Las de una tienda, en {@code ShopLedgerController}. */
@RestController
@RequestMapping("/api/v1/me/ledger")
class LedgerController {

	private final LedgerService ledger;

	private final TradeBooks trades;

	LedgerController(LedgerService ledger, TradeBooks trades) {
		this.trades = trades;
		this.ledger = ledger;
	}

	/** @param sold true, lo vendido; false, lo que queda por vender; sin él, todo */
	@GetMapping("/lots")
	PageResponse<LedgerLotView> listMyLedger(@RequestParam(required = false) Boolean sold,
			@RequestParam(required = false) String hobby, @RequestParam(required = false) String q,
			@RequestParam(required = false) Integer year, @RequestParam(required = false) UUID purchase,
			@RequestParam(defaultValue = "false") boolean unlinked,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "30") int size) {
		return ledger.lots(me(), new Query(sold, hobby, q, year, purchase, unlinked, page, size));
	}

	/** De qué hobbies hay algo apuntado; {@code trades}, de los intercambios. */
	@GetMapping("/hobbies")
	List<HobbyCount> countMyLedgerByHobby(@RequestParam(defaultValue = "false") boolean trades) {
		return ledger.hobbies(me(), trades);
	}

	@GetMapping("/stats")
	LedgerStatsView getMyLedgerStats(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) Integer year, @RequestParam(required = false) String currency) {
		return ledger.stats(me(), hobby, year, currency);
	}

	/** Lo pagado y lo que vale lo que queda por vender, día a día (ADR-380). */
	@GetMapping("/worth")
	List<LedgerWorthPointView> getMyLedgerWorth(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String currency) {
		return ledger.worth(me(), hobby, currency);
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

	/** @param estimated lo que no tiene precio de compra pero se sabe lo que vale hoy */
	record LedgerImportPreview(@Schema(requiredMode = REQUIRED) int paid, @Schema(requiredMode = REQUIRED) int estimated) {
	}

	@GetMapping("/from-collection")
	LedgerImportPreview previewMyLedgerImport(@RequestParam(required = false) String hobby) {
		return ledger.importable(CurrentUser.id(), hobby);
	}

	/**
	 * Trae lo que tengo en la colección y aún no está apuntado aquí: con su precio de compra y, con
	 * {@code estimated}, también lo demás por lo que vale hoy (ADR-323).
	 */
	@PostMapping("/from-collection")
	LedgerImportView fillMyLedgerFromCollection(@RequestParam(required = false) String hobby,
			@RequestParam(defaultValue = "false") boolean estimated) {
		return new LedgerImportView(ledger.fromCollection(CurrentUser.id(), hobby, estimated));
	}

	/** Vende a la vez varias cosas de la colección, que salen de ella (ADR-232). */
	@PostMapping("/sales")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void sellFromMyCollection(@Valid @RequestBody LedgerSalesRequest request) {
		ledger.sellFromCollection(CurrentUser.id(), request);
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

	/** Enlaza con el catálogo lo que se apuntó cuando no estaba (ADR-355). */
	@PostMapping("/link")
	LedgerLinkView linkMyLedger(@Valid @RequestBody LedgerLinkRequest request) {
		return trades.link(me(), request);
	}

	/** Los intercambios, lo más reciente primero (ADR-203). */
	@GetMapping("/trades")
	PageResponse<LedgerTradeView> listMyLedgerTrades(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return trades.trades(me(), hobby, q, page, size);
	}

	@GetMapping("/trades/stats")
	LedgerTradeStatsView getMyLedgerTradeStats(@RequestParam(required = false) String hobby) {
		return trades.tradeStats(me(), hobby);
	}

	/** Lo que ha ido valiendo cada parte desde el día del intercambio. */
	@GetMapping("/trades/{id}/history")
	List<LedgerTradePointView> getMyLedgerTradeHistory(@PathVariable UUID id) {
		return trades.tradeHistory(me(), id);
	}

	@PostMapping("/trades")
	@ResponseStatus(HttpStatus.CREATED)
	LedgerTradeView addMyLedgerTrade(@Valid @RequestBody LedgerTradeRequest request) {
		return trades.addTrade(me(), request);
	}

	@PutMapping("/trades/{id}")
	LedgerTradeView updateMyLedgerTrade(@PathVariable UUID id, @Valid @RequestBody LedgerTradeRequest request) {
		return trades.updateTrade(me(), id, request);
	}

	@DeleteMapping("/trades/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteMyLedgerTrade(@PathVariable UUID id) {
		trades.deleteTrade(me(), id);
	}

	/** Una compra conjunta: varias cosas pagadas de una vez (ADR-204). */
	@PostMapping("/purchases")
	@ResponseStatus(HttpStatus.CREATED)
	List<LedgerLotView> addMyLedgerPurchase(@Valid @RequestBody LedgerPurchaseRequest request) {
		return ledger.addPurchase(me(), request);
	}

	/** Lo que valen ese día unas cuantas cosas: rellena los precios al apuntar. */
	@GetMapping("/quotes")
	List<LedgerQuoteView> quoteItems(@RequestParam List<UUID> itemIds, @RequestParam(required = false) LocalDate day,
			@RequestParam(required = false) String currency) {
		return trades.quotes(CurrentUser.id(), itemIds, day, currency);
	}

	private static Owner me() {
		return Owner.user(CurrentUser.id());
	}

}
