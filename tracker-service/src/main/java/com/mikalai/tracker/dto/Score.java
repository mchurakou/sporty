package com.mikalai.tracker.dto;

/**
 * The score for an event — both the external API response and the
 * {@code score-updates} Kafka value (key = eventId).
 *
 * @param eventId      the event identifier
 * @param currentScore the score formatted as {@code home:away}
 */
public record Score(String eventId, String currentScore) {
}
