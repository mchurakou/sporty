package com.mikalai.scoreapi.dto;

/**
 * External-API contract returned by {@code GET /score/{eventId}}:
 * {@code { "eventId": "1234", "currentScore": "2:1" }}.
 *
 * @param eventId      the event identifier
 * @param currentScore the score formatted as {@code home:away}
 */
public record ScoreDto(String eventId, String currentScore) {
}
