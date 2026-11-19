package com.hobbycenter.identity;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lectura de usuarios para otros módulos (perfil público, privacidad). Solo
 * devuelve cuentas activas.
 */
public interface UserDirectory {

	Optional<PublicUser> byUsername(String username);

	Optional<PublicUser> byId(UUID id);

	/** Usuarios activos por id (los que no existan no aparecen). */
	Map<UUID, PublicUser> byIds(Collection<UUID> ids);

	/**
	 * @param profilePublic perfil con visibilidad PUBLIC (FRIENDS cuenta como privado
	 * hasta la Fase 8)
	 * @param showCollection / showWishlist / showLists ajustes de privacidad del usuario
	 */
	record PublicUser(UUID id, String username, String displayName, boolean profilePublic, boolean showCollection,
			boolean showWishlist, boolean showLists) {

		/** ¿Puede {@code viewer} ver una sección que el usuario muestra con {@code shown}? */
		public boolean visibleTo(UUID viewer, boolean shown) {
			return id.equals(viewer) || (profilePublic && shown);
		}

	}

}
