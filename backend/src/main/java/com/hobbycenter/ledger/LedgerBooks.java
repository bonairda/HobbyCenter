package com.hobbycenter.ledger;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.hobbycenter.shared.web.HobbyCount;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * El cuaderno de compras y ventas de una persona o de una tienda (ADR-197). Quien llama ha comprobado
 * antes que puede verlo o cambiarlo.
 */
public interface LedgerBooks {

	/** De quién es el cuaderno: de una persona o de una tienda, nunca de las dos. */
	record Owner(UUID userId, UUID shopId) {

		public static Owner user(UUID id) {
			return new Owner(id, null);
		}

		public static Owner shop(UUID id) {
			return new Owner(null, id);
		}

	}

	/** @param sold null = todo; {@code hobby}, slug; {@code year}, comprado o vendido ese año; {@code purchase}, una compra conjunta; {@code unlinked}, solo lo que no está en el catálogo */
	record Query(Boolean sold, String hobby, String q, Integer year, UUID purchase, boolean unlinked, int page, int size) {
	}

	/**
	 * Un lote. Los importes son de todas sus unidades.
	 * @param boughtOn sin fecha, hoy
	 * @param buyCents null = no se sabe lo que costó: su ganancia no se cuenta
	 * @param sellCents null = todavía sin vender
	 * @param costsCents envío, comisiones… de la venta
	 * @param soldOn sin fecha, hoy
	 * @param updateCollection solo personas y al crear: suma lo comprado a la colección o le resta lo vendido
	 * @param language idioma de la carta
	 * @param valueCents lo que vale todo ese día (el de la venta, si está vendido), si la web no lo sabe (ADR-295)
	 */
	record LedgerLotRequest(UUID itemId, @Size(max = 300) String title, @Size(max = 80) String hobby,
			@Min(1) @Max(100_000) Integer quantity, @Size(min = 3, max = 3) String currency,
			@Min(0) @Max(100_000_000_000L) Long buyCents, LocalDate boughtOn,
			@Min(0) @Max(100_000_000_000L) Long sellCents, @Min(0) @Max(100_000_000_000L) Long costsCents,
			LocalDate soldOn, @Size(max = 500) String note, Boolean updateCollection, @Size(max = 2) String language,
			@Min(0) @Max(100_000_000_000L) Long valueCents) {
	}

	/**
	 * Varias cosas compradas de una vez (ADR-204), cada una con su parte de lo pagado.
	 * @param boughtOn sin fecha, hoy; vale para todas, como la moneda y la nota
	 */
	record LedgerPurchaseRequest(@NotEmpty @Size(max = 100) List<@Valid @NotNull LedgerLotRequest> lines, LocalDate boughtOn,
			@Size(max = 3) String currency, @Size(max = 500) String note, Boolean updateCollection) {
	}

	/** @param sellCents lo cobrado por todas sus unidades; {@code language}, de qué copia, en las cartas */
	record LedgerSaleLine(@NotNull UUID itemId, @Min(1) @Max(100_000) Integer quantity,
			@NotNull @Min(0) @Max(100_000_000_000L) Long sellCents, @Size(max = 2) String language) {
	}

	/** Varias cosas de la colección vendidas a la vez (ADR-232). @param currency sin ella, euros; {@code soldOn}, hoy */
	record LedgerSalesRequest(@NotEmpty @Size(max = 100) List<@Valid @NotNull LedgerSaleLine> lines, LocalDate soldOn,
			@Size(min = 3, max = 3) String currency) {
	}

	/** @param quantity cuántas se venden; si no son todas, el resto sigue sin vender */
	record LedgerSaleRequest(@Min(1) Integer quantity, @Min(0) @Max(100_000_000_000L) long sellCents,
			@Min(0) @Max(100_000_000_000L) Long costsCents, LocalDate soldOn, Boolean updateCollection,
			@Size(max = 2) String language, @Min(0) @Max(100_000_000_000L) Long valueCents) {
	}

