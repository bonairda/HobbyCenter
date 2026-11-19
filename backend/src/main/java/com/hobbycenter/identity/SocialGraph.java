package com.hobbycenter.identity;

import java.util.Set;
import java.util.UUID;

/**
 * Grafo social (seguir, amistad, bloqueo) para otros módulos: el feed de Social y las
 * notificaciones lo consultan. Vive en Identity porque la privacidad del perfil
 * (FRIENDS, bloqueos) depende de él (ADR-044).
 */
public interface SocialGraph {

	/** Usuarios a los que sigue {@code userId}. */
	Set<UUID> following(UUID userId);

	/** Amigos (amistad aceptada) de {@code userId}. */
	Set<UUID> friends(UUID userId);

	boolean areFriends(UUID a, UUID b);

	/** Hay un bloqueo entre los dos, en cualquier sentido. */
	boolean blocked(UUID a, UUID b);

	/** Usuarios con los que {@code userId} tiene un bloqueo en cualquier sentido. */
	Set<UUID> blockedEitherWay(UUID userId);

}
