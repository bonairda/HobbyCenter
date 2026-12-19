package com.hobbycenter.integration;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/**
 * Precios del catálogo que cambian cada día: hoy, el de Cardmarket en las cartas (ADR-181).
 */
public interface LivePrices {

	/**
	 * Vuelve a pedir a su fuente los items con precio que no se miran desde {@code before}. Espera los
	 * límites de cada fuente, así que puede tardar: en segundo plano. Si una falla, siguen las demás, y lo
	 * que quede sin mirar sale en la siguiente llamada. Los items sin fuente de precios no hacen nada.
	 * @return cuántas fichas han cambiado
	 */
	int refresh(Collection<UUID> itemIds, Instant before);

}
