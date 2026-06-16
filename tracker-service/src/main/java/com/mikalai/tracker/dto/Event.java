package com.mikalai.tracker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for {@code POST /events/status}.
 *
 * @param eventId non-blank event identifier
 * @param status  {@code LIVE} or {@code NOT_LIVE}
 */
public record Event(
    @NotBlank(message = "eventId must not be blank") String eventId,
    @NotNull(message = "status must be LIVE or NOT_LIVE") EventStatus status) {
}
