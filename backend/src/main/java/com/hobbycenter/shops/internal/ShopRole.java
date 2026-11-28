package com.hobbycenter.shops.internal;

/**
 * Papel de una persona en una tienda: el propietario lo puede todo (equipo incluido), el
 * encargado edita la tienda y sus productos y el dependiente atiende reservas y mensajes.
 */
enum ShopRole {

	OWNER, MANAGER, STAFF;

	boolean canEdit() {
		return this != STAFF;
	}

}
