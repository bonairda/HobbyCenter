package com.hobbycenter.identity;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Datos de contacto de cuentas activas para enviar avisos (Notification, Fase 9). Separado
 * de {@link UserDirectory} porque el email no es un dato público.
 */
public interface UserContacts {

	Optional<Contact> contact(UUID userId);

	Map<UUID, Contact> contacts(Collection<UUID> userIds);

	/**
	 * Contacto también de cuentas suspendidas (no borradas), para avisarles de la propia
	 * suspensión. El resto de envíos usa {@link #contact(UUID)}, que solo da cuentas activas.
	 */
	Optional<Contact> accountContact(UUID userId);

	record Contact(UUID id, String email, String username, String displayName, String language) {
	}

}
