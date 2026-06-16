package com.mikalai.tracker.dto;

import java.time.Instant;

/**
 * Read-model entry returned by {@code GET /scores}.
 *
 * @param eventId      the event identifier
 * @param currentScore the latest known score
 * @param lastUpdated  when the latest score was polled
 * @param updateCount  how many score updates have been seen for this event
 */
public record EventScoreView(
    String eventId, String currentScore, Instant lastUpdated, long updateCount) {
}
