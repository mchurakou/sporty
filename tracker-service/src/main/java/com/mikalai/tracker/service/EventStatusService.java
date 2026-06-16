package com.mikalai.tracker.service;

import com.mikalai.tracker.dto.Event;

/**
 * Applies an event status change by producing to the compacted {@code event-status}
 * topic — see {@link EventStatusServiceImpl}.
 */
public interface EventStatusService {

  /**
   * Records a live/not-live change for an event.
   *
   * @param event the event and its new status; {@code LIVE} produces a message,
   *              {@code NOT_LIVE} a tombstone
   */
  void updateStatus(Event event);
}
