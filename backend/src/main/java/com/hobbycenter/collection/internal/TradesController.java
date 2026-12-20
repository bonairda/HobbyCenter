package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Intercambios sugeridos y préstamos (ADR-104). */
@RestController
@RequestMapping("/api/v1")
class TradesController {

	private final TradeService trades;

	private final LoanService loans;

	TradesController(TradeService trades, LoanService loans) {
		this.trades = trades;
		this.loans = loans;
	}

	record TradePersonView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl) {
	}

	/** @param theyHave lo que ofrece y yo quiero; {@code theyWant}: lo que quiere y yo ofrezco */
	record TradeMatchView(@Schema(requiredMode = REQUIRED) TradePersonView user,
			@Schema(requiredMode = REQUIRED) List<CollectionItemRef> theyHave,
			@Schema(requiredMode = REQUIRED) List<CollectionItemRef> theyWant) {
	}

	/** @param offering copias que ofrezco para intercambiar; {@code wishing}: items de mi lista de deseos */
	record TradeSuggestionsView(@Schema(requiredMode = REQUIRED) int offering,
			@Schema(requiredMode = REQUIRED) int wishing, @Schema(requiredMode = REQUIRED) List<TradeMatchView> matches,
			@Schema(requiredMode = REQUIRED, description = "En un solo sentido") List<TradeMatchView> oneWay) {
	}

	/** Personas con las que hay un intercambio posible en los dos sentidos (hasta 50). */
	@GetMapping("/me/trades/suggestions")
	TradeSuggestionsView listTradeSuggestions(@RequestParam(required = false) String hobby) {
		TradeService.Suggestions s = trades.suggestions(CurrentUser.id(), hobby);
		return new TradeSuggestionsView(s.offering(), s.wishing(), views(s.matches()), views(s.oneWay()));
	}

	private static List<TradeMatchView> views(List<TradeService.Match> matches) {
		return matches.stream().map(m -> new TradeMatchView(person(m.user()), m.theyHave(), m.theyWant())).toList();
	}

	// --- Préstamos -------------------------------------------------------------------------

	/**
	 * @param borrowerUsername persona de HobbyCenter (o, si no, {@code borrowerName})
	 * @param lentOn por defecto, hoy; {@code remind}: avisar el día {@code dueOn}
	 */
	record LoanRequest(@Schema(requiredMode = REQUIRED) UUID itemId, String borrowerUsername, String borrowerName,
			LocalDate lentOn, LocalDate dueOn, Boolean remind, String notes) {
	}

	/** @param borrower persona de la app (si lo es); si no, {@code borrowerName} */
	record LoanView(@Schema(requiredMode = REQUIRED) UUID id, CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) TradePersonView owner, TradePersonView borrower, String borrowerName,
			@Schema(requiredMode = REQUIRED) LocalDate lentOn, LocalDate dueOn,
			@Schema(requiredMode = REQUIRED) boolean remind, String notes, LocalDate returnedOn) {
	}

	record LoansView(@Schema(requiredMode = REQUIRED) List<LoanView> lent,
			@Schema(requiredMode = REQUIRED) List<LoanView> borrowed) {
	}

	/** Lo que he prestado (lo que sigue fuera y lo devuelto en el último año) y lo que me han prestado. */
	@GetMapping("/me/loans")
	LoansView listMyLoans(@RequestParam(required = false) UUID itemId) {
		UUID me = CurrentUser.id();
		return new LoansView(loans.lent(me, itemId).stream().map(TradesController::view).toList(),
				itemId == null ? loans.borrowed(me).stream().map(TradesController::view).toList() : List.of());
	}

	@PostMapping("/me/loans")
	@ResponseStatus(HttpStatus.CREATED)
	LoanView createLoan(@RequestBody LoanRequest r) {
		return view(loans.create(CurrentUser.id(), new LoanService.LoanData(r.itemId(), r.borrowerUsername(),
				r.borrowerName(), r.lentOn(), r.dueOn(), Boolean.TRUE.equals(r.remind()), r.notes())));
	}

	@PostMapping("/me/loans/{id}/return")
	LoanView returnLoan(@PathVariable UUID id) {
		return view(loans.markReturned(CurrentUser.id(), id));
	}

	/** Quien prestó lo borra; quien lo tiene lo quita de «Me han prestado». */
	@DeleteMapping("/me/loans/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteLoan(@PathVariable UUID id) {
		loans.delete(CurrentUser.id(), id);
	}

	private static TradePersonView person(PublicUser u) {
		return u == null ? null
				: new TradePersonView(u.username(), u.displayName(),
						u.avatarFileId() == null ? null : FileCatalog.thumbUrl(u.avatarFileId()));
	}

	private static LoanView view(LoanService.LoanWithRefs l) {
		LoanService.Loan x = l.loan();
		return new LoanView(x.id(), l.item(), person(l.owner()), person(l.borrower()), x.borrowerName(), x.lentOn(),
				x.dueOn(), x.remind(), x.notes(), x.returnedOn());
	}

}
