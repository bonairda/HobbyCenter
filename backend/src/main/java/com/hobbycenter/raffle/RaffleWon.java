package com.hobbycenter.raffle;

import java.util.Map;
import java.util.UUID;

/**
 * A esta persona le ha tocado un sorteo.
 * @param host quién se pondrá en contacto: la tienda, la persona o el equipo
 */
public record RaffleWon(UUID raffleId, UUID userId, Map<String, String> title, Map<String, String> host) {
}
