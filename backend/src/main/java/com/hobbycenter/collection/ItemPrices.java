package com.hobbycenter.collection;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Lo que ha ido valiendo cada item (ADR-194) y lo que vale por idioma (ADR-205, ADR-223). */
public interface ItemPrices {

	/** Lo que vale desde ese día; solo hay uno nuevo cuando cambia. */
	record DayPrice(LocalDate day, String currency, long cents) {
	}

	/** Del más antiguo al más nuevo. */
	Map<UUID, List<DayPrice>> days(Collection<UUID> itemIds);

	/** Apunta lo que valen hoy, si ha cambiado. */
	void record(Collection<UUID> itemIds);

	/** De dónde sale: lo apuntó la persona, lo apuntaron otros o se calcula con cartas parecidas. */
	enum PriceOrigin {

		MINE, SHARED, ESTIMATED

	}

	/**
	 * Precio de una carta en un idioma.
	 * @param marketCents lo que valía la carta entonces; null si no se sabía
	 * @param notedOn null si es una estimación
	 * @param basedOn apuntes (SHARED) o cartas (ESTIMATED) de los que sale
	 */
	record LanguagePrice(UUID itemId, String language, String currency, long cents, Long marketCents,
			String marketCurrency, LocalDate notedOn, PriceOrigin origin, int basedOn) {

		/** Lo que valdría ahora: sube y baja con la carta. */
		public long follow(Long nowCents, String nowCurrency) {
			return ItemPrices.follow(cents, marketCents, marketCurrency, nowCents, nowCurrency);
		}

	}

	/** El suyo o, si no lo ha apuntado, el de otros o el estimado (ADR-223). */
	List<LanguagePrice> languagePrices(UUID userId, Collection<UUID> itemIds);

	/** {@code cents} movido lo mismo que el mercado desde {@code was} hasta {@code now}; igual si no se sabe. */
	static long follow(long cents, Long was, String wasCurrency, Long now, String nowCurrency) {
		return was == null || now == null || was <= 0 || !wasCurrency.equals(nowCurrency)
				? cents : Math.round(cents * (now / (double) was));
	}

}
