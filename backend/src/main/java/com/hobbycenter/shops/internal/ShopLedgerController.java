package com.hobbycenter.shops.internal;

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

import com.hobbycenter.ledger.LedgerBooks;
import com.hobbycenter.ledger.LedgerBooks.LedgerLotRequest;
import com.hobbycenter.ledger.LedgerBooks.LedgerLotView;
import com.hobbycenter.ledger.LedgerBooks.LedgerReportView;
import com.hobbycenter.ledger.LedgerBooks.LedgerSaleRequest;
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
import com.hobbycenter.ledger.LedgerBooks.Owner;
import com.hobbycenter.ledger.LedgerBooks.Query;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.HobbyCount;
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

	private final TradeBooks trades;

	ShopLedgerController(LedgerBooks ledger, ShopService shops, TradeBooks trades) {
		this.trades = trades;
		this.ledger = ledger;
		this.shops = shops;
	}

	@GetMapping("/lots")
	PageResponse<LedgerLotView> listShopLedger(@PathVariable UUID shopId, @RequestParam(required = false) Boolean sold,
			@RequestParam(required = false) String hobby, @RequestParam(required = false) String q,
			@RequestParam(required = false) Integer year, @RequestParam(required = false) UUID purchase,
			@RequestParam(defaultValue = "false") boolean unlinked,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "30") int size) {
		return ledger.lots(shop(shopId, false), new Query(sold, hobby, q, year, purchase, unlinked, page, size));
	}

	/** De qué hobbies hay algo apuntado; {@code trades}, de los intercambios. */
	@GetMapping("/hobbies")
	List<HobbyCount> countShopLedgerByHobby(@PathVariable UUID shopId,
			@RequestParam(defaultValue = "false") boolean trades) {
		return ledger.hobbies(shop(shopId, false), trades);
	}

	@GetMapping("/stats")
	LedgerStatsView getShopLedgerStats(@PathVariable UUID shopId, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) Integer year, @RequestParam(required = false) String currency) {
		return ledger.stats(shop(shopId, false), hobby, year, currency);
	}

	/** Lo pagado y lo que vale lo que queda por vender, día a día (ADR-380). */
	@GetMapping("/worth")
	List<LedgerWorthPointView> getShopLedgerWorth(@PathVariable UUID shopId, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) String currency) {
		return ledger.worth(shop(shopId, false), hobby, currency);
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

	/** Enlaza con el catálogo lo que se apuntó cuando no estaba (ADR-355). */
	@PostMapping("/link")
	LedgerLinkView linkShopLedger(@PathVariable UUID shopId, @Valid @RequestBody LedgerLinkRequest request) {
		return trades.link(shop(shopId, true), request);
	}

	/** Los intercambios, lo más reciente primero (ADR-203). */
	@GetMapping("/trades")
	PageResponse<LedgerTradeView> listShopLedgerTrades(@PathVariable UUID shopId, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return trades.trades(shop(shopId, false), hobby, q, page, size);
	}

	@GetMapping("/trades/stats")
	LedgerTradeStatsView getShopLedgerTradeStats(@PathVariable UUID shopId, @RequestParam(required = false) String hobby) {
		return trades.tradeStats(shop(shopId, false), hobby);
	}

	/** Lo que ha ido valiendo cada parte desde el día del intercambio. */
	@GetMapping("/trades/{id}/history")
	List<LedgerTradePointView> getShopLedgerTradeHistory(@PathVariable UUID shopId, @PathVariable UUID id) {
		return trades.tradeHistory(shop(shopId, false), id);
	}

	@PostMapping("/trades")
	@ResponseStatus(HttpStatus.CREATED)
	LedgerTradeView addShopLedgerTrade(@PathVariable UUID shopId, @Valid @RequestBody LedgerTradeRequest request) {
		return trades.addTrade(shop(shopId, true), request);
	}

	@PutMapping("/trades/{id}")
	LedgerTradeView updateShopLedgerTrade(@PathVariable UUID shopId, @PathVariable UUID id, @Valid @RequestBody LedgerTradeRequest request) {
		return trades.updateTrade(shop(shopId, true), id, request);
	}

	@DeleteMapping("/trades/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteShopLedgerTrade(@PathVariable UUID shopId, @PathVariable UUID id) {
		trades.deleteTrade(shop(shopId, true), id);
	}

	/** Una compra conjunta: varias cosas pagadas de una vez (ADR-204). */
	@PostMapping("/purchases")
	@ResponseStatus(HttpStatus.CREATED)
	List<LedgerLotView> addShopLedgerPurchase(@PathVariable UUID shopId, @Valid @RequestBody LedgerPurchaseRequest request) {
		return ledger.addPurchase(shop(shopId, true), request);
	}

	private Owner shop(UUID shopId, boolean edit) {
		shops.requireRole(shopId, CurrentUser.id(), edit);
		return Owner.shop(shopId);
	}

}
