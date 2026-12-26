package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.ItemPrices.PriceOrigin;
import com.hobbycenter.collection.RecordPreferences;
import com.hobbycenter.collection.RecordPreferences.Preferences;
import com.hobbycenter.shared.pricing.ExchangeRates;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Lo que vale cada carta en un idioma (ADR-205) y mis preferencias al apuntar (ADR-206). */
@RestController
@RequestMapping("/api/v1/me")
class ItemPricesController {

	private final ItemPricesService prices;

	ItemPricesController(ItemPricesService prices) {
		this.prices = prices;
	}

	/**
	 * @param nowCents lo que valdría hoy, si ha subido o bajado como la carta
	 * @param basedOn apuntes de otros (SHARED) o cartas parecidas (ESTIMATED) de los que sale
	 */
	record LanguagePriceView(@Schema(requiredMode = REQUIRED) String language, @Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) long cents, @Schema(requiredMode = REQUIRED) long nowCents,
			LocalDate notedOn, @Schema(requiredMode = REQUIRED) PriceOrigin origin,
			@Schema(requiredMode = REQUIRED) int basedOn) {
	}

	/** @param cents null, se borra */
	record LanguagePriceRequest(@Min(0) @Max(100_000_000_000L) Long cents, @Size(max = 3) String currency) {
	}

	record RecordPreferencesView(@Schema(requiredMode = REQUIRED) String currency, String cardLanguage,
			@Schema(requiredMode = REQUIRED) boolean updateCollection, @Schema(requiredMode = REQUIRED) boolean tradesInAccounts,
			@Schema(requiredMode = REQUIRED) String splitBy, @Schema(requiredMode = REQUIRED) boolean keepWished,
			@Schema(requiredMode = REQUIRED) List<String> currencies,
			@Schema(requiredMode = REQUIRED) List<String> cardLanguages) {
	}

	record RecordPreferencesRequest(@NotBlank @Size(max = 3) String currency, @Size(max = 2) String cardLanguage,
			boolean updateCollection, boolean tradesInAccounts, @NotBlank @Size(max = 8) String splitBy,
			boolean keepWished) {
	}

	@GetMapping("/items/{itemId}/language-prices")
	List<LanguagePriceView> listItemLanguagePrices(@PathVariable UUID itemId) {
		var now = prices.estimate(itemId);
		return prices.languagePrices(CurrentUser.id(), List.of(itemId))
			.stream()
			.map(p -> new LanguagePriceView(p.language(), p.currency(), p.cents(),
					p.follow(now == null ? null : now.valueCents(), now == null ? null : now.currency()), p.notedOn(),
					p.origin(), p.basedOn()))
			.toList();
	}

	@PutMapping("/items/{itemId}/language-prices/{language}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void saveItemLanguagePrice(@PathVariable UUID itemId, @PathVariable String language,
			@Valid @RequestBody LanguagePriceRequest request) {
		prices.note(CurrentUser.id(), itemId, language, request.cents(), request.currency());
	}

	@GetMapping("/record-preferences")
	RecordPreferencesView getRecordPreferences() {
		return view(prices.of(CurrentUser.id()));
	}

	@PutMapping("/record-preferences")
	RecordPreferencesView saveRecordPreferences(@Valid @RequestBody RecordPreferencesRequest r) {
		return view(prices.save(CurrentUser.id(), new Preferences(r.currency(), r.cardLanguage(), r.updateCollection(),
				r.tradesInAccounts(), r.splitBy(), r.keepWished())));
	}

	private static RecordPreferencesView view(Preferences p) {
		return new RecordPreferencesView(p.currency(), p.cardLanguage(), p.updateCollection(), p.tradesInAccounts(),
				p.splitBy(), p.keepWished(), ExchangeRates.CURRENCIES, RecordPreferences.CARD_LANGUAGES);
	}

}
