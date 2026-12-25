package com.hobbycenter.shared.profile;

import java.util.UUID;

/**
 * Marcos del avatar que se consiguen usando la app (ADR-314). Identity guarda el elegido y pregunta
 * aquí si se puede llevar; lo contesta el módulo de los logros.
 */
public interface AvatarFrames {

	/** ¿Ha conseguido {@code userId} el marco {@code frame}? */
	boolean unlocked(UUID userId, String frame);

}
