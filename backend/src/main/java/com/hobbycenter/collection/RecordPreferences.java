package com.hobbycenter.collection;

import java.util.List;
import java.util.UUID;

/** Lo que cada persona quiere ya puesto al apuntar algo (ADR-206). */
public interface RecordPreferences {

	/** Los idiomas en que se imprimen las cartas, los más habituales primero. */
	List<String> CARD_LANGUAGES = List.of("ES", "EN", "JA", "FR", "DE", "IT", "PT", "KO", "ZH");

	/**
	 * @param cardLanguage idioma de las cartas que se añaden; null = sin apuntar
	 * @param updateCollection lo apuntado en las cuentas entra o sale también de la colección
	 * @param tradesInAccounts los intercambios cuentan también en compras y ventas
	 * @param splitBy {@code VALUE}, una compra conjunta se reparte según lo que vale cada cosa; {@code EQUAL}, a partes iguales
	 */
	record Preferences(String currency, String cardLanguage, boolean updateCollection, boolean tradesInAccounts,
			String splitBy) {

		public static final Preferences DEFAULT = new Preferences("EUR", null, true, true, "VALUE");

	}

	Preferences of(UUID userId);

}
