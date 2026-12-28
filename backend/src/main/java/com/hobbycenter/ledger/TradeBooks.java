package com.hobbycenter.ledger;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.hobbycenter.ledger.LedgerBooks.Owner;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Los intercambios de una persona o de una tienda (ADR-203): lo que da y lo que recibe, con lo que valía
 * cada cosa ese día (no se vuelve a tocar solo) y lo que ha ido valiendo después. Quien llama ha
 * comprobado antes que puede verlos o cambiarlos.
 */
public interface TradeBooks {

	enum TradeSide {

		/** Lo que doy. */
		GIVEN,
		/** Lo que recibo. */
		RECEIVED

	}

	/**
	 * @param id al corregir, la línea que ya estaba: conserva su precio de mercado de ese día
	 * @param unitCents lo que valía cada una; null, el precio de ese día si se sabe
	 */
	record LedgerTradeLineRequest(UUID id, @NotNull TradeSide side, UUID itemId, @Size(max = 300) String title,
			@Size(max = 80) String hobby, @Min(1) @Max(100_000) Integer quantity, @Size(max = 2) String language,
			@Min(0) @Max(1_000_000_000L) Long unitCents) {
	}

	/**
	 * @param tradedOn sin fecha, hoy
	 * @param givenCashCents dinero que pongo yo; {@code receivedCashCents}, el que me dan
	 * @param inAccounts también en compras y ventas; hace falta saber lo que vale cada cosa, salvo si un lado es solo dinero
	 * @param updateCollection solo personas y al crear: quita lo dado y añade lo recibido
	 */
	record LedgerTradeRequest(LocalDate tradedOn, @Size(max = 120) String place, @Size(max = 120) String person,
			@Size(max = 500) String note, @Size(max = 3) String currency,
			@Min(0) @Max(100_000_000_000L) Long givenCashCents, @Min(0) @Max(100_000_000_000L) Long receivedCashCents,
			@NotEmpty @Size(max = 100) List<@Valid @NotNull LedgerTradeLineRequest> lines, Boolean inAccounts,
			Boolean updateCollection) {
	}

	/**
	 * @param unitCents lo que valía cada una al cambiarla; null si no se sabe
	 * @param unitNowCents lo que vale ahora: aquello, movido lo mismo que el mercado desde entonces
	 * @param followed se sabe cómo va su precio; si no, se queda en lo que se apuntó
	 */
	record LedgerTradeLineView(@Schema(requiredMode = REQUIRED) UUID id, UUID itemId,
			@Schema(requiredMode = REQUIRED) String title, String detail, String hobby, String coverUrl,
			@Schema(requiredMode = REQUIRED) int quantity, String language, Long unitCents, Long unitNowCents,
			@Schema(requiredMode = REQUIRED) boolean followed) {
	}