	/**
	 * @param profitCents lo ganado (negativo, perdido); null si no se ha vendido o no se sabe lo que costó
	 * @param valueCents lo que vale ahora, si no se ha vendido y se sabe
	 * @param automatic lo apuntó la web al cerrarse una venta en el mercado o en una tienda
	 * @param purchaseId se compró a la vez que otras cosas; null si iba solo
	 * @param buyValueCents lo que valía el día de comprarlo; {@code sellValueCents}, el de venderlo; null si no se sabe
	 * @param match lo que hay ya en el catálogo con ese nombre, si no está enlazado (ADR-355); solo en el listado
	 */
	record LedgerLotView(@Schema(requiredMode = REQUIRED) UUID id, UUID itemId, @Schema(requiredMode = REQUIRED) String title,
			String detail, String hobby, String coverUrl, @Schema(requiredMode = REQUIRED) int quantity,
			@Schema(requiredMode = REQUIRED) String currency, Long buyCents, LocalDate boughtOn, Long sellCents,
			@Schema(requiredMode = REQUIRED) long costsCents, LocalDate soldOn, String note, Long profitCents,
			Long valueCents, @Schema(requiredMode = REQUIRED) boolean automatic, UUID purchaseId, String language,
			Long buyValueCents, Long sellValueCents, LedgerMatchView match) {
	}

	/** Un item del catálogo que puede ser eso. {@code detail}, su edición si es una carta. */
	record LedgerMatchView(@Schema(requiredMode = REQUIRED) UUID itemId, @Schema(requiredMode = REQUIRED) String title,
			String detail, String coverUrl) {
	}

	/** Un mes. {@code incomeCents}, lo vendido menos sus gastos. */
	record LedgerMonthView(@Schema(requiredMode = REQUIRED) LocalDate start, @Schema(requiredMode = REQUIRED) long spentCents,
			@Schema(requiredMode = REQUIRED) long incomeCents, @Schema(requiredMode = REQUIRED) long profitCents) {
	}

