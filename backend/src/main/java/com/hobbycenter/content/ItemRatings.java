package com.hobbycenter.content;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Nota media de cada item copiada en Content para ordenar el catálogo por nota. La
 * mantiene Engagement (dueño de las reseñas) al publicar, editar o borrar una reseña.
 */
public interface ItemRatings {

	/** @param average media de 1 a 10 (null sin reseñas) */
	void update(UUID itemId, BigDecimal average, int count);

}