	/**
	 * Los totales incluyen el dinero. Los de ahora, con lo que valen hoy las mismas cosas.
	 * @param differenceCents recibido menos dado; null si algo no tiene precio
	 * @param unpriced cosas sin precio
	 * @param automatic lo apuntó la web al cerrarse un intercambio en el mercado
	 */
	record LedgerTradeView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) LocalDate tradedOn,
			String place, String person, String note, @Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) long givenCashCents, @Schema(requiredMode = REQUIRED) long receivedCashCents,
			@Schema(requiredMode = REQUIRED) List<LedgerTradeLineView> given,
			@Schema(requiredMode = REQUIRED) List<LedgerTradeLineView> received,
			@Schema(requiredMode = REQUIRED) long givenCents, @Schema(requiredMode = REQUIRED) long receivedCents,
			Long differenceCents, @Schema(requiredMode = REQUIRED) long givenNowCents,
			@Schema(requiredMode = REQUIRED) long receivedNowCents, Long differenceNowCents,
			@Schema(requiredMode = REQUIRED) int unpriced, @Schema(requiredMode = REQUIRED) boolean inAccounts,
			@Schema(requiredMode = REQUIRED) boolean automatic) {
	}

	/** Lo que valía cada parte ese día; el primero, el del intercambio con los precios guardados. */
	record LedgerTradePointView(@Schema(requiredMode = REQUIRED) LocalDate day, @Schema(requiredMode = REQUIRED) long givenCents,
			@Schema(requiredMode = REQUIRED) long receivedCents) {
	}

	/**
	 * Todos los intercambios en una moneda: lo que se ganó al hacerlos y lo que sería con los precios de hoy.
	 * @param priced los que cuentan (con precio en todo)
	 * @param paidCents lo puesto (cosas y dinero) por cosas que valían {@code gotCents}, si no me dieron dinero (ADR-295)
	 * @param soldCents lo que me llevé (cosas y dinero) por cosas mías que valían {@code soldValueCents}, si me
	 * dieron dinero (ADR-323)
	 */
	record LedgerTradeStatsView(@Schema(requiredMode = REQUIRED) String currency, @Schema(requiredMode = REQUIRED) int trades,
			@Schema(requiredMode = REQUIRED) int priced, @Schema(requiredMode = REQUIRED) long differenceCents,
			@Schema(requiredMode = REQUIRED) long differenceNowCents, @Schema(requiredMode = REQUIRED) long paidCents,
			@Schema(requiredMode = REQUIRED) long gotCents, @Schema(requiredMode = REQUIRED) long soldCents,
			@Schema(requiredMode = REQUIRED) long soldValueCents) {
	}

	/**
	 * Lo que vale una cosa un día, para no tener que buscarlo.
	 * @param unitCents null si no se sabe; {@code day}, de qué día es el precio
	 * @param languages precios que la persona ha apuntado por idioma
	 */
	record LedgerQuoteView(@Schema(requiredMode = REQUIRED) UUID itemId, Long unitCents, LocalDate day,
			@Schema(requiredMode = REQUIRED) Map<String, Long> languages) {
	}

	/** Una cosa de un intercambio cerrado en el mercado. */
	record TradedThing(TradeSide side, UUID itemId, UUID hobbyId, String title, int quantity) {
	}

	/** @param hobby algo de ese hobby en alguna de las dos partes; {@code q}, nombre, sitio o persona */
	PageResponse<LedgerTradeView> trades(Owner owner, String hobby, String q, int page, int size);

	LedgerTradeStatsView tradeStats(Owner owner, String hobby);

	LedgerTradeView trade(Owner owner, UUID id);

	List<LedgerTradePointView> tradeHistory(Owner owner, UUID id);

	LedgerTradeView addTrade(Owner owner, LedgerTradeRequest request);

	LedgerTradeView updateTrade(Owner owner, UUID id, LedgerTradeRequest request);

	/**
	 * @param title el nombre con el que se apuntó; {@code hobby}, el suyo, o null si no es de ninguno
	 * @param updateCollection solo personas: suma a la colección lo que sigue sin vender
	 */
	record LedgerLinkRequest(@NotBlank @Size(max = 300) String title, @Size(max = 80) String hobby, @NotNull UUID itemId,
			Boolean updateCollection) {
	}

	/** @param linked compras, ventas y líneas de intercambios enlazadas; {@code hobby}, el del item */
	record LedgerLinkView(@Schema(requiredMode = REQUIRED) int linked, String hobby) {
	}

	/**
	 * Enlaza con un item del catálogo todo lo que se apuntó con ese nombre cuando no estaba (ADR-355):
	 * compras, ventas e intercambios. 404 si no hay nada así.
	 */
	LedgerLinkView link(Owner owner, LedgerLinkRequest request);

	/** Lo que se apuntó con él en las cuentas también se deshace; la colección no se toca. */
	void deleteTrade(Owner owner, UUID id);

	/** @param userId de quién son los precios por idioma; {@code day} null = hoy; {@code currency} null = la suya */
	List<LedgerQuoteView> quotes(UUID userId, Collection<UUID> itemIds, LocalDate day, String currency);

	/**
	 * Un intercambio cerrado en HobbyCenter, con los precios de hoy. No repite {@code source}.
	 * @return si ha quedado también en compras y ventas (se sabe lo que vale todo)
	 */
	boolean recordTrade(Owner owner, List<TradedThing> things, String person, long givenCashCents,
			long receivedCashCents, String currency, LocalDate day, String source);

}
