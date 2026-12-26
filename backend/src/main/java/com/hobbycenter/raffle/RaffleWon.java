package com.hobbycenter.raffle;

import java.util.Map;
import java.util.UUID;

/** A esta persona le ha tocado un sorteo. */
public record RaffleWon(UUID raffleId, UUID userId, Map<String, String> title) {
}