	/**
	 * Las cuentas, en una moneda. Lo comprado y lo vendido, del año pedido (o de siempre); lo que queda
	 * por vender, siempre lo de ahora.
	 * @param costOfSoldCents lo que costó lo vendido (con precio de compra sabido)
	 * @param unknownCost vendidos de los que no se sabe lo que costaron: no cuentan en la ganancia
	 * @param openCents lo que costó lo que queda por vender
	 * @param openValueCents lo que vale ahora lo que tiene precio, que costó {@code openValuedCostCents}
	 * @param soldPricedCents lo cobrado por lo que se sabe que valía {@code soldValueCents}; igual lo comprado (ADR-295)
	 * @param months los del año pedido o los últimos doce
	 * @param openMoves lo que queda por vender que más ha cambiado desde que se compró, hasta 24 (ADR-380)
	 * @param soldMoves lo vendido en lo que más se ha ganado o perdido, hasta 24
	 * @param unlinked apuntes que no están enlazados con el catálogo (ADR-355)
	 */
	record LedgerStatsView(@Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) List<String> currencies, @Schema(requiredMode = REQUIRED) List<Integer> years,
			@Schema(requiredMode = REQUIRED) long spentCents, @Schema(requiredMode = REQUIRED) long incomeCents,
			@Schema(requiredMode = REQUIRED) long profitCents, @Schema(requiredMode = REQUIRED) long costOfSoldCents,
			@Schema(requiredMode = REQUIRED) int soldUnits, @Schema(requiredMode = REQUIRED) int won,
			@Schema(requiredMode = REQUIRED) int lost, @Schema(requiredMode = REQUIRED) int unknownCost,
			@Schema(requiredMode = REQUIRED) int openUnits, @Schema(requiredMode = REQUIRED) long openCents,
			@Schema(requiredMode = REQUIRED) long openValueCents, @Schema(requiredMode = REQUIRED) long openValuedCostCents,
			@Schema(requiredMode = REQUIRED) List<LedgerMonthView> months,
			@Schema(requiredMode = REQUIRED) List<LedgerLotView> openMoves,
			@Schema(requiredMode = REQUIRED) List<LedgerLotView> soldMoves,
			@Schema(requiredMode = REQUIRED) long soldPricedCents, @Schema(requiredMode = REQUIRED) long soldValueCents,
			@Schema(requiredMode = REQUIRED) long boughtPricedCents, @Schema(requiredMode = REQUIRED) long boughtValueCents,
			@Schema(requiredMode = REQUIRED) int unlinked) {
	}

	/** Una compra ({@code BUY}) o una venta ({@code SELL}) de esos días. {@code cents}, sin gastos; null si no se sabe. */
	record LedgerMoveView(@Schema(requiredMode = REQUIRED) String kind, @Schema(requiredMode = REQUIRED) LocalDate day,
			@Schema(requiredMode = REQUIRED) String title, @Schema(requiredMode = REQUIRED) int quantity, Long cents,
			@Schema(requiredMode = REQUIRED) long costsCents, Long profitCents, Long valueCents) {
	}

	/**
	 * El balance de unos días, en una moneda.
	 * @param balanceCents lo que entró menos lo que salió (compras y gastos)
	 * @param moves lo más reciente primero, hasta 1.000; los totales cuentan todo
	 */
	record LedgerReportView(@Schema(requiredMode = REQUIRED) LocalDate from, @Schema(requiredMode = REQUIRED) LocalDate to,
			@Schema(requiredMode = REQUIRED) String currency, @Schema(requiredMode = REQUIRED) long boughtCents,
			@Schema(requiredMode = REQUIRED) int boughtUnits, @Schema(requiredMode = REQUIRED) long soldCents,
			@Schema(requiredMode = REQUIRED) int soldUnits, @Schema(requiredMode = REQUIRED) long costsCents,
			@Schema(requiredMode = REQUIRED) long profitCents, @Schema(requiredMode = REQUIRED) long balanceCents,
			@Schema(requiredMode = REQUIRED) List<LedgerMoveView> moves,
			@Schema(requiredMode = REQUIRED) long soldPricedCents, @Schema(requiredMode = REQUIRED) long soldValueCents,
			@Schema(requiredMode = REQUIRED) long boughtPricedCents, @Schema(requiredMode = REQUIRED) long boughtValueCents) {
	}

	/** Cuántas cosas (o intercambios) hay de cada hobby: siempre se mira uno (ADR-297). */
	List<HobbyCount> hobbies(Owner owner, boolean trades);

	PageResponse<LedgerLotView> lots(Owner owner, Query query);

	/** @param from sin él, hoy; {@code to}, sin él, el mismo día */
	LedgerReportView report(Owner owner, LocalDate from, LocalDate to, String hobby, String currency);

	/** @param currency null = la que más se usa; {@code hobby} y {@code year}, null = todo */
	LedgerStatsView stats(Owner owner, String hobby, Integer year, String currency);

	/** Un día: lo que costó lo que se tenía por vender y lo que valía. */
	record LedgerWorthPointView(@Schema(requiredMode = REQUIRED) LocalDate day, @Schema(requiredMode = REQUIRED) long paidCents,
			@Schema(requiredMode = REQUIRED) long valueCents) {
	}

	/**
	 * Lo pagado y lo que vale, día a día, del último año (ADR-380). Solo cuenta lo que tiene precio de
	 * compra y de mercado; empieza cuando hay precios apuntados.
	 */
	List<LedgerWorthPointView> worth(Owner owner, String hobby, String currency);

	LedgerLotView add(Owner owner, LedgerLotRequest request);

	/** Una compra conjunta: un lote por cosa, unidos. */
	List<LedgerLotView> addPurchase(Owner owner, LedgerPurchaseRequest request);

	LedgerLotView update(Owner owner, UUID id, LedgerLotRequest request);

	/** Vende un lote entero o una parte: si es una parte, se separa en otro lote. */
	LedgerLotView sell(Owner owner, UUID id, LedgerSaleRequest request);

	/** Deja otra vez sin vender algo que se marcó como vendido. */
	LedgerLotView reopen(Owner owner, UUID id);

	void delete(Owner owner, UUID id);

	/**
	 * Una venta cerrada en HobbyCenter: gasta primero los lotes más antiguos de ese item y, si no hay
	 * bastantes, apunta el resto con lo que costó según la colección (o sin coste). No repite {@code source}.
	 * @param source {@code market:<id>} o {@code shop:<id>}
	 */
	void recordSale(Owner owner, UUID itemId, UUID hobbyId, String title, int quantity, long totalCents, String currency,
			LocalDate day, String source);

	/** Una compra cerrada en HobbyCenter. No repite {@code source}. */
	void recordPurchase(Owner owner, UUID itemId, UUID hobbyId, String title, int quantity, long totalCents,
			String currency, LocalDate day, String source);

}
