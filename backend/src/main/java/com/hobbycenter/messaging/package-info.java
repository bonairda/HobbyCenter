/**
 * Messaging: mensajes directos entre dos personas y la bandeja única que junta también los
 * hilos del mercado y de las reservas (ADR-094). Depende de Identity ({@code UserDirectory},
 * {@code SocialGraph}: bloqueos, amistades y a quién sigue cada persona) y de
 * Content y Configuration para los items que se envían (ADR-313). Los hilos de otros
 * módulos llegan por {@link com.hobbycenter.shared.inbox.InboxSource}.
 * API pública: {@link com.hobbycenter.messaging.MessagingCatalog} (moderación de mensajes
 * reportados) y {@link com.hobbycenter.messaging.MessagingEvents}.
 */
@ApplicationModule(displayName = "Messaging")
package com.hobbycenter.messaging;

import org.springframework.modulith.ApplicationModule;
