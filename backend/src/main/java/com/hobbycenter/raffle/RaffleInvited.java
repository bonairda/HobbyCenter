package com.hobbycenter.raffle;

import java.util.Map;
import java.util.UUID;

/** Han elegido a esta persona para un sorteo, que ya está abierto (ADR-327). */
public record RaffleInvited(UUID raffleId, UUID userId, Map<String, String> title, Map<String, String> host) {
}
