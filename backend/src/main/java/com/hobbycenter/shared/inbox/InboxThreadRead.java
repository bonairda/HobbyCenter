package com.hobbycenter.shared.inbox;

import java.util.UUID;

/** Una persona ha abierto un hilo de su bandeja: sus avisos de ese hilo ya no están pendientes (ADR-273). */
public record InboxThreadRead(UUID userId, String source, UUID threadId) {
}
