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

	/** Desde cuándo existe la cuenta (antispam de cuentas nuevas, ADR-084). */
	Optional<java.time.Instant> memberSince(UUID id);

	/**
	 * ¿Puede {@code viewer} (null = anónimo) ver el perfil de {@code owner}? El dueño
	 * siempre; nadie si hay un bloqueo en cualquier sentido; si no, según la
	 * visibilidad: PUBLIC todos, FRIENDS solo amigos, PRIVATE nadie (ADR-044).
	 */
	boolean canViewProfile(PublicUser owner, UUID viewer);

	/** De esas personas, las que {@link #canViewProfile} deja ver: para listas, sin preguntar una a una (ADR-342). */
	java.util.Set<UUID> viewable(java.util.Collection<PublicUser> owners, UUID viewer);

	/** ¿Puede {@code viewer} ver una sección que el dueño muestra con {@code shown}? */
	default boolean canSee(PublicUser owner, UUID viewer, boolean shown) {
		return owner.id().equals(viewer) || (shown && canViewProfile(owner, viewer));
	}

	/**
	 * @param profilePublic perfil con visibilidad PUBLIC
	 * @param friendsOnly perfil con visibilidad FRIENDS
	 * @param showCollection / showWishlist / showLists / showActivity ajustes de privacidad del usuario
	 * @param messages quién puede escribirle: EVERYONE, FOLLOWING (a quien sigue), FRIENDS o NOBODY (ADR-094)
	 * @param avatarFrame marco elegido para la foto, o null (ADR-314)
	 */
	record PublicUser(UUID id, String username, String displayName, UUID avatarFileId, boolean profilePublic,
			boolean friendsOnly, boolean showCollection, boolean showWishlist, boolean showLists,
			boolean showActivity, String messages, String avatarFrame) {

		/** Constructor sin el ajuste de mensajes (todos pueden escribirle). */
		public PublicUser(UUID id, String username, String displayName, UUID avatarFileId, boolean profilePublic,
				boolean friendsOnly, boolean showCollection, boolean showWishlist, boolean showLists,
				boolean showActivity) {
			this(id, username, displayName, avatarFileId, profilePublic, friendsOnly, showCollection, showWishlist,
					showLists, showActivity, "EVERYONE", null);
		}

	}

}
