package com.hobbycenter.shared.menu;

import java.util.UUID;

/**
 * Una entrada del menú que solo sale cuando hay algo que ver (ADR-323): la aporta el módulo dueño de la
 * pantalla. Las demás entradas no necesitan ninguna.
 */
public interface MenuCondition {

	/** Ruta de la entrada, tal cual está en {@code menu_items}. */
	String route();

	/** ¿Tiene algo que ver esta persona? Se pregunta en cada menú: tiene que ser barato. */
	boolean shows(UUID userId);

}
