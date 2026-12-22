package com.hobbycenter.collection;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Lo que ha ido valiendo cada item (ADR-194) y lo que cada persona apunta por idioma (ADR-205). */
public interface ItemPrices {

	/** Lo que vale desde ese día; solo hay uno nuevo cuando cambia. */
	record DayPrice(LocalDate day, String currency, long cents) {
	}

	/** Del más antiguo al más nuevo. */
	Map<UUID, List<DayPrice>> days(Collection<UUID> itemIds);

	/** Apunta lo que valen hoy, si ha cambiado. */
	void record(Collection<UUID> itemIds);

	/**
	 * Precio de un idioma apuntado por la persona.
	 * @param marketCents lo que valía la carta entonces; null si no se sabía
	 */
	record LanguagePrice(UUID itemId, String language, String currency, long cents, Long marketCents,
			String marketCurrency, LocalDate notedOn) {

		/** Lo que valdría ahora: sube y baja con la carta. */
		public long follow(Long nowCents, String nowCurrency) {
			return ItemPrices.follow(cents, marketCents, marketCurrency, nowCents, nowCurrency);
		}

	}

	List<LanguagePrice> languagePrices(UUID userId, Collection<UUID> itemIds);

	/** {@code cents} movido lo mismo que el mercado desde {@code was} hasta {@code now}; igual si no se sabe. */
	static long follow(long cents, Long was, String wasCurrency, Long now, String nowCurrency) {
		return was == null || now == null || was <= 0 || !wasCurrency.equals(nowCurrency)
				? cents : Math.round(cents * (now / (double) was));
	}

}
