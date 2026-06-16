package com.mikalai.tracker.web;

import com.mikalai.tracker.dto.Event;
import com.mikalai.tracker.service.EventStatusService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thin write/control endpoint: validates the payload and delegates to
 * {@link EventStatusService}. Returns {@code 202 Accepted} — scheduling happens
 * asynchronously once the ownership consumer materializes the change (eventually
 * consistent).
 */
@RestController
@RequestMapping("/events")
public class EventStatusController {

  private final EventStatusService eventStatusService;

  public EventStatusController(EventStatusService eventStatusService) {
    this.eventStatusService = eventStatusService;
  }

  @Operation(summary = "Mark an event live / not live (produces to event-status)")
  @PostMapping("/status")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Event updateStatus(@Valid @RequestBody Event request) {
    eventStatusService.updateStatus(request);
    return request;
  }
}
